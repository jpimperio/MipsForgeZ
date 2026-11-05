package com.example.marsandroid.tools

/** Offline help topics, summarised from the original MARS help (MIT licensed). */
object HelpContent {

    fun forTopic(menuId: Int): CharSequence = when (menuId) {
        com.example.marsandroid.R.id.help_basic -> basic
        com.example.marsandroid.R.id.help_pseudo -> pseudo
        com.example.marsandroid.R.id.help_directives -> directives
        com.example.marsandroid.R.id.help_syscalls -> syscalls
        com.example.marsandroid.R.id.help_exceptions -> exceptions
        com.example.marsandroid.R.id.help_macros -> macros
        else -> basic
    }

    val basic = """
        BASIC INSTRUCTIONS
        ==================

        An instruction has an opcode followed by operands, usually three registers:
        op  dest, src1, src2

        Arithmetic / logic
          add   d, s, t    d = s + t            (trap on overflow)
          addu  d, s, t    d = s + t            (no overflow trap)
          sub   d, s, t    d = s - t
          subu  d, s, t    d = s - t            (no overflow trap)
          addi  d, s, imm  d = s + imm          (16-bit immediate)
          addiu d, s, imm  d = s + imm          (no overflow trap)
          and   d, s, t    bitwise AND
          or    d, s, t    bitwise OR
          xor   d, s, t    bitwise XOR
          nor   d, s, t    bitwise NOR
          not   d, s       bitwise complement (d = ~s)
          neg   d, s       negate (d = -s)
          andi  d, s, imm  16-bit immediate AND
          ori   d, s, imm  16-bit immediate OR
          xori  d, s, imm  16-bit immediate XOR
          sll   d, s, sh   shift left logical
          srl   d, s, sh   shift right logical
          sra   d, s, sh   shift right arithmetic
          sllv  d, t, s    shift left by register
          srlv  d, t, s    shift right logical by register
          srav  d, t, s    shift right arithmetic by register
          slt   d, s, t    d = (s < t) ? 1 : 0
          slti  d, s, imm  d = (s < imm) ? 1 : 0
          sltu  d, s, t    unsigned less-than
          sltiu d, s, imm  unsigned less-than immediate
          mult  s, t       HI:LO = s * t (signed)
          multu s, t       HI:LO = s * t (unsigned)
          div   s, t       LO = s / t, HI = s % t (signed)
          divu  s, t       LO = s / t, HI = s % t (unsigned)
          mfhi  d          d = HI
          mflo  d          d = LO

        Data transfer
          lw    t, off(b)  load word from memory
          sw    t, off(b)  store word to memory
          lb/lh t, off(b)  load byte / halfword (sign extended)
          sb/sh t, off(b)  store byte / halfword
          lui   t, imm     load upper immediate (imm << 16)
          lwc1  ft, off(b) load float word
          swc1  ft, off(b) store float word

        Branches and jumps
          beq   s, t, L    branch if s == t
          bne   s, t, L    branch if s != t
          beqz  s, L       branch if s == 0
          bnez  s, L       branch if s != 0
          blez  s, L       branch if s <= 0
          bgtz  s, L       branch if s > 0
          bltz  s, L       branch if s < 0
          bgez  s, L       branch if s >= 0
          j     L          jump to label L
          jal   L          jump and link (sets ${'$'}ra)
          jr    s          jump to address in register s
          jalr  d, s       jump and link to register s

        Floating point (coprocessor 1)
          add.s/add.d, sub.s/sub.d, mul.s/mul.d, div.s/div.d
          abs.s, neg.s, sqrt.s, mov.s and their .d forms
          cvt.s.w, cvt.w.s, cvt.d.w, cvt.w.d, cvt.s.d, cvt.d.s
          mfc1/mtc1  move between integer and float registers
          c.eq.s, c.lt.s, c.le.s, c.eq.d, c.lt.d, c.le.d
          bc1t/bc1f  branch on a float condition flag

        Coprocessor 1 keeps eight condition flags. A compare writes flag 0 unless a
        flag number (0-7) is given first:
          c.lt.s ${'$'}f0, ${'$'}f2        # sets flag 0
          c.lt.s 2, ${'$'}f0, ${'$'}f2     # sets flag 2
          bc1t L                  # branch on flag 0
          bc1t 2, L               # branch on flag 2

        Coprocessor 0 (system control)
          mfc0  rt, rd     rt = coprocessor 0 register rd
          mtc0  rt, rd     coprocessor 0 register rd = rt
          eret             return from exception (PC = EPC, clears STATUS.EXL)
          Registers: ${'$'}8 vaddr, ${'$'}12 status, ${'$'}13 cause, ${'$'}14 epc
    """.trimIndent()

    val pseudo = """
        EXTENDED (PSEUDO) INSTRUCTIONS
        ==============================

        Pseudo instructions are convenient shorthands. This simulator recognises:

          li    d, imm     load immediate (32-bit constant)
          la    d, label   load address of a label into a register
          move  d, s       copy register s into register d
          nop              do nothing
          mul   d, s, t    d = s * t (plain 32-bit multiply)

        Branch pseudo instructions
          blt   s, t, L    branch if s <  t
          bgt   s, t, L    branch if s >  t
          ble   s, t, L    branch if s <= t
          bge   s, t, L    branch if s >= t

        Register names
          ${'$'}zero ${'$'}at ${'$'}v0-${'$'}v1 ${'$'}a0-${'$'}a3 ${'$'}t0-${'$'}t9 ${'$'}s0-${'$'}s7
          ${'$'}k0-${'$'}k1 ${'$'}gp ${'$'}sp ${'$'}fp ${'$'}ra
          Numbers ${'$'}0-${'$'}31 are also accepted.

        Numeric formats accepted in source
          decimal   -12, 3400
          0x hex    0x10010000
          0b binary 0b1010

        Floating point registers are ${'$'}f0-${'$'}f31; doubles use even registers as pairs
        (d0 = f0/f1, d1 = f2/f3, and so on).
    """.trimIndent()

    val directives = """
        DIRECTIVES
        ==========

        Directives begin with a dot and are not translated to instructions.

        Segment selection
          .data      start the data segment
          .text      start the text (code) segment
          .ktext     start the kernel text segment (exception handler)
          .globl    make a label visible to other files, e.g. .globl main
          .align n   align the next data item to 2^n bytes

        Data definition (data segment)
          .word   1, 2, 3     32-bit words
          .byte   1, 2, 3     8-bit values
          .half   1, 2, 3     16-bit values
          .float  3.14        32-bit IEEE single
          .double 3.14        64-bit IEEE double
          .space  32          reserve 32 zero bytes
          .ascii  "text"      string with no terminator
          .asciiz "text"      string terminated by a null byte

        Constant definition
          .eqv NAME value     define a symbolic constant, e.g. .eqv SIZE 10

        Macros
          .macro / .end_macro define a macro (see the Macros help topic)

        Labels
          A label names a memory location. A label on a line by itself becomes the
          address of the following item:
              message: .asciiz "Hello\n"
          Labels are case sensitive.
    """.trimIndent()

    val syscalls = """
        SYSCALLS
        ========

        A syscall requests a service from the operating system. Load the service
        number into ${'$'}v0 (register 2) and any arguments into ${'$'}a0-${'$'}a3 / ${'$'}f12,
        then execute the instruction:   syscall

        Service                          ${'$'}v0   Argument        Result
        ------------------------------  ----  --------------  ------------------
        print integer                     1   ${'$'}a0
        print float                       2   ${'$'}f12
        print double                      3   ${'$'}f12 (as double)
        print string                      4   ${'$'}a0 (address)
        read integer                      5                   ${'$'}v0
        read float                        6                   ${'$'}f0
        read double                       7                   ${'$'}f0
        read string                       8   ${'$'}a0, ${'$'}a1 (max)
        sbrk (heap allocate)              9   ${'$'}a0 (bytes)  ${'$'}v0
        exit                             10
        print character                  11   ${'$'}a0
        read character                   12                   ${'$'}v0
        exit2                            17
        system time (ms)                 30                   ${'$'}a0,${'$'}a1
        print integer in hex             34   ${'$'}a0
        print integer in binary          35   ${'$'}a0
        print unsigned integer           36   ${'$'}a0
        random: set seed                 40   ${'$'}a0 (id), ${'$'}a1 (seed)
        random: int                      41   ${'$'}a0 (id)      ${'$'}a0
        random: int in range             42   ${'$'}a0, ${'$'}a1     ${'$'}a0
        random: float                    43   ${'$'}a0 (id)      ${'$'}f0
        random: double                   44   ${'$'}a0 (id)      ${'$'}f0
        message dialog                   55   ${'$'}a0, ${'$'}a1
        input dialogs / confirm       50-54   see MARS

        Not supported: file I/O (13-16) and MIDI (31-33) syscalls.

        Example
            li   ${'$'}v0, 1        # service 1: print integer
            li   ${'$'}a0, 42       # the value to print
            syscall

        When a program requests input (services 5, 6, 7 or 12) this app shows an
        "in>" prompt in the console. Type a value, then press Enter to continue.
    """.trimIndent()

    val exceptions = """
        EXCEPTIONS AND COPROCESSOR 0
        ============================

        Coprocessor 0 holds the system registers used to handle exceptions:
          ${'$'}8  vaddr   address that caused an address exception
          ${'$'}12 status  control register (bit 1 = EXL, exception level), resets to 0x0000FF11
          ${'$'}13 cause   exception code (bits 2-6), 0x0C = Syscall, 0x0D = Breakpoint
          ${'$'}14 epc     address of the instruction that caused the exception

        Use mfc0/mtc0 to read or write them, e.g.  mfc0 ${'$'}k0, ${'$'}14.

        Writing a handler
          Place the handler after a .ktext directive. When an exception occurs the
          simulator records the cause, saves EPC, sets STATUS.EXL, and jumps to the
          first instruction of the .ktext section. End the handler with eret, which
          restores the program counter from EPC and clears EXL:

              .ktext 0x80000180
              handler:
                  mfc0  ${'$'}k0, ${'$'}13      # read the cause
                  mfc0  ${'$'}k1, ${'$'}14      # read the saved PC
                  ...
                  eret

          Without a .ktext handler an exception simply stops the run and reports
          the cause and EPC in the status bar. (In this simulator EPC is an
          instruction index, not a byte address, because the interpreter counts
          instructions rather than bytes.)

        Common causes
          Unknown/misspelled instruction or register name   (reserved instruction, 10)
          Division by zero                                   (15)
          break                                              (breakpoint, 9)
          Reading a value that was never written (defaults to 0 here)
          An unimplemented syscall number
          Requesting console input when none was provided
    """.trimIndent()

    val macros = """
        MACROS
        ======

        A macro is a named group of statements that the assembler expands wherever
        it is used. Macros reduce repetition.

            .macro  name (parameters)
                ...statements...
            .end_macro

        Parameters are declared with a percent sign and substituted in the body.

        Example
            .macro  print_int (%value)
                li   ${'$'}v0, 1
                add  ${'$'}a0, ${'$'}zero, %value
                syscall
            .end_macro

            .text
            main:
                li   ${'$'}t0, 5
                print_int (${'$'}t0)
                li   ${'$'}v0, 10
                syscall

        Notes
          Macro definitions are usually placed before they are used.
          The invocation parentheses are optional for a single argument.
          Expansion happens at assembly time, so a macro never appears as an
          instruction in the memory or statistics views.
    """.trimIndent()
}
