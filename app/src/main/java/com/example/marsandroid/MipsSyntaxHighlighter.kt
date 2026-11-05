package com.example.marsandroid

import android.content.Context
import android.text.Editable
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import androidx.core.content.ContextCompat

/** Marker span so highlighting passes can find and clear only their own spans. */
class SyntaxSpan(color: Int) : ForegroundColorSpan(color)

/**
 * Lightweight token colorizer for the MIPS subset understood by [MipsEngine]. Not a parser: it
 * scans with regular expressions and paints the first rule that claims a character range.
 */
class MipsSyntaxHighlighter(context: Context) {

    private val commentColor = ContextCompat.getColor(context, R.color.syntax_comment)
    private val stringColor = ContextCompat.getColor(context, R.color.syntax_string)
    private val directiveColor = ContextCompat.getColor(context, R.color.syntax_directive)
    private val labelColor = ContextCompat.getColor(context, R.color.syntax_label)
    private val opcodeColor = ContextCompat.getColor(context, R.color.syntax_opcode)
    private val registerColor = ContextCompat.getColor(context, R.color.syntax_register)
    private val numberColor = ContextCompat.getColor(context, R.color.syntax_number)

    private val comment = Regex("#[^\\n]*")
    private val string = Regex("\"(\\\\.|[^\"\\\\])*\"")
    private val directive = Regex("(?m)^[ \\t]*\\.[A-Za-z_][\\w.]*")
    private val label = Regex("(?m)^[ \\t]*([A-Za-z_.$][\\w.$]*):")
    private val register = Regex("\\$[A-Za-z][\\w]*|\\$[0-9]+")
    private val number = Regex("(?<![\\w.$])-?(0x[0-9A-Fa-f]+|0b[01]+|\\d+)")

    private val opcodes: Set<String> = hashSetOf(
        "nop", "li", "la", "move", "add", "addu", "addi", "addiu", "sub", "subu", "mul",
        "mult", "multu", "div", "divu", "mfhi", "mflo", "and", "or", "xor", "nor", "not", "neg",
        "andi", "ori", "xori", "sll", "srl", "sra", "sllv", "srlv", "srav",
        "slt", "slti", "sltu", "sltiu", "beq", "bne", "blt", "bgt", "ble", "bge",
        "beqz", "bnez", "blez", "bgtz", "bltz", "bgez",
        "j", "jal", "jr", "jalr", "lw", "sw", "lb", "sb", "lh", "sh", "lui", "syscall",
        "lwc1", "swc1", "ldc1", "sdc1", "mfc1", "mtc1",
        "add.s", "sub.s", "mul.s", "div.s", "abs.s", "neg.s", "sqrt.s", "mov.s",
        "add.d", "sub.d", "mul.d", "div.d", "abs.d", "neg.d", "sqrt.d", "mov.d",
        "cvt.s.w", "cvt.w.s", "cvt.d.w", "cvt.w.d", "cvt.s.d", "cvt.d.s",
        "c.eq.s", "c.lt.s", "c.le.s", "c.eq.d", "c.lt.d", "c.le.d", "bc1t", "bc1f",
        "mfc0", "mtc0", "eret", "break"
    )

    /** A whole-word opcode at the start of a line (optionally following a label). */
    private val opcode = Regex("(?m)^[ \\t]*(?:[A-Za-z_.$][\\w.$]*:[ \\t]*)?([A-Za-z][\\w.]*)")

    fun highlight(editable: Editable) {
        clear(editable)
        val text = editable.toString()
        if (text.isEmpty()) return
        val claimed = BooleanArray(text.length)

        claim(editable, text, claimed, comment, commentColor)
        claim(editable, text, claimed, string, stringColor)
        claim(editable, text, claimed, directive, directiveColor)
        claim(editable, text, claimed, label, labelColor, groupIndex = 1)
        claimOpcodes(editable, text, claimed)
        claim(editable, text, claimed, register, registerColor)
        claim(editable, text, claimed, number, numberColor)
    }

    private fun clear(editable: Editable) {
        val spans = editable.getSpans(0, editable.length, SyntaxSpan::class.java)
        for (span in spans) editable.removeSpan(span)
    }

    private fun claim(
        editable: Editable,
        text: String,
        claimed: BooleanArray,
        regex: Regex,
        color: Int,
        groupIndex: Int = 0
    ) {
        for (match in regex.findAll(text)) {
            val group = try {
                match.groups[groupIndex]
            } catch (e: IndexOutOfBoundsException) {
                match.groups[0]
            } ?: continue
            val start = group.range.first
            val end = group.range.last + 1
            if (overlaps(claimed, start, end)) continue
            mark(claimed, start, end)
            editable.setSpan(SyntaxSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun claimOpcodes(editable: Editable, text: String, claimed: BooleanArray) {
        for (match in opcode.findAll(text)) {
            val group = match.groups[1] ?: continue
            val word = group.value.lowercase()
            if (word !in opcodes) continue
            val start = group.range.first
            val end = group.range.last + 1
            if (overlaps(claimed, start, end)) continue
            mark(claimed, start, end)
            editable.setSpan(SyntaxSpan(opcodeColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun overlaps(claimed: BooleanArray, start: Int, end: Int): Boolean {
        for (i in start until end) if (claimed[i]) return true
        return false
    }

    private fun mark(claimed: BooleanArray, start: Int, end: Int) {
        for (i in start until end) claimed[i] = true
    }
}
