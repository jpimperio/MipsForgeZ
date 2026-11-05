package com.example.marsandroid

import android.net.Uri
import androidx.lifecycle.ViewModel

data class TextSnapshot(val text: String, val selStart: Int, val selEnd: Int)

class MainViewModel : ViewModel() {
    val engine = MipsEngine()
    var source: String? = null
    val breakpoints = mutableSetOf<Int>()
    var statusText: String? = null
    var panelIndex: Int = 0
    var awaitingInput: Boolean = false
    var lastWasStep: Boolean = false

    var assembledSource: String? = null

    var documentUri: Uri? = null
    var documentName: String = "untitled.asm"
    var savedText: String? = null
    var isDirty: Boolean = false

    private val undoStack = ArrayDeque<TextSnapshot>()
    private val redoStack = ArrayDeque<TextSnapshot>()
    private val undoLimit = 200

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun pushUndo(snapshot: TextSnapshot) {
        val top = undoStack.lastOrNull()
        if (top != null && top.text == snapshot.text) return
        undoStack.addLast(snapshot)
        while (undoStack.size > undoLimit) undoStack.removeFirst()
        redoStack.clear()
    }

    fun undo(current: TextSnapshot): TextSnapshot? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        return previous
    }

    fun redo(current: TextSnapshot): TextSnapshot? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        return next
    }

    fun clearHistory() {
        undoStack.clear()
        redoStack.clear()
    }

    @Volatile
    var stopRequested: Boolean = false
    var running: Boolean = false
    var paused: Boolean = false
}
