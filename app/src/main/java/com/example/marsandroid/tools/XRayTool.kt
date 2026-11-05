package com.example.marsandroid.tools

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.MipsEngine
import com.example.marsandroid.databinding.ToolXrayBinding

/**
 * MIPS X-Ray: a simplified single-cycle datapath that highlights the units used by the most
 * recently executed instruction (or the next one before the program starts).
 */
class XRayTool(
    private val activity: AppCompatActivity,
    private val engine: MipsEngine
) : Tool {

    private var binding: ToolXrayBinding? = null
    private var lastExecuted = -1
    private var lastPc = Int.MIN_VALUE

    override val isLive: Boolean get() = true

    private val loads = setOf("lw", "lb", "lh", "lwc1", "ldc1")
    private val stores = setOf("sw", "sb", "sh", "swc1", "sdc1")
    private val branches = setOf("beq", "bne", "blt", "bgt", "ble", "bge", "bc1t", "bc1f")
    private val jumps = setOf("j", "jal", "jr", "jalr")

    override fun onCreate(container: ViewGroup) {
        val b = ToolXrayBinding.inflate(LayoutInflater.from(activity), container, false)
        container.addView(b.root)
        binding = b
        render()
    }

    override fun refresh() {
        if (engine.executedCount == lastExecuted && engine.pc == lastPc) return
        lastExecuted = engine.executedCount
        lastPc = engine.pc
        render()
    }

    private fun render() {
        val b = binding ?: return
        val last = engine.trace.lastOrNull()
        val op: String
        val source: String
        val line: Int
        val prefix: String

        if (last != null) {
            op = last.op
            source = last.source
            line = last.line
            prefix = "Just executed"
        } else {
            val next = engine.instructions.getOrNull(engine.pc)
            if (next == null) {
                b.xrayInstr.text = activity.getString(com.example.marsandroid.R.string.xray_no_program)
                b.xrayInfo.text = ""
                b.xrayLog.text = ""
                b.xrayView.show(emptySet())
                return
            }
            op = next.op
            source = next.source.trim()
            line = next.line
            prefix = "Next instruction"
        }

        b.xrayView.show(partsFor(op))
        b.xrayInstr.text = "$prefix · line $line\n$source"
        b.xrayInfo.text = describe(op)
        b.xrayLog.text = logText()
    }

    private fun partsFor(op: String): Set<DatapathView.Part> {
        val parts = linkedSetOf(DatapathView.Part.PC, DatapathView.Part.IM)
        when {
            op in loads -> parts += listOf(DatapathView.Part.RF, DatapathView.Part.ALU, DatapathView.Part.DM, DatapathView.Part.WB)
            op in stores -> parts += listOf(DatapathView.Part.RF, DatapathView.Part.ALU, DatapathView.Part.DM)
            op in branches -> parts += listOf(DatapathView.Part.RF, DatapathView.Part.ALU)
            op in jumps -> Unit
            op == "syscall" || op == "nop" -> Unit
            op == "li" || op == "la" -> parts += DatapathView.Part.WB
            else -> parts += listOf(DatapathView.Part.RF, DatapathView.Part.ALU, DatapathView.Part.WB)
        }
        return parts
    }

    private fun describe(op: String): String = when {
        op in loads -> "Load: base register + offset → address → data memory → register file"
        op in stores -> "Store: base register + offset → address; register value → data memory"
        op in branches -> "Branch: registers compared in the ALU; PC is written when taken"
        op in jumps -> "Jump: the PC is loaded with the target address"
        op == "syscall" -> "System call: the service number in \$v0 is handled by the simulator"
        op == "nop" -> "No operation: only fetch advances the PC"
        op == "li" || op == "la" -> "Immediate / pseudo: a constant or address is written to a register"
        op.endsWith(".s") || op.endsWith(".d") || op.startsWith("c.") ->
            "Floating point: coprocessor 1 registers and the floating-point ALU"
        else -> "Arithmetic / logic: registers → ALU → register file write-back"
    }

    private fun logText(): String {
        val recent = engine.trace.takeLast(14)
        if (recent.isEmpty()) return ""
        val sb = StringBuilder("Recent instructions\n")
        recent.forEachIndexed { i, entry ->
            val marker = if (i == recent.lastIndex) "▶ " else "  "
            val src = entry.source.replace('\n', ' ').let { if (it.length > 44) it.take(44) else it }
            sb.append(marker).append("line ").append(entry.line).append("  ").append(src).append('\n')
        }
        return sb.toString()
    }

    override fun onHidden() {
        binding = null
    }
}
