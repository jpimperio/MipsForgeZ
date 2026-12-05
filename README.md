# MipsForgeZ

[![Android](https://img.shields.io/badge/Android-API%2026%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Gradle](https://img.shields.io/badge/Gradle-9.0.0-02303A?logo=gradle&logoColor=white)](https://gradle.org/)
[![License: MIT (MARS)](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

A native Android assembler and simulator for the MIPS subset taught with MARS (MIPS Assembler and Runtime Simulator). Runs fully offline with no internet permission.

## Status

- Android UI, tools, and help content: complete.
- Assembler/simulator engine: full MARS 4.5 basic + pseudo instruction coverage (187 distinct mnemonics) with MARS exception semantics. It is still a from-scratch Kotlin interpreter rather than the adapter around the original Java core; see [`ORIGINAL_SOURCE_AUDIT.md`](ORIGINAL_SOURCE_AUDIT.md).
- Verified: 41 JVM unit tests pass, the debug APK builds, and the app was smoke-tested on an API 37 emulator.
- Version: 1.0.

## Features

- MIPS source editor with syntax highlighting, line numbers, find/replace, undo/redo, and breakpoints
- Two-pass assembler with diagnostics (line-numbered error messages)
- Assemble / Run / Step / Step back / Pause / Stop / Reset, with configurable step delay and instruction-count safety limit
- Console output, console input (integer, float, double, string), and message/confirm/input dialogs
- Register view (GPRs, HI/LO, PC, CP0, CP1 floating-point registers, 8 condition flags) and paged memory view
- Load/save `.asm` files via Android Storage Access Framework, plus draft auto-persist and session restore
- Light/dark/system theme, adjustable editor and panel font sizes
- 12 analysis/simulation tools: Bitmap Display, Cache, Digital Lab, Floating Point Representation, Instruction/Counter, Statistics, Basic Introduction, Keyboard & Display (MMIO), Memory Visualizer, MIPS X-Ray, Branch History (BHT), and "Find the bug" (Hunt)
- Built-in help topics (basic, pseudo-instructions, directives, syscalls, exceptions, macros)
- Free for students; optional GCash support QR in Actions/About, no ads or feature gating

## Quick start

1. Install the debug APK from `app/build/outputs/apk/debug/app-debug.apk`, or open the project in Android Studio and run it.
2. Paste this program into the editor:

   ```asm
   .data
   message: .asciiz "Hello from MipsForgeZ!\n"
   .text
   main:
       li $v0, 4
       la $a0, message
       syscall
       li $v0, 10
       syscall
   ```

3. Tap **Run**. The console prints `Hello from MipsForgeZ!`.

Use **Step** to watch the PC and registers advance one instruction at a time, **Reset** to clear the run, and the **Registers** / **Memory** tabs to inspect state.

## Instruction support

The interpreter covers the full MARS 4.5 basic-instruction set (`InstructionSet.java`) and pseudo-instruction set (`PseudoOps.txt`).

Arithmetic/logic: `add addu addi addiu sub subu and andi or ori xor xori nor lui slt slti sltu sltiu mult multu div divu mfhi mflo mthi mtlo madd maddu msub msubu mul clo clz sll sllv srl srlv sra srav`.

Pseudo-ops: `li la move not neg negu abs mul mulo mulu mulou rem remu seq sne sge sgeu sgt sgtu sle sleu rol ror subi subiu nop`, plus 3-operand `div`/`divu`/`rem` with immediate or register operands.

Branches/jumps: `beq bne beqz bnez blez bgtz bltz bgez bgezal bltzal blt bgt ble bge bgeu bgtu bleu bltu j jal jr jalr`, plus pseudo `b`.

Loads/stores: `lw sw lb lbu lh lhu sb sh ll sc lwl lwr swl swr`, pseudo `ulh ulhu ulw ush usw ld sd`, and CP1 `lwc1 swc1 ldc1 sdc1` with aliases `l.s s.s l.d s.d`.

Coprocessor 0: `mfc0 mtc0 eret break` plus traps `teq teqi tne tnei tge tgeu tgei tgeiu tlt tltu tlti tltiu`.

Coprocessor 1: `mtc1 mfc1 mtc1.d mfc1.d`; `add/sub/mul/div/abs/neg/sqrt/mov` in `.s` and `.d`; `cvt.s.w cvt.w.s cvt.d.w cvt.w.d cvt.s.d cvt.d.s`; `floor/ceil/round/trunc.w.s/.w.d`; `c.eq/.lt/.le.s/.d` with `bc1t`/`bc1f` (optional flag 0-7); and `movn/movz/movf/movt` for GPRs and `.s`/`.d`.

Data directives: `.data .text .ktext .word .half .byte .float .double .asciiz .ascii .space .align .globl .eqv .macro/.end_macro`.

MARS exception semantics are modelled: `add`/`addi`/`sub`/`neg`/`subi` trap on signed overflow (cause 12), the `div`/`divu`/`rem`/`remu` register pseudo-forms trap on a zero divisor (cause 9), while basic two-operand `div`/`divu` by zero is a no-op as in MARS. Traps raise cause 13.

Syscalls: 1-12, 17, 30, 34-36, 40-44, 50-59. File I/O syscalls (13-16) and MIDI (31-33) are not supported.

## Known limitations

- The program counter is modelled as an instruction index, not a byte address, so a computed jump to a byte address (e.g. `jr` to `0x00400000`) is not supported; label-based `j`/`jal` and register `jr $ra` work.
- File I/O and MIDI syscalls are not implemented and are reported as unsupported at runtime.
- Mars Bot and the Screen Magnifier tool are not included.
- The engine is a from-scratch Kotlin interpreter. Instruction coverage and exception semantics track MARS 4.5, but it is not yet the adapter around the original Java core described in `ORIGINAL_SOURCE_AUDIT.md`.

## Build

1. Open the project in Android Studio, or use the included Gradle wrapper.
2. Command line: `gradlew.bat assembleDebug` (Windows) or `./gradlew assembleDebug`.
3. Unit tests: `gradlew.bat testDebugUnitTest`.
4. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Minimum Android version is API 26 (Android 8.0); target/compile SDK 35. Requires JDK 17.

## Project structure

- `app/` - Android application module (Kotlin sources, resources, tests)
- `original-source/` - extracted MARS 4.5 Java source and runtime config
- `original-reference/` - original `Mars4_5.jar` and MARS license
- `BUILD_STATUS.txt`, `ORIGINAL_SOURCE_AUDIT.md` - build/audit notes

## Testing

Unit tests live in `app/src/test/java/com/example/marsandroid/MipsEngineTest.kt` and cover the interpreter, FPU, statistics, and memory-mapped I/O. Run with `gradlew.bat testDebugUnitTest`.

### Verified

- `gradlew.bat testDebugUnitTest` — 41 tests pass.
- `gradlew.bat assembleDebug` — debug APK builds successfully.
- Emulator smoke test (API 37): the built-in hello-world sample and a custom program covering `ulw`, `mul` HI/LO, `abs`, `rem`, and `seq` produced the expected console output and register values with no crashes.

## License and attribution

MipsForgeZ is an independent, unofficial MARS-compatible assembler and simulator for Android. It is not affiliated with, sponsored by, or endorsed by the original MARS project or its authors.

This app is based on MARS (MIPS Assembler and Runtime Simulator), originally created by Pete Sanderson and Kenneth Vollmar.

Original MARS copyright (c) 2003-2013, Pete Sanderson and Kenneth Vollmar. MARS is distributed under the MIT license. The full license text is bundled with the app in `app/src/main/res/raw/mars_license.txt` and is displayed in Help > About. The original copy is preserved in `original-reference/MARSlicense.txt`.

The Android implementation is a separate new work; keep the applicable MIT copyright and permission notice with any distribution that includes original MARS source or binaries.

## Contributing

Contributions are welcome. Please keep the no-internet-permission constraint, follow Kotlin/Android conventions, and add regression tests for engine behaviour. See [`ORIGINAL_SOURCE_AUDIT.md`](ORIGINAL_SOURCE_AUDIT.md) before changing the assembler/simulator core.
