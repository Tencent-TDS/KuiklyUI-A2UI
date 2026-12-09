package com.tencent.kuikly.a2ui.agent

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tencent.kuikly.a2ui.agent.data.CardDocument
import com.tencent.kuikly.a2ui.agent.data.ChatMessage
import com.tencent.kuikly.a2ui.agent.data.ChatUiState
import com.tencent.kuikly.a2ui.agent.data.MessagePart
import com.tencent.kuikly.a2ui.agent.ui.A2UICardHostView
import com.tencent.kuikly.a2ui.agent.ui.ChatHistoryLayoutManager
import com.tencent.kuikly.a2ui.agent.ui.ChatHistoryPreloadView
import com.tencent.kuikly.a2ui.agent.ui.ChatMessageAdapter
import com.tencent.kuikly.a2ui.agent.ui.dp
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatHistoryScrollTest {
    @org.junit.Before fun isolateConnection() { disableExternalAgentForTest() }
    @org.junit.After fun resetConnection() { clearExternalAgentTestConfig() }

    private fun card(index: Int = 0): CardDocument {
        val surface = "history-surface-$index"
        val text = (1..20).joinToString("\n") { "历史卡片 $index · 第 $it 行" }
        val envelope = JSONObject().put("version", "1.0").put("createSurface", JSONObject()
            .put("surfaceId", surface).put("catalogId", "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json")
            .put("components", JSONArray().put(JSONObject().put("id", "root").put("component", "Text")
                .put("text", text).put("variant", "body"))))
        return CardDocument("history-card-$index", surface, 1, "ready", false, listOf(envelope.toString()))
    }

    private fun nodes(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()
    private fun sdk(host: A2UICardHostView) = nodes(host).filterIsInstance<A2UISurfaceView>().singleOrNull()

    private fun await(scenario: ActivityScenario<AIChatActivity>, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 7000
        while (SystemClock.elapsedRealtime() < deadline) {
            var ready = false
            scenario.onActivity { ready = predicate() }
            if (ready) return
            Thread.sleep(30)
        }
        fail("Expected history card state was not reached")
    }

    @Test fun nearbyScrollBackReusesSurfaceAndEvictionReleasesIt() {
        ActivityScenario.launch(AIChatActivity::class.java).use { scenario ->
            lateinit var list: RecyclerView
            lateinit var adapter: ChatMessageAdapter
            lateinit var manager: LinearLayoutManager
            lateinit var first: A2UICardHostView
            var instance: String? = null
            val cards = (0 until 20).map(::card)
            scenario.onActivity { activity ->
                adapter = ChatMessageAdapter(onEdit = {}, onResize = {}, onAction = {}, onLink = {})
                adapter.submit(ChatUiState(sessionId = "history", messages = cards.mapIndexed { index, card ->
                    ChatMessage("message-$index", index + 1, "assistant", "completed", "run-$index",
                        listOf(MessagePart(cardId = card.id)), "")
                }, cards = cards.associateBy { it.id }))
                manager = LinearLayoutManager(activity)
                list = RecyclerView(activity).apply {
                    layoutManager = manager
                    this.adapter = adapter
                    itemAnimator = null
                    setItemViewCacheSize(6)
                }
                activity.setContentView(list)
            }
            await(scenario) {
                val holder = list.findViewHolderForAdapterPosition(0)
                val host = holder?.itemView?.let(::nodes)?.filterIsInstance<A2UICardHostView>()?.singleOrNull()
                if (host != null && (sdk(host)?.childCount ?: 0) > 0 && host.height > host.context.dp(200)) {
                    first = host
                    instance = sdk(host)?.instanceId
                    true
                } else false
            }
            scenario.onActivity { manager.scrollToPositionWithOffset(1, 0) }
            await(scenario) { manager.findFirstVisibleItemPosition() == 1 && !first.isAttachedToWindow }
            scenario.onActivity {
                assertEquals(instance, sdk(first)?.instanceId)
                manager.scrollToPositionWithOffset(0, 0)
            }
            await(scenario) { manager.findFirstVisibleItemPosition() == 0 && first.isAttachedToWindow }
            scenario.onActivity {
                val host = nodes(list.findViewHolderForAdapterPosition(0)!!.itemView).filterIsInstance<A2UICardHostView>().single()
                assertSame(first, host)
                assertEquals(instance, sdk(host)?.instanceId)
            }
            (1..15).forEach { position ->
                scenario.onActivity { manager.scrollToPositionWithOffset(position, 0) }
                await(scenario) {
                    val item = list.findViewHolderForAdapterPosition(position)?.itemView
                    val host = item?.let(::nodes)?.filterIsInstance<A2UICardHostView>()?.singleOrNull()
                    host != null && (sdk(host)?.childCount ?: 0) > 0 && !list.isLayoutRequested
                }
            }
            await(scenario) { sdk(first) == null }
            scenario.onActivity {
                adapter.releaseAll()
                assertTrue(nodes(list).filterIsInstance<A2UISurfaceView>().isEmpty())
                list.adapter = null
            }
        }
    }

    @Test fun coldRenderStartsDuringScrollingWithoutLoadingText() {
        ActivityScenario.launch(AIChatActivity::class.java).use { scenario ->
            lateinit var list: RecyclerView
            lateinit var adapter: ChatMessageAdapter
            lateinit var host: A2UICardHostView
            val card = card()
            scenario.onActivity { activity ->
                adapter = ChatMessageAdapter(onEdit = {}, onResize = {}, onAction = {}, onLink = {})
                adapter.setScrolling(true)
                adapter.submit(ChatUiState(messages = listOf(ChatMessage("message", 1, "assistant", "completed", "run",
                    listOf(MessagePart(cardId = card.id)), "")), cards = mapOf(card.id to card)))
                list = RecyclerView(activity).apply {
                    layoutManager = LinearLayoutManager(activity)
                    this.adapter = adapter
                    itemAnimator = null
                }
                activity.setContentView(list)
            }
            await(scenario) { nodes(list).filterIsInstance<A2UICardHostView>().isNotEmpty() }
            scenario.onActivity {
                host = nodes(list).filterIsInstance<A2UICardHostView>().single()
                assertNotNull(sdk(host))
                assertFalse(nodes(host).filterIsInstance<android.widget.TextView>().any { it.text.contains("卡片加载中") })
                adapter.setScrolling(false)
            }
            await(scenario) { (sdk(host)?.childCount ?: 0) > 0 }
            scenario.onActivity { list.adapter = null; assertNull(sdk(host)) }
        }
    }

    @Test fun distantHistoryIsPreRenderedThenTransferredWithoutRebuilding() {
        ActivityScenario.launch(AIChatActivity::class.java).use { scenario ->
            lateinit var list: RecyclerView
            lateinit var staging: ChatHistoryPreloadView
            lateinit var manager: ChatHistoryLayoutManager
            lateinit var adapter: ChatMessageAdapter
            lateinit var warmed: A2UICardHostView
            var instance: String? = null
            val cards = (0 until 32).map(::card)
            val state = ChatUiState(sessionId = "warm-session", messages = cards.mapIndexed { index, card ->
                ChatMessage("warm-message-$index", index + 1, "assistant", "completed", "run-$index",
                    listOf(MessagePart(cardId = card.id)), "")
            }, cards = cards.associateBy { it.id })
            scenario.onActivity { activity ->
                adapter = ChatMessageAdapter(onEdit = {}, onResize = {}, onAction = {}, onLink = {})
                adapter.submit(state)
                manager = ChatHistoryLayoutManager(activity).apply { stackFromEnd = true }
                list = RecyclerView(activity).apply {
                    layoutManager = manager
                    this.adapter = adapter
                    itemAnimator = null
                    setItemViewCacheSize(12)
                    addOnScrollListener(object : RecyclerView.OnScrollListener() {
                        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) { adapter.preloadHistory(dy) }
                    })
                }
                staging = ChatHistoryPreloadView(activity)
                activity.setContentView(FrameLayout(activity).apply {
                    addView(list, FrameLayout.LayoutParams(-1, -1))
                    addView(staging, FrameLayout.LayoutParams(-1, -1).apply {
                        leftMargin = activity.dp(8)
                        rightMargin = activity.dp(8)
                    })
                })
                adapter.enableHistoryPreload(staging)
            }
            val deadline = SystemClock.elapsedRealtime() + 30000
            var ready = false
            while (!ready && SystemClock.elapsedRealtime() < deadline) {
                scenario.onActivity {
                    adapter.preloadHistory(-1)
                    (0 until staging.childCount).map { staging.getChildAt(it) }.filterIsInstance<A2UICardHostView>()
                        .firstOrNull { sdk(it)?.instanceId != null && it.hasRenderedContent &&
                            nodes(it).filterIsInstance<com.tencent.kuikly.core.render.android.expand.component.KRRichTextView>()
                                .any { node -> node.javaClass.getMethod("getText\$com_tencent_kuikly_open_core_render_android_release")
                                    .invoke(node)?.toString()?.contains("历史卡片 12 ·") == true } }?.let {
                            warmed = it
                            instance = sdk(it)?.instanceId
                            ready = true
                        }
                }
                if (!ready) Thread.sleep(50)
            }
            assertTrue("Distant card must render before scrolling to it", ready)
            scenario.onActivity {
                assertTrue(manager.findFirstVisibleItemPosition() > 12)
                assertEquals(View.INVISIBLE, staging.visibility)
                assertTrue(staging.childCount <= 24)
                assertTrue(warmed.height > warmed.minimumHeight)
                manager.scrollToPositionWithOffset(12, 0)
            }
            await(scenario) {
                val holder = list.findViewHolderForAdapterPosition(12)
                holder != null && nodes(holder.itemView).filterIsInstance<A2UICardHostView>().any { it === warmed }
            }
            scenario.onActivity {
                assertEquals(instance, sdk(warmed)?.instanceId)
                assertFalse(nodes(list).filterIsInstance<android.widget.TextView>().any { it.text.contains("卡片加载中") })
                adapter.submit(ChatUiState(sessionId = "new-session"))
                assertNull(sdk(warmed))
                assertEquals(0, staging.childCount)
                list.adapter = null
            }
        }
    }

    @Test fun sdkDefaultTeardownAndOptInRetentionStayDistinct() {
        ActivityScenario.launch(AIChatActivity::class.java).use { scenario ->
            lateinit var parent: LinearLayout
            lateinit var ordinary: A2UICardHostView
            lateinit var retained: A2UICardHostView
            var instance: String? = null
            scenario.onActivity { activity ->
                parent = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                ordinary = A2UICardHostView(activity).apply { bind(card(1)) }
                retained = A2UICardHostView(activity).apply { retainSurfaceOnDetach = true; bind(card(2)) }
                parent.addView(ordinary)
                parent.addView(retained)
                activity.setContentView(parent)
            }
            await(scenario) { (sdk(ordinary)?.childCount ?: 0) > 0 && (sdk(retained)?.childCount ?: 0) > 0 }
            scenario.onActivity {
                assertTrue(sdk(ordinary)!!.destroyOnDetach)
                assertFalse(sdk(retained)!!.destroyOnDetach)
                instance = sdk(retained)!!.instanceId
                parent.removeView(ordinary)
                parent.removeView(retained)
                assertNull(sdk(ordinary))
                assertEquals(instance, sdk(retained)!!.instanceId)
                parent.addView(retained)
                assertEquals(instance, sdk(retained)!!.instanceId)
                retained.releaseSurface()
                assertNull(sdk(retained))
            }
        }
    }
}
