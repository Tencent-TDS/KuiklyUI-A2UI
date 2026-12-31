package com.tencent.kuikly.a2ui.demo

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class A2UICardCasesNavigationTest {
    private val cards = listOf(
        "agenda.json" to "今日日程",
        "contact-form.json" to "填写联系信息",
        "shenzhen-weather.json" to "深圳天气",
        "team-building-vote.json" to "年度团建目的地投票",
        "todo-task.json" to "待办任务",
        "travel-plan.json" to "重庆三日游玩规划",
        "yangtaishan-hiking.json" to "阳台山登山攻略",
    )

    @Test
    fun homeOpensCardListWithoutRenderingCards() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = instrumentation.addMonitor(A2UIAssetBrowserActivity::class.java.name, null, false)
        try {
            ActivityScenario.launch(A2UIDemoActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    var entry: View = descendants(activity.window.decorView).filterIsInstance<TextView>().single { it.text.toString() == "卡片用例" }
                    while (!entry.hasOnClickListeners()) entry = entry.parent as View
                    assertTrue(entry.performClick())
                }
                val browser = requireNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 5000))
                instrumentation.waitForIdleSync()
                instrumentation.runOnMainSync {
                    assertEquals("v1_0/a2ui_pages", browser.intent.getStringExtra(A2UIAssetBrowserActivity.EXTRA_DIRECTORY))
                    assertTrue(browser.intent.getBooleanExtra(A2UIAssetBrowserActivity.EXTRA_CARD_CASES, false))
                    assertTrue(descendants(browser.window.decorView).filterIsInstance<A2UISurfaceView>().none())
                    val list = descendants(browser.window.decorView).filterIsInstance<ListView>().single()
                    assertEquals(cards.size, list.adapter.count)
                    browser.finish()
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { assertFalse(it.isFinishing) }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun eachCardOpensAloneAndReturnsToTheList() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val intent = Intent(context, A2UIAssetBrowserActivity::class.java).apply {
            putExtra(A2UIAssetBrowserActivity.EXTRA_DIRECTORY, "v1_0/a2ui_pages")
            putExtra(A2UIAssetBrowserActivity.EXTRA_CARD_CASES, true)
        }
        ActivityScenario.launch<A2UIAssetBrowserActivity>(intent).use { scenario ->
            for ((index, cardCase) in cards.withIndex()) {
                val (file, name) = cardCase
                val monitor = instrumentation.addMonitor(A2UIComponentTestActivity::class.java.name, null, false)
                try {
                    instrumentation.waitForIdleSync()
                    scenario.onActivity { browser ->
                        assertTrue(descendants(browser.window.decorView).filterIsInstance<A2UISurfaceView>().none())
                        val list = descendants(browser.window.decorView).filterIsInstance<ListView>().single()
                        assertEquals("$name\n$file", list.adapter.getItem(index))
                        assertTrue(list.performItemClick(null, index, list.adapter.getItemId(index)))
                    }
                    val card = requireNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 5000))
                    var ready = false
                    for (attempt in 0 until 100) {
                        instrumentation.waitForIdleSync()
                        instrumentation.runOnMainSync {
                            assertEquals(file, card.intent.getStringExtra(A2UIComponentTestActivity.EXTRA_SAMPLE_FILE))
                            assertEquals(name, card.intent.getStringExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME))
                            val surfaces = descendants(card.window.decorView).filterIsInstance<A2UISurfaceView>().toList()
                            ready = surfaces.size == 1 && surfaces.single().let { it.width > 0 && it.height > 0 && it.childCount > 0 }
                        }
                        if (ready) break
                        Thread.sleep(100)
                    }
                    assertTrue("Only $file should render on its own page", ready)
                    instrumentation.runOnMainSync {
                        assertTrue(descendants(card.window.decorView).filterIsInstance<TextView>().single { it.text.toString() == "←" }.performClick())
                    }
                    instrumentation.waitForIdleSync()
                    scenario.onActivity { browser ->
                        assertFalse(browser.isFinishing)
                        assertEquals(cards.size, descendants(browser.window.decorView).filterIsInstance<ListView>().single().adapter.count)
                        assertTrue(descendants(browser.window.decorView).filterIsInstance<A2UISurfaceView>().none())
                    }
                } finally {
                    instrumentation.removeMonitor(monitor)
                }
            }
        }
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) yieldAll(descendants(view.getChildAt(index)))
        }
    }
}
