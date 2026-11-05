package com.example.marsandroid.tools

import com.example.marsandroid.MipsEngine
import java.util.Locale

/** Formatting helpers shared by the analysis tools. All output is plain monospaced text. */
object ToolFormatters {

    private fun pad2(s: String, width: Int) = s.padStart(width, ' ')

    fun counterText(engine: MipsEngine): String = buildString {
        append("${engine.executedCount}\n")
        append("instructions executed\n\n")
        val line = engine.currentLine()
        append("Current line:            ${if (line > 0) line.toString() else "—"}\n")
        append("Program counter (index): ${engine.pc}\n")
        append("Instructions assembled:  ${engine.instructions.size}\n")
        append("Status:                  ${statusWord(engine)}\n")
        append("\nCounters reset automatically each time the program is assembled.")
    }

    private fun statusWord(engine: MipsEngine): String = when {
        engine.awaitingInput -> "waiting for input"
        engine.halted -> "halted"
        engine.instructions.isEmpty() -> "not assembled"
        else -> "ready"
    }

    fun statisticsText(engine: MipsEngine): String {
        if (engine.executedCount == 0) {
            return "No instructions have executed yet.\n\nAssemble the program, then Run or Step to collect statistics."
        }
        val sb = StringBuilder()
        sb.append("Total executed: ${engine.executedCount}\n\n")
        sb.append(String.format(Locale.US, "%-14s %10s %10s%n", "Instruction", "Count", "Percent"))
        sb.append("-".repeat(36)).append('\n')
        engine.opcodeCounts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .forEach { (op, count) ->
                val pct = count * 100.0 / engine.executedCount
                sb.append(String.format(Locale.US, "%-14s %10d %9.1f%%%n", op, count, pct))
            }
        return sb.toString()
    }

    private fun predictorLabel(state: Int): String = when (state) {
        3 -> "11 taken"
        2 -> "10 taken"
        1 -> "01 not taken"
        else -> "00 not taken"
    }

    fun bhtText(engine: MipsEngine): String {
        if (engine.branches.isEmpty()) {
            return "No branches have executed yet.\n\nRun a program that contains beq, bne, blt, bgt, ble, bge, bc1t or bc1f."
        }
        // Group branch executions by the branch instruction (its index in the instruction list).
        data class Stat(
            val line: Int,
            val op: String,
            val target: String,
            var taken: Int = 0,
            var notTaken: Int = 0
        )
        val grouped = linkedMapOf<Int, Stat>()
        engine.branches.forEach { br ->
            val stat = grouped.getOrPut(br.fromIndex) { Stat(br.line, br.op, br.target) }
            if (br.taken) stat.taken++ else stat.notTaken++
        }
        // Re-simulate a 2-bit saturating predictor (init weakly not taken) over the recorded order.
        val state = HashMap<Int, Int>()
        val correct = HashMap<Int, Int>()
        val predictions = HashMap<Int, Int>()
        engine.branches.forEach { br ->
            val s = state.getOrDefault(br.fromIndex, 1)
            val predicted = s >= 2
            predictions[br.fromIndex] = (predictions[br.fromIndex] ?: 0) + 1
            if (predicted == br.taken) correct[br.fromIndex] = (correct[br.fromIndex] ?: 0) + 1
            state[br.fromIndex] = if (br.taken) (s + 1).coerceAtMost(3) else (s - 1).coerceAtLeast(0)
        }
        val sb = StringBuilder()
        sb.append("Branches executed: ${engine.branches.size}\n\n")
        sb.append(
            String.format(
                Locale.US,
                "%-5s %-7s %-10s %6s %6s  %-12s %6s%n",
                "Line", "Op", "Target", "Taken", "Not", "Predictor", "Acc"
            )
        )
        sb.append("-".repeat(60)).append('\n')
        grouped.forEach { (index, stat) ->
            val preds = predictions[index] ?: 0
            val acc = if (preds > 0) (correct[index] ?: 0) * 100.0 / preds else 0.0
            sb.append(
                String.format(
                    Locale.US,
                    "%-5d %-7s %-10s %6d %6d  %-12s %5.0f%%%n",
                    stat.line, stat.op, stat.target, stat.taken, stat.notTaken,
                    predictorLabel(state[index] ?: 1), acc
                )
            )
        }
        sb.append("\nThe predictor column shows the final 2-bit state; Acc is predictor accuracy.")
        return sb.toString()
    }

    fun memoryVizText(engine: MipsEngine): String {
        if (engine.memoryRefs.isEmpty()) {
            return "No memory accesses yet.\n\nRun a program that uses lw, sw, lb, sb, lh, sh, lwc1, swc1, ldc1 or sdc1."
        }
        data class Stat(var reads: Int = 0, var writes: Int = 0, var lastValue: Int = 0)
        val grouped = linkedMapOf<Int, Stat>()
        engine.memoryRefs.forEach { ref ->
            val stat = grouped.getOrPut(ref.address) { Stat() }
            if (ref.write) stat.writes++ else stat.reads++
            stat.lastValue = ref.value
        }
        val sb = StringBuilder()
        sb.append("Distinct addresses: ${grouped.size} · accesses: ${engine.memoryRefs.size}\n\n")
        sb.append(String.format(Locale.US, "%-12s %6s %6s  %-12s %12s%n", "Address", "Reads", "Writes", "Last (hex)", "Last (dec)"))
        sb.append("-".repeat(56)).append('\n')
        grouped.entries.sortedBy { it.key }.forEach { (addr, stat) ->
            sb.append(
                String.format(
                    Locale.US,
                    "0x%-10s %6d %6d  %-12s %12d%n",
                    addr.toUInt().toString(16).padStart(8, '0'),
                    stat.reads, stat.writes,
                    "0x${stat.lastValue.toUInt().toString(16)}",
                    stat.lastValue
                )
            )
        }
        return sb.toString()
    }

    fun floatRepresentation(value: Double, single: Boolean): String {
        val sb = StringBuilder()
        if (single) {
            val f = value.toFloat()
            val bits = java.lang.Float.floatToRawIntBits(f)
            val sign = (bits ushr 31) and 1
            val exp = (bits ushr 23) and 0xFF
            val mant = bits and 0x7FFFFF
            sb.append("Value:        $value\n")
            sb.append("Stored as:    Single precision (32-bit)\n\n")
            sb.append("Sign:         $sign (${if (sign == 0) "+" else "−"})\n")
            sb.append("Exponent:     ${exp.toString(2).padStart(8, '0')}  (${exp} raw, ${exponentNote(exp, 0xFF, 127)})\n")
            sb.append("Mantissa:     ${mant.toString(2).padStart(23, '0')}\n\n")
            sb.append("Hex:          0x${bits.toUInt().toString(16).padStart(8, '0')}\n")
            sb.append("Binary:       $sign ${exp.toString(2).padStart(8, '0')} ${mant.toString(2).padStart(23, '0')}\n")
            sb.append("Stored value: ${f.toDouble()}\n")
            appendSpecial(sb, f.isNaN(), f.isInfinite(), exp, mant.toLong())
        } else {
            val bits = java.lang.Double.doubleToRawLongBits(value)
            val sign = ((bits ushr 63) and 1L).toInt()
            val exp = ((bits ushr 52) and 0x7FFL).toInt()
            val mant = bits and 0xFFFFFFFFFFFFFL
            sb.append("Value:        $value\n")
            sb.append("Stored as:    Double precision (64-bit)\n\n")
            sb.append("Sign:         $sign (${if (sign == 0) "+" else "−"})\n")
            sb.append("Exponent:     ${exp.toString(2).padStart(11, '0')}  (${exp} raw, ${exponentNote(exp, 0x7FF, 1023)})\n")
            sb.append("Mantissa:     ${mant.toString(2).padStart(52, '0')}\n\n")
            sb.append("Hex:          0x${bits.toULong().toString(16).padStart(16, '0')}\n")
            sb.append("Stored value: $value\n")
            appendSpecial(sb, value.isNaN(), value.isInfinite(), exp, mant)
        }
        return sb.toString()
    }

    private fun exponentNote(exp: Int, maxExp: Int, bias: Int): String = when {
        exp == maxExp -> "infinity / NaN"
        exp == 0 -> "denormalized (bias $bias)"
        else -> "bias $bias → ${exp - bias}"
    }

    private fun appendSpecial(sb: StringBuilder, nan: Boolean, infinite: Boolean, exp: Int, mant: Long) {
        when {
            nan -> sb.append("\nNote: not a number (NaN) — exponent all ones with a non-zero mantissa.")
            infinite -> sb.append("\nNote: infinity — exponent all ones with a zero mantissa.")
            exp == 0 && mant == 0L -> sb.append("\nNote: signed zero.")
            exp == 0 -> sb.append("\nNote: denormalized number (exponent field is zero).")
        }
    }
}
