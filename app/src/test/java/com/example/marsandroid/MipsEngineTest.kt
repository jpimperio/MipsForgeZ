package com.example.marsandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM tests for the interpreter, FPU, statistics and memory-mapped I/O. */
class MipsEngineTest {

    private fun run(source: String, maxSteps: Int = 10000): MipsEngine {
        val engine = MipsEngine()
        engine.assemble(source.trimIndent())
        engine.run(maxSteps = maxSteps)
        return engine
    }

    @Test
    fun singlePrecisionAddition() {
        val engine = run(
            """
            .data
            a: .float 1.5
            b: .float 2.25
            .text
            main:
                lwc1 ${'$'}f0, a
                lwc1 ${'$'}f2, b
                add.s ${'$'}f4, ${'$'}f0, ${'$'}f2
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(3.75f, engine.fregs[4], 0.0001f)
    }

    @Test
    fun doublePrecisionAddition() {
        val engine = run(
            """
            .data
            c: .double 3.5
            .text
            main:
                ldc1 ${'$'}f6, c
                add.d ${'$'}f8, ${'$'}f6, ${'$'}f6
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(3.5, engine.dregs[3], 0.0001)
        assertEquals(7.0, engine.dregs[4], 0.0001)
    }

    @Test
    fun convertWordToSingle() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, 5
                mtc1 ${'$'}t0, ${'$'}f0
                cvt.s.w ${'$'}f2, ${'$'}f0
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(5.0f, engine.fregs[2], 0.0001f)
    }

    @Test
    fun floatCompareSetsCondition() {
        val engine = run(
            """
            .data
            one: .float 1.0
            two: .float 2.0
            .text
            main:
                lwc1 ${'$'}f0, one
                lwc1 ${'$'}f2, two
                c.lt.s ${'$'}f0, ${'$'}f2
                li ${'$'}t0, 0
                bc1t taken
                li ${'$'}t0, 99
            taken:
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(0, engine.regs[8])
    }

    @Test
    fun mmioTransmitterCollectsCharacters() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, 0xFFFF000C
                li ${'$'}t1, 72
                sb ${'$'}t1, 0(${'$'}t0)
                li ${'$'}t1, 105
                sb ${'$'}t1, 0(${'$'}t0)
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals("Hi", engine.mmio.display.toString())
    }

    @Test
    fun mmioReceiverReturnsQueuedKey() {
        val engine = MipsEngine()
        engine.assemble(
            """
            .text
            main:
                li ${'$'}t0, 0xFFFF0000
            wait:
                lw ${'$'}t1, 0(${'$'}t0)
                beq ${'$'}t1, ${'$'}zero, wait
                lw ${'$'}t2, 4(${'$'}t0)
                move ${'$'}t3, ${'$'}t2
                li ${'$'}v0, 10
                syscall
            """.trimIndent()
        )
        engine.mmio.pushKey('Z'.code)
        engine.run(maxSteps = 10000)
        assertEquals('Z'.code, engine.regs[11])
    }

    @Test
    fun digitalLabKeypadReturnsRowColumnCode() {
        val engine = MipsEngine()
        engine.assemble(
            """
            .text
            main:
                li ${'$'}t0, 0xFFFF0012
                li ${'$'}t1, 1
                sb ${'$'}t1, 0(${'$'}t0)
                li ${'$'}t0, 0xFFFF0014
                lb ${'$'}t2, 0(${'$'}t0)
                li ${'$'}v0, 10
                syscall
            """.trimIndent()
        )
        engine.mmio.pressKey(0, 2)
        engine.run(maxSteps = 10000)
        assertEquals(0x41, engine.regs[10])
    }

    @Test
    fun digitalLabSevenSegmentLatch() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, 0xFFFF0010
                li ${'$'}t1, 0x5B
                sb ${'$'}t1, 0(${'$'}t0)
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(0x5B, engine.mmio.segRight)
    }

    @Test
    fun memoryReferencesAreRecorded() {
        val engine = run(
            """
            .data
            x: .word 42
            .text
            main:
                la ${'$'}t0, x
                lw ${'$'}t1, 0(${'$'}t0)
                sw ${'$'}t1, 0(${'$'}t0)
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(42, engine.regs[9])
        assertEquals(2, engine.memoryRefs.size)
        assertTrue(engine.memoryRefs.first().write.not())
        assertTrue(engine.memoryRefs.last().write)
    }

    @Test
    fun statisticsCountExecutedInstructions() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, 0
                li ${'$'}t1, 3
            loop:
                addi ${'$'}t0, ${'$'}t0, 1
                blt ${'$'}t0, ${'$'}t1, loop
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(3, engine.regs[8])
        assertTrue(engine.executedCount > 0)
        assertEquals(engine.executedCount, engine.opcodeCounts.values.sum())
        assertTrue(engine.trace.isNotEmpty())
    }

    @Test
    fun readStringWritesBufferWithNewlineAndNull() {
        val engine = MipsEngine()
        engine.assemble(
            """
            .data
            buf: .space 16
            .text
            main:
                li ${'$'}v0, 8
                la ${'$'}a0, buf
                li ${'$'}a1, 16
                syscall
                li ${'$'}v0, 10
                syscall
            """.trimIndent()
        )
        engine.run(maxSteps = 1000)
        assertTrue(engine.awaitingInput)
        engine.setInput("hi")
        engine.run(maxSteps = 1000)
        assertEquals('h'.code, engine.memory[0x10010000])
        assertEquals('i'.code, engine.memory[0x10010001])
        assertEquals('\n'.code, engine.memory[0x10010002])
        assertEquals(0, engine.memory[0x10010003])
    }

    @Test
    fun messageDialogPausesUntilAnswered() {
        val engine = MipsEngine()
        engine.assemble(
            """
            .data
            msg: .asciiz "hello"
            .text
            main:
                li ${'$'}v0, 55
                la ${'$'}a0, msg
                li ${'$'}a1, 1
                syscall
                li ${'$'}v0, 10
                syscall
            """.trimIndent()
        )
        engine.run(maxSteps = 1000)
        assertTrue(engine.awaitingDialog)
        assertEquals(MipsEngine.DialogKind.MESSAGE, engine.pendingDialog?.kind)
        assertEquals("hello", engine.pendingDialog?.message)
        engine.setDialogResult(MipsEngine.DialogResult())
        engine.run(maxSteps = 1000)
        assertTrue(engine.halted)
    }

    @Test
    fun inputDialogIntReturnsValueAndStatus() {
        val engine = MipsEngine()
        engine.assemble(
            """
            .data
            msg: .asciiz "Enter a number"
            .text
            main:
                li ${'$'}v0, 51
                la ${'$'}a0, msg
                syscall
                li ${'$'}v0, 10
                syscall
            """.trimIndent()
        )
        engine.run(maxSteps = 1000)
        assertTrue(engine.awaitingDialog)
        assertEquals(MipsEngine.DialogKind.INPUT_INT, engine.pendingDialog?.kind)
        engine.setDialogResult(MipsEngine.DialogResult(status = 0, intValue = 42))
        engine.run(maxSteps = 1000)
        assertEquals(42, engine.regs[4])
        assertEquals(0, engine.regs[5])
    }

    @Test
    fun confirmDialogReturnsChoice() {
        val engine = MipsEngine()
        engine.assemble(
            """
            .data
            msg: .asciiz "Continue?"
            .text
            main:
                li ${'$'}v0, 50
                la ${'$'}a0, msg
                syscall
                li ${'$'}v0, 10
                syscall
            """.trimIndent()
        )
        engine.run(maxSteps = 1000)
        engine.setDialogResult(MipsEngine.DialogResult(choice = 1))
        engine.run(maxSteps = 1000)
        assertEquals(1, engine.regs[4])
    }

    @Test
    fun printUnsignedShowsLargeValue() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}v0, 36
                li ${'$'}a0, -1
                syscall
                li ${'$'}v0, 10
                syscall
            """
        )
        assertTrue(engine.output.contains("4294967295"))
    }

    @Test
    fun randomIntRangeStaysWithinBound() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}v0, 40
                li ${'$'}a0, 0
                li ${'$'}a1, 42
                syscall
                li ${'$'}v0, 42
                li ${'$'}a0, 0
                li ${'$'}a1, 10
                syscall
                li ${'$'}v0, 10
                syscall
            """
        )
        assertTrue("value ${engine.regs[4]}", engine.regs[4] in 0 until 10)
    }

    @Test
    fun stepBackRestoresCountersAndTrace() {
        val engine = MipsEngine()
        engine.assemble(
            """
            .text
            main:
                li ${'$'}t0, 0
                li ${'$'}t1, 3
            loop:
                addi ${'$'}t0, ${'$'}t0, 1
                blt ${'$'}t0, ${'$'}t1, loop
                li ${'$'}v0, 10
                syscall
            """.trimIndent()
        )
        repeat(4) { engine.step() }
        val executed = engine.executedCount
        val traceSize = engine.trace.size
        engine.stepBack()
        assertEquals(executed - 1, engine.executedCount)
        assertEquals(traceSize - 1, engine.trace.size)
    }

    @Test
    fun cp0StatusResetsToMarsDefault() {
        val engine = run(
            """
            .text
            main:
                mfc0 ${'$'}t0, ${'$'}12
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(0x0000FF11, engine.regs[8])
    }

    @Test
    fun mtc0AndMfc0RoundTrip() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, 0x12345678
                mtc0 ${'$'}t0, ${'$'}13
                mfc0 ${'$'}t1, ${'$'}13
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(0x12345678, engine.regs[9])
    }

    @Test
    fun numberedConditionFlagIsIsolated() {
        val engine = run(
            """
            .data
            one: .float 1.0
            two: .float 2.0
            .text
            main:
                lwc1 ${'$'}f0, one
                lwc1 ${'$'}f2, two
                c.lt.s 3, ${'$'}f0, ${'$'}f2
                li ${'$'}t0, 0
                bc1t 0, wrong
                li ${'$'}t1, 1
                bc1t 3, done
            wrong:
                li ${'$'}t1, 99
            done:
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(0, engine.regs[8])
        assertEquals(1, engine.regs[9])
    }

    @Test
    fun exceptionDispatchesToKtextHandler() {
        val engine = run(
            """
            .ktext 0x80000180
            handler:
                mfc0 ${'$'}k0, ${'$'}13
                mfc0 ${'$'}k1, ${'$'}12
                li ${'$'}v0, 10
                syscall
            .text
            main:
                li ${'$'}t0, 1
                li ${'$'}t1, 0
                div ${'$'}t2, ${'$'}t0, ${'$'}t1
                li ${'$'}t2, 42
                li ${'$'}v0, 10
                syscall
            """
        )
        assertTrue(engine.halted)
        assertEquals(9 shl 2, engine.regs[26])
        assertTrue((engine.regs[27] and 2) == 2)
        assertEquals(0, engine.regs[10])
    }

    @Test
    fun eretReturnsFromHandler() {
        val engine = run(
            """
            .ktext
            handler:
                mfc0 ${'$'}k0, ${'$'}14
                addiu ${'$'}k0, ${'$'}k0, 1
                mtc0 ${'$'}k0, ${'$'}14
                eret
            .text
            main:
                li ${'$'}t0, 1
                li ${'$'}t1, 0
                div ${'$'}t2, ${'$'}t0, ${'$'}t1
                li ${'$'}t2, 42
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(42, engine.regs[10])
    }

    @Test
    fun divideByZeroWithoutHandlerHalts() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, 1
                li ${'$'}t1, 0
                div ${'$'}t2, ${'$'}t0, ${'$'}t1
            """
        )
        assertTrue(engine.halted)
    }

    @Test
    fun registerPanelShowsCoprocessors() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}v0, 10
                syscall
            """
        )
        val dump = engine.registerPanelDump()
        assertTrue(dump.contains("[CP0]"))
        assertTrue(dump.contains("[CP1]"))
        assertTrue(dump.contains("vaddr"))
        assertTrue(dump.contains("flag7"))
    }

    @Test
    fun pseudoZeroBranchesAndUnsignedOps() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, 0
                beqz ${'$'}t0, zero_case
                li ${'$'}t1, 1
            zero_case:
                li ${'$'}t2, -1
                sltu ${'$'}t3, ${'$'}t2, ${'$'}t0
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(0, engine.regs[9])
        assertEquals(0, engine.regs[11])
    }

    @Test
    fun variableShiftAndNotNeg() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, 1
                li ${'$'}t1, 4
                sllv ${'$'}t2, ${'$'}t0, ${'$'}t1
                not ${'$'}t3, ${'$'}zero
                neg ${'$'}t4, ${'$'}t2
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(16, engine.regs[10])
        assertEquals(-1, engine.regs[11])
        assertEquals(-16, engine.regs[12])
    }

    @Test
    fun eqvHalfAlignAndMacro() {
        val engine = run(
            """
            .eqv SIZE 3
            .macro init (%reg)
                li %reg, 7
            .end_macro
            .data
            vals: .half 1, 2, SIZE
            .align 2
            after: .word 5
            .text
            main:
                init (${'$'}t0)
                lh ${'$'}t1, vals
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(7, engine.regs[8])
        assertEquals(1, engine.regs[9])
    }

    @Test
    fun assemblerReportsUnknownInstruction() {
        val engine = MipsEngine()
        val result = engine.assemble(
            """
            .text
            main:
                frobnicate ${'$'}t0, ${'$'}t1
            """.trimIndent()
        )
        assertTrue(result.status.contains("Assembly error"))
        assertTrue(result.status.contains("line 3"))
    }

    @Test
    fun assemblerReportsMalformedWord() {
        val engine = MipsEngine()
        val result = engine.assemble(
            """
            .data
            x: .word notanumber
            .text
            main:
                li ${'$'}v0, 10
                syscall
            """.trimIndent()
        )
        assertTrue(result.status.contains("Assembly error"))
    }

    @Test
    fun unsignedByteAndHalfLoads() {
        val engine = run(
            """
            .data
            bytes:  .byte 0xFF
            halves: .half 0xFFFF
            .text
            main:
                lbu ${'$'}t0, bytes
                lb  ${'$'}t1, bytes
                lhu ${'$'}t2, halves
                lh  ${'$'}t3, halves
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(255, engine.regs[8])
        assertEquals(-1, engine.regs[9])
        assertEquals(65535, engine.regs[10])
        assertEquals(-1, engine.regs[11])
    }

    @Test
    fun highLowWritesAndMultiplyAccumulate() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, 5
                mthi ${'$'}t0
                mtlo ${'$'}t0
                mfhi ${'$'}s0
                mflo ${'$'}s1
                li ${'$'}t0, 3
                li ${'$'}t1, 4
                madd ${'$'}t0, ${'$'}t1
                mfhi ${'$'}s2
                mflo ${'$'}s3
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(5, engine.regs[16])
        assertEquals(5, engine.regs[17])
        assertEquals(5, engine.regs[18])
        assertEquals(17, engine.regs[19])
    }

    @Test
    fun conditionalMovesOnGprAndFlag() {
        val engine = run(
            """
            .data
            one: .float 1.0
            two: .float 2.0
            .text
            main:
                li ${'$'}t0, 1
                li ${'$'}t1, 42
                li ${'$'}t2, 0
                movn ${'$'}t3, ${'$'}t1, ${'$'}t0
                movz ${'$'}t4, ${'$'}t1, ${'$'}t0
                movz ${'$'}t5, ${'$'}t1, ${'$'}t2
                movn ${'$'}t7, ${'$'}t1, ${'$'}t2
                lwc1 ${'$'}f0, one
                lwc1 ${'$'}f2, two
                c.lt.s ${'$'}f0, ${'$'}f2
                movt ${'$'}s0, ${'$'}t1
                movf ${'$'}s1, ${'$'}t1
                movt.s ${'$'}f4, ${'$'}f2
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(42, engine.regs[11])
        assertEquals(0, engine.regs[12])
        assertEquals(42, engine.regs[13])
        assertEquals(0, engine.regs[15])
        assertEquals(42, engine.regs[16])
        assertEquals(0, engine.regs[17])
        assertEquals(2.0f, engine.fregs[4], 0.0001f)
    }

    @Test
    fun countLeadingOnesAndZeros() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, 0
                clo ${'$'}t1, ${'$'}t0
                clz ${'$'}t2, ${'$'}t0
                li ${'$'}t3, -1
                clo ${'$'}t4, ${'$'}t3
                clz ${'$'}t5, ${'$'}t3
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(0, engine.regs[9])
        assertEquals(32, engine.regs[10])
        assertEquals(32, engine.regs[12])
        assertEquals(0, engine.regs[13])
    }

    @Test
    fun floatingPointToWordRounding() {
        val engine = run(
            """
            .data
            a: .float 2.7
            b: .float -2.5
            .text
            main:
                lwc1 ${'$'}f0, a
                floor.w.s ${'$'}f2, ${'$'}f0
                ceil.w.s  ${'$'}f4, ${'$'}f0
                trunc.w.s ${'$'}f6, ${'$'}f0
                round.w.s ${'$'}f8, ${'$'}f0
                lwc1 ${'$'}f10, b
                round.w.s ${'$'}f12, ${'$'}f10
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(2, engine.fregs[2].toRawBits())
        assertEquals(3, engine.fregs[4].toRawBits())
        assertEquals(2, engine.fregs[6].toRawBits())
        assertEquals(3, engine.fregs[8].toRawBits())
        assertEquals(-2, engine.fregs[12].toRawBits())
    }

    @Test
    fun trapInstructionRaisesTrapException() {
        val engine = run(
            """
            .ktext
            handler:
                mfc0 ${'$'}k0, ${'$'}13
                li ${'$'}v0, 10
                syscall
            .text
            main:
                li ${'$'}t0, 5
                teq ${'$'}t0, ${'$'}t0
                li ${'$'}t1, 99
            """
        )
        assertTrue(engine.halted)
        assertEquals(13 shl 2, engine.regs[26])
        assertEquals(0, engine.regs[9])
    }

    @Test
    fun arithmeticOverflowTrapsButAdduWraps() {
        val overflow = run(
            """
            .ktext
            handler:
                mfc0 ${'$'}k0, ${'$'}13
                li ${'$'}v0, 10
                syscall
            .text
            main:
                li ${'$'}t0, 0x7FFFFFFF
                addi ${'$'}t1, ${'$'}t0, 1
            """
        )
        assertTrue(overflow.halted)
        assertEquals(12 shl 2, overflow.regs[26])

        val wrap = run(
            """
            .text
            main:
                li ${'$'}t0, 0x7FFFFFFF
                addu ${'$'}t1, ${'$'}t0, 1
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(Int.MIN_VALUE, wrap.regs[9])
    }

    @Test
    fun basicDivByZeroDoesNotTrap() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, 1
                li ${'$'}t1, 0
                div ${'$'}t0, ${'$'}t1
                li ${'$'}t2, 42
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(42, engine.regs[10])
        assertEquals(0, engine.regs[26])
    }

    @Test
    fun unalignedLoadStoreWord() {
        val engine = run(
            """
            .data
            buf: .word 0x11223344
            .text
            main:
                la ${'$'}t0, buf
                ulw ${'$'}t1, 1(${'$'}t0)
                usw ${'$'}t1, 8(${'$'}t0)
                lw ${'$'}t2, 8(${'$'}t0)
                lwl ${'$'}t3, 3(${'$'}t0)
                lwr ${'$'}t3, 0(${'$'}t0)
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(0x00112233, engine.regs[9])
        assertEquals(0x00112233, engine.regs[10])
        assertEquals(0x11223344, engine.regs[11])
    }

    @Test
    fun loadStoreDoublewordPair() {
        val engine = run(
            """
            .data
            q: .word 0x11111111, 0x22222222
            .text
            main:
                la ${'$'}t0, q
                ld ${'$'}t1, 0(${'$'}t0)
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(0x11111111, engine.regs[9])
        assertEquals(0x22222222, engine.regs[10])
    }

    @Test
    fun pseudoSetRotateAbsRemainder() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, 5
                li ${'$'}t1, 3
                seq ${'$'}t2, ${'$'}t0, 5
                sne ${'$'}t3, ${'$'}t0, 5
                sgt ${'$'}t4, ${'$'}t0, ${'$'}t1
                sle ${'$'}t5, ${'$'}t0, 5
                rol ${'$'}t6, ${'$'}t0, 1
                ror ${'$'}t7, ${'$'}t0, 1
                li ${'$'}s0, -8
                abs ${'$'}s1, ${'$'}s0
                negu ${'$'}s2, ${'$'}s0
                rem ${'$'}s3, ${'$'}s0, ${'$'}t1
                remu ${'$'}s4, ${'$'}s0, ${'$'}t1
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(1, engine.regs[10])
        assertEquals(0, engine.regs[11])
        assertEquals(1, engine.regs[12])
        assertEquals(1, engine.regs[13])
        assertEquals(10, engine.regs[14])
        assertEquals(0x80000002.toInt(), engine.regs[15])
        assertEquals(8, engine.regs[17])
        assertEquals(8, engine.regs[18])
        assertEquals(-2, engine.regs[19])
        assertEquals(2, engine.regs[20])
    }

    @Test
    fun branchAndLinkSetsReturnAddress() {
        val engine = run(
            """
            .text
            main:
                li ${'$'}t0, -1
                bltzal ${'$'}t0, target
                li ${'$'}t1, 99
            target:
                li ${'$'}v0, 10
                syscall
            """
        )
        assertEquals(0, engine.regs[9])
        assertEquals(2, engine.regs[31])
    }
}
