# Original MARS 4.5 source audit

The uploaded `Mars4_5.jar` includes 217 Java source files in addition to compiled classes. They are extracted under `original-source/` with the original runtime configuration resources and MIT license notice.

## Verification performed

- Compiled the complete extracted Java source set on the available desktop JDK with `javac -encoding ISO-8859-1`.
- Desktop compilation succeeds (warnings only), confirming the source set is complete enough to compile in a standard desktop Java environment.
- This is not proof of Android compatibility. The original Venus UI and several tools use Swing/AWT (`javax.swing`, `java.awt`), which Android does not provide.

## Correct porting approach

1. Keep the original MARS assembler, instruction definitions, simulator, register, memory, and syscall implementations wherever they can be made Android-compatible.
2. Separate or refactor the Swing/AWT dependencies out of the core. Replace settings/configuration and console I/O adapters where they depend on desktop APIs.
3. Replace the Venus/Swing UI with native Android screens; do not replace the MARS assembler/simulator with a newly invented interpreter.
4. Add regression tests using known MARS programs and compare assembled instructions, register states, memory values, exceptions, and syscall output against the desktop MARS 4.5 reference.
5. Build and test the APK with Android SDK/Gradle in an environment that has those dependencies.

## Current state

`MipsEngine.kt` now recognises exactly the union of the MARS 4.5 basic-instruction set (`InstructionSet.java`) and pseudo-instruction set (`PseudoOps.txt`): 187 distinct mnemonics with no gaps or extra spellings. Exception behaviour (overflow cause 12, trap cause 13, break cause 9, basic `div`/`divu` zero no-op), immediate extension, HI/LO updates, conditional moves, FP rounding, and unaligned/64-bit memory operations follow MARS semantics. The JVM regression suite passes and `gradlew.bat assembleDebug` produces a debug APK.

It is still a from-scratch Kotlin interpreter, not the adapter around the original Java core described above, so this is instruction-level parity rather than a line-for-line port of the MARS engine. Remaining known gaps are the PC-as-instruction-index model, file I/O and MIDI syscalls, and the Mars Bot / Screen Magnifier tools.
