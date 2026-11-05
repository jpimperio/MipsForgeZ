package com.example.marsandroid.tools

import android.view.ViewGroup

/** A screen shown inside the in-activity tool host. */
interface Tool {
    /** Inflate and attach the tool's content into [container]. */
    fun onCreate(container: ViewGroup)

    /** Called when the tool becomes visible. */
    fun onShown() {}

    /** Called before the tool is removed. */
    fun onHidden() {}

    /** Called when the simulator state changes while the tool is visible. */
    fun refresh() {}

    /** Whether [refresh] is worth calling on every simulator step. */
    val isLive: Boolean get() = false
}

/** Tools available from the Tools menu. */
enum class ToolId {
    BHT,
    BITMAP,
    CACHE,
    DIGITAL_LAB,
    FLOAT,
    COUNTER,
    STATISTICS,
    INTRO,
    MMIO,
    MEMVIZ,
    XRAY,
    HUNT;

    companion object {
        fun fromMenuId(id: Int): ToolId? = when (id) {
            com.example.marsandroid.R.id.tool_bht -> BHT
            com.example.marsandroid.R.id.tool_bitmap -> BITMAP
            com.example.marsandroid.R.id.tool_cache -> CACHE
            com.example.marsandroid.R.id.tool_digital_lab -> DIGITAL_LAB
            com.example.marsandroid.R.id.tool_float -> FLOAT
            com.example.marsandroid.R.id.tool_counter -> COUNTER
            com.example.marsandroid.R.id.tool_statistics -> STATISTICS
            com.example.marsandroid.R.id.tool_intro -> INTRO
            com.example.marsandroid.R.id.tool_mmio -> MMIO
            com.example.marsandroid.R.id.tool_memviz -> MEMVIZ
            com.example.marsandroid.R.id.tool_xray -> XRAY
            com.example.marsandroid.R.id.tool_hunt -> HUNT
            else -> null
        }
    }
}
