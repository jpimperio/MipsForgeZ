package com.example.marsandroid

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.Editable
import android.text.InputType
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.ScrollView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.example.marsandroid.databinding.ActivityMainBinding
import com.example.marsandroid.tools.ToolHost
import com.example.marsandroid.tools.ToolId
import com.example.marsandroid.ui.ActionSheet
import com.example.marsandroid.ui.OnboardingSheet
import com.example.marsandroid.ui.SupportSheet
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()
    private val prefs by lazy { getSharedPreferences(PREFS_NAME, MODE_PRIVATE) }
    private val uiHandler = Handler(Looper.getMainLooper())
    private lateinit var highlighter: MipsSyntaxHighlighter
    private lateinit var toolHost: ToolHost

    private var matchSpans = mutableListOf<BackgroundColorSpan>()
    private var matches = listOf<IntRange>()
    private var matchIndex = 0

    private var restoringText = false
    private var undoBaseline: TextSnapshot? = null
    private var prevText = ""
    private var prevSelStart = 0
    private var prevSelEnd = 0
    private val undoCommit = Runnable { commitUndo() }
    private val highlightTask = Runnable { binding.editor.text?.let { highlighter.highlight(it) } }

    private var runJob: Job? = null
    private var pendingCreate = PendingCreate.NONE
    private var promptBlink: ObjectAnimator? = null
    private var engineDialogShowing = false
    private var engineDialog: AlertDialog? = null
    private var followConsole = true

    private var prevRegs: List<Int> = emptyList()
    private var prevMem: Map<Int, Int> = emptyMap()

    private enum class StatusKind { IDLE, OK, RUNNING, HALTED, WAITING, ERROR }
    private enum class PendingCreate { NONE, SAVE_AS, DUMP_MEMORY }

    private val openDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) openDocument(uri)
        }

    private val createDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null) onDocumentCreated(uri)
            pendingCreate = PendingCreate.NONE
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        val savedTheme = prefs.getInt(KEY_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        if (AppCompatDelegate.getDefaultNightMode() != savedTheme) {
            AppCompatDelegate.setDefaultNightMode(savedTheme)
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        highlighter = MipsSyntaxHighlighter(this)
        toolHost = ToolHost(this, binding, viewModel.engine) { text -> loadSourceIntoEditor(text) }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    toolHost.isOpen -> toolHost.close()
                    viewModel.isDirty && !viewModel.running -> confirmDiscard {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        })

        WindowCompat.setDecorFitsSystemWindows(window, false)
        applyInsets()
        applySystemBarAppearance()

        setupTabs()
        setupEditor()
        setupFindBar()
        setupActions()
        applyEditorTypeface()
        bindState(savedInstanceState)
        applyDisplaySettings()
        applyPanelState()
        updateThemeIcon()
        updateRunButtons()
        maybeShowOnboarding(savedInstanceState)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SOURCE, binding.editor.text?.toString())
        outState.putIntegerArrayList(KEY_BREAKPOINTS, ArrayList(viewModel.breakpoints))
        outState.putString(KEY_STATUS, binding.statusText.text?.toString())
        outState.putInt(KEY_TAB, viewModel.panelIndex)
        outState.putInt(KEY_PENDING_CREATE, pendingCreate.ordinal)
        viewModel.documentUri?.let { outState.putString(KEY_DOC_URI, it.toString()) }
        outState.putString(KEY_DOC_NAME, viewModel.documentName)
        outState.putString(KEY_SAVED_TEXT, viewModel.savedText)
    }

    override fun onStop() {
        super.onStop()
        persistDraft()
    }

    override fun onDestroy() {
        super.onDestroy()
        runJob?.cancel()
        stopPromptBlink()
        viewModel.running = false
        viewModel.paused = false
        viewModel.stopRequested = false
        viewModel.awaitingInput = false
        engineDialog?.dismiss()
        engineDialog = null
        engineDialogShowing = false
    }

    private fun persistDraft() {
        prefs.edit()
            .putString(KEY_DRAFT_SOURCE, currentSource())
            .putString(KEY_DRAFT_NAME, viewModel.documentName)
            .apply()
    }

    private fun clearDraft() {
        prefs.edit().remove(KEY_DRAFT_SOURCE).remove(KEY_DRAFT_NAME).apply()
    }

    // region setup

    private fun applyInsets() {
        val start = binding.root.paddingLeft
        val end = binding.root.paddingRight
        val top = binding.root.paddingTop
        val bottom = binding.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.updatePadding(
                left = start,
                top = top + bars.top,
                right = end,
                bottom = bottom + maxOf(bars.bottom, ime.bottom)
            )
            insets
        }
    }

    private fun applySystemBarAppearance() {
        val night = isNightMode()
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
    }

    private fun setupTabs() {
        binding.tabs.removeAllTabs()
        binding.tabs.addTab(binding.tabs.newTab().setText(R.string.tab_console).setIcon(R.drawable.ic_console))
        binding.tabs.addTab(binding.tabs.newTab().setText(R.string.tab_registers).setIcon(R.drawable.ic_registers))
        binding.tabs.addTab(binding.tabs.newTab().setText(R.string.tab_memory).setIcon(R.drawable.ic_memory))
        binding.tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) = selectPanel(tab.position)
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })
    }

    private fun setupEditor() {
        binding.editor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                if (restoringText) return
                prevText = s?.toString() ?: ""
                prevSelStart = binding.editor.selectionStart.coerceAtLeast(0)
                prevSelEnd = binding.editor.selectionEnd.coerceAtLeast(0)
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(s: Editable?) {
                viewModel.source = s?.toString() ?: ""
                if (!restoringText) {
                    if (undoBaseline == null) {
                        undoBaseline = TextSnapshot(prevText, prevSelStart, prevSelEnd)
                    }
                    uiHandler.removeCallbacks(undoCommit)
                    uiHandler.postDelayed(undoCommit, 600)
                    updateDirty()
                }
                uiHandler.removeCallbacks(highlightTask)
                uiHandler.postDelayed(highlightTask, 120)
                if (binding.findBar.visibility == View.VISIBLE) runSearch()
            }
        })
        binding.editor.onGutterTap = { line -> toggleBreakpoint(line) }
        binding.editor.onSelectionChanged = { updateLineColumn() }
        binding.panelScroll.setOnScrollChangeListener { view, _, _, _, _ ->
            val scroll = view as ScrollView
            val child = scroll.getChildAt(0) ?: return@setOnScrollChangeListener
            val threshold = (24 * resources.displayMetrics.density).toInt()
            followConsole = scroll.scrollY + scroll.height >= child.bottom - threshold
        }
    }

    private fun setupFindBar() {
        binding.findField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                matchIndex = 0
                runSearch()
            }
        })
        binding.findNextButton.setOnClickListener { findNext(1) }
        binding.findPrevButton.setOnClickListener { findNext(-1) }
        binding.findCloseButton.setOnClickListener { hideFindBar() }
        binding.replaceOneButton.setOnClickListener { replaceCurrent() }
        binding.replaceAllButton.setOnClickListener { replaceAll() }
    }

    private fun setupActions() {
        binding.runButton.setOnClickListener { tapFeedback(it); go() }
        binding.stepButton.setOnClickListener { tapFeedback(it); doStep() }
        binding.assembleButton.setOnClickListener { tapFeedback(it); assemble() }
        binding.resetButton.setOnClickListener { tapFeedback(it); reset() }
        binding.pauseButton.setOnClickListener { tapFeedback(it); togglePause() }
        binding.stopButton.setOnClickListener { tapFeedback(it); stopRun() }
        binding.copyButton.setOnClickListener { tapFeedback(it); copyPanel() }
        binding.themeButton.setOnClickListener { tapFeedback(it); toggleTheme() }
        binding.menuButton.setOnClickListener { tapFeedback(it); showActionSheet() }
        binding.saveButton.setOnClickListener { tapFeedback(it); save() }
        binding.findButton.setOnClickListener { tapFeedback(it); showFindBar(false) }
        binding.panelExpandButton.setOnClickListener { tapFeedback(it); togglePanelExpanded() }
        binding.consoleSendButton.setOnClickListener { tapFeedback(it); submitConsoleInput() }
        binding.consoleInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                submitConsoleInput(); true
            } else {
                false
            }
        }
    }

    private fun applyEditorTypeface() {
        binding.editor.typeface = Typeface.MONOSPACE
        ResourcesCompat.getFont(
            this,
            R.font.jetbrains_mono,
            object : ResourcesCompat.FontCallback() {
                override fun onFontRetrieved(typeface: Typeface) {
                    binding.editor.typeface = typeface
                    binding.panelText.typeface = typeface
                }

                override fun onFontRetrievalFailed(reason: Int) {
                    binding.editor.typeface = Typeface.MONOSPACE
                    binding.panelText.typeface = Typeface.MONOSPACE
                }
            },
            uiHandler
        )
    }

    private fun bindState(savedInstanceState: Bundle?) {
        val restored = savedInstanceState?.getString(KEY_SOURCE)
        val source = restored
            ?: viewModel.source
            ?: prefs.getString(KEY_DRAFT_SOURCE, null)
            ?: SAMPLE
        restoringText = true
        binding.editor.setText(source)
        binding.editor.setSelection(binding.editor.text?.length ?: 0)
        restoringText = false
        uiHandler.postDelayed(highlightTask, 60)

        savedInstanceState?.getIntegerArrayList(KEY_BREAKPOINTS)?.let { viewModel.breakpoints.addAll(it) }
        savedInstanceState?.getString(KEY_DOC_URI)?.let { viewModel.documentUri = Uri.parse(it) }
        savedInstanceState?.getString(KEY_DOC_NAME)?.let { viewModel.documentName = it }
        if (restored == null && viewModel.source == null) {
            prefs.getString(KEY_DRAFT_NAME, null)?.let { viewModel.documentName = it }
        }
        viewModel.savedText = savedInstanceState?.getString(KEY_SAVED_TEXT) ?: viewModel.savedText
        pendingCreate = savedInstanceState?.getInt(KEY_PENDING_CREATE, PendingCreate.NONE.ordinal)
            ?.let { PendingCreate.values().getOrElse(it) { PendingCreate.NONE } } ?: PendingCreate.NONE
        updateDirty()
        updateLineColumn()

        val tab = savedInstanceState?.getInt(KEY_TAB) ?: viewModel.panelIndex
        binding.tabs.getTabAt(tab.coerceIn(0, 2))?.let { binding.tabs.selectTab(it) }

        val status = savedInstanceState?.getString(KEY_STATUS) ?: viewModel.statusText ?: getString(R.string.status_ready)
        setStatus(status, kindFor(status))

        viewModel.awaitingInput = viewModel.engine.awaitingInput
        binding.editor.setBreakpoints(viewModel.breakpoints)
        refreshPanel()
        if (viewModel.awaitingInput) showConsoleInput()
        if (viewModel.engine.awaitingDialog) uiHandler.post { showEngineDialogIfNeeded() }
    }

    private fun applyDisplaySettings() {
        val editorFont = prefs.getInt(KEY_EDITOR_FONT, DEFAULT_EDITOR_FONT).toFloat()
        val panelFont = prefs.getInt(KEY_PANEL_FONT, DEFAULT_PANEL_FONT).toFloat()
        binding.editor.setTextSize(TypedValue.COMPLEX_UNIT_SP, editorFont)
        binding.panelText.setTextSize(TypedValue.COMPLEX_UNIT_SP, panelFont)
        binding.editor.setLineNumbersVisible(prefs.getBoolean(KEY_LINE_NUMBERS, true))
    }

    // endregion

    // region panels and status

    private fun selectPanel(index: Int) {
        val safe = index.coerceIn(0, 2)
        viewModel.panelIndex = safe
        if (binding.tabs.selectedTabPosition != safe) {
            binding.tabs.getTabAt(safe)?.let { binding.tabs.selectTab(it) }
        }
        binding.panelTitle.setText(
            when (safe) {
                1 -> R.string.tab_registers
                2 -> R.string.tab_memory
                else -> R.string.tab_console
            }
        )
        refreshPanel()
        if (safe == 0) scrollConsoleToBottom(force = true) else binding.panelScroll.scrollTo(0, 0)
    }

    private fun refreshPanel() {
        when (viewModel.panelIndex) {
            1 -> renderRegisters()
            2 -> renderMemory()
            else -> renderConsole(viewModel.engine.output)
        }
        binding.consoleInputRow.visibility =
            if (viewModel.panelIndex == 0 && viewModel.awaitingInput) View.VISIBLE else View.GONE
    }

    private fun showEmptyState(messageRes: Int) {
        binding.panelText.text = ""
        binding.panelScroll.visibility = View.GONE
        binding.panelEmpty.visibility = View.VISIBLE
        binding.panelEmptyText.setText(messageRes)
    }

    private fun hideEmptyState() {
        binding.panelScroll.visibility = View.VISIBLE
        binding.panelEmpty.visibility = View.GONE
    }

    private fun renderConsole(output: String) {
        if (output.isBlank()) {
            showEmptyState(R.string.console_placeholder)
            return
        }
        hideEmptyState()
        val errorColor = ContextCompat.getColor(this, R.color.error)
        val warnColor = ContextCompat.getColor(this, R.color.warning)
        val normalColor = ContextCompat.getColor(this, R.color.code_text)
        val sb = SpannableStringBuilder()
        val lines = output.split('\n')
        lines.forEachIndexed { i, line ->
            val start = sb.length
            sb.append(line)
            val color = when {
                line.contains("Runtime error", ignoreCase = true) ||
                    line.contains("error", ignoreCase = true) -> errorColor
                line.contains("Waiting for", ignoreCase = true) -> warnColor
                else -> normalColor
            }
            if (color != normalColor && line.isNotEmpty()) {
                sb.setSpan(ForegroundColorSpan(color), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (i < lines.size - 1) sb.append('\n')
        }
        binding.panelText.text = sb
    }

    private fun renderRegisters() {
        val dump = viewModel.engine.registerPanelDump()
        val lines = dump.lines()
        val current = lines.map { parseRegisterValue(it) }
        val changed = prevRegs.isNotEmpty() && prevRegs.size == current.size
        hideEmptyState()
        val nameColor = ContextCompat.getColor(this, R.color.on_surface_variant)
        val valueColor = ContextCompat.getColor(this, R.color.code_text)
        val changedColor = ContextCompat.getColor(this, R.color.panel_changed)
        val sb = SpannableStringBuilder()
        lines.forEachIndexed { i, line ->
            val start = sb.length
            sb.append(line)
            val nameLength = line.trimStart().indexOf(' ').let { if (it < 0) line.length else it }
            sb.setSpan(ForegroundColorSpan(nameColor), start, start + nameLength, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (changed && current[i] != null && current[i] != prevRegs[i]) {
                sb.setSpan(ForegroundColorSpan(changedColor), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else {
                sb.setSpan(ForegroundColorSpan(valueColor), start + nameLength, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (i < lines.size - 1) sb.append('\n')
        }
        binding.panelText.text = sb
        prevRegs = current.map { it ?: 0 }
    }

    private fun renderMemory() {
        val dump = viewModel.engine.memoryDump()
        if (dump.startsWith("No memory")) {
            showEmptyState(R.string.memory_empty)
            return
        }
        val lines = dump.lines()
        val current = HashMap<Int, Int>()
        lines.forEach { line ->
            val parts = line.trim().split(Regex("\\s+"))
            val addr = parts.getOrNull(0)?.removePrefix("0x")?.toLongOrNull(16)?.toInt()
            val value = parts.getOrNull(1)?.toIntOrNull()
            if (addr != null && value != null) current[addr] = value
        }
        hideEmptyState()
        val addrColor = ContextCompat.getColor(this, R.color.on_surface_variant)
        val valueColor = ContextCompat.getColor(this, R.color.code_text)
        val changedColor = ContextCompat.getColor(this, R.color.panel_changed)
        val sb = SpannableStringBuilder()
        lines.forEachIndexed { i, line ->
            val start = sb.length
            sb.append(line)
            val parts = line.trim().split(Regex("\\s+"))
            val addr = parts.getOrNull(0)
            val addrLen = line.indexOf(addr ?: " ").coerceAtLeast(0) + (addr?.length ?: 0)
            sb.setSpan(ForegroundColorSpan(addrColor), start, start + addrLen, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val key = addr?.removePrefix("0x")?.toLongOrNull(16)?.toInt()
            val value = parts.getOrNull(1)?.toIntOrNull()
            val differs = key != null && value != null && prevMem.isNotEmpty() && prevMem[key] != null && prevMem[key] != value
            val color = if (differs) changedColor else valueColor
            sb.setSpan(ForegroundColorSpan(color), start + addrLen, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (i < lines.size - 1) sb.append('\n')
        }
        binding.panelText.text = sb
        prevMem = current
    }

    private fun parseRegisterValue(line: String): Int? {
        val parts = line.trim().split(Regex("\\s+"))
        return parts.getOrNull(2)?.trim('(', ')')?.toIntOrNull()
    }

    private fun setStatus(message: String, kind: StatusKind) {
        viewModel.statusText = message
        binding.statusText.text = message
        binding.statusDot.backgroundTintList = ColorStateList.valueOf(statusColor(kind))
    }

    private fun statusColor(kind: StatusKind): Int = when (kind) {
        StatusKind.OK, StatusKind.HALTED -> ContextCompat.getColor(this, R.color.success)
        StatusKind.ERROR -> ContextCompat.getColor(this, R.color.error)
        StatusKind.WAITING -> ContextCompat.getColor(this, R.color.warning)
        StatusKind.RUNNING -> ContextCompat.getColor(this, R.color.info)
        StatusKind.IDLE -> ContextCompat.getColor(this, R.color.brand_secondary)
    }

    private fun kindFor(status: String): StatusKind = when {
        status.startsWith("Running") -> StatusKind.RUNNING
        status.startsWith("Waiting") -> StatusKind.WAITING
        status.startsWith("Runtime error") ||
            status.contains("not implemented", ignoreCase = true) ||
            status.contains("error", ignoreCase = true) -> StatusKind.ERROR
        status.startsWith("Program halted") || status.startsWith("Program finished") -> StatusKind.HALTED
        status.startsWith("Breakpoint") || status.startsWith("Paused") || status.startsWith("Stepped back") ||
            status.startsWith("Stopped") -> StatusKind.IDLE
        status.startsWith("Assembled") || status.startsWith("Executed") -> StatusKind.OK
        else -> StatusKind.IDLE
    }

    // endregion

    // region execution

    private fun assemble(): Boolean {
        engineDialog?.dismiss()
        engineDialog = null
        engineDialogShowing = false
        val result = viewModel.engine.assemble(currentSource())
        viewModel.assembledSource = currentSource()
        binding.editor.setActiveLine(viewModel.engine.currentLine())
        viewModel.awaitingInput = false
        hideConsoleInput()
        prevRegs = emptyList()
        prevMem = emptyMap()
        refreshPanel()
        setStatus(result.status, kindFor(result.status))
        selectPanel(0)
        toolHost.refresh()
        return viewModel.engine.instructions.isNotEmpty()
    }

    private fun reset() {
        assemble()
        viewModel.engine.clearHistory()
        updateRunButtons()
    }

    private fun ensureAssembled(): Boolean {
        val source = currentSource()
        if (prefs.getBoolean(KEY_AUTO_ASSEMBLE, true) && viewModel.assembledSource != source) {
            assemble()
        }
        if (viewModel.engine.instructions.isEmpty()) {
            setStatus(getString(R.string.status_assembled_first), StatusKind.ERROR)
            return false
        }
        return true
    }

    private fun doStep() {
        if (viewModel.running) return
        if (!ensureAssembled()) return
        viewModel.lastWasStep = true
        val result = viewModel.engine.step()
        viewModel.awaitingInput = viewModel.engine.awaitingInput
        binding.editor.setActiveLine(viewModel.engine.currentLine())
        setStatus(result.status, kindFor(result.status))
        toolHost.refresh()
        selectPanel(0)
        if (viewModel.awaitingInput) showConsoleInput()
        if (viewModel.engine.awaitingDialog) showEngineDialogIfNeeded()
    }

    private fun stepBack() {
        if (viewModel.running) return
        val result = viewModel.engine.stepBack()
        viewModel.awaitingInput = viewModel.engine.awaitingInput
        binding.editor.setActiveLine(viewModel.engine.currentLine())
        refreshPanel()
        setStatus(result.status, kindFor(result.status))
        toolHost.refresh()
        selectPanel(0)
    }

    private fun go() {
        if (viewModel.running) {
            if (viewModel.paused) togglePause()
            return
        }
        if (!ensureAssembled()) return
        viewModel.lastWasStep = false
        startRun()
    }

    private fun startRun() {
        val engine = viewModel.engine
        viewModel.running = true
        viewModel.paused = false
        viewModel.stopRequested = false
        updateRunButtons()
        setStatus(getString(R.string.status_running), StatusKind.RUNNING)
        val maxSteps = prefs.getInt(KEY_MAX_STEPS, DEFAULT_MAX_STEPS)
        val stepDelay = prefs.getInt(KEY_STEP_DELAY, 0).toLong()

        runJob = lifecycleScope.launch {
            var count = 0
            var lastPublish = 0L
            var finalStatus: String
            while (true) {
                if (viewModel.stopRequested) {
                    finalStatus = getString(R.string.status_stopped)
                    break
                }
                if (viewModel.paused) {
                    delay(60)
                    continue
                }
                if (engine.halted || engine.pc !in engine.instructions.indices) {
                    finalStatus = if (engine.halted) "Program halted." else "Program finished."
                    break
                }
                val line = engine.instructions.getOrNull(engine.pc)?.line ?: -1
                if (count > 0 && line in viewModel.breakpoints) {
                    finalStatus = "Breakpoint at line $line."
                    break
                }
                val result = withContext(Dispatchers.Default) { engine.step() }
                count++
                if (result.status.startsWith("Runtime error") ||
                    result.status.startsWith("Waiting for console input") ||
                    result.status.startsWith("Waiting for dialog")
                ) {
                    finalStatus = result.status
                    break
                }
                if (count >= maxSteps) {
                    finalStatus = "Paused after $maxSteps instructions (safety limit)."
                    break
                }
                val now = System.currentTimeMillis()
                if (now - lastPublish > 50) {
                    lastPublish = now
                    publishRunState(engine.output, engine.currentLine())
                }
                if (stepDelay > 0) delay(stepDelay)
            }
            withContext(Dispatchers.Main) { finishRun(finalStatus) }
        }
    }

    private fun publishRunState(output: String, line: Int) {
        if (viewModel.panelIndex == 0) {
            renderConsole(output)
            scrollConsoleToBottom()
        }
        binding.editor.setActiveLine(line)
        toolHost.refresh()
    }

    private fun finishRun(status: String) {
        viewModel.running = false
        viewModel.paused = false
        runJob = null
        val engine = viewModel.engine
        viewModel.awaitingInput = engine.awaitingInput
        binding.editor.setActiveLine(engine.currentLine())
        refreshPanel()
        setStatus(status, kindFor(status))
        updateRunButtons()
        if (viewModel.awaitingInput) showConsoleInput()
        if (viewModel.engine.awaitingDialog) showEngineDialogIfNeeded()
        toolHost.refresh()
    }

    private fun togglePause() {
        if (!viewModel.running) return
        viewModel.paused = !viewModel.paused
        binding.pauseButton.text = if (viewModel.paused) getString(R.string.action_go) else getString(R.string.action_pause)
        setStatus(
            if (viewModel.paused) getString(R.string.status_paused, viewModel.engine.currentLine())
            else getString(R.string.status_running),
            StatusKind.RUNNING
        )
    }

    private fun stopRun() {
        if (!viewModel.running) return
        viewModel.stopRequested = true
        viewModel.paused = false
    }

    private fun updateRunButtons() {
        val running = viewModel.running
        binding.runButton.visibility = if (running) View.GONE else View.VISIBLE
        binding.stepButton.visibility = if (running) View.GONE else View.VISIBLE
        binding.assembleButton.visibility = if (running) View.GONE else View.VISIBLE
        binding.resetButton.visibility = if (running) View.GONE else View.VISIBLE
        binding.pauseButton.visibility = if (running) View.VISIBLE else View.GONE
        binding.stopButton.visibility = if (running) View.VISIBLE else View.GONE
        binding.pauseButton.text =
            if (viewModel.paused) getString(R.string.action_go) else getString(R.string.action_pause)
    }

    // endregion

    // region console input

    private fun showConsoleInput() {
        binding.consoleInputRow.visibility = View.VISIBLE
        val expectsInteger = viewModel.engine.regs.getOrNull(2) == 5
        val expectsNumber = expectsInteger || viewModel.engine.regs.getOrNull(2) in 6..7
        binding.consoleInput.inputType = when {
            expectsInteger -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            expectsNumber -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL
            else -> InputType.TYPE_CLASS_TEXT
        }
        binding.consoleInput.imeOptions = EditorInfo.IME_ACTION_SEND
        binding.consoleInput.setText("")
        binding.consoleInput.requestFocus()
        startPromptBlink()
        binding.consoleInput.post {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.consoleInput, InputMethodManager.SHOW_IMPLICIT)
            scrollConsoleToBottom(force = true)
        }
    }

    private fun hideConsoleInput() {
        binding.consoleInputRow.visibility = View.GONE
        stopPromptBlink()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.consoleInput.windowToken, 0)
    }

    private fun startPromptBlink() {
        stopPromptBlink()
        promptBlink = ObjectAnimator.ofFloat(binding.consolePrompt, View.ALPHA, 1f, 0.25f).apply {
            duration = 650
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }
    }

    private fun stopPromptBlink() {
        promptBlink?.cancel()
        promptBlink = null
        binding.consolePrompt.alpha = 1f
    }

    private fun submitConsoleInput() {
        val raw = binding.consoleInput.text?.toString().orEmpty()
        val service = viewModel.engine.regs.getOrNull(2)
        val invalid = when (service) {
            5 -> raw.trim().toIntOrNull() == null
            6, 7 -> raw.trim().toDoubleOrNull() == null
            else -> false
        }
        if (invalid) {
            setStatus(getString(R.string.status_input_invalid), StatusKind.ERROR)
            binding.consoleInput.requestFocus()
            return
        }
        val value = if (service == 5) raw.trim() else raw
        viewModel.engine.appendOutput(value + "\n")
        viewModel.engine.setInput(value)
        viewModel.awaitingInput = false
        binding.consoleInput.setText("")
        hideConsoleInput()
        scrollConsoleToBottom(force = true)
        if (viewModel.lastWasStep) doStep() else go()
    }

    // endregion

    // region engine dialogs

    private fun showEngineDialogIfNeeded() {
        val request = viewModel.engine.pendingDialog ?: return
        if (engineDialogShowing || isFinishing || isDestroyed) return
        engineDialogShowing = true
        val dialog = when (request.kind) {
            MipsEngine.DialogKind.MESSAGE -> buildMessageDialog(request)
            MipsEngine.DialogKind.CONFIRM -> buildConfirmDialog(request)
            MipsEngine.DialogKind.INPUT_INT,
            MipsEngine.DialogKind.INPUT_FLOAT,
            MipsEngine.DialogKind.INPUT_DOUBLE,
            MipsEngine.DialogKind.INPUT_STRING -> buildInputDialog(request)
        }
        engineDialog = dialog
        dialog.setOnDismissListener {
            engineDialogShowing = false
            if (engineDialog === dialog) engineDialog = null
        }
        try {
            dialog.show()
        } catch (e: WindowManager.BadTokenException) {
            engineDialogShowing = false
            engineDialog = null
        }
    }

    private fun dialogTitle(type: Int): Int = when (type) {
        0 -> R.string.dialog_error
        2 -> R.string.dialog_warning
        3 -> R.string.dialog_question
        1 -> R.string.dialog_information
        else -> R.string.dialog_message
    }

    private fun buildMessageDialog(request: MipsEngine.DialogRequest): AlertDialog =
        MaterialAlertDialogBuilder(this)
            .setTitle(dialogTitle(request.messageType))
            .setMessage(request.message)
            .setPositiveButton(android.R.string.ok) { _, _ -> finishDialog(MipsEngine.DialogResult()) }
            .setCancelable(false)
            .create()

    private fun buildConfirmDialog(request: MipsEngine.DialogRequest): AlertDialog =
        MaterialAlertDialogBuilder(this)
            .setTitle(dialogTitle(request.messageType))
            .setMessage(request.message)
            .setPositiveButton(R.string.dialog_yes) { _, _ -> finishDialog(MipsEngine.DialogResult(choice = 0)) }
            .setNeutralButton(R.string.dialog_no) { _, _ -> finishDialog(MipsEngine.DialogResult(choice = 1)) }
            .setNegativeButton(R.string.dialog_cancel) { _, _ -> finishDialog(MipsEngine.DialogResult(choice = 2)) }
            .setCancelable(false)
            .create()

    private fun buildInputDialog(request: MipsEngine.DialogRequest): AlertDialog {
        val view = layoutInflater.inflate(R.layout.dialog_input, null)
        val input = view.findViewById<EditText>(R.id.dialogInput)
        val inputLayout = view.findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.dialogInputLayout)
        inputLayout.hint = request.message.ifBlank { getString(R.string.dialog_input_hint) }
        input.inputType = when (request.kind) {
            MipsEngine.DialogKind.INPUT_INT ->
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            MipsEngine.DialogKind.INPUT_FLOAT,
            MipsEngine.DialogKind.INPUT_DOUBLE ->
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL
            else -> InputType.TYPE_CLASS_TEXT
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (request.kind == MipsEngine.DialogKind.INPUT_STRING) R.string.dialog_information else dialogTitle(request.messageType))
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(R.string.dialog_cancel, null)
            .setCancelable(false)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val raw = input.text?.toString().orEmpty()
                val result = if (raw.isEmpty()) {
                    MipsEngine.DialogResult(status = -3)
                } else {
                    parseInput(request.kind, raw)
                }
                if (result == null) {
                    inputLayout.error = getString(R.string.dialog_input_invalid)
                } else {
                    finishDialog(result)
                }
            }
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                finishDialog(MipsEngine.DialogResult(status = -2))
            }
            input.requestFocus()
        }
        return dialog
    }

    private fun parseInput(kind: MipsEngine.DialogKind, raw: String): MipsEngine.DialogResult? = when (kind) {
        MipsEngine.DialogKind.INPUT_INT -> raw.trim().toIntOrNull()?.let { MipsEngine.DialogResult(status = 0, intValue = it) }
        MipsEngine.DialogKind.INPUT_FLOAT -> raw.trim().toFloatOrNull()?.let { MipsEngine.DialogResult(status = 0, floatValue = it) }
        MipsEngine.DialogKind.INPUT_DOUBLE -> raw.trim().toDoubleOrNull()?.let { MipsEngine.DialogResult(status = 0, doubleValue = it) }
        MipsEngine.DialogKind.INPUT_STRING -> MipsEngine.DialogResult(status = 0, stringValue = raw)
        else -> MipsEngine.DialogResult(status = 0)
    }

    private fun finishDialog(result: MipsEngine.DialogResult) {
        engineDialogShowing = false
        viewModel.engine.setDialogResult(result)
        engineDialog?.dismiss()
        engineDialog = null
        if (!isFinishing && !isDestroyed) {
            if (viewModel.lastWasStep) doStep() else go()
        }
    }

    // endregion

    private fun scrollConsoleToBottom(force: Boolean = false) {
        if (!force && !followConsole) return
        binding.panelScroll.post {
            binding.panelScroll.fullScroll(View.FOCUS_DOWN)
            followConsole = true
        }
    }

    // region undo

    private fun commitUndo() {
        undoBaseline?.let { viewModel.pushUndo(it) }
        undoBaseline = null
    }

    private fun undo() {
        commitUndo()
        val current = TextSnapshot(currentSource(), binding.editor.selectionStart.coerceAtLeast(0), binding.editor.selectionEnd.coerceAtLeast(0))
        val previous = viewModel.undo(current) ?: return
        applySnapshot(previous)
    }

    private fun redo() {
        val current = TextSnapshot(currentSource(), binding.editor.selectionStart.coerceAtLeast(0), binding.editor.selectionEnd.coerceAtLeast(0))
        val next = viewModel.redo(current) ?: return
        applySnapshot(next)
    }

    private fun applySnapshot(snapshot: TextSnapshot) {
        restoringText = true
        binding.editor.setText(snapshot.text)
        val start = snapshot.selStart.coerceIn(0, snapshot.text.length)
        val end = snapshot.selEnd.coerceIn(start, snapshot.text.length)
        binding.editor.setSelection(start, end)
        restoringText = false
        viewModel.source = snapshot.text
        updateDirty()
        binding.editor.setActiveLine(0)
        uiHandler.postDelayed(highlightTask, 60)
    }

    private fun updateDirty() {
        viewModel.isDirty = currentSource() != (viewModel.savedText ?: "")
        updateDocumentBar()
    }

    private fun updateDocumentBar() {
        binding.documentName.text = viewModel.documentName
        binding.documentDirty.visibility = if (viewModel.isDirty) View.VISIBLE else View.GONE
    }

    private fun updateLineColumn() {
        val text = binding.editor.text
        val offset = binding.editor.selectionStart.coerceIn(0, text?.length ?: 0)
        var line = 1
        var lineStart = 0
        if (text != null) {
            for (i in 0 until offset) {
                if (text[i] == '\n') {
                    line++
                    lineStart = i + 1
                }
            }
        }
        binding.lineColumn.text = getString(R.string.line_column, line, offset - lineStart + 1)
    }

    private fun applyPanelState() {
        val expanded = prefs.getBoolean(KEY_PANEL_EXPANDED, false)
        setPanelExpanded(expanded)
        binding.panelExpandButton.setIconResource(
            if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more
        )
        binding.panelExpandButton.contentDescription =
            getString(if (expanded) R.string.action_collapse_panel else R.string.action_expand_panel)
    }

    private fun togglePanelExpanded() {
        val expanded = !prefs.getBoolean(KEY_PANEL_EXPANDED, false)
        prefs.edit().putBoolean(KEY_PANEL_EXPANDED, expanded).apply()
        setPanelExpanded(expanded)
        binding.panelExpandButton.setIconResource(
            if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more
        )
        binding.panelExpandButton.contentDescription =
            getString(if (expanded) R.string.action_collapse_panel else R.string.action_expand_panel)
    }

    private fun setPanelExpanded(expanded: Boolean) {
        val editorParams = binding.editorCard.layoutParams as LinearLayout.LayoutParams
        val panelParams = binding.panelCard.layoutParams as LinearLayout.LayoutParams
        editorParams.weight = if (expanded) 0.7f else 2f
        panelParams.weight = if (expanded) 2.3f else 1.4f
        binding.editorCard.layoutParams = editorParams
        binding.panelCard.layoutParams = panelParams
    }

    private fun maybeShowOnboarding(savedInstanceState: Bundle?) {
        if (savedInstanceState != null || prefs.getBoolean(KEY_ONBOARDING_SEEN, false)) return
        prefs.edit().putBoolean(KEY_ONBOARDING_SEEN, true).apply()
        uiHandler.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            OnboardingSheet.show(
                this,
                onSample = { loadSampleProgram() },
                onEmpty = { confirmDiscard { newDocument() } },
                onTools = { toolHost.open(ToolId.INTRO) }
            )
        }, 350)
    }

    private fun tapFeedback(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun loadSampleProgram() {
        restoringText = true
        binding.editor.setText(SAMPLE)
        binding.editor.setSelection(0)
        restoringText = false
        viewModel.source = SAMPLE
        viewModel.savedText = SAMPLE
        viewModel.documentUri = null
        viewModel.documentName = getString(R.string.untitled)
        viewModel.breakpoints.clear()
        binding.editor.setBreakpoints(viewModel.breakpoints)
        updateDirty()
        updateLineColumn()
        uiHandler.postDelayed(highlightTask, 60)
        setStatus(getString(R.string.status_ready), StatusKind.IDLE)
    }

    // endregion

    // region find and replace

    private fun showFindBar(withReplace: Boolean) {
        binding.findBar.visibility = View.VISIBLE
        binding.findBar.alpha = 0f
        binding.findBar.animate().alpha(1f).setDuration(160).start()
        binding.replaceRow.visibility = if (withReplace) View.VISIBLE else View.GONE
        binding.findField.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(binding.findField, InputMethodManager.SHOW_IMPLICIT)
        runSearch()
    }

    private fun hideFindBar() {
        binding.findBar.visibility = View.GONE
        clearMatchSpans()
        matches = emptyList()
        matchIndex = 0
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.findField.windowToken, 0)
    }

    private fun clearMatchSpans() {
        val text = binding.editor.text ?: return
        matchSpans.forEach { text.removeSpan(it) }
        matchSpans.clear()
    }

    private fun runSearch() {
        clearMatchSpans()
        val query = binding.findField.text?.toString().orEmpty()
        val content = currentSource()
        matches = if (query.isEmpty()) {
            emptyList()
        } else {
            val result = mutableListOf<IntRange>()
            var index = content.indexOf(query, 0, ignoreCase = true)
            while (index >= 0) {
                result.add(index until (index + query.length))
                index = content.indexOf(query, index + query.length, ignoreCase = true)
            }
            result
        }
        if (matchIndex >= matches.size) matchIndex = 0
        applyMatchSpans()
        updateFindCount()
    }

    private fun applyMatchSpans() {
        val text = binding.editor.text ?: return
        val base = ContextCompat.getColor(this, R.color.find_match)
        val current = ContextCompat.getColor(this, R.color.find_current)
        matches.forEachIndexed { i, range ->
            val span = BackgroundColorSpan(if (i == matchIndex) current else base)
            text.setSpan(span, range.first, range.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            matchSpans.add(span)
        }
        if (matches.isNotEmpty()) binding.editor.scrollToOffset(matches[matchIndex].first)
    }

    private fun updateFindCount() {
        binding.findCount.text =
            if (matches.isEmpty()) getString(R.string.find_no_matches) else "${matchIndex + 1}/${matches.size}"
    }

    private fun findNext(direction: Int) {
        if (matches.isEmpty()) return
        matchIndex = (matchIndex + direction + matches.size) % matches.size
        applyMatchSpans()
        updateFindCount()
    }

    private fun replaceCurrent() {
        if (matches.isEmpty()) return
        val range = matches[matchIndex.coerceIn(0, matches.size - 1)]
        val replacement = binding.replaceField.text?.toString().orEmpty()
        viewModel.pushUndo(
            TextSnapshot(currentSource(), binding.editor.selectionStart.coerceAtLeast(0), binding.editor.selectionEnd.coerceAtLeast(0))
        )
        restoringText = true
        binding.editor.text?.replace(range.first, range.last + 1, replacement)
        restoringText = false
        viewModel.source = currentSource()
        updateDirty()
        runSearch()
    }

    private fun replaceAll() {
        clearMatchSpans()
        val query = binding.findField.text?.toString().orEmpty()
        if (query.isEmpty()) return
        val replacement = binding.replaceField.text?.toString().orEmpty()
        var content = currentSource()
        val builder = StringBuilder()
        var index = 0
        var found = content.indexOf(query, index, ignoreCase = true)
        while (found >= 0) {
            builder.append(content, index, found)
            builder.append(replacement)
            index = found + query.length
            found = content.indexOf(query, index, ignoreCase = true)
        }
        builder.append(content, index, content.length)
        content = builder.toString()
        viewModel.pushUndo(
            TextSnapshot(currentSource(), binding.editor.selectionStart.coerceAtLeast(0), binding.editor.selectionEnd.coerceAtLeast(0))
        )
        restoringText = true
        binding.editor.setText(content)
        binding.editor.setSelection(content.length)
        restoringText = false
        viewModel.source = content
        updateDirty()
        uiHandler.postDelayed(highlightTask, 60)
        runSearch()
    }

    // endregion

    // region menu

    private fun showActionSheet() {
        ActionSheet.show(this, ::actionEnabled) { id -> onMenuItem(id) }
    }

    private fun actionEnabled(id: Int): Boolean {
        val isHelp = id == R.id.help_basic || id == R.id.help_pseudo || id == R.id.help_directives ||
            id == R.id.help_syscalls || id == R.id.help_exceptions || id == R.id.help_macros
        val opensTool = ToolId.fromMenuId(id) != null || isHelp ||
            id == R.id.action_about || id == R.id.action_support
        if (viewModel.running && !opensTool &&
            id != R.id.action_pause && id != R.id.action_stop && id != R.id.action_go
        ) {
            return false
        }
        val hasSelection = binding.editor.selectionStart != binding.editor.selectionEnd
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return when (id) {
            R.id.action_undo -> viewModel.canUndo || undoBaseline != null
            R.id.action_redo -> viewModel.canRedo
            R.id.action_cut, R.id.action_copy -> hasSelection
            R.id.action_paste -> clipboard.hasPrimaryClip()
            R.id.action_go -> !viewModel.running || viewModel.paused
            R.id.action_step -> !viewModel.running
            R.id.action_backstep -> !viewModel.running && viewModel.engine.canStepBack
            R.id.action_pause -> viewModel.running && !viewModel.paused
            R.id.action_stop -> viewModel.running
            else -> true
        }
    }

    private fun onMenuItem(id: Int): Boolean {
        val isHelp = id == R.id.help_basic || id == R.id.help_pseudo || id == R.id.help_directives ||
            id == R.id.help_syscalls || id == R.id.help_exceptions || id == R.id.help_macros
        val opensTool = ToolId.fromMenuId(id) != null || isHelp ||
            id == R.id.action_about || id == R.id.action_support
        if (viewModel.running && !opensTool &&
            id != R.id.action_pause && id != R.id.action_stop && id != R.id.action_go
        ) {
            return true
        }
        ToolId.fromMenuId(id)?.let { toolHost.open(it); return true }
        if (isHelp) {
            toolHost.openHelp(id)
            return true
        }
        when (id) {
            R.id.action_new -> confirmDiscard { newDocument() }
            R.id.action_open -> confirmDiscard {
                openDocumentLauncher.launch(
                    arrayOf(
                        "text/plain",
                        "text/x-asm",
                        "application/x-asm",
                        "application/octet-stream",
                        "*/*"
                    )
                )
            }
            R.id.action_close -> confirmDiscard { closeDocument() }
            R.id.action_save -> save()
            R.id.action_save_as -> saveAs()
            R.id.action_save_all -> save()
            R.id.action_dump_memory -> dumpMemory()
            R.id.action_print_source -> printText(currentSource(), R.string.print_job_source)
            R.id.action_print_output -> printText(viewModel.engine.output, R.string.print_job_output)
            R.id.action_undo -> undo()
            R.id.action_redo -> redo()
            R.id.action_cut -> binding.editor.onTextContextMenuItem(android.R.id.cut)
            R.id.action_copy -> binding.editor.onTextContextMenuItem(android.R.id.copy)
            R.id.action_paste -> binding.editor.onTextContextMenuItem(android.R.id.paste)
            R.id.action_select_all -> binding.editor.onTextContextMenuItem(android.R.id.selectAll)
            R.id.action_find -> showFindBar(false)
            R.id.action_replace -> showFindBar(true)
            R.id.action_assemble -> assemble()
            R.id.action_go -> go()
            R.id.action_step -> doStep()
            R.id.action_backstep -> stepBack()
            R.id.action_pause -> togglePause()
            R.id.action_stop -> stopRun()
            R.id.action_reset -> reset()
            R.id.action_clear_breakpoints -> clearBreakpoints()
            R.id.action_toggle_breakpoints -> toggleAllBreakpoints()
            R.id.action_settings -> showSettings()
            R.id.action_about -> toolHost.openAbout()
            R.id.action_support -> SupportSheet.show(this)
            else -> return false
        }
        return true
    }

    // endregion

    // region documents

    private fun confirmDiscard(action: () -> Unit) {
        if (!viewModel.isDirty) {
            action()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_discard_title)
            .setMessage(R.string.dialog_discard_message)
            .setPositiveButton(R.string.dialog_discard_confirm) { _, _ -> action() }
            .setNegativeButton(R.string.dialog_discard_cancel, null)
            .show()
    }

    private fun newDocument() {
        restoringText = true
        binding.editor.setText("")
        restoringText = false
        viewModel.documentUri = null
        viewModel.documentName = getString(R.string.untitled)
        viewModel.savedText = ""
        viewModel.assembledSource = null
        viewModel.breakpoints.clear()
        viewModel.clearHistory()
        viewModel.engine.clearHistory()
        binding.editor.setBreakpoints(viewModel.breakpoints)
        assemble()
        updateDirty()
    }

    private fun closeDocument() {
        restoringText = true
        binding.editor.setText("")
        restoringText = false
        viewModel.documentUri = null
        viewModel.documentName = getString(R.string.untitled)
        viewModel.savedText = ""
        viewModel.source = ""
        viewModel.assembledSource = null
        viewModel.breakpoints.clear()
        viewModel.clearHistory()
        viewModel.engine.clearHistory()
        viewModel.engine.assemble("")
        binding.editor.setBreakpoints(viewModel.breakpoints)
        binding.editor.setActiveLine(0)
        clearDraft()
        updateDirty()
        refreshPanel()
        setStatus(getString(R.string.status_ready), StatusKind.IDLE)
    }

    private fun openDocument(uri: Uri) {
        val text = readText(uri) ?: run {
            snackbar(R.string.file_open_failed)
            return
        }
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // read-only access is fine
        }
        restoringText = true
        binding.editor.setText(text)
        binding.editor.setSelection(text.length)
        restoringText = false
        uiHandler.postDelayed(highlightTask, 60)
        viewModel.source = text
        viewModel.documentUri = uri
        viewModel.documentName = uri.lastPathSegment?.substringAfterLast('/') ?: getString(R.string.untitled)
        viewModel.savedText = text
        viewModel.assembledSource = null
        viewModel.breakpoints.clear()
        viewModel.clearHistory()
        viewModel.engine.clearHistory()
        binding.editor.setActiveLine(0)
        binding.editor.setBreakpoints(viewModel.breakpoints)
        updateDirty()
        setStatus(getString(R.string.file_opened, viewModel.documentName), StatusKind.IDLE)
    }

    private fun save() {
        val uri = viewModel.documentUri
        if (uri == null) {
            saveAs()
            return
        }
        val text = currentSource()
        if (writeText(uri, text)) {
            viewModel.savedText = text
            updateDirty()
            snackbar(getString(R.string.file_saved, viewModel.documentName))
        } else {
            snackbar(R.string.file_save_failed)
            viewModel.documentUri = null
            saveAs()
        }
    }

    private fun saveAs() {
        pendingCreate = PendingCreate.SAVE_AS
        createDocumentLauncher.launch(viewModel.documentName)
    }

    private fun onDocumentCreated(uri: Uri) {
        when (pendingCreate) {
            PendingCreate.SAVE_AS -> {
                val text = currentSource()
                if (writeText(uri, text)) {
                    viewModel.documentUri = uri
                    viewModel.documentName = uri.lastPathSegment?.substringAfterLast('/') ?: getString(R.string.untitled)
                    viewModel.savedText = text
                    updateDirty()
                    snackbar(getString(R.string.file_saved, viewModel.documentName))
                } else {
                    snackbar(R.string.file_save_failed)
                }
            }
            PendingCreate.DUMP_MEMORY -> {
                if (!writeText(uri, memoryDumpText())) snackbar(R.string.file_save_failed)
            }
            PendingCreate.NONE -> Unit
        }
    }

    private fun dumpMemory() {
        selectPanel(2)
        refreshPanel()
        snackbar(R.string.memory_dump_ready)
        pendingCreate = PendingCreate.DUMP_MEMORY
        createDocumentLauncher.launch("memory.dump.txt")
    }

    private fun memoryDumpText(): String = buildString {
        appendLine(getString(R.string.app_name) + " memory dump")
        appendLine()
        appendLine(viewModel.engine.memoryDump())
    }

    private fun readText(uri: Uri): String? = try {
        contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    } catch (e: Exception) {
        null
    }

    private fun writeText(uri: Uri, text: String): Boolean = try {
        val stream = contentResolver.openOutputStream(uri, "wt") ?: return false
        stream.bufferedWriter().use { it.write(text) }
        true
    } catch (e: Exception) {
        false
    }

    // endregion

    // region breakpoints

    private fun toggleBreakpoint(line: Int) {
        if (line < 1) return
        binding.editor.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        if (!viewModel.breakpoints.add(line)) viewModel.breakpoints.remove(line)
        binding.editor.setBreakpoints(viewModel.breakpoints)
        setStatus(breakpointStatus(), StatusKind.IDLE)
    }

    private fun clearBreakpoints() {
        viewModel.breakpoints.clear()
        binding.editor.setBreakpoints(viewModel.breakpoints)
        setStatus(getString(R.string.status_breakpoints_none), StatusKind.IDLE)
    }

    private fun toggleAllBreakpoints() {
        val lines = viewModel.engine.instructions.map { it.line }.toSet()
        if (lines.isEmpty()) return
        if (viewModel.breakpoints.containsAll(lines)) {
            viewModel.breakpoints.removeAll(lines)
        } else {
            viewModel.breakpoints.addAll(lines)
        }
        binding.editor.setBreakpoints(viewModel.breakpoints)
        setStatus(breakpointStatus(), StatusKind.IDLE)
    }

    private fun breakpointStatus(): String =
        if (viewModel.breakpoints.isEmpty()) {
            getString(R.string.status_breakpoints_none)
        } else {
            getString(R.string.status_breakpoints, viewModel.breakpoints.sorted().joinToString(", "))
        }

    // endregion

    // region print, settings, theme

    private fun printText(text: String, jobNameRes: Int) {
        if (text.isBlank()) {
            snackbar(R.string.nothing_to_print)
            return
        }
        val printManager = getSystemService(Context.PRINT_SERVICE) as PrintManager
        val jobName = getString(jobNameRes)
        printManager.print(jobName, TextPrintAdapter(this, jobName, text.lines()), PrintAttributes.Builder().build())
    }

    private fun showSettings() {
        val view = layoutInflater.inflate(R.layout.dialog_settings, null)
        val themeGroup = view.findViewById<RadioGroup>(R.id.themeGroup)
        val editorSlider = view.findViewById<Slider>(R.id.editorFontSlider)
        val panelSlider = view.findViewById<Slider>(R.id.panelFontSlider)
        val lineNumbersSwitch = view.findViewById<MaterialSwitch>(R.id.lineNumbersSwitch)
        val autoAssembleSwitch = view.findViewById<MaterialSwitch>(R.id.autoAssembleSwitch)
        val delaySlider = view.findViewById<Slider>(R.id.stepDelaySlider)
        val maxStepsField = view.findViewById<EditText>(R.id.maxStepsField)
        val editorLabel = view.findViewById<android.widget.TextView>(R.id.editorFontLabel)
        val panelLabel = view.findViewById<android.widget.TextView>(R.id.panelFontLabel)
        val delayLabel = view.findViewById<android.widget.TextView>(R.id.stepDelayLabel)

        when (prefs.getInt(KEY_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)) {
            AppCompatDelegate.MODE_NIGHT_NO -> themeGroup.check(R.id.themeLight)
            AppCompatDelegate.MODE_NIGHT_YES -> themeGroup.check(R.id.themeDark)
            else -> themeGroup.check(R.id.themeSystem)
        }
        editorSlider.value = prefs.getInt(KEY_EDITOR_FONT, DEFAULT_EDITOR_FONT).toFloat()
        panelSlider.value = prefs.getInt(KEY_PANEL_FONT, DEFAULT_PANEL_FONT).toFloat()
        lineNumbersSwitch.isChecked = prefs.getBoolean(KEY_LINE_NUMBERS, true)
        autoAssembleSwitch.isChecked = prefs.getBoolean(KEY_AUTO_ASSEMBLE, true)
        delaySlider.value = prefs.getInt(KEY_STEP_DELAY, 0).toFloat()
        maxStepsField.setText(prefs.getInt(KEY_MAX_STEPS, DEFAULT_MAX_STEPS).toString())

        fun refreshLabels() {
            editorLabel.text = getString(R.string.settings_editor_font, editorSlider.value.toInt())
            panelLabel.text = getString(R.string.settings_panel_font, panelSlider.value.toInt())
            delayLabel.text = getString(R.string.settings_step_delay, delaySlider.value.toInt())
        }
        editorSlider.addOnChangeListener { _, _, _ -> refreshLabels() }
        panelSlider.addOnChangeListener { _, _, _ -> refreshLabels() }
        delaySlider.addOnChangeListener { _, _, _ -> refreshLabels() }
        refreshLabels()

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_title)
            .setView(view)
            .setPositiveButton(R.string.settings_apply, null)
            .setNegativeButton(R.string.settings_cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val editorFont = editorSlider.value.toInt()
                val panelFont = panelSlider.value.toInt()
                val delayMs = delaySlider.value.toInt()
                val maxSteps = maxStepsField.text?.toString()?.toIntOrNull() ?: DEFAULT_MAX_STEPS
                val theme = when (themeGroup.checkedRadioButtonId) {
                    R.id.themeLight -> AppCompatDelegate.MODE_NIGHT_NO
                    R.id.themeDark -> AppCompatDelegate.MODE_NIGHT_YES
                    else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                }
                val previousTheme = prefs.getInt(KEY_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                prefs.edit()
                    .putInt(KEY_EDITOR_FONT, editorFont)
                    .putInt(KEY_PANEL_FONT, panelFont)
                    .putInt(KEY_STEP_DELAY, delayMs)
                    .putInt(KEY_MAX_STEPS, maxSteps)
                    .putBoolean(KEY_LINE_NUMBERS, lineNumbersSwitch.isChecked)
                    .putBoolean(KEY_AUTO_ASSEMBLE, autoAssembleSwitch.isChecked)
                    .putInt(KEY_NIGHT_MODE, theme)
                    .apply()
                applyDisplaySettings()
                updateThemeIcon()
                dialog.dismiss()
                if (theme != previousTheme) AppCompatDelegate.setDefaultNightMode(theme)
            }
        }
        dialog.show()
    }

    private fun isNightMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun updateThemeIcon() {
        binding.themeButton.setIconResource(
            if (isNightMode()) R.drawable.ic_light_mode else R.drawable.ic_dark_mode
        )
    }

    private fun toggleTheme() {
        val next = if (isNightMode()) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES
        prefs.edit().putInt(KEY_NIGHT_MODE, next).apply()
        AppCompatDelegate.setDefaultNightMode(next)
    }

    // endregion

    private fun copyPanel() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), binding.panelText.text))
        snackbar(R.string.copied_to_clipboard)
    }

    private fun currentSource(): String = binding.editor.text?.toString().orEmpty()

    private fun loadSourceIntoEditor(text: String) {
        restoringText = true
        binding.editor.setText(text)
        binding.editor.setSelection(binding.editor.text?.length ?: 0)
        restoringText = false
        viewModel.source = text
        viewModel.documentUri = null
        viewModel.documentName = getString(R.string.untitled)
        viewModel.savedText = text
        viewModel.assembledSource = null
        viewModel.breakpoints.clear()
        viewModel.clearHistory()
        viewModel.engine.clearHistory()
        binding.editor.setActiveLine(0)
        binding.editor.setBreakpoints(viewModel.breakpoints)
        updateDirty()
        uiHandler.postDelayed(highlightTask, 60)
        toolHost.close()
    }

    private fun snackbar(message: String) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
    }

    private fun snackbar(messageRes: Int) {
        Snackbar.make(binding.root, messageRes, Snackbar.LENGTH_SHORT).show()
    }

    companion object {
        private const val PREFS_NAME = "mars_settings"
        private const val KEY_NIGHT_MODE = "night_mode"
        private const val KEY_EDITOR_FONT = "editor_font"
        private const val KEY_PANEL_FONT = "panel_font"
        private const val KEY_LINE_NUMBERS = "line_numbers"
        private const val KEY_AUTO_ASSEMBLE = "auto_assemble"
        private const val KEY_STEP_DELAY = "step_delay"
        private const val KEY_MAX_STEPS = "max_steps"
        private const val KEY_PANEL_EXPANDED = "panel_expanded"
        private const val KEY_ONBOARDING_SEEN = "onboarding_seen"

        private const val DEFAULT_EDITOR_FONT = 14
        private const val DEFAULT_PANEL_FONT = 13
        private const val DEFAULT_MAX_STEPS = 100000

        private const val KEY_SOURCE = "source"
        private const val KEY_BREAKPOINTS = "breakpoints"
        private const val KEY_STATUS = "status"
        private const val KEY_TAB = "tab"
        private const val KEY_PENDING_CREATE = "pending_create"
        private const val KEY_DOC_URI = "doc_uri"
        private const val KEY_DOC_NAME = "doc_name"
        private const val KEY_SAVED_TEXT = "saved_text"
        private const val KEY_DRAFT_SOURCE = "draft_source"
        private const val KEY_DRAFT_NAME = "draft_name"

        private val SAMPLE = """.data
message: .asciiz "Hello from MipsForgeZ!\n"
.text
.globl main
main:
    li ${'$'}v0, 4
    la ${'$'}a0, message
    syscall
    li ${'$'}t0, 7
    li ${'$'}t1, 5
    add ${'$'}t2, ${'$'}t0, ${'$'}t1
    li ${'$'}v0, 1
    move ${'$'}a0, ${'$'}t2
    syscall
    li ${'$'}v0, 10
    syscall
"""
    }
}
