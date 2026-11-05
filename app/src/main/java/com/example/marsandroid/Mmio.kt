package com.example.marsandroid

/**
 * Memory-mapped I/O registers used by the Keyboard & Display and Digital Lab tools.
 * Addresses follow the original MARS memory map (base 0xFFFF0000).
 */
class Mmio {

    companion object {
        const val BASE = 0xFFFF0000.toInt()

        // Keyboard and Display Simulator (MARS standard layout).
        const val RECEIVER_CONTROL = BASE + 0x00
        const val RECEIVER_DATA = BASE + 0x04
        const val TRANSMITTER_CONTROL = BASE + 0x08
        const val TRANSMITTER_DATA = BASE + 0x0C

        // Digital Lab Sim (Didier Teifreto layout).
        const val LAB_SEG_RIGHT = BASE + 0x10
        const val LAB_SEG_LEFT = BASE + 0x11
        const val LAB_KEY_ROW = BASE + 0x12
        const val LAB_COUNTER = BASE + 0x13
        const val LAB_KEY_VALUE = BASE + 0x14

        fun isMmio(address: Int): Boolean = address.toUInt() >= BASE.toUInt()
    }

    /** Text transmitted by the program through the memory-mapped display. */
    val display = StringBuilder()

    private val keys = ArrayDeque<Int>()
    private var receiverInterruptEnable = 0

    var segRight = 0
        private set
    var segLeft = 0
        private set

    /** Selected keypad row as a one-hot mask (bits 0-3). */
    var keyRow = 0
        private set
    var keyboardInterruptEnable = false
        private set

    var counterEnabled = false
        private set
    var counterValue = 0
        private set

    /** Latched keypad press, or -1 when no key is held. */
    var pressedRow = -1
        private set
    var pressedCol = -1
        private set

    fun pushKey(character: Int) {
        keys.addLast(character and 0xFF)
    }

    fun keyAvailable(): Boolean = keys.isNotEmpty()

    fun clearDisplay() {
        display.setLength(0)
    }

    fun pressKey(row: Int, col: Int) {
        pressedRow = row.coerceIn(0, 3)
        pressedCol = col.coerceIn(0, 3)
    }

    fun releaseKey() {
        pressedRow = -1
        pressedCol = -1
    }

    fun readWord(address: Int): Int = when (address) {
        RECEIVER_CONTROL -> (if (keys.isNotEmpty()) 1 else 0) or (receiverInterruptEnable shl 1)
        RECEIVER_DATA -> if (keys.isNotEmpty()) keys.removeFirst() else 0
        TRANSMITTER_CONTROL -> 1
        LAB_KEY_VALUE -> keyValue()
        LAB_SEG_RIGHT -> segRight
        LAB_SEG_LEFT -> segLeft
        else -> 0
    }

    fun readByte(address: Int): Int = readWord(address) and 0xFF

    fun writeWord(address: Int, value: Int) = writeByte(address, value and 0xFF)

    fun writeByte(address: Int, value: Int) {
        val b = value and 0xFF
        when (address) {
            TRANSMITTER_DATA -> display.append((b and 0x7F).toChar())
            RECEIVER_CONTROL -> receiverInterruptEnable = (b ushr 1) and 1
            LAB_SEG_RIGHT -> segRight = b
            LAB_SEG_LEFT -> segLeft = b
            LAB_KEY_ROW -> {
                keyRow = b and 0x0F
                keyboardInterruptEnable = (b and 0x80) != 0
            }
            LAB_COUNTER -> counterEnabled = b != 0
        }
    }

    private fun keyValue(): Int {
        val row = pressedRow
        if (row < 0) return 0
        val rowBit = 1 shl row
        if ((rowBit and keyRow) == 0) return 0
        return rowBit or (1 shl (4 + pressedCol))
    }

    /** Advance the free-running counter used to drive the counter interrupt output. */
    fun tickCounter() {
        if (!counterEnabled) return
        counterValue = (counterValue + 1) % 30
    }

    fun clear() {
        display.setLength(0)
        keys.clear()
        receiverInterruptEnable = 0
        segRight = 0
        segLeft = 0
        keyRow = 0
        keyboardInterruptEnable = false
        counterEnabled = false
        counterValue = 0
        pressedRow = -1
        pressedCol = -1
    }
}
