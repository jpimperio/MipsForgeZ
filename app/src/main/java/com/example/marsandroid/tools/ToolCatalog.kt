package com.example.marsandroid.tools

import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.MipsEngine
import com.example.marsandroid.R

/** Maps [ToolId] values to their titles and tool implementations. */
object ToolCatalog {

    data class Info(val title: Int, val subtitle: Int)

    fun info(id: ToolId): Info = when (id) {
        ToolId.BHT -> Info(R.string.tool_bht, R.string.tool_bht_sub)
        ToolId.BITMAP -> Info(R.string.tool_bitmap, R.string.tool_bitmap_sub)
        ToolId.CACHE -> Info(R.string.tool_cache, R.string.tool_cache_sub)
        ToolId.DIGITAL_LAB -> Info(R.string.tool_digital_lab, R.string.tool_digital_lab_sub)
        ToolId.FLOAT -> Info(R.string.tool_float, R.string.tool_float_sub)
        ToolId.COUNTER -> Info(R.string.tool_counter, R.string.tool_counter_sub)
        ToolId.STATISTICS -> Info(R.string.tool_statistics, R.string.tool_statistics_sub)
        ToolId.INTRO -> Info(R.string.tool_intro, R.string.tool_intro_sub)
        ToolId.MMIO -> Info(R.string.tool_mmio, R.string.tool_mmio_sub)
        ToolId.MEMVIZ -> Info(R.string.tool_memviz, R.string.tool_memviz_sub)
        ToolId.XRAY -> Info(R.string.tool_xray, R.string.tool_xray_sub)
        ToolId.HUNT -> Info(R.string.tool_hunt, R.string.tool_hunt_sub)
    }

    fun create(
        activity: AppCompatActivity,
        engine: MipsEngine,
        id: ToolId,
        onLoadSource: (String) -> Unit
    ): Tool = when (id) {
        ToolId.FLOAT -> FloatRepresentationTool(activity)

        ToolId.COUNTER -> TextTool(
            activity,
            monospace = true,
            actionLabel = R.string.tool_reset_counters,
            onAction = { engine.clearStatistics() },
            engine = engine
        ) { ToolFormatters.counterText(engine) }

        ToolId.STATISTICS -> TextTool(activity, engine = engine) {
            ToolFormatters.statisticsText(engine)
        }

        ToolId.BHT -> TextTool(activity, engine = engine) {
            ToolFormatters.bhtText(engine)
        }

        ToolId.MEMVIZ -> TextTool(activity, engine = engine) {
            ToolFormatters.memoryVizText(engine)
        }

        ToolId.MMIO -> MmioTool(activity, engine)
        ToolId.BITMAP -> BitmapDisplayTool(activity, engine)
        ToolId.DIGITAL_LAB -> DigitalLabTool(activity, engine)
        ToolId.CACHE -> CacheTool(activity, engine)
        ToolId.INTRO -> IntroTool(activity, onLoadSource)
        ToolId.HUNT -> HuntTool(activity)
        ToolId.XRAY -> XRayTool(activity, engine)
    }
}
