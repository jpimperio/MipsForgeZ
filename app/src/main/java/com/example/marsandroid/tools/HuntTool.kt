package com.example.marsandroid.tools

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.MipsEngine
import com.example.marsandroid.R
import com.example.marsandroid.databinding.ToolHuntBinding

/**
 * Scavenger Hunt: a short branching exercise. Each round shows a tiny program and asks for the
 * final value of a register. Answers are checked by running the program in a fresh interpreter.
 */
class HuntTool(private val activity: AppCompatActivity) : Tool {

    private var binding: ToolHuntBinding? = null
    private var index = 0
    private var score = 0
    private var answered = false
    private var finished = false

    private data class Round(
        val title: String,
        val code: String,
        val question: String,
        val register: String
    )

    private fun mips(source: String): String = source.trimIndent().replace('@', '$')

    private val rounds = listOf(
        Round(
            title = "Equality branch",
            code = mips(
                """
                .text
                main:
                    li @t0, 5
                    li @t1, 5
                    beq @t0, @t1, equal
                    li @t2, 0
                    j done
                equal:
                    li @t2, 1
                done:
                    li @v0, 10
                    syscall
                """
            ),
            question = "The program compares ${'$'}t0 and ${'$'}t1 with beq. What is the final value of ${'$'}t2?",
            register = "t2"
        ),
        Round(
            title = "Loop counter",
            code = mips(
                """
                .text
                main:
                    li @t0, 0
                    li @t1, 10
                loop:
                    addi @t0, @t0, 1
                    blt @t0, @t1, loop
                    li @v0, 10
                    syscall
                """
            ),
            question = "How many times does the loop body execute? Give the final value of ${'$'}t0.",
            register = "t0"
        ),
        Round(
            title = "Summing a range",
            code = mips(
                """
                .text
                main:
                    li @t0, 1
                    li @t1, 5
                    li @t2, 0
                loop:
                    add @t2, @t2, @t0
                    addi @t0, @t0, 1
                    ble @t0, @t1, loop
                    li @v0, 10
                    syscall
                """
            ),
            question = "The loop adds 1 + 2 + ... + 5. What is the final sum in ${'$'}t2?",
            register = "t2"
        ),
        Round(
            title = "Greater-than branch",
            code = mips(
                """
                .text
                main:
                    li @t0, 7
                    li @t1, 3
                    bgt @t0, @t1, bigger
                    li @t2, 100
                    j done
                bigger:
                    li @t2, 7
                    addi @t2, @t2, 3
                done:
                    li @v0, 10
                    syscall
                """
            ),
            question = "Is the bgt branch taken, and what is the final value of ${'$'}t2?",
            register = "t2"
        ),
        Round(
            title = "Function call",
            code = mips(
                """
                .text
                main:
                    li @a0, 9
                    li @a1, 4
                    jal sub
                    move @t0, @v0
                    li @v0, 10
                    syscall
                sub:
                    sub @v0, @a0, @a1
                    jr @ra
                """
            ),
            question = "What result does sub return, and what is the final value of ${'$'}t0?",
            register = "t0"
        )
    )

    override fun onCreate(container: ViewGroup) {
        val b = ToolHuntBinding.inflate(LayoutInflater.from(activity), container, false)
        container.addView(b.root)
        binding = b

        b.huntCheck.setOnClickListener { check() }
        b.huntReveal.setOnClickListener { reveal() }
        b.huntNext.setOnClickListener { next() }
        showRound()
    }

    private fun showRound() {
        val b = binding ?: return
        if (index >= rounds.size) {
            finished = true
            b.huntProgress.text = activity.getString(R.string.hunt_finished)
            b.huntQuestion.text = activity.getString(R.string.hunt_score, score, rounds.size)
            b.huntCode.text = ""
            b.huntAnswer.visibility = View.GONE
            b.huntCheck.visibility = View.GONE
            b.huntReveal.visibility = View.GONE
            b.huntFeedback.text = ""
            b.huntNext.text = activity.getString(R.string.hunt_restart)
            return
        }

        val round = rounds[index]
        b.huntProgress.text = activity.getString(R.string.hunt_progress, index + 1, rounds.size, score)
        b.huntQuestion.text = "${round.title}\n\n${round.question}"
        b.huntCode.text = round.code
        b.huntAnswer.setText("")
        b.huntAnswer.visibility = View.VISIBLE
        b.huntCheck.visibility = View.VISIBLE
        b.huntReveal.visibility = View.VISIBLE
        b.huntCheck.isEnabled = true
        b.huntReveal.isEnabled = true
        b.huntAnswer.isEnabled = true
        b.huntFeedback.text = ""
        b.huntNext.text = activity.getString(R.string.hunt_next)
        answered = false
        finished = false
    }

    private fun check() {
        val b = binding ?: return
        if (finished || answered) return
        val depends = index.coerceAtMost(rounds.size - 1)
        val round = rounds[depends]
        val expected = expectedFor(round)
        val user = parseNumber(b.huntAnswer.text?.toString().orEmpty())
        if (user == null) {
            b.huntFeedback.setTextColor(Color.parseColor("#FFB74D"))
            b.huntFeedback.text = activity.getString(R.string.hunt_enter_number)
            return
        }
        answered = true
        b.huntCheck.isEnabled = false
        if (user == expected) {
            score++
            b.huntFeedback.setTextColor(Color.parseColor("#66BB6A"))
            b.huntFeedback.text = activity.getString(R.string.hunt_correct, round.register, expected)
        } else {
            b.huntFeedback.setTextColor(Color.parseColor("#EF5350"))
            b.huntFeedback.text = activity.getString(R.string.hunt_wrong, round.register, expected)
        }
        b.huntProgress.text = activity.getString(R.string.hunt_progress, index + 1, rounds.size, score)
    }

    private fun reveal() {
        val b = binding ?: return
        if (finished) return
        val round = rounds[index.coerceAtMost(rounds.size - 1)]
        answered = true
        b.huntCheck.isEnabled = false
        b.huntFeedback.setTextColor(Color.parseColor("#90CAF9"))
        b.huntFeedback.text = activity.getString(R.string.hunt_answer_is, round.register, expectedFor(round))
    }

    private fun next() {
        if (finished) {
            index = 0
            score = 0
            answered = false
            finished = false
            showRound()
            return
        }
        index++
        showRound()
    }

    private fun expectedFor(round: Round): Int {
        val engine = MipsEngine()
        engine.assemble(round.code)
        engine.run(maxSteps = 20000)
        return engine.regs[regIndex(round.register)]
    }

    private fun parseNumber(raw: String): Int? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        return try {
            if (s.startsWith("0x", ignoreCase = true)) s.substring(2).toLong(16).toInt()
            else s.toLong().toInt()
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun regIndex(name: String): Int {
        val clean = name.trim().removePrefix("$").lowercase()
        val aliases = mapOf(
            "zero" to 0, "at" to 1, "v0" to 2, "v1" to 3, "a0" to 4, "a1" to 5, "a2" to 6, "a3" to 7,
            "t0" to 8, "t1" to 9, "t2" to 10, "t3" to 11, "t4" to 12, "t5" to 13, "t6" to 14, "t7" to 15,
            "s0" to 16, "s1" to 17, "s2" to 18, "s3" to 19, "s4" to 20, "s5" to 21, "s6" to 22, "s7" to 23,
            "t8" to 24, "t9" to 25, "k0" to 26, "k1" to 27, "gp" to 28, "sp" to 29, "fp" to 30, "s8" to 30,
            "ra" to 31
        )
        return aliases[clean] ?: clean.toIntOrNull()?.coerceIn(0, 31) ?: 0
    }

    override fun onHidden() {
        binding = null
    }
}
