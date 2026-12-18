package com.tencent.kuikly.a2ui.agent

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import androidx.appcompat.widget.AppCompatSpinner
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tencent.kuikly.a2ui.agent.data.AgentConnection
import com.tencent.kuikly.a2ui.agent.data.AgentApiClient
import com.tencent.kuikly.a2ui.agent.data.ChatUiState
import com.tencent.kuikly.a2ui.agent.databinding.ActivityAiChatBinding
import com.tencent.kuikly.a2ui.agent.ui.ChatHistoryLayoutManager
import com.tencent.kuikly.a2ui.agent.ui.ChatMessageAdapter
import com.tencent.kuikly.a2ui.agent.ui.bubble
import com.tencent.kuikly.a2ui.agent.ui.dp
import com.tencent.kuikly.a2ui.agent.ui.green
import kotlinx.coroutines.launch

class AIChatActivity : AppCompatActivity() {
    private lateinit var themeSpinner: AppCompatSpinner
    private lateinit var colorModeSpinner: AppCompatSpinner
    private val demoApplication: AgentApplication
        get() = application as AgentApplication
    private val themeListener: (Int) -> Unit = { themeSpinner.setSelection(it) }
    private val colorModeListener: (String) -> Unit = {
        colorModeSpinner.setSelection(if (it == "dark") 1 else 0)
    }

    private lateinit var binding: ActivityAiChatBinding
    private lateinit var model: ChatViewModel
    private lateinit var adapter: ChatMessageAdapter
    private lateinit var manager: LinearLayoutManager
    private var followBottom = true
    private var shownState = ChatUiState()
    private var sendTraceId = 0
    private var scrollTraceId = 0
    private var renderTraceId = 0
    private var bottomScrollTask: Runnable? = null

    private inline fun trace(event: () -> String) {
        if (BuildConfig.DEBUG && Log.isLoggable("A2UIChatTrace", Log.DEBUG)) Log.d("A2UIChatTrace", "activity=${System.identityHashCode(this)} send=$sendTraceId ${event()}")
    }

    private fun viewportTrace(): String = "rows=${if (::adapter.isInitialized) adapter.itemCount else -1} " +
        "visible=${if (::manager.isInitialized) manager.findFirstVisibleItemPosition() else -1}.." +
        "${if (::manager.isInitialized) manager.findLastVisibleItemPosition() else -1} " +
        "size=${binding.messages.width}x${binding.messages.height} children=${binding.messages.childCount} " +
        "paddingBottom=${binding.root.paddingBottom} follow=$followBottom " +
        "ime=${ViewCompat.getRootWindowInsets(binding.root)?.isVisible(WindowInsetsCompat.Type.ime())} " +
        "inputFocus=${binding.input.hasFocus()}"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        followBottom = savedInstanceState?.getBoolean("followBottom", true) ?: true
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityAiChatBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupThemeSelectors()
        model = ViewModelProvider(this)[ChatViewModel::class.java]
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            trace { "insets.apply imeBottom=${ime.bottom} barsBottom=${bars.bottom} ${viewportTrace()}" }
            val bottom = maxOf(bars.bottom, ime.bottom)
            val paddingChanged = view.paddingLeft != bars.left || view.paddingTop != bars.top ||
                view.paddingRight != bars.right || view.paddingBottom != bottom
            if (paddingChanged) {
                view.setPadding(bars.left, bars.top, bars.right, bottom)
                if (followBottom) scrollBottom("insets")
            }
            insets
        }
        manager = ChatHistoryLayoutManager(this).apply { stackFromEnd = true }
        adapter = ChatMessageAdapter(
            onEdit = { model.selectCard(it); binding.input.requestFocus() },
            onResize = {
                trace { "card.resize ${viewportTrace()}" }
                if (followBottom) scrollBottom("card_resize")
            },
            onAction = { model.submitAction(it) },
            onLink = ::openLink,
            rpcModel = model
        )
        binding.messages.layoutManager = manager
        binding.messages.adapter = adapter
        binding.messages.itemAnimator = null
        binding.messages.setItemViewCacheSize(12)
        adapter.enableHistoryPreload(binding.cardPreload)
        binding.messages.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                adapter.setScrolling(newState != RecyclerView.SCROLL_STATE_IDLE)
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) followBottom = false
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (recyclerView.scrollState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    followBottom = !recyclerView.canScrollVertically(1)
                    binding.jumpBottom.visibility = if (followBottom) View.GONE else View.VISIBLE
                }
                adapter.preloadHistory(dy)
                trace { "list.scrolled dx=$dx dy=$dy scrollState=${recyclerView.scrollState} ${viewportTrace()}" }
            }
        })
        binding.messages.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            trace { "list.layout old=${oldRight - oldLeft}x${oldBottom - oldTop} new=${right - left}x${bottom - top} ${viewportTrace()}" }
            adapter.preloadHistory()
            if (followBottom && (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)) {
                scrollBottom("list_size")
            }
        }
        binding.input.background = bubble(Color.rgb(245, 247, 246))
        binding.input.doAfterTextChanged { updateSend() }
        setupQuickPrompts()
        binding.input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) { send(source = "ime"); true } else false
        }
        binding.send.setOnClickListener {
            if (shownState.activeRunId != null) {
                hideKeyboard()
                model.cancelRun()
            } else send()
        }
        binding.connection.setOnClickListener { showConnectionDiagnostics() }
        binding.settings.setOnClickListener { confirmLeavingTask { showSettings() } }
        binding.newSession.setOnClickListener { confirmLeavingTask {
            runCatching { model.connect(model.connection, newSession = true) }
                .onFailure { showSettings() }
            followBottom = true
        } }
        binding.offlineDemo.setOnClickListener { model.offlinePreview() }
        binding.loadHistory.setOnClickListener { followBottom = false; model.loadHistory() }
        binding.clearTarget.setOnClickListener { model.selectCard(null) }
        binding.jumpBottom.setOnClickListener { followBottom = true; binding.jumpBottom.visibility = View.GONE; scrollBottom("jump_button") }
        binding.notice.setOnClickListener {
            if (shownState.uncertainRequest) model.retryPending()
            else if (shownState.offline || model.connection.baseUrl.isBlank()) showSettings()
            else model.resync()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { model.state.collect(::render) }
        }
    }

    private fun setupThemeSelectors() {
        themeSpinner = createHeaderSpinner(
            demoApplication.themeOptions.map { it.name },
            "选择应用主题", dp(104), demoApplication.selectedThemeIndex
        ) { position ->
            if (position != demoApplication.selectedThemeIndex) {
                demoApplication.selectTheme(position)
            }
        }
        colorModeSpinner = createHeaderSpinner(
            listOf("日间", "夜间"),
            "选择日夜模式", dp(72), if (demoApplication.colorMode == "dark") 1 else 0
        ) { position ->
            val mode = if (position == 1) "dark" else "light"
            if (mode != demoApplication.colorMode) {
                demoApplication.selectColorMode(mode)
            }
        }
        binding.themeSelectors.addView(themeSpinner)
        binding.themeSelectors.addView(colorModeSpinner, LinearLayout.LayoutParams(dp(72), dp(48)).apply {
            marginStart = dp(8)
        })
    }

    private fun createHeaderSpinner(
        options: List<String>, description: String, width: Int,
        selectedIndex: Int, onSelected: (Int) -> Unit
    ): AppCompatSpinner {
        return AppCompatSpinner(this, Spinner.MODE_DROPDOWN).apply {
            contentDescription = description
            prompt = description
            adapter = object : ArrayAdapter<String>(
                this@AIChatActivity, android.R.layout.simple_spinner_item, options
            ) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    return (super.getView(position, convertView, parent) as TextView).apply {
                        text = "${getItem(position)} ▾"
                        textSize = 13f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(green)
                        gravity = Gravity.CENTER
                        setSingleLine()
                        setPadding(0, 0, 0, 0)
                    }
                }
            }.apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            val capsule = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(10).toFloat()
            }
            background = InsetDrawable(
                RippleDrawable(ColorStateList.valueOf(Color.parseColor("#22138A55")), capsule, null),
                0, dp(8), 0, dp(8)
            )
            setPadding(dp(8), 0, dp(8), 0)
            isSaveEnabled = false
            setSelection(selectedIndex)
            layoutParams = LinearLayout.LayoutParams(width, dp(48))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    onSelected(position)
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        }
    }

    private fun setupQuickPrompts() {
        val prompts = resources.getStringArray(R.array.quick_prompts)
        prompts.forEachIndexed { index, prompt ->
            val chip = Button(this).apply {
                text = prompt
                textSize = 12f
                isAllCaps = false
                isSingleLine = true
                minWidth = 0
                minimumWidth = 0
                gravity = Gravity.CENTER
                setTextColor(green)
                setPadding(dp(12), 0, dp(12), 0)
                backgroundTintList = null
                background = RippleDrawable(ColorStateList.valueOf(Color.rgb(222, 239, 229)),
                    bubble(Color.WHITE, Color.rgb(218, 229, 222), radius = 10), null)
                stateListAnimator = null
                elevation = dp(1).toFloat()
                setOnClickListener { send(prompt, "quick:$index") }
            }
            binding.quickPrompts.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(36)
            ).apply { marginEnd = if (index < prompts.lastIndex) dp(6) else 0 })
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("followBottom", followBottom)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        demoApplication.addThemeListener(themeListener)
        demoApplication.addColorModeListener(colorModeListener)
        model.foreground(true)
    }

    override fun onStop() {
        demoApplication.removeThemeListener(themeListener)
        demoApplication.removeColorModeListener(colorModeListener)
        model.foreground(false)
        super.onStop()
    }
    override fun onDestroy() {
        bottomScrollTask?.let { binding.messages.removeCallbacks(it) }
        bottomScrollTask = null
        binding.messages.adapter = null
        super.onDestroy()
    }

    private fun render(state: ChatUiState) {
        val oldFirst = manager.findFirstVisibleItemPosition()
        val oldOffset = manager.findViewByPosition(oldFirst)?.top ?: 0
        val oldCount = adapter.itemCount
        val wasLoading = shownState.loadingHistory
        val renderId = ++renderTraceId
        trace { "state.render id=$renderId messagesChanged=${shownState.messages != state.messages} " +
            "cardsChanged=${shownState.cards != state.cards} pendingChanged=${shownState.pendingText != state.pendingText} " +
            "noticeChanged=${shownState.notice != state.notice} targetChanged=${shownState.selectedCardId != state.selectedCardId} " +
            "connected=${state.connected} posting=${state.posting} running=${state.activeRunId != null} ${viewportTrace()}" }
        shownState = state
        binding.connection.text = model.connectionPresets.statusLabel(model.connection, state)
        binding.connection.setTextColor(if (state.connected) green else Color.rgb(126, 134, 129))
        binding.connection.contentDescription = "${binding.connection.text}，点击查看连接诊断"
        binding.notice.text = state.notice
        binding.notice.visibility = if (state.notice == null) View.GONE else View.VISIBLE
        binding.emptyState.visibility = if (state.messages.isEmpty() && state.pendingText == null) View.VISIBLE else View.GONE
        binding.loadHistory.visibility = if (state.canLoadHistory) View.VISIBLE else View.GONE
        binding.loadHistory.isEnabled = !state.loadingHistory && state.connected
        binding.loadHistory.text = if (state.loadingHistory) "加载中…" else "加载更早消息"
        binding.editTarget.visibility = if (state.selectedCardId != null) View.VISIBLE else View.GONE
        binding.editLabel.text = getString(R.string.edit_card_version, state.cards[state.selectedCardId]?.revision ?: 0)
        val rowsChanged = adapter.submit(state)
        if (wasLoading && adapter.itemCount > oldCount && oldFirst >= 0) {
            trace { "history.restore id=$renderId position=${oldFirst + adapter.itemCount - oldCount} offset=$oldOffset" }
            manager.scrollToPositionWithOffset(oldFirst + adapter.itemCount - oldCount, oldOffset)
        } else if (followBottom && rowsChanged) scrollBottom("state:$renderId")
        updateSend()
    }

    private fun updateSend() {
        val running = shownState.activeRunId != null
        binding.send.text = if (running) "停止" else "发送"
        binding.send.isEnabled = if (running) shownState.connected else shownState.connected && !shownState.posting &&
            !shownState.uncertainRequest && shownState.pendingText == null && !binding.input.text.isNullOrBlank()
        binding.send.background = bubble(if (binding.send.isEnabled) green else Color.rgb(173, 200, 184))
    }

    private fun hideKeyboard() {
        trace { "keyboard.hide.begin ${viewportTrace()}" }
        binding.root.isFocusableInTouchMode = true
        binding.root.requestFocus()
        WindowCompat.getInsetsController(window, binding.input)?.hide(WindowInsetsCompat.Type.ime())
        trace { "keyboard.hide.requested ${viewportTrace()}" }
    }

    private fun send(text: String = binding.input.text.toString(), source: String = "send_button") {
        val sendId = ++sendTraceId
        trace { "send.begin id=$sendId source=$source connected=${shownState.connected} " +
            "posting=${shownState.posting} running=${shownState.activeRunId != null} ${viewportTrace()}" }
        hideKeyboard()
        val accepted = model.send(text)
        trace { "send.result id=$sendId accepted=$accepted ${viewportTrace()}" }
        if (accepted) {
            if (text == binding.input.text.toString()) binding.input.text.clear()
            followBottom = true
            binding.jumpBottom.visibility = View.GONE
            scrollBottom("send:$sendId")
        }
    }

    private fun scrollBottom(source: String) {
        val scrollId = ++scrollTraceId
        trace { "scroll.request id=$scrollId source=$source ${viewportTrace()}" }
        if (bottomScrollTask != null) {
            trace { "scroll.coalesced id=$scrollId" }
            return
        }
        val task = object : Runnable {
            override fun run() {
                val list = binding.messages
                if (!followBottom || adapter.itemCount == 0 || isDestroyed || !list.isAttachedToWindow) {
                    bottomScrollTask = null
                    trace { "scroll.skip id=$scrollId ${viewportTrace()}" }
                    return
                }
                if (list.isLayoutRequested || list.hasPendingAdapterUpdates() || list.isComputingLayout) {
                    trace { "scroll.defer id=$scrollId stage=layout" }
                    list.postOnAnimation(this)
                    return
                }
                val last = adapter.itemCount - 1
                val lastView = manager.findViewByPosition(last)
                if (lastView == null) {
                    trace { "scroll.position id=$scrollId last=$last ${viewportTrace()}" }
                    manager.scrollToPosition(last)
                    list.postOnAnimation(this)
                    return
                }
                bottomScrollTask = null
                val overflow = manager.getDecoratedBottom(lastView) - (list.height - list.paddingBottom)
                trace { "scroll.overflow id=$scrollId amount=$overflow ${viewportTrace()}" }
                if (overflow > 0) list.scrollBy(0, overflow)
                else trace { "scroll.skip id=$scrollId reason=already_at_bottom" }
            }
        }
        bottomScrollTask = task
        binding.messages.postOnAnimation(task)
    }

    private fun confirmLeavingTask(action: () -> Unit) {
        if (shownState.activeRunId == null && !shownState.posting && !shownState.uncertainRequest) action()
        else AlertDialog.Builder(this).setTitle("当前请求尚未结束")
            .setMessage("切换或新建会话不会取消服务端任务。若需取消，请先点击停止。是否继续？")
            .setNegativeButton("返回", null).setPositiveButton("继续") { _, _ -> action() }.show()
    }

    private fun showConnectionDiagnostics() {
        val config = model.connection
        val diagnostic = model.state.value.connectionDiagnostic
        val details = buildString {
            append(model.connectionPresets.statusLabel(config, model.state.value))
            append("\n地址：${config.baseUrl}")
            append("\n鉴权：${if (config.headerName.isNotBlank() && config.headerValue.isNotBlank()) "已配置（不显示令牌）" else "未配置"}")
            append("\n最近阶段：${diagnostic.summary}\n")
            listOf("sessions", "snapshot", "events").forEach { route ->
                val path = runCatching { org.json.JSONObject(config.routesJson).optString(route) }.getOrDefault("未配置")
                append("\n$route：$path")
            }
            append("\n\n${diagnostic.advice}")
        }
        val text = TextView(this).apply {
            setText(details)
            textSize = 13f
            setPadding(dp(20), dp(12), dp(20), dp(16))
        }
        val dialog = AlertDialog.Builder(this).setTitle("连接诊断")
            .setView(ScrollView(this).apply { addView(text) })
            .setNegativeButton("关闭", null)
            .setNeutralButton("连接设置") { _, _ -> confirmLeavingTask { showSettings() } }
            .setPositiveButton("检查连接", null).create()
        var probeJob: kotlinx.coroutines.Job? = null
        dialog.setOnShowListener {
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            button.setOnClickListener {
                button.isEnabled = false
                text.text = "$details\n\n正在从手机执行只读健康和鉴权检查…"
                probeJob = lifecycleScope.launch {
                    val client = AgentApiClient(config)
                    try {
                        config.validate(BuildConfig.DEBUG)
                        val result = client.probeConnection()
                        if (dialog.isShowing) text.text = "$details\n\n${result.text}"
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) {
                        if (dialog.isShowing) text.text = "$details\n\n检查未完成，请核对服务地址及路由配置。"
                    } finally {
                        client.close()
                        if (dialog.isShowing) button.isEnabled = true
                    }
                }
            }
        }
        dialog.setOnDismissListener { probeJob?.cancel() }
        dialog.show()
    }

    private fun showSettings() {
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(12)) }
        fun field(label: String, value: String, multiline: Boolean = false, secret: Boolean = false): EditText {
            form.addView(TextView(this).apply { text = label; textSize = 13f; setTextColor(green); setPadding(0, dp(10), 0, dp(4)) })
            return EditText(this).apply {
                setText(value)
                textSize = 14f
                inputType = when {
                    secret -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                }
                if (multiline) { minLines = 5; maxLines = 10 } else setSingleLine(true)
                if (android.os.Build.VERSION.SDK_INT >= 26) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                isSaveEnabled = !secret
                form.addView(this, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        }
        val config = model.connection
        val base = field("服务地址", config.baseUrl)
        val routes = field("路由 JSON（参数：{sessionId}、{runId}、{cardId}）", config.routesJson.ifBlank { AgentConnection.emptyRoutes() }, multiline = true)
        val headerName = field("本次请求头名称（可选）", config.headerName)
        val headerValue = field("本次请求头值（不写入应用偏好）", config.headerValue, secret = true)
        var authEndpoint = config.baseUrl
        base.doAfterTextChanged {
            val endpoint = it.toString().trim()
            if (!com.tencent.kuikly.a2ui.agent.data.AgentConnectionPresets.sameEndpoint(endpoint, authEndpoint)) {
                headerName.text.clear()
                headerValue.text.clear()
                authEndpoint = endpoint
            }
        }
        form.addView(TextView(this).apply {
            text = (if (BuildConfig.DEBUG)
                "云端服务默认自动连接；本地开发使用 127.0.0.1:3000，真机访问电脑需 adb reverse tcp:3000 tcp:3000。切到本地不携带云端令牌。"
            else "云端服务默认自动连接；Release 仅允许 HTTPS，不支持本地 HTTP 连接。") +
                " 默认鉴权来自本机构建配置，固定令牌会包含在 APK 中，仅用于内部验证。"
            textSize = 12f
            setTextColor(Color.GRAY)
            setPadding(0, dp(12), 0, 0)
        })
        val dialog = AlertDialog.Builder(this).setTitle("连接设置").setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("取消", null).setPositiveButton("连接", null).create()
        val presets = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun preset(label: String, connection: AgentConnection, enabled: Boolean = true) {
            presets.addView(Button(this).apply {
                text = label
                textSize = 13f
                setTextColor(green)
                isEnabled = enabled
                setOnClickListener {
                    runCatching { model.connect(connection) }.onSuccess {
                        followBottom = true
                        dialog.dismiss()
                    }.onFailure { base.error = it.message ?: "配置无效" }
                }
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        preset("云端服务", model.connectionPresets.cloud())
        preset("本地开发", model.connectionPresets.local(), BuildConfig.DEBUG)
        form.addView(presets, 0)
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val updated = model.connectionPresets.authorize(AgentConnection(base.text.toString().trim(), routes.text.toString().trim(),
                    headerName.text.toString().trim(), headerValue.text.toString()))
                runCatching { model.connect(updated) }.onSuccess { dialog.dismiss() }
                    .onFailure { base.error = it.message ?: "配置无效" }
            }
        }
        dialog.show()
    }

    private fun openLink(value: String) {
        val uri = Uri.parse(value)
        if (uri.scheme !in listOf("https", "http")) return
        AlertDialog.Builder(this).setTitle("打开外部链接？").setMessage(uri.host.orEmpty())
            .setNegativeButton("取消", null).setPositiveButton("打开") { _, _ ->
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    .onFailure { Toast.makeText(this, "没有可打开链接的应用", Toast.LENGTH_SHORT).show() }
            }.show()
    }
}
