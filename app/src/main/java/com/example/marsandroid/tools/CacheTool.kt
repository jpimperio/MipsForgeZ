package com.example.marsandroid.tools

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.MipsEngine
import com.example.marsandroid.R
import com.example.marsandroid.databinding.ToolCacheBinding
import java.util.Locale

/**
 * Set-associative cache simulator. It replays the memory references recorded by the engine and
 * reports hit/miss statistics for a configurable cache (LRU replacement, write-allocate).
 */
class CacheTool(
    private val activity: AppCompatActivity,
    private val engine: MipsEngine
) : Tool {

    private var binding: ToolCacheBinding? = null
    private var lastRefCount = -1

    private val blockWords = intArrayOf(1, 2, 4, 8, 16)
    private val blockCounts = intArrayOf(8, 16, 32, 64)
    private val assocChoices = intArrayOf(1, 2, 4, 8)

    override val isLive: Boolean get() = true

    override fun onCreate(container: ViewGroup) {
        val b = ToolCacheBinding.inflate(LayoutInflater.from(activity), container, false)
        container.addView(b.root)
        binding = b

        b.cacheBlock.setSelection(2)
        b.cacheBlocks.setSelection(0)
        b.cacheAssoc.setSelection(1)

        val listener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = simulate()
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        b.cacheBlock.onItemSelectedListener = listener
        b.cacheBlocks.onItemSelectedListener = listener
        b.cacheAssoc.onItemSelectedListener = listener
        b.cacheRun.setOnClickListener { simulate() }

        simulate()
    }

    private data class Line(val tag: Int, var used: Long)

    private fun simulate() {
        val b = binding ?: return
        lastRefCount = engine.memoryRefs.size
        val refs = engine.memoryRefs
        if (refs.isEmpty()) {
            b.cacheStatus.text = activity.getString(R.string.cache_empty_short)
            b.cacheResult.text = activity.getString(R.string.cache_empty)
            return
        }

        val wordsPerBlock = blockWords.getOrElse(b.cacheBlock.selectedItemPosition) { 4 }
        val total = blockCounts.getOrElse(b.cacheBlocks.selectedItemPosition) { 8 }
        val assoc = assocChoices.getOrElse(b.cacheAssoc.selectedItemPosition) { 1 }.coerceAtMost(total)
        val sets = (total / assoc).coerceAtLeast(1)

        val cache = Array(sets) { ArrayList<Line>() }
        val setHits = IntArray(sets)
        val setMisses = IntArray(sets)
        val seenBlocks = HashSet<Int>()

        var hits = 0
        var misses = 0
        var compulsory = 0
        var reads = 0
        var writes = 0
        var tick = 0L

        refs.forEach { ref ->
            if (ref.write) writes++ else reads++
            val blockNumber = (ref.address / 4) / wordsPerBlock
            val index = ((blockNumber % sets) + sets) % sets
            val tag = blockNumber / sets
            val set = cache[index]
            tick++

            val hit = set.firstOrNull { it.tag == tag }
            if (hit != null) {
                hit.used = tick
                hits++
                setHits[index]++
            } else {
                misses++
                setMisses[index]++
                if (!seenBlocks.add(blockNumber)) {
                    // conflict/capacity miss, not compulsory
                } else {
                    compulsory++
                }
                if (set.size < assoc) {
                    set.add(Line(tag, tick))
                } else {
                    val victim = set.minByOrNull { it.used } ?: set.first()
                    set.remove(victim)
                    set.add(Line(tag, tick))
                }
            }
        }

        val accesses = refs.size
        val hitRate = if (accesses > 0) hits * 100.0 / accesses else 0.0
        val missRate = if (accesses > 0) misses * 100.0 / accesses else 0.0

        val sb = StringBuilder()
        sb.append("Cache: $sets sets × $assoc-way, ${wordsPerBlock * 4}-byte blocks\n")
        sb.append("Accesses: $accesses  (reads $reads, writes $writes)\n")
        sb.append(String.format(Locale.US, "Hits:     %d  (%.1f%%)\n", hits, hitRate))
        sb.append(String.format(Locale.US, "Misses:   %d  (%.1f%%)  compulsory %d · other %d\n", misses, missRate, compulsory, misses - compulsory))
        sb.append('\n')
        sb.append(String.format(Locale.US, "%-5s %6s %6s %8s%n", "Set", "Hits", "Misses", "Tags"))
        sb.append("-".repeat(34)).append('\n')
        for (i in 0 until sets) {
            val tags = cache[i].joinToString(",") { it.tag.toString() }.ifEmpty { "—" }
            sb.append(String.format(Locale.US, "%-5d %6d %6d %8s%n", i, setHits[i], setMisses[i], tags))
        }
        b.cacheResult.text = sb.toString()
        b.cacheStatus.text = activity.getString(R.string.cache_summary, hits, misses)
    }

    override fun refresh() {
        if (engine.memoryRefs.size != lastRefCount) simulate()
    }

    override fun onHidden() {
        binding = null
    }
}
