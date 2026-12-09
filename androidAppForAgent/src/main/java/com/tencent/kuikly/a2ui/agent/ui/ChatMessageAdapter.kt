package com.tencent.kuikly.a2ui.agent.ui

import android.graphics.Color
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.tencent.kuikly.a2ui.agent.BuildConfig
import com.tencent.kuikly.a2ui.agent.data.CardDocument
import com.tencent.kuikly.a2ui.agent.data.ChatUiState
import com.tencent.kuikly.a2ui.agent.data.RendererCardAction
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class ChatMessageAdapter(
    private val onEdit: (String) -> Unit,
    private val onResize: () -> Unit,
    private val onAction: (RendererCardAction) -> Unit,
    private val onLink: (String) -> Unit,
    private val rpcModel: com.tencent.kuikly.a2ui.agent.ChatViewModel? = null
) : RecyclerView.Adapter<ChatMessageAdapter.Holder>() {
    data class Row(val key: String, val user: Boolean, val text: String?, val card: CardDocument?, val status: String, val time: String,
        val sessionId: String = "")
    private var rows = emptyList<Row>()
    private var submitTraceId = 0
    private val cardHolders = linkedSetOf<Holder>()
    private val heightCache = ChatCardHeightCache()
    private var displayedSession: String? = null
    private var recycler: RecyclerView? = null
    private var preloader: ChatHistoryPreloader? = null
    private var releasing = false

    fun enableHistoryPreload(staging: ChatHistoryPreloadView) {
        preloader?.stop()
        val list = recycler ?: return
        preloader = ChatHistoryPreloader(list, staging, { rows },
            { cardHolders.mapNotNull { it.boundKey }.toSet() }, ::createCardHost)
        preloadHistory()
    }

    fun preloadHistory(dy: Int = 0) { preloader?.request(dy) }

    fun setScrolling(value: Boolean) {
        if (!value) preloadHistory()
    }

    fun releaseAll() {
        releasing = true
        cardHolders.toList().forEach { it.release() }
        preloader?.clear()
        heightCache.clear()
        releasing = false
    }

    private fun createCardHost(row: Row): A2UICardHostView = A2UICardHostView(recycler!!.context).apply {
        configureHost(this, row)
        connectRpc(rpcModel, row.sessionId)
        bind(row.card!!)
    }

    private fun configureHost(host: A2UICardHostView, row: Row) {
        host.retainSurfaceOnDetach = true
        host.renderingDeferred = false
        host.onContentResize = { if (host.parent !is ChatHistoryPreloadView && host.isAttachedToWindow) onResize() }
        host.onAction = onAction
        host.onOpenLink = onLink
        val card = row.card ?: return
        host.cachedContentHeight = { width -> heightCache.get(row.sessionId, card, width) }
        host.onContentMeasured = { width, height -> heightCache.put(row.sessionId, card, width, height) }
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        recycler = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        releaseAll()
        preloader?.stop()
        preloader = null
        recycler = null
        super.onDetachedFromRecyclerView(recyclerView)
    }

    private inline fun trace(event: () -> String) {
        if (BuildConfig.DEBUG && Log.isLoggable("A2UIChatTrace", Log.DEBUG)) Log.d("A2UIChatTrace", "adapter=${System.identityHashCode(this)} submit=$submitTraceId ${event()}")
    }

    init {
        if (BuildConfig.DEBUG) registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() { trace { "diff.notify.all" } }
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                trace { "diff.notify.insert start=$positionStart count=$itemCount" }
            }
            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
                trace { "diff.notify.remove start=$positionStart count=$itemCount" }
            }
            override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) {
                trace { "diff.notify.change start=$positionStart count=$itemCount" }
            }
            override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) {
                trace { "diff.notify.move from=$fromPosition to=$toPosition count=$itemCount" }
            }
        })
    }

    fun submit(state: ChatUiState): Boolean {
        if (displayedSession != state.sessionId) {
            releaseAll()
            displayedSession = state.sessionId
        }
        val next = buildList {
            state.messages.forEach { message ->
                val assistant = message.role == "assistant"
                val hasReadyCard = message.parts.any { state.cards[it.cardId]?.status == "ready" }
                val hasFailureText = message.status == "failed" && message.parts.any { !it.text.isNullOrBlank() }
                message.parts.forEachIndexed { index, part ->
                    val card = state.cards[part.cardId]
                    if (assistant && message.status == "completed" && hasReadyCard &&
                        part.text?.trim() in setOf("已生成卡片", "已更新所选卡片")) return@forEachIndexed
                    if (assistant && hasFailureText && card?.status == "failed" &&
                        card.revision == 0 && card.replay.isEmpty()) return@forEachIndexed
                    val partKey = part.cardId?.let { "card:$it" } ?: "text:$index"
                    add(Row("${state.sessionId}:${message.id}:$partKey", message.role == "user", part.text,
                        card, message.status, message.createdAt, state.sessionId))
                }
            }
            if (!state.uncertainRequest) state.pendingText?.let { add(Row("pending", true, it, null, "sending", "")) }
        }
        val old = rows
        submitTraceId++
        trace { "diff.begin old=${old.size} new=${next.size} rowsEqual=${old == next}" }
        if (old == next) {
            trace { "diff.unchanged" }
            return false
        }
        if (BuildConfig.DEBUG && Log.isLoggable("A2UIChatTrace", Log.DEBUG)) {
            val oldByKey = old.associateBy { it.key }
            next.forEach { row ->
                val previous = oldByKey[row.key]
                if (previous != null && previous != row) trace {
                    "diff.row.changed key=${row.key} card=${row.card?.id} " +
                        "textChanged=${previous.text != row.text} statusChanged=${previous.status != row.status} " +
                        "timeChanged=${previous.time != row.time} sessionChanged=${previous.sessionId != row.sessionId} " +
                        "cardChanged=${previous.card != row.card} revision=${previous.card?.revision}->${row.card?.revision} " +
                        "editable=${previous.card?.editable}->${row.card?.editable} " +
                        "replayChanged=${previous.card?.replay != row.card?.replay} " +
                        "incrementalChanged=${previous.card?.incrementalEnvelopes != row.card?.incrementalEnvelopes} " +
                        "profileChanged=${previous.card?.profile != row.card?.profile}"
                }
            }
        }
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = old.size
            override fun getNewListSize() = next.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) = old[oldItemPosition].key == next[newItemPosition].key
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) = old[oldItemPosition] == next[newItemPosition]
        })
        rows = next
        diff.dispatchUpdatesTo(this)
        trace { "diff.end rows=${rows.size}" }
        preloader?.prune()
        return true
    }

    override fun getItemCount() = rows.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder = Holder(LinearLayout(parent.context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        setPadding(context.dp(8), context.dp(5), context.dp(8), context.dp(7))
    })
    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(rows[position])
    override fun onViewRecycled(holder: Holder) {
        trace { "holder.recycled holder=${System.identityHashCode(holder)} position=${holder.bindingAdapterPosition}" }
        holder.release()
        super.onViewRecycled(holder)
    }
    override fun onViewAttachedToWindow(holder: Holder) {
        super.onViewAttachedToWindow(holder)
        trace { "holder.attached holder=${System.identityHashCode(holder)} position=${holder.bindingAdapterPosition}" }
        preloadHistory()
    }
    override fun onViewDetachedFromWindow(holder: Holder) {
        trace { "holder.detached holder=${System.identityHashCode(holder)} position=${holder.bindingAdapterPosition}" }
        super.onViewDetachedFromWindow(holder)
    }

    inner class Holder(private val root: LinearLayout) : RecyclerView.ViewHolder(root) {
        private var cardHost: A2UICardHostView? = null
        internal val host: A2UICardHostView? get() = cardHost
        private var bound: Row? = null
        internal val boundKey: String? get() = bound?.key
        private val content = LinearLayout(root.context).apply { orientation = LinearLayout.VERTICAL }
        private val meta = TextView(root.context).apply { textSize = 11f; setTextColor(muted); setPadding(0, context.dp(5), 0, 0) }

        init {
            root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            root.addView(meta, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        fun bind(row: Row) {
            trace { "holder.bind holder=${System.identityHashCode(this)} key=${row.key} oldKey=${bound?.key} " +
                "card=${row.card?.id} revision=${row.card?.revision} rowEqual=${bound == row} " +
                "reuse=${row.card != null && bound?.card?.id == row.card.id && cardHost != null} " +
                "host=${cardHost?.let { System.identityHashCode(it) }} attached=${root.isAttachedToWindow} " +
                "position=$bindingAdapterPosition" }
            root.gravity = if (row.user) Gravity.END else Gravity.START
            val parent = root.parent as? ViewGroup
            val available = (parent?.let { it.width - it.paddingLeft - it.paddingRight }?.takeIf { it > 0 }
                ?: recycler?.let { it.width - it.paddingLeft - it.paddingRight }?.takeIf { it > 0 }
                ?: root.resources.displayMetrics.widthPixels) - root.paddingLeft - root.paddingRight
            val width = if (row.user) (available * if (row.card != null) .88f else .76f).toInt()
                else ViewGroup.LayoutParams.MATCH_PARENT
            content.layoutParams = LinearLayout.LayoutParams(
                if (row.user) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            if (row.card != null && bound?.card?.id == row.card.id && cardHost != null) {
                cardHost?.connectRpc(rpcModel, row.sessionId)
                cardHost?.configure(row)
                cardHost?.bind(row.card)
                cardHost?.layoutParams?.width = width
            } else {
                release()
                content.removeAllViews()
                if (row.card != null) {
                    val host = (preloader?.take(row, available) ?: A2UICardHostView(root.context)).apply {
                        configure(row)
                        connectRpc(rpcModel, row.sessionId)
                        bind(row.card)
                    }
                    cardHost = host
                    cardHolders.add(this)
                    content.addView(host, LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT))
                } else {
                    content.addView(TextView(root.context).apply {
                        text = row.text.orEmpty()
                        textSize = 16f
                        setTextColor(ink)
                        if (row.user) maxWidth = width
                        setTextIsSelectable(true)
                        setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
                        background = context.bubble(if (row.user) Color.rgb(181, 235, 172) else Color.WHITE,
                            if (row.user) null else Color.rgb(230, 235, 232))
                    }, LinearLayout.LayoutParams(
                        if (row.user) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ))
                }
            }
            bound = row
            val status = when {
                row.status == "sending" -> "发送中"
                row.status == "uncertain" -> "待确认"
                row.status == "failed" -> "生成失败"
                row.status == "cancelled" -> "已停止"
                row.status == "running" && !row.user -> "生成中"
                else -> ""
            }
            val timestamp = runCatching {
                val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(parser.parse(row.time)!!)
            }.getOrDefault("")
            val edit = row.card?.editable == true
            meta.text = listOf(timestamp, status, if (edit) "修改此卡片" else "").filter { it.isNotEmpty() }.joinToString("  ·  ")
            meta.visibility = if (meta.text.isEmpty()) View.GONE else View.VISIBLE
            meta.setTextColor(if (edit) green else muted)
            meta.setOnClickListener(if (edit) View.OnClickListener { onEdit(row.card!!.id) } else null)
            meta.contentDescription = if (edit) "修改此卡片" else null
            if (edit) meta.setPadding(0, root.context.dp(8), 0, root.context.dp(8))
        }

        private fun A2UICardHostView.configure(row: Row) { configureHost(this, row) }

        fun release() {
            trace { "holder.release holder=${System.identityHashCode(this)} key=${bound?.key} card=${bound?.card?.id} " +
                "host=${cardHost?.let { System.identityHashCode(it) }} attached=${root.isAttachedToWindow}" }
            cardHolders.remove(this)
            cardHost?.let { host ->
                val row = bound
                val retained = !releasing && row != null && rows.any { it.key == row.key && it.card?.revision == row.card?.revision } &&
                    preloader?.keep(row, host) == true
                if (!retained) {
                    host.onContentResize = null
                    host.onAction = null
                    host.onOpenLink = null
                    host.onContentMeasured = null
                    host.cachedContentHeight = null
                    host.releaseSurface()
                }
            }
            content.removeAllViews()
            cardHost = null
            bound = null
        }
    }
}
