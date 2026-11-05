# MipsForgeZ

[![Android](https://img.shields.io/badge/Android-API%2026%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Gradle](https://img.shields.io/badge/Gradle-8.7.3-02303A?logo=gradle&logoColor=white)](https://gradle.org/)
[![License: MIT (MARS)](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

A native Android assembler and simulator for the MIPS subset taught with MARS (MIPS Assembler and Runtime Simulator). Runs fully offline with no internet permission.

## Status

- Android UI, tools, and help content: complete.
- Assembler/simulator engine: `MipsEngine.kt` is currently a temporary proof-of-concept interpreter. A faithful port will be an adapter around the original MARS 4.5 core; see [`ORIGINAL_SOURCE_AUDIT.md`](ORIGINAL_SOURCE_AUDIT.md).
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

## Instruction support

Arithmetic/logic: `add addu addi addiu sub subu and andi or ori xor xori nor lui slt slti sltu sltiu mult multu div divu mfhi mflo mthi mtlo sll sllv srl srlv sra srav`, plus pseudo-ops `li la move not neg mul bgt blt bge ble nop`.

Branches/jumps: `beq bne beqz bnez blez bgtz bltz bgez j jal jr jalr`.

Loads/stores: `lw sw lb lbu lh lhu sb sh`, and CP1 `lwc1 swc1 ldc1 sdc1`.

Coprocessor 0: `mfc0 mtc0 eret break`. Coprocessor 1: `mtc1 mfc1 cvt.w.s cvt.s.w add.s sub.s mul.s div.s` and comparisons `c.eq/lt/le.s/.d` with `bc1t`/`bc1f` (optional leading flag number 0-7).

Data directives: `.data .text .ktext .word .half .byte .float .double .asciiz .ascii .space .align .globl .eqv .macro/.end_macro`.

Syscalls: 1-12, 17, 30, 34-36, 40-44, 50-59. File I/O syscalls (13-16) and MIDI (31-33) are not supported.

## Known limitations

- The program counter is modelled as an instruction index, not a byte address, so a computed jump to a byte address (e.g. `jr` to `0x00400000`) is not supported; label-based `j`/`jal` and register `jr $ra` work.
- File I/O and MIDI syscalls are not implemented and are reported as unsupported at runtime.
- Mars Bot and the Screen Magnifier tool are not included.
- The engine is a proof-of-concept; behaviour may differ from desktop MARS 4.5 until the adapter port lands.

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

## License and attribution

MipsForgeZ is an independent, unofficial MARS-compatible assembler and simulator for Android. It is not affiliated with, sponsored by, or endorsed by the original MARS project or its authors.

This app is based on MARS (MIPS Assembler and Runtime Simulator), originally created by Pete Sanderson and Kenneth Vollmar.

Original MARS copyright (c) 2003-2013, Pete Sanderson and Kenneth Vollmar. MARS is distributed under the MIT license. The full license text is bundled with the app in `app/src/main/res/raw/mars_license.txt` and is displayed in Help > About. The original copy is preserved in `original-reference/MARSlicense.txt`.

The Android implementation is a separate new work; keep the applicable MIT copyright and permission notice with any distribution that includes original MARS source or binaries.

## Contributing

Contributions are welcome. Please keep the no-internet-permission constraint, follow Kotlin/Android conventions, and add regression tests for engine behaviour. See [`ORIGINAL_SOURCE_AUDIT.md`](ORIGINAL_SOURCE_AUDIT.md) before changing the assembler/simulator core.
