package com.example.marsandroid

import java.util.Locale

/** Initial educational MIPS32 interpreter. This is new Kotlin code, not the original MARS engine. */
class MipsEngine {
    data class Instruction(val line: Int, val op: String, val args: List<String>, val source: String)
    data class Result(val output: String, val status: String)
    data class BranchRecord(
        val line: Int,
        val op: String,
        val fromIndex: Int,
        val targetIndex: Int,
        val target: String,
        val taken: Boolean
    )
    data class MemoryRef(
        val line: Int,
        val address: Int,
        val write: Boolean,
        val value: Int,
        val size: Int
    )
    data class TraceEntry(
        val line: Int,
        val op: String,
        val source: String,
        val args: List<String>,
        val pcAfter: Int
    )

    enum class DialogKind { CONFIRM, INPUT_INT, INPUT_FLOAT, INPUT_DOUBLE, INPUT_STRING, MESSAGE }

    /** A dialog the program has requested and that the UI must show before execution can continue. */
    data class DialogRequest(
        val kind: DialogKind,
        val message: String,
        val messageType: Int = 1
    )

    /** The user's answer to a [DialogRequest], translated into the MARS status codes. */
    data class DialogResult(
        val status: Int = 0,
        val choice: Int = 0,
        val intValue: Int = 0,
        val floatValue: Float = 0f,
        val doubleValue: Double = 0.0,
        val stringValue: String = ""
    )

    private companion object {
        /** MARS Coprocessor0 reset value for the STATUS register. */
        const val DEFAULT_STATUS_VALUE = 0x0000FF11
        /** STATUS bit 1: Exception Level. */
        const val STATUS_EXL = 1

        /** Register names accepted without a leading `$`, used to tell registers from immediates. */
        val registerAliases: Set<String> = hashSetOf(
            "zero", "at", "v0", "v1", "a0", "a1", "a2", "a3", "t0", "t1", "t2", "t3", "t4", "t5",
            "t6", "t7", "t8", "t9", "s0", "s1", "s2", "s3", "s4", "s5", "s6", "s7", "s8",
            "k0", "k1", "gp", "sp", "fp", "ra"
        )

        /** Every mnemonic the interpreter dispatches; used to reject typos at assembly time. */
        val supportedOps: Set<String> = hashSetOf(
            "nop", "li", "la", "move", "add", "addu", "addi", "addiu", "sub", "subu", "mul",
            "mult", "multu", "div", "divu", "mfhi", "mflo", "mthi", "mtlo",
            "madd", "maddu", "msub", "msubu", "and", "or", "xor", "nor", "not", "neg", "negu",
            "andi", "ori", "xori", "sll", "srl", "sra", "sllv", "srlv", "srav",
            "slt", "slti", "sltu", "sltiu", "clo", "clz",
            "beq", "bne", "blt", "bgt", "ble", "bge", "bgeu", "bgtu", "bleu", "bltu",
            "beqz", "bnez", "blez", "bgtz", "bltz", "bgez", "bgezal", "bltzal", "b",
            "j", "jal", "jr", "jalr",
            "lw", "sw", "lb", "lbu", "lh", "lhu", "sb", "sh", "ll", "sc", "lwl", "lwr", "swl", "swr",
            "lui", "syscall", "break",
            "lwc1", "swc1", "ldc1", "sdc1", "mfc1", "mtc1", "mfc1.d", "mtc1.d", "mfc0", "mtc0", "eret",
            "add.s", "sub.s", "mul.s", "div.s", "abs.s", "neg.s", "sqrt.s", "mov.s",
            "add.d", "sub.d", "mul.d", "div.d", "abs.d", "neg.d", "sqrt.d", "mov.d",
            "movn", "movz", "movf", "movt", "movn.s", "movz.s", "movf.s", "movt.s",
            "movn.d", "movz.d", "movf.d", "movt.d",
            "cvt.s.w", "cvt.w.s", "cvt.d.w", "cvt.w.d", "cvt.s.d", "cvt.d.s",
            "floor.w.s", "floor.w.d", "ceil.w.s", "ceil.w.d",
            "round.w.s", "round.w.d", "trunc.w.s", "trunc.w.d",
            "c.eq.s", "c.lt.s", "c.le.s", "c.eq.d", "c.lt.d", "c.le.d", "bc1t", "bc1f",
            "teq", "teqi", "tne", "tnei", "tge", "tgeu", "tgei", "tgeiu",
            "tlt", "tltu", "tlti", "tltiu",
            "abs", "rem", "remu", "mulo", "mulu", "mulou",
            "seq", "sne", "sge", "sgeu", "sgt", "sgtu", "sle", "sleu",
            "rol", "ror", "subi", "subiu",
            "l.s", "s.s", "l.d", "s.d", "ld", "sd", "ulh", "ulhu", "ulw", "ush", "usw"
        )
    }

    private val names = listOf("zero","at","v0","v1","a0","a1","a2","a3","t0","t1","t2","t3","t4","t5","t6","t7","s0","s1","s2","s3","s4","s5","s6","s7","t8","t9","k0","k1","gp","sp","fp","ra")
    val regs = IntArray(32)
    val memory = linkedMapOf<Int, Int>()
    var pc = 0
        private set
    var instructions: List<Instruction> = emptyList()
        private set
    var output = ""
        private set
    var halted = false
        private set
    var awaitingInput = false
        private set
    var awaitingDialog = false
        private set
    var pendingDialog: DialogRequest? = null
        private set
    private var dialogResult: DialogResult? = null
    val canStepBack: Boolean get() = history.isNotEmpty()

    // Coprocessor 1 (floating point) state.
    val fregs = FloatArray(32)
    val dregs = DoubleArray(16)
    /** Eight IEEE 754 condition flags (bits 0-7 of the FP control register), as in MARS. */
    private var conditionFlags = 0

    // Coprocessor 0 state. MARS only implements these four registers.
    private var cp0Vaddr = 0
    private var cp0Status = DEFAULT_STATUS_VALUE
    private var cp0Cause = 0
    private var cp0Epc = 0
    /** Instruction index just past the last `.ktext` directive, or -1 when no handler is defined. */
    private var handlerIndex = -1

    // Memory-mapped I/O (Keyboard & Display, Digital Lab).
    val mmio = Mmio()

    // Read-only execution statistics and traces for the tools.
    var executedCount = 0
        private set
    val opcodeCounts = linkedMapOf<String, Int>()
    val branches = mutableListOf<BranchRecord>()
    val memoryRefs = mutableListOf<MemoryRef>()
    val memoryRefCounts = linkedMapOf<Int, Int>()
    val trace = mutableListOf<TraceEntry>()
    private val maxTrace = 20000
    private val maxTraceEntries = 400

    private data class Snapshot(
        val pc: Int,
        val regs: IntArray,
        val memory: LinkedHashMap<Int, Int>,
        val hi: Int,
        val lo: Int,
        val halted: Boolean,
        val awaitingInput: Boolean,
        val output: String,
        val inputValue: String,
        val inputConsumed: Boolean,
        val fregs: FloatArray,
        val dregs: DoubleArray,
        val conditionFlags: Int,
        val cp0Vaddr: Int,
        val cp0Status: Int,
        val cp0Cause: Int,
        val cp0Epc: Int,
        val executedCount: Int,
        val opcodeCounts: Map<String, Int>,
        val branchCount: Int,
        val memoryRefCount: Int,
        val traceCount: Int
    )

    private val history = ArrayDeque<Snapshot>()
    private val historyLimit = 5000
    private var dataAddress = 0x10010000
    private var heapAddress = 0x10040000
    private var inputValue: String = ""
    private var inputConsumed = false
    private val randomGenerators = mutableMapOf<Int, java.util.Random>()
    private val labels = mutableMapOf<String, Int>()
    private val constants = mutableMapOf<String, Int>()
    private var hi = 0
    private var lo = 0

    fun registerDump(): String = names.mapIndexed { i, n -> "\$${n.padEnd(4)}  0x${regs[i].toUInt().toString(16).padStart(8,'0')}  (${regs[i]})" }.joinToString("\n")
    fun floatRegisterDump(): String = (0 until 32).joinToString("\n") { i ->
        val f = fregs[i]
        val label = if (i % 2 == 0) "\$f${i}/d${i / 2}" else "\$f${i}"
        "$label  ${f.toString().padStart(14)}  0x${f.toRawBits().toUInt().toString(16).padStart(8,'0')}"
    }
    /** Four CP0 registers MARS exposes ($8 vaddr, $12 status, $13 cause, $14 epc). */
    fun coprocessor0Dump(): String {
        fun line(name: String, v: Int) = "\$$name  0x${v.toUInt().toString(16).padStart(8,'0')}  ($v)"
        return listOf(
            line("8(vaddr)", cp0Vaddr),
            line("12(status)", cp0Status),
            line("13(cause)", cp0Cause),
            line("14(epc)", cp0Epc)
        ).joinToString("\n")
    }
    /** The eight FP condition flags plus their packed mask. */
    fun conditionFlagDump(): String {
        val mask = "flags  0x${conditionFlags.toUInt().toString(16).padStart(8,'0')}  ($conditionFlags)"
        val flags = (0 until 8).joinToString("\n") { n ->
            val bit = (conditionFlags ushr n) and 1
            "flag$n  0x${bit.toString(16).padStart(8,'0')}  ($bit)"
        }
        return mask + "\n" + flags
    }
    /** Full Registers-tab text: GPRs, then Coprocessor 0 and Coprocessor 1 sections. */
    fun registerPanelDump(): String = buildString {
        append(registerDump())
        append("\n[CP0]\n").append(coprocessor0Dump())
        append("\n[CP1]\n").append(floatRegisterDump())
        append("\n").append(conditionFlagDump())
    }
    fun memoryDump(): String = memory.entries.sortedBy { it.key }.take(160).joinToString("\n") { (a,v) -> "0x${a.toUInt().toString(16).padStart(8,'0')}  ${v.toString().padStart(4)}  0x${v.toUInt().toString(16).padStart(8,'0')}" }.ifBlank { "No memory written yet." }
    fun setInput(value: String) { inputValue = value; inputConsumed = true; awaitingInput = false }

    /** Called by the UI once the user has answered the pending [DialogRequest]. */
    fun setDialogResult(result: DialogResult) {
        dialogResult = result
        pendingDialog = null
        awaitingDialog = false
    }

    fun appendOutput(text: String) { output += text }
    fun clearHistory() { history.clear() }
    fun clearStatistics() {
        executedCount = 0
        opcodeCounts.clear()
        branches.clear()
        memoryRefs.clear()
        memoryRefCounts.clear()
        trace.clear()
    }

    fun stepBack(): Result {
        val snap = history.removeLastOrNull() ?: return Result(output, "Nothing to step back.")
        pc = snap.pc
        snap.regs.copyInto(regs)
        memory.clear(); memory.putAll(snap.memory)
        hi = snap.hi; lo = snap.lo; halted = snap.halted; awaitingInput = snap.awaitingInput
        awaitingDialog = false; pendingDialog = null; dialogResult = null
        output = snap.output; inputValue = snap.inputValue; inputConsumed = snap.inputConsumed
        snap.fregs.copyInto(fregs); snap.dregs.copyInto(dregs); conditionFlags = snap.conditionFlags
        cp0Vaddr = snap.cp0Vaddr; cp0Status = snap.cp0Status; cp0Cause = snap.cp0Cause; cp0Epc = snap.cp0Epc
        executedCount = snap.executedCount
        opcodeCounts.clear(); opcodeCounts.putAll(snap.opcodeCounts)
        while (branches.size > snap.branchCount) branches.removeAt(branches.size - 1)
        while (memoryRefs.size > snap.memoryRefCount) memoryRefs.removeAt(memoryRefs.size - 1)
        while (trace.size > snap.traceCount) trace.removeAt(trace.size - 1)
        rebuildMemoryRefCounts()
        val line = instructions.getOrNull(pc)?.line ?: pc
        return Result(output, "Stepped back to line $line · PC $pc")
    }

    private fun rebuildMemoryRefCounts() {
        memoryRefCounts.clear()
        memoryRefs.forEach { memoryRefCounts[it.address] = (memoryRefCounts[it.address] ?: 0) + 1 }
    }

    private fun pushHistory() {
        history.addLast(
            Snapshot(
                pc, regs.copyOf(), LinkedHashMap(memory), hi, lo, halted, awaitingInput,
                output, inputValue, inputConsumed,
                fregs.copyOf(), dregs.copyOf(), conditionFlags, cp0Vaddr, cp0Status, cp0Cause, cp0Epc,
                executedCount, LinkedHashMap(opcodeCounts), branches.size, memoryRefs.size, trace.size
            )
        )
        while (history.size > historyLimit) history.removeFirst()
    }
    fun currentLine(): Int = instructions.getOrNull(pc)?.line ?: -1

    fun assemble(source: String): Result {
        regs.fill(0); memory.clear(); labels.clear(); output = ""; halted = false; pc = 0; dataAddress = 0x10010000; heapAddress = 0x10040000; hi = 0; lo = 0; awaitingInput = false; inputValue = ""; inputConsumed = false; awaitingDialog = false; pendingDialog = null; dialogResult = null; randomGenerators.clear(); history.clear()
        fregs.fill(0f); dregs.fill(0.0); conditionFlags = 0
        cp0Vaddr = 0; cp0Status = DEFAULT_STATUS_VALUE; cp0Cause = 0; cp0Epc = 0; handlerIndex = -1
        constants.clear()
        mmio.clear()
        clearStatistics()
        var curLine = 0
        val parsed = mutableListOf<Instruction>()
        try {
        val raw = expandMacros(source).lines()
        var inData = false
        var textAddress = 0
        // Pass one: labels and data allocation.
        raw.forEachIndexed { idx, rawLine ->
            curLine = idx + 1
            var s = stripComment(rawLine).trim()
            if (s.isEmpty()) return@forEachIndexed
            if (s.startsWith(".data")) { inData = true; return@forEachIndexed }
            if (s.startsWith(".ktext")) { inData = false; return@forEachIndexed }
            if (s.startsWith(".text")) { inData = false; return@forEachIndexed }
            if (s.startsWith(".eqv")) { registerConstant(s, curLine); return@forEachIndexed }
            if (s.startsWith(".globl") || s.startsWith(".global")) return@forEachIndexed
            val labelMatch = Regex("^([A-Za-z_.$][\\w.$]*):(?:\\s*(.*))?$").matchEntire(s)
            if (labelMatch != null) {
                labels[labelMatch.groupValues[1]] = if (inData) dataAddress else textAddress
                s = labelMatch.groupValues[2].trim()
                if (s.isEmpty()) return@forEachIndexed
            }
            if (inData) {
                val parts = s.split(Regex("\\s+"), limit = 2)
                val count = parts.getOrElse(1){"0"}.split(',').size
                when (parts[0]) {
                    ".word" -> dataAddress += 4 * count
                    ".half" -> dataAddress += 2 * count
                    ".byte" -> dataAddress += count
                    ".space" -> dataAddress += parts.getOrElse(1){"0"}.trim().toIntOrNull() ?: 0
                    ".align" -> alignData(parts.getOrElse(1){"0"}.trim().toIntOrNull() ?: 0)
                    ".float" -> dataAddress += 4 * count
                    ".double" -> dataAddress += 8 * count
                    ".asciiz", ".ascii" -> { val str = unquote(parts.getOrElse(1){"\"\""}.trim()); dataAddress += str.toByteArray(Charsets.UTF_8).size + if (parts[0]==".asciiz") 1 else 0 }
                    else -> throw AssemblyException(curLine, "unknown directive '${parts[0]}'")
                }
            } else if (!s.startsWith(".")) textAddress++
        }
        // Reset data allocation and initialize data. Labels already point to allocated addresses.
        dataAddress = 0x10010000; inData = false; textAddress = 0
        var inKernel = false
        raw.forEachIndexed { idx, rawLine ->
            curLine = idx + 1
            var s = stripComment(rawLine).trim(); if (s.isEmpty()) return@forEachIndexed
            if (s.startsWith(".data")) { inData = true; return@forEachIndexed }
            if (s.startsWith(".ktext")) { inData = false; inKernel = true; return@forEachIndexed }
            if (s.startsWith(".text")) { inData = false; inKernel = false; return@forEachIndexed }
            if (s.startsWith(".eqv")) { registerConstant(s, curLine); return@forEachIndexed }
            if (s.startsWith(".globl") || s.startsWith(".global")) return@forEachIndexed
            val lm = Regex("^([A-Za-z_.$][\\w.$]*):(?:\\s*(.*))?$").matchEntire(s)
            if (lm != null) { if (!inData) labels[lm.groupValues[1]] = parsed.size; s = lm.groupValues[2].trim(); if (s.isEmpty()) return@forEachIndexed }
            if (inData) {
                val parts = s.split(Regex("\\s+"), limit=2); val arg = parts.getOrElse(1){"0"}.trim()
                when(parts[0]) {
                    ".word" -> arg.split(',').forEach { writeWord(dataAddress, number(it.trim())); dataAddress += 4 }
                    ".half" -> arg.split(',').forEach { val v = number(it.trim()); memory[dataAddress++] = v and 255; memory[dataAddress++] = (v ushr 8) and 255 }
                    ".byte" -> arg.split(',').forEach { memory[dataAddress++] = number(it.trim()) and 255 }
                    ".space" -> repeat((arg.toIntOrNull() ?: 0).coerceIn(0,65536)) { memory[dataAddress++]=0 }
                    ".align" -> alignData(arg.toIntOrNull() ?: 0)
                    ".float" -> arg.split(',').forEach { writeWord(dataAddress, (it.trim().toFloatOrNull() ?: 0f).toRawBits()); dataAddress += 4 }
                    ".double" -> arg.split(',').forEach { val bits = (it.trim().toDoubleOrNull() ?: 0.0).toRawBits(); writeWord(dataAddress, bits.toInt()); writeWord(dataAddress + 4, (bits ushr 32).toInt()); dataAddress += 8 }
                    ".asciiz", ".ascii" -> { val value = unquote(arg); value.toByteArray(Charsets.UTF_8).forEach { memory[dataAddress++]=it.toInt() and 255 }; if(parts[0]==".asciiz") memory[dataAddress++]=0 }
                    else -> throw AssemblyException(curLine, "unknown directive '${parts[0]}'")
                }
            } else if (!s.startsWith(".")) {
                if (inKernel && handlerIndex < 0) handlerIndex = parsed.size
                val split = s.split(Regex("\\s+"), limit=2)
                val op = split[0].lowercase(Locale.ROOT)
                if (op !in supportedOps) throw AssemblyException(curLine, "unknown instruction '$op'")
                val argText = split.getOrElse(1) { "" }.trim()
                val args = splitArgs(argText)
                parsed += Instruction(idx+1, op, args, rawLine)
            } else if (!s.startsWith(".align")) {
                throw AssemblyException(curLine, "unknown directive '${s.split(Regex("\\s+"))[0]}'")
            }
        }
        instructions = parsed
        } catch (e: AssemblyException) {
            instructions = emptyList(); return Result("", "Assembly error at line ${e.line}: ${e.message}")
        } catch (e: Exception) {
            instructions = emptyList(); return Result("", "Assembly error at line $curLine: ${e.message ?: "invalid input"}")
        }
        if (instructions.isEmpty()) return Result("", "Assembled: no instructions found.")
        // Entry point is main when present; otherwise first instruction.
        pc = labels["main"] ?: 0
        regs[29] = 0x7fffeffc
        return Result("", "Assembled ${instructions.size} instructions. Entry: ${instructions.getOrNull(pc)?.line ?: 1}.")
    }

    fun step(): Result {
        if (halted) return Result(output, "Program halted.")
        val ins = instructions.getOrNull(pc) ?: run { halted=true; return Result(output,"Program finished.") }
        pushHistory()
        try { execute(ins); regs[0]=0 } catch (e: DialogRequestedException) { awaitingDialog = true; return Result(output, "Waiting for dialog.") } catch (e: Exception) { if (e.message?.startsWith("Enter a ") == true) { awaitingInput = true; return Result(output, "Waiting for console input.") }; awaitingInput = false; halted=true; return Result(output, "Runtime error at line ${ins.line}: ${e.message ?: "invalid instruction"}") }
        executedCount++
        opcodeCounts[ins.op] = (opcodeCounts[ins.op] ?: 0) + 1
        trace += TraceEntry(ins.line, ins.op, ins.source.trim(), ins.args, pc)
        if (trace.size > maxTraceEntries) trace.removeAt(0)
        mmio.tickCounter()
        return Result(output, if (halted) "Program halted." else "Executed line ${ins.line} · PC ${pc}")
    }
    fun run(breakpoints: Set<Int> = emptySet(), maxSteps: Int = 100000): Result {
        var count=0
        while (!halted && pc in instructions.indices && count < maxSteps) {
            if (count > 0 && instructions[pc].line in breakpoints) return Result(output,"Breakpoint at line ${instructions[pc].line}.")
            val r=step(); if (r.status.startsWith("Runtime error") || r.status.startsWith("Waiting for console input") || r.status.startsWith("Waiting for dialog") || halted) return r
            
            count++
        }
        if (count>=maxSteps) return Result(output,"Paused after $maxSteps instructions (safety limit).")
        return Result(output, if (halted) "Program halted." else "Program finished.")
    }
    private fun execute(i: Instruction) {
        val a = i.args
        val at = pc
        fun r(n: Int) = reg(a[n])
        fun imm(n: Int) = number(a[n])
        fun set(n: Int, v: Int) { regs[regIndex(a[n])] = v }
        fun fr(n: Int) = fregs[fregIndex(a[n])]
        fun fset(n: Int, v: Float) { fregs[fregIndex(a[n])] = v }
        fun dr(n: Int) = dregs[fregIndex(a[n]) / 2]
        fun branch(cond: Boolean) {
            val tgt = target(a.last())
            if (cond) pc = tgt else pc++
            branches += BranchRecord(i.line, i.op, at, tgt, a.last(), cond)
            if (branches.size > maxTrace) branches.removeAt(0)
        }
        fun mem(line: Int, addr: Int, write: Boolean, value: Int, size: Int) {
            memoryRefs += MemoryRef(line, addr, write, value, size)
            if (memoryRefs.size > maxTrace) memoryRefs.removeAt(0)
            memoryRefCounts[addr] = (memoryRefCounts[addr] ?: 0) + 1
        }
        /** Flag number of a `c.*`/`bc1*` operand like `$3`, `3`, or `$f0` (defaults to 0). */
        fun flagNumber(raw: String): Int = (raw.trim().removePrefix("\$").removePrefix("f").toIntOrNull() ?: 0).coerceIn(0, 7)
        fun setFlag(n: Int, v: Boolean) { conditionFlags = if (v) conditionFlags or (1 shl n) else conditionFlags and (1 shl n).inv() }
        /** `c.cond.s $f,$f` (flag 0) or `c.cond.s n,$f,$f` (explicit flag). */
        fun cmp(numbered: Boolean, v: Boolean) = setFlag(if (numbered) flagNumber(a[0]) else 0, v)
        /** `bc1t label` (flag 0) or `bc1t n,label`. */
        fun bc1(takeWhenSet: Boolean) {
            val n = if (a.size >= 2) flagNumber(a[0]) else 0
            val isSet = ((conditionFlags ushr n) and 1) == 1
            val take = if (takeWhenSet) isSet else !isSet
            val tgt = target(a.last())
            if (take) pc = tgt else pc++
            branches += BranchRecord(i.line, i.op, at, tgt, a.last(), take)
            if (branches.size > maxTrace) branches.removeAt(0)
        }
        fun simm(n:Int)=signExtend16(imm(n))
        fun zimm(n:Int)=zeroExtend16(imm(n))
        fun oval(n:Int)=operandValue(a[n])
        fun flagSet(n:Int)=((conditionFlags ushr n) and 1)==1
        fun branchLink(cond:Boolean){ if(cond) regs[31]=pc+1; branch(cond) }
        fun uless(x:Int,y:Int)=Integer.compareUnsigned(x,y)<0
        fun uge(x:Int,y:Int)=Integer.compareUnsigned(x,y)>=0
        fun ugt(x:Int,y:Int)=Integer.compareUnsigned(x,y)>0
        fun ule(x:Int,y:Int)=Integer.compareUnsigned(x,y)<=0
        when(i.op) {
            "nop" -> pc++
            "li" -> { set(0,imm(1)); pc++ }
            "la" -> { set(0, labels[a[1]] ?: number(a[1])); pc++ }
            "move" -> { set(0,r(1)); pc++ }
            "add" -> { val x=r(1); val y=oval(2); if(addOverflow(x,y)) raiseException(12) else { set(0,x+y); pc++ } }
            "addu" -> { set(0,r(1)+oval(2)); pc++ }
            "addi" -> { val x=r(1); val y=simm(2); if(addOverflow(x,y)) raiseException(12) else { set(0,x+y); pc++ } }
            "addiu" -> { set(0,r(1)+simm(2)); pc++ }
            "sub" -> { val x=r(1); val y=oval(2); if(subOverflow(x,y)) raiseException(12) else { set(0,x-y); pc++ } }
            "subu" -> { set(0,r(1)-oval(2)); pc++ }
            "neg" -> { if(subOverflow(0,r(1))) raiseException(12) else { set(0,-r(1)); pc++ } }
            "negu" -> { set(0,0-r(1)); pc++ }
            "abs" -> { val v=r(1); set(0,(v xor (v shr 31))-(v shr 31)); pc++ }
            "mul" -> { val x=r(1); val y=oval(2); val p=x.toLong()*y.toLong(); hi=(p shr 32).toInt(); lo=p.toInt(); set(0,lo); pc++ }
            "mult" -> { val x=r(0).toLong()*r(1).toLong(); hi=(x shr 32).toInt(); lo=x.toInt(); pc++ }
            "multu" -> { val x=r(0).toUInt().toLong()*r(1).toUInt().toLong(); hi=(x shr 32).toInt(); lo=x.toInt(); pc++ }
            "div" -> {
                if (a.size >= 3) {
                    val d=oval(2)
                    when { d==0 && isRegisterToken(a[2]) -> raiseException(9)
                           d==0 -> { set(0,lo); pc++ }
                           else -> { set(0,r(1)/d); pc++ } }
                }
                else { val d=r(1); if(d==0) pc++ else { lo=r(0)/d; hi=r(0)%d; pc++ } }
            }
            "divu" -> {
                if (a.size >= 3) {
                    val d=oval(2)
                    when { d==0 && isRegisterToken(a[2]) -> raiseException(9)
                           d==0 -> { set(0,lo); pc++ }
                           else -> { set(0,Integer.divideUnsigned(r(1),d)); pc++ } }
                }
                else { val d=r(1); if(d==0) pc++ else { lo=Integer.divideUnsigned(r(0),d); hi=Integer.remainderUnsigned(r(0),d); pc++ } }
            }
            "mfhi" -> { set(0,hi); pc++ }; "mflo" -> { set(0,lo); pc++ }
            "mthi" -> { hi=r(0); pc++ }; "mtlo" -> { lo=r(0); pc++ }
            "madd" -> { val p=r(0).toLong()*r(1).toLong(); val s=((hi.toLong() shl 32) or (lo.toLong() and 0xFFFFFFFFL))+p; hi=(s shr 32).toInt(); lo=s.toInt(); pc++ }
            "maddu" -> { val p=r(0).toUInt().toLong()*r(1).toUInt().toLong(); val s=((hi.toLong() shl 32) or (lo.toLong() and 0xFFFFFFFFL))+p; hi=(s shr 32).toInt(); lo=s.toInt(); pc++ }
            "msub" -> { val p=r(0).toLong()*r(1).toLong(); val s=((hi.toLong() shl 32) or (lo.toLong() and 0xFFFFFFFFL))-p; hi=(s shr 32).toInt(); lo=s.toInt(); pc++ }
            "msubu" -> { val p=r(0).toUInt().toLong()*r(1).toUInt().toLong(); val s=((hi.toLong() shl 32) or (lo.toLong() and 0xFFFFFFFFL))-p; hi=(s shr 32).toInt(); lo=s.toInt(); pc++ }
            "clo" -> { set(0,countLeadingOnes(r(1))); pc++ }; "clz" -> { set(0,countLeadingZeros(r(1))); pc++ }
            "and" -> { val src=if(a.size>=3)r(1) else r(0); set(0,src and oval(a.size-1)); pc++ }
            "or" -> { val src=if(a.size>=3)r(1) else r(0); set(0,src or oval(a.size-1)); pc++ }
            "xor" -> { val src=if(a.size>=3)r(1) else r(0); set(0,src xor oval(a.size-1)); pc++ }
            "nor" -> { set(0,(r(1) or oval(2)).inv()); pc++ }; "not" -> { set(0,r(1).inv()); pc++ }
            "andi" -> { set(0,r(1) and zimm(2)); pc++ }; "ori" -> { set(0,r(1) or zimm(2)); pc++ }; "xori" -> { set(0,r(1) xor zimm(2)); pc++ }
            "sll" -> { set(0,r(1) shl imm(2)); pc++ }; "srl" -> { set(0,r(1) ushr imm(2)); pc++ }; "sra" -> { set(0,r(1) shr imm(2)); pc++ }
            "sllv" -> { set(0,r(1) shl (r(2) and 31)); pc++ }; "srlv" -> { set(0,r(1) ushr (r(2) and 31)); pc++ }; "srav" -> { set(0,r(1) shr (r(2) and 31)); pc++ }
            "slt" -> { set(0,if(r(1)<r(2))1 else 0); pc++ }; "slti" -> { set(0,if(r(1)<simm(2))1 else 0); pc++ }
            "sltu" -> { set(0,if(uless(r(1),r(2)))1 else 0); pc++ }; "sltiu" -> { set(0,if(uless(r(1),simm(2)))1 else 0); pc++ }
            "seq" -> { set(0,if(r(1)==oval(2))1 else 0); pc++ }; "sne" -> { set(0,if(r(1)!=oval(2))1 else 0); pc++ }
            "sge" -> { set(0,if(r(1)>=oval(2))1 else 0); pc++ }; "sgeu" -> { set(0,if(uge(r(1),oval(2)))1 else 0); pc++ }
            "sgt" -> { set(0,if(r(1)>oval(2))1 else 0); pc++ }; "sgtu" -> { set(0,if(ugt(r(1),oval(2)))1 else 0); pc++ }
            "sle" -> { set(0,if(r(1)<=oval(2))1 else 0); pc++ }; "sleu" -> { set(0,if(ule(r(1),oval(2)))1 else 0); pc++ }
            "rol" -> { set(0,Integer.rotateLeft(r(1),oval(2) and 31)); pc++ }; "ror" -> { set(0,Integer.rotateRight(r(1),oval(2) and 31)); pc++ }
            "subi" -> { val x=r(1); val y=oval(2); if(subOverflow(x,y)) raiseException(12) else { set(0,x-y); pc++ } }
            "subiu" -> { set(0,r(1)-oval(2)); pc++ }
            "rem" -> { val d=oval(2); if(d==0 && isRegisterToken(a[2])) raiseException(9) else if(d==0) { set(0,hi); pc++ } else { set(0,r(1)%d); pc++ } }
            "remu" -> { val d=oval(2); if(d==0 && isRegisterToken(a[2])) raiseException(9) else if(d==0) { set(0,hi); pc++ } else { set(0,Integer.remainderUnsigned(r(1),d)); pc++ } }
            "mulo" -> { val p=r(1).toLong()*oval(2).toLong(); if(p<Int.MIN_VALUE||p>Int.MAX_VALUE) raiseException(9) else { set(0,p.toInt()); pc++ } }
            "mulu" -> { val p=r(1).toUInt().toLong()*oval(2).toUInt().toLong(); hi=(p ushr 32).toInt(); lo=p.toInt(); set(0,lo); pc++ }
            "mulou" -> { val p=r(1).toUInt().toLong()*oval(2).toUInt().toLong(); if((p ushr 32)!=0L) raiseException(9) else { set(0,p.toInt()); pc++ } }
            "beq" -> branch(oval(0)==oval(1)); "bne" -> branch(oval(0)!=oval(1))
            "blt" -> branch(oval(0)<oval(1)); "bgt" -> branch(oval(0)>oval(1)); "ble" -> branch(oval(0)<=oval(1)); "bge" -> branch(oval(0)>=oval(1))
            "bgeu" -> branch(uge(oval(0),oval(1))); "bgtu" -> branch(ugt(oval(0),oval(1))); "bleu" -> branch(ule(oval(0),oval(1))); "bltu" -> branch(uless(oval(0),oval(1)))
            "b" -> branch(true)
            "beqz" -> branch(r(0)==0); "bnez" -> branch(r(0)!=0); "blez" -> branch(r(0)<=0); "bgtz" -> branch(r(0)>0); "bltz" -> branch(r(0)<0); "bgez" -> branch(r(0)>=0)
            "bgezal" -> branchLink(r(0)>=0); "bltzal" -> branchLink(r(0)<0)
            "j" -> pc=target(a[0]); "jal" -> { regs[31]=pc+1; pc=target(a[0]) }; "jr" -> pc=r(0); "jalr" -> { val dest=if(a.size>1)regIndex(a[0]) else 31; val addr=r(a.size-1); regs[dest]=pc+1; pc=addr }
            "lw","ll" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val v=readWord(addr); set(0,v); mem(i.line,addr,false,v,4); pc++ }
            "sw" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; writeWord(addr,r(0)); mem(i.line,addr,true,r(0),4); pc++ }
            "sc" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val src=r(0); writeWord(addr,src); mem(i.line,addr,true,src,4); regs[regIndex(a[0])]=1; pc++ }
            "lb" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val v=loadByte(addr).toByte().toInt(); set(0,v); mem(i.line,addr,false,v,1); pc++ }
            "lbu" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val v=loadByte(addr); set(0,v); mem(i.line,addr,false,v,1); pc++ }
            "lh" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val v=(loadByte(addr) or (loadByte(addr+1) shl 8)).toShort().toInt(); set(0,v); mem(i.line,addr,false,v,2); pc++ }
            "lhu" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val v=(loadByte(addr) or (loadByte(addr+1) shl 8)) and 0xFFFF; set(0,v); mem(i.line,addr,false,v,2); pc++ }
            "sb" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; storeByte(addr, r(0)); mem(i.line,addr,true,r(0) and 255,1); pc++ }
            "sh" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; storeByte(addr, r(0)); storeByte(addr+1, r(0) ushr 8); mem(i.line,addr,true,r(0),2); pc++ }
            "lwl" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; var v=r(0); for(k in 0..(addr and 3)) v=setByteAt(v,3-k,loadByte(addr-k)); set(0,v); mem(i.line,addr,false,v,4); pc++ }
            "lwr" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; var v=r(0); for(k in 0..(3-(addr and 3))) v=setByteAt(v,k,loadByte(addr+k)); set(0,v); mem(i.line,addr,false,v,4); pc++ }
            "swl" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val src=r(0); for(k in 0..(addr and 3)) storeByte(addr-k,getByteAt(src,3-k)); mem(i.line,addr,true,src,4); pc++ }
            "swr" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val src=r(0); for(k in 0..(3-(addr and 3))) storeByte(addr+k,getByteAt(src,k)); mem(i.line,addr,true,src,4); pc++ }
            "ulh" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val v=(((loadByte(addr+1).toByte().toInt()) shl 8) or loadByte(addr)).toShort().toInt(); set(0,v); mem(i.line,addr,false,v,2); pc++ }
            "ulhu" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val v=((loadByte(addr+1) shl 8) or loadByte(addr)) and 0xFFFF; set(0,v); mem(i.line,addr,false,v,2); pc++ }
            "ulw" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val v=loadByte(addr) or (loadByte(addr+1) shl 8) or (loadByte(addr+2) shl 16) or (loadByte(addr+3) shl 24); set(0,v); mem(i.line,addr,false,v,4); pc++ }
            "ush" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; storeByte(addr,r(0)); storeByte(addr+1,r(0) ushr 8); mem(i.line,addr,true,r(0),2); pc++ }
            "usw" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; for(k in 0..3) storeByte(addr+k,r(0) ushr (8*k)); mem(i.line,addr,true,r(0),4); pc++ }
            "ld" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val dst=regIndex(a[0]); regs[dst]=readWord(addr); if(dst+1<32) regs[dst+1]=readWord(addr+4); mem(i.line,addr,false,regs[dst],8); pc++ }
            "sd" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val src=regIndex(a[0]); writeWord(addr,regs[src]); writeWord(addr+4,if(src+1<32) regs[src+1] else 0); mem(i.line,addr,true,regs[src],8); pc++ }
            "lui" -> { set(0,zimm(1) shl 16); pc++ }
            // Floating point loads/stores.
            "lwc1","l.s" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val v=readWord(addr); fregs[fregIndex(a[0])]=Float.fromBits(v); mem(i.line,addr,false,v,4); pc++ }
            "swc1","s.s" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val v=fregs[fregIndex(a[0])].toRawBits(); writeWord(addr,v); mem(i.line,addr,true,v,4); pc++ }
            "ldc1","l.d" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val lo32=readWord(addr); val hi32=readWord(addr+4); val bits=(hi32.toLong() shl 32) or (lo32.toLong() and 0xffffffffL); setDouble(fregIndex(a[0])/2, Double.fromBits(bits)); mem(i.line,addr,false,lo32,8); pc++ }
            "sdc1","s.d" -> { val (off,base)=offset(a[1]); val addr=regs[base]+off; val bits=dregs[fregIndex(a[0])/2].toRawBits(); writeWord(addr,bits.toInt()); writeWord(addr+4,(bits ushr 32).toInt()); mem(i.line,addr,true,bits.toInt(),8); pc++ }
            // Integer <-> floating point moves.
            "mfc1" -> { set(0, fr(1).toRawBits()); pc++ }
            "mtc1" -> { fset(1, Float.fromBits(r(0))); pc++ }
            "mfc1.d" -> { val src=fregIndex(a[1]); val dst=regIndex(a[0]); regs[dst]=fregs[src].toRawBits(); if(src+1<32 && dst+1<32) regs[dst+1]=fregs[src+1].toRawBits(); pc++ }
            "mtc1.d" -> { val dst=fregIndex(a[1]); val src=regIndex(a[0]); fregs[dst]=Float.fromBits(regs[src]); if(src+1<32 && dst+1<32) fregs[dst+1]=Float.fromBits(regs[src+1]); pc++ }
            // Single precision arithmetic.
            "add.s" -> { fset(0, fr(1)+fr(2)); pc++ }
            "sub.s" -> { fset(0, fr(1)-fr(2)); pc++ }
            "mul.s" -> { fset(0, fr(1)*fr(2)); pc++ }
            "div.s" -> { fset(0, fr(1)/fr(2)); pc++ }
            "abs.s" -> { fset(0, kotlin.math.abs(fr(1))); pc++ }
            "neg.s" -> { fset(0, -fr(1)); pc++ }
            "sqrt.s" -> { fset(0, kotlin.math.sqrt(fr(1))); pc++ }
            "mov.s" -> { fset(0, fr(1)); pc++ }
            // Double precision arithmetic.
            "add.d" -> { setDouble(fregIndex(a[0])/2, dr(1)+dr(2)); pc++ }
            "sub.d" -> { setDouble(fregIndex(a[0])/2, dr(1)-dr(2)); pc++ }
            "mul.d" -> { setDouble(fregIndex(a[0])/2, dr(1)*dr(2)); pc++ }
            "div.d" -> { setDouble(fregIndex(a[0])/2, dr(1)/dr(2)); pc++ }
            "abs.d" -> { setDouble(fregIndex(a[0])/2, kotlin.math.abs(dr(1))); pc++ }
            "neg.d" -> { setDouble(fregIndex(a[0])/2, -dr(1)); pc++ }
            "sqrt.d" -> { setDouble(fregIndex(a[0])/2, kotlin.math.sqrt(dr(1))); pc++ }
            "mov.d" -> { setDouble(fregIndex(a[0])/2, dr(1)); pc++ }
            // Conditional moves on a GPR or a floating point condition flag.
            "movn" -> { if(r(2)!=0) set(0,r(1)); pc++ }
            "movz" -> { if(r(2)==0) set(0,r(1)); pc++ }
            "movf" -> { val cc=if(a.size>=3) flagNumber(a[2]) else 0; if(!flagSet(cc)) set(0,r(1)); pc++ }
            "movt" -> { val cc=if(a.size>=3) flagNumber(a[2]) else 0; if(flagSet(cc)) set(0,r(1)); pc++ }
            "movn.s" -> { if(r(2)!=0) fset(0,fr(1)); pc++ }
            "movz.s" -> { if(r(2)==0) fset(0,fr(1)); pc++ }
            "movf.s" -> { val cc=if(a.size>=3) flagNumber(a[2]) else 0; if(!flagSet(cc)) fset(0,fr(1)); pc++ }
            "movt.s" -> { val cc=if(a.size>=3) flagNumber(a[2]) else 0; if(flagSet(cc)) fset(0,fr(1)); pc++ }
            "movn.d" -> { if(r(2)!=0) setDouble(fregIndex(a[0])/2, dr(1)); pc++ }
            "movz.d" -> { if(r(2)==0) setDouble(fregIndex(a[0])/2, dr(1)); pc++ }
            "movf.d" -> { val cc=if(a.size>=3) flagNumber(a[2]) else 0; if(!flagSet(cc)) setDouble(fregIndex(a[0])/2, dr(1)); pc++ }
            "movt.d" -> { val cc=if(a.size>=3) flagNumber(a[2]) else 0; if(flagSet(cc)) setDouble(fregIndex(a[0])/2, dr(1)); pc++ }
            // Floating point to word rounding.
            "floor.w.s" -> { fregs[fregIndex(a[0])]=Float.fromBits(fpWord(fr(1).toDouble(),"floor")); pc++ }
            "floor.w.d" -> { fregs[fregIndex(a[0])]=Float.fromBits(fpWord(dr(1),"floor")); pc++ }
            "ceil.w.s" -> { fregs[fregIndex(a[0])]=Float.fromBits(fpWord(fr(1).toDouble(),"ceil")); pc++ }
            "ceil.w.d" -> { fregs[fregIndex(a[0])]=Float.fromBits(fpWord(dr(1),"ceil")); pc++ }
            "round.w.s" -> { fregs[fregIndex(a[0])]=Float.fromBits(fpWord(fr(1).toDouble(),"round")); pc++ }
            "round.w.d" -> { fregs[fregIndex(a[0])]=Float.fromBits(fpWord(dr(1),"round")); pc++ }
            "trunc.w.s" -> { fregs[fregIndex(a[0])]=Float.fromBits(fpWord(fr(1).toDouble(),"trunc")); pc++ }
            "trunc.w.d" -> { fregs[fregIndex(a[0])]=Float.fromBits(fpWord(dr(1),"trunc")); pc++ }
            // Conversions.
            "cvt.s.w" -> { fset(0, fr(1).toRawBits().toFloat()); pc++ }
            "cvt.w.s" -> { fset(0, Float.fromBits(fr(1).toInt())); pc++ }
            "cvt.d.w" -> { setDouble(fregIndex(a[0])/2, fr(1).toRawBits().toDouble()); pc++ }
            "cvt.w.d" -> { fset(0, Float.fromBits(dr(1).toInt())); pc++ }
            "cvt.s.d" -> { fset(0, dr(1).toFloat()); pc++ }
            "cvt.d.s" -> { setDouble(fregIndex(a[0])/2, fr(1).toDouble()); pc++ }
            // Floating point comparisons and branches (with MARS-style condition flag numbers).
            "c.eq.s" -> { cmp(a.size >= 3, fr(a.size - 2)==fr(a.size - 1)); pc++ }
            "c.lt.s" -> { cmp(a.size >= 3, fr(a.size - 2)<fr(a.size - 1)); pc++ }
            "c.le.s" -> { cmp(a.size >= 3, fr(a.size - 2)<=fr(a.size - 1)); pc++ }
            "c.eq.d" -> { cmp(a.size >= 3, dr(a.size - 2)==dr(a.size - 1)); pc++ }
            "c.lt.d" -> { cmp(a.size >= 3, dr(a.size - 2)<dr(a.size - 1)); pc++ }
            "c.le.d" -> { cmp(a.size >= 3, dr(a.size - 2)<=dr(a.size - 1)); pc++ }
            "bc1t" -> bc1(true); "bc1f" -> bc1(false)
            // Trap instructions.
            "teq" -> { if(r(0)==r(1)) raiseException(13) else pc++ }
            "teqi" -> { if(r(0)==simm(1)) raiseException(13) else pc++ }
            "tne" -> { if(r(0)!=r(1)) raiseException(13) else pc++ }
            "tnei" -> { if(r(0)!=simm(1)) raiseException(13) else pc++ }
            "tge" -> { if(r(0)>=r(1)) raiseException(13) else pc++ }
            "tgeu" -> { if(uge(r(0),r(1))) raiseException(13) else pc++ }
            "tgei" -> { if(r(0)>=simm(1)) raiseException(13) else pc++ }
            "tgeiu" -> { if(uge(r(0),simm(1))) raiseException(13) else pc++ }
            "tlt" -> { if(r(0)<r(1)) raiseException(13) else pc++ }
            "tltu" -> { if(uless(r(0),r(1))) raiseException(13) else pc++ }
            "tlti" -> { if(r(0)<simm(1)) raiseException(13) else pc++ }
            "tltiu" -> { if(uless(r(0),simm(1))) raiseException(13) else pc++ }
            // Coprocessor 0 (system control coprocessor).
            "mfc0" -> { set(0, cp0Read(cp0RegisterNumber(a[1]))); pc++ }
            "mtc0" -> { cp0Write(cp0RegisterNumber(a[1]), r(0)); pc++ }
            "eret" -> { cp0Status = cp0Status and (1 shl STATUS_EXL).inv(); pc = cp0Epc }
            "break" -> raiseException(9)
            "syscall" -> { when(regs[2]) {
                1 -> output += regs[4].toString()
                2 -> output += fregs[12].toString()
                3 -> output += dregs[6].toString()
                4 -> output += readCString(regs[4])
                5 -> { if(!inputConsumed) throw IllegalStateException("Enter a console input value, then press Run or Step again."); regs[2]=inputValue.trim().toIntOrNull() ?: 0; inputConsumed=false }
                6 -> { if(!inputConsumed) throw IllegalStateException("Enter a console input value, then press Run or Step again."); fregs[0]=inputValue.trim().toFloatOrNull() ?: 0f; inputConsumed=false }
                7 -> { if(!inputConsumed) throw IllegalStateException("Enter a console input value, then press Run or Step again."); setDouble(0, inputValue.trim().toDoubleOrNull() ?: 0.0); inputConsumed=false }
                8 -> { if(!inputConsumed) throw IllegalStateException("Enter a console input value, then press Run or Step again."); val max=regs[5].coerceAtLeast(1); val line=if(inputValue.length>max-1) inputValue.substring(0,max-1) else inputValue; writeBuffer(regs[4], (line+"\n").toByteArray(Charsets.UTF_8), max); inputConsumed=false }
                9 -> { val size=(regs[4].coerceAtLeast(0)+3) and 3.inv(); regs[2]=heapAddress; heapAddress+=size }
                10 -> halted=true
                17 -> halted=true
                11 -> output += (regs[4] and 255).toChar()
                12 -> { if(!inputConsumed) throw IllegalStateException("Enter a character in the console input field."); regs[2]=inputValue.firstOrNull()?.code ?: 0; inputConsumed=false }
                30 -> { val t=System.currentTimeMillis(); regs[4]=t.toInt(); regs[5]=(t shr 32).toInt() }
                34 -> output += "0x${regs[4].toUInt().toString(16)}"
                35 -> output += regs[4].toString(2)
                36 -> output += regs[4].toUInt().toString()
                40 -> randomGenerators[regs[4]] = java.util.Random(regs[5].toLong())
                41 -> regs[4] = randomGenerators.getOrPut(regs[4]) { java.util.Random() }.nextInt()
                42 -> { val g=randomGenerators.getOrPut(regs[4]) { java.util.Random() }; val bound=regs[5]; regs[4]=if(bound>0) g.nextInt(bound) else 0 }
                43 -> fregs[0] = randomGenerators.getOrPut(regs[4]) { java.util.Random() }.nextFloat()
                44 -> setDouble(0, randomGenerators.getOrPut(regs[4]) { java.util.Random() }.nextDouble())
                50 -> regs[4] = awaitDialog(DialogKind.CONFIRM, readCString(regs[4]), 3).choice
                51 -> { val d=awaitDialog(DialogKind.INPUT_INT, readCString(regs[4])); regs[4]=d.intValue; regs[5]=d.status }
                52 -> { val d=awaitDialog(DialogKind.INPUT_FLOAT, readCString(regs[4])); fregs[0]=d.floatValue; regs[5]=d.status }
                53 -> { val d=awaitDialog(DialogKind.INPUT_DOUBLE, readCString(regs[4])); setDouble(0, d.doubleValue); regs[5]=d.status }
                54 -> { val d=awaitDialog(DialogKind.INPUT_STRING, readCString(regs[4])); val buffer=regs[5]; val max=regs[6].coerceAtLeast(1); if(d.status!=0) regs[5]=d.status else { val bytes=d.stringValue.toByteArray(Charsets.UTF_8); writeBuffer(buffer, bytes, max); regs[5]=if(bytes.size>=max) -4 else 0 } }
                55 -> awaitDialog(DialogKind.MESSAGE, readCString(regs[4]), regs[5])
                56 -> awaitDialog(DialogKind.MESSAGE, readCString(regs[4]) + regs[5].toString(), 1)
                57 -> awaitDialog(DialogKind.MESSAGE, readCString(regs[4]) + fregs[12].toString(), 1)
                58 -> awaitDialog(DialogKind.MESSAGE, readCString(regs[4]) + dregs[6].toString(), 1)
                59 -> awaitDialog(DialogKind.MESSAGE, readCString(regs[4]) + readCString(regs[5]), 1)
                else -> throw UnsupportedOperationException("syscall ${regs[2]} is not supported (supported: 1-12, 17, 30, 34-36, 40-44, 50-59)")
            }; if(!halted) pc++ }
            else -> throw UnsupportedOperationException("instruction '${i.op}' is not implemented")
        }
    }

    /** Raised for a source-level assembly problem with the offending line number. */
    private class AssemblyException(val line: Int, message: String) : RuntimeException(message)

    /** Raised when the program executes an exception the interpreter cannot dispatch (no `.ktext` handler). */
    private class MipsException(message: String) : RuntimeException(message)

    /**
     * MARS-style exception entry: record the cause/VADDR, save EPC, set the STATUS EXL bit,
     * then transfer to the `.ktext` handler. Without a handler the run halts with a message.
     */
    private fun raiseException(cause: Int, badAddress: Int? = null) {
        if (badAddress != null) cp0Vaddr = badAddress
        cp0Cause = (cp0Cause and 0xFFFFFC83.toInt()) or (cause shl 2)
        cp0Epc = pc
        cp0Status = cp0Status or (1 shl STATUS_EXL)
        if (handlerIndex in instructions.indices) { pc = handlerIndex; return }
        throw MipsException("${exceptionName(cause)} (cause $cause, EPC $cp0Epc)")
    }

    private fun exceptionName(cause: Int): String = when (cause) {
        4 -> "Address error on load"
        5 -> "Address error on store"
        8 -> "Syscall"
        9 -> "Breakpoint"
        10 -> "Reserved instruction"
        12 -> "Arithmetic overflow"
        13 -> "Trap"
        15 -> "Division by zero"
        else -> "Exception"
    }

    private fun cp0RegisterNumber(raw: String): Int = raw.trim().removePrefix("\$").toIntOrNull()?.coerceIn(0, 31) ?: 0

    private fun cp0Read(number: Int): Int = when (number) {
        8 -> cp0Vaddr; 12 -> cp0Status; 13 -> cp0Cause; 14 -> cp0Epc; else -> 0
    }

    private fun cp0Write(number: Int, value: Int) {
        when (number) { 8 -> cp0Vaddr = value; 12 -> cp0Status = value; 13 -> cp0Cause = value; 14 -> cp0Epc = value }
    }
    private fun setDouble(index: Int, v: Double) {
        val idx = index.coerceIn(0, 15)
        dregs[idx] = v
        val bits = v.toRawBits()
        fregs[2 * idx] = Float.fromBits(bits.toInt())
        fregs[2 * idx + 1] = Float.fromBits((bits ushr 32).toInt())
    }
    private fun reg(raw:String)=regs[regIndex(raw)]
    private fun regIndex(raw:String):Int { val s=raw.trim().removePrefix("\$").lowercase(); val aliases=mapOf("zero" to 0,"at" to 1,"v0" to 2,"v1" to 3,"a0" to 4,"a1" to 5,"a2" to 6,"a3" to 7,"t0" to 8,"t1" to 9,"t2" to 10,"t3" to 11,"t4" to 12,"t5" to 13,"t6" to 14,"t7" to 15,"s0" to 16,"s1" to 17,"s2" to 18,"s3" to 19,"s4" to 20,"s5" to 21,"s6" to 22,"s7" to 23,"t8" to 24,"t9" to 25,"k0" to 26,"k1" to 27,"gp" to 28,"sp" to 29,"fp" to 30,"s8" to 30,"ra" to 31); return aliases[s] ?: s.toIntOrNull()?.takeIf { it in 0..31 } ?: throw IllegalArgumentException("unknown register $raw") }
    private fun fregIndex(raw:String):Int { val s=raw.trim().removePrefix("\$").lowercase(); val n=if(s.startsWith("f")) s.substring(1).toIntOrNull() else null; return n?.takeIf { it in 0..31 } ?: throw IllegalArgumentException("unknown float register $raw") }
    private fun number(raw:String):Int {
        val s = raw.trim()
        constants[s]?.let { return it }
        labels[s]?.let { return it }
        if (s.length >= 3 && s.first() == '\'' && s.last() == '\'') return s[1].code
        return when {
            s.startsWith("0x", true) -> s.substring(2).toLong(16).toInt()
            s.startsWith("0b", true) -> s.substring(2).toLong(2).toInt()
            else -> s.toLong().toInt()
        }
    }
    private fun signExtend16(v: Int): Int = (v shl 16) shr 16
    private fun zeroExtend16(v: Int): Int = v and 0xFFFF
    private fun isRegisterToken(raw: String): Boolean {
        val s = raw.trim()
        if (s.startsWith("$")) return true
        return s.lowercase(Locale.ROOT) in registerAliases
    }
    /** Value of a pseudo-instruction operand that may be either a register or an immediate. */
    private fun operandValue(raw: String): Int = if (isRegisterToken(raw)) reg(raw) else number(raw)
    private fun addOverflow(a: Int, b: Int): Boolean {
        val s = a + b
        return (a >= 0 && b >= 0 && s < 0) || (a < 0 && b < 0 && s >= 0)
    }
    private fun subOverflow(a: Int, b: Int): Boolean {
        val d = a - b
        return (a >= 0 && b < 0 && d < 0) || (a < 0 && b >= 0 && d >= 0)
    }
    private fun countLeadingOnes(v: Int): Int = Integer.numberOfLeadingZeros(v.inv())
    private fun countLeadingZeros(v: Int): Int = Integer.numberOfLeadingZeros(v)
    /** MARS floor/ceil/round/trunc word conversion: out-of-range, NaN and infinity become Integer.MAX_VALUE. */
    private fun fpWord(value: Double, mode: String): Int {
        val r = when (mode) {
            "floor" -> Math.floor(value)
            "ceil" -> Math.ceil(value)
            "round" -> Math.rint(value)
            else -> if (value >= 0) Math.floor(value) else Math.ceil(value)
        }
        if (value.isNaN() || value.isInfinite() || r < Integer.MIN_VALUE.toDouble() || r > Integer.MAX_VALUE.toDouble()) return Integer.MAX_VALUE
        return r.toInt()
    }
    private fun getByteAt(v: Int, pos: Int): Int = (v ushr (8 * pos)) and 0xFF
    private fun setByteAt(v: Int, pos: Int, b: Int): Int = (v and (0xFF shl (8 * pos)).inv()) or ((b and 0xFF) shl (8 * pos))
    private fun alignData(n: Int) { val a = 1 shl n.coerceIn(0, 30); dataAddress = (dataAddress + a - 1) and a.inv() }
    private fun registerConstant(s: String, line: Int) {
        val rest = s.removePrefix(".eqv").trim()
        val parts = rest.split(Regex("[\\s,]+"), limit = 2)
        if (parts.size < 2 || parts[0].isBlank()) throw AssemblyException(line, "malformed .eqv directive")
        constants[parts[0].trim()] = number(parts[1].trim())
    }
    /** Remove a trailing `#` comment without touching `#` characters inside string literals. */
    private fun stripComment(line: String): String {
        var inString = false
        for (i in line.indices) {
            val c = line[i]
            when {
                c == '"' && (i == 0 || line[i - 1] != '\\') -> inString = !inString
                c == '#' && !inString -> return line.substring(0, i)
            }
        }
        return line
    }
    /** Expand `.macro`/`.end_macro` blocks with positional `%parameter` substitution. */
    private fun expandMacros(source: String): String {
        if (!source.contains(".macro")) return source
        val macros = mutableMapOf<String, Pair<List<String>, List<String>>>()
        val out = mutableListOf<String>()
        val lines = source.lines()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val t = stripComment(line).trim()
            if (t.startsWith(".macro")) {
                val header = t.removePrefix(".macro").trim()
                val name = header.substringBefore('(').trim().substringBefore(' ').trim()
                val params = header.substringAfter('(', "").substringBefore(')')
                    .split(',').map { it.trim().removePrefix("%") }.filter { it.isNotEmpty() }
                val body = mutableListOf<String>()
                i++
                while (i < lines.size && !stripComment(lines[i]).trim().startsWith(".end_macro")) { body += lines[i]; i++ }
                if (name.isNotEmpty()) macros[name] = params to body
                i++
                continue
            }
            val name = t.substringBefore('(').trim().substringBefore(' ').trim()
            val macro = macros[name]
            if (macro != null && !t.startsWith(".")) {
                val inner = t.substringAfter('(', "")
                val argText = if (inner.isNotEmpty()) inner.substringBeforeLast(')') else t.removePrefix(name).trim()
                val args = splitArgs(argText)
                macro.second.forEach { bodyLine ->
                    var expanded = bodyLine
                    macro.first.forEachIndexed { pi, p -> expanded = expanded.replace("%$p", args.getOrElse(pi) { "" }) }
                    out += expanded
                }
                i++
                continue
            }
            out += line
            i++
        }
        return out.joinToString("\n")
    }
    private fun splitArgs(s:String):List<String> { if(s.isBlank()) return emptyList(); val out=mutableListOf<String>(); val b=StringBuilder(); var depth=0; var quote=false; s.forEach { c -> if(c=='"')quote=!quote; if(c=='('&&!quote)depth++;if(c==')'&&!quote)depth--;if(c==','&&depth==0&&!quote){out+=b.toString().trim();b.clear()}else b.append(c) }; if(b.isNotBlank())out+=b.toString().trim();return out }
    private fun unquote(s:String)=s.trim().removeSurrounding("\"").replace("\\n","\n").replace("\\t","\t").replace("\\0","\u0000").replace("\\\"","\"")
    private fun offset(s:String):Pair<Int,Int> { val m=Regex("(-?\\d*)\\((\\$?[\\w]+)\\)").matchEntire(s.trim()) ?: return (number(s) to 0); return ((m.groupValues[1].ifEmpty { "0" }.toInt()) to regIndex(m.groupValues[2])) }
    private fun target(label:String):Int { val addr=labels[label] ?: label.toIntOrNull(); if(addr!=null && addr in instructions.indices) return addr; val index=instructions.indexOfFirst { it.source.trim().startsWith("$label:") }; if(index>=0)return index; throw IllegalArgumentException("unknown branch/jump target $label") }
    /** Read a word without side effects other than MMIO (used by the tools). */
    fun memoryWord(a: Int): Int = readWord(a)

    /** Pauses execution until the UI answers the requested dialog (see [pendingDialog]). */
    private fun awaitDialog(kind: DialogKind, message: String, messageType: Int = 1): DialogResult {
        val result = dialogResult
        if (result == null) {
            pendingDialog = DialogRequest(kind, message, messageType)
            throw DialogRequestedException()
        }
        dialogResult = null
        pendingDialog = null
        return result
    }

    private fun readCString(addr: Int): String {
        val sb = StringBuilder()
        var p = addr
        var guard = 0
        while (guard++ < 65536) {
            val b = loadByte(p)
            if (b == 0) break
            sb.append((b and 0xff).toChar())
            p++
        }
        return sb.toString()
    }

    /** fgets-style write: at most [capacity] - 1 bytes, always null-terminated. */
    private fun writeBuffer(addr: Int, bytes: ByteArray, capacity: Int) {
        if (capacity <= 0) return
        val count = minOf(bytes.size, capacity - 1)
        for (k in 0 until count) storeByte(addr + k, bytes[k].toInt() and 0xff)
        storeByte(addr + count, 0)
    }

    private class DialogRequestedException : RuntimeException()
    private fun loadByte(a: Int): Int = if (Mmio.isMmio(a)) mmio.readByte(a) else (memory[a] ?: 0) and 255
    private fun storeByte(a: Int, v: Int) { if (Mmio.isMmio(a)) mmio.writeByte(a, v) else memory[a] = v and 255 }
    private fun readWord(a:Int)= if (Mmio.isMmio(a)) mmio.readWord(a) else (memory[a]?:0) or ((memory[a+1]?:0) shl 8) or ((memory[a+2]?:0) shl 16) or ((memory[a+3]?:0) shl 24)
    private fun writeWord(a:Int,v:Int){ if (Mmio.isMmio(a)) mmio.writeWord(a, v) else for(k in 0..3)memory[a+k]=(v ushr (k*8)) and 255 }
}
