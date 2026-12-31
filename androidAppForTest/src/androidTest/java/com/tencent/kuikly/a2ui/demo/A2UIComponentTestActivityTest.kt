package com.tencent.kuikly.a2ui.demo

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView
import com.tencent.kuikly.core.global.GlobalFunctions
import com.tencent.kuikly.core.manager.BridgeManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class A2UIComponentTestActivityTest {
    @Test
    fun directV10DirectoryRendersNativeContent() {
        assertDirectoryRenders("v1_0/a2ui_function_tests/required")
    }

    @Test
    fun existingRootAndSubdirectoryEntryStillRendersNativeContent() {
        assertDirectoryRenders("v1_0/a2ui_function_tests", "required")
    }

    @Test
    fun migratedWeatherRendersNativeContent() {
        assertDirectoryRenders("v1_0/a2ui_examples")
    }

    @Test
    fun migratedChildListRendersNativeContent() {
        assertDirectoryRenders("v1_0/a2ui_databinding_tests/03_child_list_template")
    }

    @Test
    fun cardPagesRenderNativeContent() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        val files = listOf(
            "agenda.json", "contact-form.json", "shenzhen-weather.json", "team-building-vote.json",
            "todo-task.json", "travel-plan.json", "yangtaishan-hiking.json",
        )
        assertEquals(files, assets.list("v1_0/a2ui_pages").orEmpty().sorted())
        assertTrue(assets.list("v1_0/a2ui_examples").orEmpty().none { it == "travel-plan.json" })
        assertTrue(assets.list("v1_0/a2ui_agenda").orEmpty().isEmpty())
        for (file in files) {
            assertDirectoryRenders("v1_0/a2ui_pages", sampleFile = file)
        }
    }

    @Test
    fun dailyAgendaInlineMessageResolvesHeaderAndAllTemplateRows() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        val document = JSONObject(assets.open("v1_0/a2ui_pages/agenda.json").bufferedReader().use { it.readText() })
        val envelopes = document.getJSONArray("messages")
        assertEquals(1, envelopes.length())
        val envelope = envelopes.getJSONObject(0)
        assertEquals("1.0", envelope.getString("version"))
        val surface = envelope.getJSONObject("createSurface")
        assertEquals("kuikly_a2ui_catalog_v1_0.json", surface.getString("catalogId"))
        assertEquals(15, surface.getJSONArray("components").length())
        val agenda = surface.getJSONObject("dataModel").getJSONObject("agenda")
        val adapter = A2UIProtocolAdapter().apply {
            strictV10 = true
            onProtocolError = { error("Unexpected agenda protocol error: $it") }
        }
        val messages = adapter.convertMessage(requireNotNull(SimpleJsonParser.parse(envelope.toString())))
        val created = messages.filter { it.type == A2UIMessageType.CREATE_COMPONENT }
        val texts = created.mapNotNull { it.props?.get("text")?.toString() }
        assertEquals(12, texts.size)
        assertTrue(texts.contains("今日日程"))
        assertTrue(texts.contains(agenda.getString("dateLabel")))
        assertTrue(texts.contains(agenda.getString("summary")))
        val list = created.single { it.viewName == "KRScrollView" }
        val rows = created.filter { it.parentTag == list.tag }
        val items = agenda.getJSONArray("items")
        assertEquals(3, rows.size)
        assertEquals(items.length(), rows.size)
        assertEquals(listOf(0, 1, 2), rows.map { it.index })
        rows.forEachIndexed { index, row ->
            val tags = mutableSetOf(row.tag)
            val rowTexts = created.filter {
                if (it.parentTag in tags) {
                    tags.add(it.tag)
                    true
                } else false
            }.mapNotNull { it.props?.get("text")?.toString() }
            val item = items.getJSONObject(index)
            assertEquals(listOf(item.getString("time"), item.getString("title"), item.getString("location")), rowTexts)
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun standaloneTimersUsePagerContextAndRespectCancellationAndDestroy() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val intent = Intent(context, A2UIComponentTestActivity::class.java).apply {
            putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, "v1_0/a2ui_databinding_tests/03_child_list_template")
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, "")
        }
        ActivityScenario.launch<A2UIComponentTestActivity>(intent).use { scenario ->
            lateinit var surface: A2UISurfaceView
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                surface = descendants(activity.window.decorView).filterIsInstance<A2UISurfaceView>().single()
            }
            val fired = CountDownLatch(1)
            val correctContext = AtomicBoolean(false)
            val calls = AtomicInteger(0)
            surface.runOnContextThread {
                val ref = GlobalFunctions.createFunction(surface.instanceId) {
                    correctContext.set(Looper.myLooper() != Looper.getMainLooper() && BridgeManager.currentPageId == surface.instanceId)
                    calls.incrementAndGet()
                    fired.countDown()
                    false
                }
                BridgeManager.setTimeout(surface.instanceId, 16f, ref)
            }
            assertTrue("Native timer must dispatch its real Core callback", fired.await(3, TimeUnit.SECONDS))
            assertTrue("Callback must run in the owning pager Context", correctContext.get())
            val cancelled = CountDownLatch(1)
            surface.runOnContextThread {
                val ref = GlobalFunctions.createFunction(surface.instanceId) { calls.incrementAndGet(); false }
                BridgeManager.setTimeout(surface.instanceId, 16f, ref)
                GlobalFunctions.destroyGlobalFunction(surface.instanceId, ref)
                val barrier = GlobalFunctions.createFunction(surface.instanceId) { cancelled.countDown(); false }
                BridgeManager.setTimeout(surface.instanceId, 100f, barrier)
            }
            assertTrue(cancelled.await(3, TimeUnit.SECONDS))
            assertEquals("Cancelled callback must not fire", 1, calls.get())
            val scheduled = CountDownLatch(1)
            surface.runOnContextThread {
                val ref = GlobalFunctions.createFunction(surface.instanceId) { calls.incrementAndGet(); false }
                BridgeManager.setTimeout(surface.instanceId, 300f, ref)
                scheduled.countDown()
            }
            assertTrue(scheduled.await(3, TimeUnit.SECONDS))
            scenario.onActivity { surface.destroy() }
            Thread.sleep(500)
            assertEquals("Destroyed surface must not receive pending callbacks", 1, calls.get())
        }
    }

    @Test
    fun everyVersionedAssetCanBeListedReadAndValidatedOnDevice() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        fun visit(directory: String): Int {
            var count = 0
            for (name in assets.list(directory).orEmpty()) {
                val path = "$directory/$name"
                if (name.endsWith(".json")) {
                    val document = JSONObject(assets.open(path).bufferedReader().use { it.readText() })
                    if (directory == A2UIDemoApplication.THEME_CONFIG_DIR) {
                        for (section in listOf("colors", "typography", "shape")) {
                            assertTrue("Missing theme section: $section", document.getJSONObject(section).length() > 0)
                        }
                        continue
                    }
                    val messages = document.getJSONArray("messages")
                    A2UIDemoAssetVersion.validate((0 until messages.length()).map {
                        messages.optJSONObject(it)?.optString("version")
                    }, directory)
                    count++
                } else if (assets.list(path).orEmpty().isNotEmpty()) {
                    count += visit(path)
                }
            }
            return count
        }
        assertTrue(visit("v1_0") > 0)
        assertTrue("Legacy assets must not be packaged", assets.list("v0_9").orEmpty().isEmpty())
    }

    private fun assertDirectoryRenders(root: String, child: String = "", sampleFile: String? = null) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = if (child.isEmpty()) root else "$root/$child"
        val expectedCount = A2UIDemoAssetPath.selectJsonFiles(context.assets.list(directory).orEmpty().toList(), sampleFile).size
        assertTrue("Missing test assets: $directory", expectedCount > 0)
        val intent = Intent(context, A2UIComponentTestActivity::class.java).apply {
            putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, root)
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, child)
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME, directory.substringAfterLast('/'))
            if (sampleFile != null) putExtra(A2UIComponentTestActivity.EXTRA_SAMPLE_FILE, sampleFile)
        }
        ActivityScenario.launch<A2UIComponentTestActivity>(intent).use { scenario ->
            var state = ""
            repeat(100) {
                instrumentation.waitForIdleSync()
                var ready = false
                scenario.onActivity { activity ->
                    val surfaces = descendants(activity.window.decorView).filterIsInstance<A2UISurfaceView>().toList()
                    state = "surfaces=${surfaces.size}, expected=$expectedCount, content=${surfaces.map { "${it.width}x${it.height}/${it.childCount}" }}"
                    ready = surfaces.size == expectedCount && surfaces.all { it.width > 0 && it.height > 0 && it.childCount > 0 }
                }
                if (ready) return
                Thread.sleep(100)
            }
            scenario.onActivity { activity ->
                val surfaces = descendants(activity.window.decorView).filterIsInstance<A2UISurfaceView>().toList()
                assertEquals("$directory: $state", expectedCount, surfaces.size)
                assertTrue("$directory: $state", surfaces.all { it.width > 0 && it.height > 0 && it.childCount > 0 })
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
