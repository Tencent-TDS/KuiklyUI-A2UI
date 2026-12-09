package com.tencent.kuikly.a2ui.agent.ui

import com.tencent.kuikly.a2ui.agent.data.CardDocument
import org.json.JSONObject

internal object ChatCardRetention {
    private val supported = setOf("Text", "Icon", "Image", "Row", "Column", "List", "Divider", "Button",
        "TextField", "CheckBox", "ChoicePicker", "Slider", "DateTimeInput", "Tabs", "Chart", "Table")

    fun canRetain(card: CardDocument): Boolean = card.status == "ready" && card.replay.isNotEmpty() && runCatching {
        var found = false
        card.replay.all { envelope ->
            val json = JSONObject(envelope)
            val components = (json.optJSONObject("createSurface") ?: json.optJSONObject("updateComponents"))
                ?.optJSONArray("components")
            components == null || (0 until components.length()).all { index ->
                found = true
                components.getJSONObject(index).getString("component") in supported
            }
        } && found
    }.getOrDefault(false)
}

internal class ChatCardHeightCache(private val capacity: Int = 64) {
    private data class Key(val session: String, val card: String, val surface: String, val revision: Int, val width: Int)
    private val heights = object : LinkedHashMap<Key, Int>(capacity, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Int>): Boolean = size > capacity
    }

    fun get(session: String, card: CardDocument, width: Int): Int =
        heights[Key(session, card.id, card.surfaceId, card.revision, width)] ?: 0

    fun put(session: String, card: CardDocument, width: Int, height: Int) {
        if (width > 0 && height > 0) heights[Key(session, card.id, card.surfaceId, card.revision, width)] = height
    }

    fun clear() = heights.clear()
}
