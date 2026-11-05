package com.example.marsandroid.tools

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.databinding.ToolIntroBinding

/** Introduction to Tools: load a small sample program into the editor. */
class IntroTool(
    private val activity: AppCompatActivity,
    private val onLoad: (String) -> Unit
) : Tool {

    private var binding: ToolIntroBinding? = null

    override fun onCreate(container: ViewGroup) {
        val b = ToolIntroBinding.inflate(LayoutInflater.from(activity), container, false)
        container.addView(b.root)
        binding = b

        b.introHello.setOnClickListener { onLoad(IntroSamples.HELLO) }
        b.introArithmetic.setOnClickListener { onLoad(IntroSamples.ARITHMETIC) }
        b.introLoop.setOnClickListener { onLoad(IntroSamples.LOOP) }
        b.introArray.setOnClickListener { onLoad(IntroSamples.ARRAY) }
        b.introFunction.setOnClickListener { onLoad(IntroSamples.FUNCTION) }
        b.introFloat.setOnClickListener { onLoad(IntroSamples.FLOAT) }
    }

    override fun onHidden() {
        binding = null
    }
}

/** Small, self-contained programs used by the Introduction tool. */
object IntroSamples {

    private fun mips(source: String): String = source.trimIndent().replace('@', '$')

    val HELLO = mips(
        """
        .data
        message: .asciiz "Hello, MARS!\n"
        .text
        main:
            li @v0, 4
            la @a0, message
            syscall
            li @v0, 10
            syscall
        """
    )

    val ARITHMETIC = mips(
        """
        .text
        main:
            li @t0, 7
            li @t1, 5
            add @t2, @t0, @t1
            li @v0, 1
            move @a0, @t2
            syscall
            li @v0, 10
            syscall
        """
    )

    val LOOP = mips(
        """
        .text
        main:
            li @t0, 1          # i
            li @t1, 10         # limit
            li @t2, 0          # sum
        loop:
            add @t2, @t2, @t0
            addi @t0, @t0, 1
            ble @t0, @t1, loop
            li @v0, 1
            move @a0, @t2
            syscall
            li @v0, 10
            syscall
        """
    )

    val ARRAY = mips(
        """
        .data
        array: .word 3, 1, 4, 1, 5
        .text
        main:
            la @t0, array
            li @t1, 5
            li @t2, 0
        loop:
            lw @t3, 0(@t0)
            add @t2, @t2, @t3
            addi @t0, @t0, 4
            addi @t1, @t1, -1
            bgt @t1, @zero, loop
            li @v0, 1
            move @a0, @t2
            syscall
            li @v0, 10
            syscall
        """
    )

    val FUNCTION = mips(
        """
        .text
        main:
            li @a0, 6
            li @a1, 7
            jal addTwo
            move @a0, @v0
            li @v0, 1
            syscall
            li @v0, 10
            syscall
        addTwo:
            add @v0, @a0, @a1
            jr @ra
        """
    )

    val FLOAT = mips(
        """
        .data
        pi: .float 3.14159
        .text
        main:
            lwc1 @f12, pi
            li @v0, 2
            syscall
            li @v0, 10
            syscall
        """
    )
}
