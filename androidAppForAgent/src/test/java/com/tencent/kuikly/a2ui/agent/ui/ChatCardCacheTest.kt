package com.tencent.kuikly.a2ui.agent.ui

import com.tencent.kuikly.a2ui.agent.data.CardDocument
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ChatCardCacheTest {
    private fun card(vararg types: String) = CardDocument("card", "surface", 1, "ready", false,
        listOf(JSONObject().put("version", "1.0").put("createSurface", JSONObject().put("surfaceId", "surface")
            .put("components", JSONArray(types.mapIndexed { index, type ->
                JSONObject().put("id", "component-$index").put("component", type)
            }))).toString()))

    @Test fun onlyKnownRetainableComponentsAreCached() {
        assertTrue(ChatCardRetention.canRetain(card("Column", "Text", "Chart", "Tabs", "Table", "TextField")))
        listOf("Video", "AudioPlayer", "Modal", "PAG", "CustomAnimation").forEach {
            assertFalse(ChatCardRetention.canRetain(card("Column", it)))
        }
        assertFalse(ChatCardRetention.canRetain(card().copy(replay = emptyList())))
        assertFalse(ChatCardRetention.canRetain(card("Text").copy(status = "pending")))
        assertFalse(ChatCardRetention.canRetain(card("Text").copy(replay = listOf("invalid"))))
    }

    @Test fun widthRevisionSurfaceAndSessionAreIsolated() {
        val cache = ChatCardHeightCache()
        val card = card("Text")
        cache.put("session", card, 300, 600)
        assertEquals(600, cache.get("session", card, 300))
        assertEquals(0, cache.get("session", card, 400))
        assertEquals(0, cache.get("session", card.copy(revision = 2), 300))
        assertEquals(0, cache.get("session", card.copy(surfaceId = "new-surface"), 300))
        assertEquals(0, cache.get("other-session", card, 300))
        cache.clear()
        assertEquals(0, cache.get("session", card, 300))
    }

    @Test fun leastRecentlyUsedHeightsAreEvicted() {
        val cache = ChatCardHeightCache(2)
        val first = card("Text")
        val second = first.copy(id = "second")
        val third = first.copy(id = "third")
        cache.put("session", first, 300, 600)
        cache.put("session", second, 300, 700)
        assertEquals(600, cache.get("session", first, 300))
        cache.put("session", third, 300, 800)
        assertEquals(0, cache.get("session", second, 300))
        assertEquals(600, cache.get("session", first, 300))
        assertEquals(800, cache.get("session", third, 300))
    }
}
