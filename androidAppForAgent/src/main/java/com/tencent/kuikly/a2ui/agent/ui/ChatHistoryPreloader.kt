package com.tencent.kuikly.a2ui.agent.ui

import android.os.SystemClock
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

internal class ChatHistoryPreloader(
    private val list: RecyclerView,
    private val staging: ChatHistoryPreloadView,
    private val rows: () -> List<ChatMessageAdapter.Row>,
    private val activeKeys: () -> Set<String>,
    private val createHost: (ChatMessageAdapter.Row) -> A2UICardHostView,
    private val capacity: Int = 24
) {
    private data class Entry(val row: ChatMessageAdapter.Row, val width: Int, val host: A2UICardHostView)
    private val entries = LinkedHashMap<String, Entry>(capacity, .75f, true)
    private var scheduled = false
    private var direction = -1
    private var building: Entry? = null
    private var buildStarted = 0L
    private var stopped = false
    private val worker = Runnable { scheduled = false; warmNext() }

    fun request(dy: Int = 0) {
        if (dy != 0) direction = if (dy > 0) 1 else -1
        if (!stopped && !scheduled && list.isAttachedToWindow && staging.isAttachedToWindow) {
            scheduled = true
            list.postOnAnimationDelayed(worker, if (list.scrollState == RecyclerView.SCROLL_STATE_IDLE) 0 else 32)
        }
    }

    private fun warmNext() {
        if (stopped || !list.isAttachedToWindow || !staging.isAttachedToWindow || staging.width <= 0) return
        if (list.isComputingLayout || list.hasPendingAdapterUpdates() || list.isLayoutRequested) {
            request()
            return
        }
        val current = building
        if (current != null && entries[current.row.key] === current && !current.host.hasRenderedContent &&
            SystemClock.uptimeMillis() - buildStarted < 1500) {
            request()
            return
        }
        building = null
        val manager = list.layoutManager as? LinearLayoutManager ?: return
        val first = manager.findFirstVisibleItemPosition()
        val last = manager.findLastVisibleItemPosition()
        if (first < 0 || last < first) return
        val active = activeKeys()
        val candidates = rows().withIndex().filter { it.value.key !in active && it.value.card?.let(ChatCardRetention::canRetain) == true }
            .sortedWith(compareBy<IndexedValue<ChatMessageAdapter.Row>> {
                when { it.index < first -> first - it.index; it.index > last -> it.index - last; else -> 0 }
            }.thenBy { if (direction < 0) it.index else -it.index }).take(capacity)
        val desired = candidates.map { it.value.key }.toSet()
        val candidate = candidates.firstOrNull { item ->
            entries[item.value.key]?.let { it.width == staging.width && it.row.card?.revision == item.value.card?.revision &&
                it.row.card?.surfaceId == item.value.card?.surfaceId } != true
        } ?: return
        entries.remove(candidate.value.key)?.let(::destroy)
        val entry = Entry(candidate.value, staging.width, createHost(candidate.value))
        entries[entry.row.key] = entry
        staging.addView(entry.host, FrameLayout.LayoutParams(staging.width, ViewGroup.LayoutParams.WRAP_CONTENT))
        building = entry
        buildStarted = SystemClock.uptimeMillis()
        trim(desired)
        request()
    }

    fun take(row: ChatMessageAdapter.Row, width: Int): A2UICardHostView? {
        val entry = entries.remove(row.key) ?: return null
        if (building === entry) building = null
        if (entry.width != width || entry.row.card?.revision != row.card?.revision || entry.row.card?.surfaceId != row.card?.surfaceId) {
            destroy(entry)
            return null
        }
        (entry.host.parent as? ViewGroup)?.removeView(entry.host)
        return entry.host
    }

    fun keep(row: ChatMessageAdapter.Row, host: A2UICardHostView): Boolean {
        if (stopped || row.card?.let(ChatCardRetention::canRetain) != true || host.width != staging.width || !host.hasRenderedContent) return false
        entries.remove(row.key)?.let { if (it.host !== host) destroy(it) }
        (host.parent as? ViewGroup)?.removeView(host)
        entries[row.key] = Entry(row, staging.width, host)
        staging.addView(host, FrameLayout.LayoutParams(staging.width, ViewGroup.LayoutParams.WRAP_CONTENT))
        trim(emptySet())
        request()
        return true
    }

    private fun trim(desired: Set<String>) {
        while (entries.size > capacity) {
            val key = entries.keys.firstOrNull { it !in desired } ?: entries.keys.first()
            entries.remove(key)?.let(::destroy)
        }
    }

    fun prune() {
        val latest = rows().associateBy { it.key }
        entries.keys.toList().forEach { key ->
            val entry = entries[key] ?: return@forEach
            val row = latest[key]
            if (row == null || row.card?.revision != entry.row.card?.revision || row.card?.surfaceId != entry.row.card?.surfaceId ||
                entry.width != staging.width && staging.width > 0) entries.remove(key)?.let(::destroy)
        }
        request()
    }

    private fun destroy(entry: Entry) {
        if (building === entry) building = null
        entry.host.onContentResize = null
        entry.host.onContentMeasured = null
        entry.host.cachedContentHeight = null
        entry.host.onAction = null
        entry.host.onOpenLink = null
        entry.host.releaseSurface()
        (entry.host.parent as? ViewGroup)?.removeView(entry.host)
    }

    fun clear() {
        list.removeCallbacks(worker)
        scheduled = false
        building = null
        entries.values.toList().forEach(::destroy)
        entries.clear()
    }

    fun stop() {
        stopped = true
        clear()
    }
}
