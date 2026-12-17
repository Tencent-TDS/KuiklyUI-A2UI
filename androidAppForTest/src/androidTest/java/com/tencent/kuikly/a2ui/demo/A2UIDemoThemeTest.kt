package com.tencent.kuikly.a2ui.demo

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.Spinner
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView
import com.tencent.kuikly.a2ui.render.android.A2UITheme
import com.tencent.kuikly.a2ui.theme.A2UIThemeDefaults
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import com.tencent.kuikly.core.render.android.scheduler.KuiklyRenderCoreContextScheduler
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class A2UIDemoThemeTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext.applicationContext as A2UIDemoApplication

    @Before
    @After
    fun restoreDefaultTheme() {
        instrumentation.runOnMainSync {
            app.selectTheme(0)
            app.selectColorMode("light")
        }
        val settled = CountDownLatch(1)
        KuiklyRenderCoreContextScheduler.scheduleTask { settled.countDown() }
        assertTrue(settled.await(5, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
    }

    @Test
    fun themeListMapsFilesAndAppliesEveryThemeToNewPages() {
        val configuredFiles = app.assets.list(A2UIDemoApplication.THEME_CONFIG_DIR).orEmpty()
            .filter { Regex("^tokens[0-9]+\\.json$").matches(it) }
            .sortedBy { it.removePrefix("tokens").removeSuffix(".json").toInt() }
        assertTrue("Multiple theme files must be available", configuredFiles.size >= 2)
        assertEquals(configuredFiles.map { "${A2UIDemoApplication.THEME_CONFIG_DIR}/$it" },
            app.themeOptions.drop(1).map { it.assetPath })
        assertEquals("默认主题", app.themeOptions[0].name)
        ActivityScenario.launch(A2UIDemoActivity::class.java).use { home ->
            home.onActivity { activity ->
                val spinner = themeSpinner(activity.window.decorView)
                assertEquals(0, spinner.selectedItemPosition)
                assertEquals(app.themeOptions.map { it.name }, (0 until spinner.count).map { spinner.getItemAtPosition(it) })
            }
            for (index in 1 until app.themeOptions.size) {
                val option = app.themeOptions[index]
                val file = configuredFiles[index - 1]
                assertEquals("主题${file.removePrefix("tokens").removeSuffix(".json")}", option.name)
                selectTheme(home, index)
                home.recreate()
                home.onActivity { assertEquals(index, themeSpinner(it.window.decorView).selectedItemPosition) }
                val tokens = app.assets.open(requireNotNull(option.assetPath)).bufferedReader().use { it.readText() }
                assertNewPageTheme(home, tokens)
                home.onActivity { assertEquals(index, themeSpinner(it.window.decorView).selectedItemPosition) }
            }
            selectTheme(home, 0)
            assertNewPageTheme(home, A2UIThemeDefaults.JSON)
            home.onActivity { assertEquals(0, themeSpinner(it.window.decorView).selectedItemPosition) }
        }
    }

    @Test
    fun invalidGlobalThemeRestoresDefaultSelection() {
        ActivityScenario.launch(A2UIDemoActivity::class.java).use { home ->
            selectTheme(home, 1)
            selectColorMode(home, "dark")
            home.onActivity { A2UITheme.setDefaultTheme("""{"colors":{}}""") }
            var restored = false
            for (attempt in 0 until 100) {
                instrumentation.waitForIdleSync()
                home.onActivity { activity ->
                    restored = app.selectedThemeIndex == 0 && themeSpinner(activity.window.decorView).selectedItemPosition == 0
                }
                if (restored) break
                Thread.sleep(50)
            }
            assertTrue("Rejected theme must reset the global selection", restored)
            home.onActivity {
                assertEquals("dark", app.colorMode)
                assertEquals(1, colorModeSpinner(it.window.decorView).selectedItemPosition)
            }
            assertNewPageTheme(home, A2UIThemeDefaults.JSON, "dark")
        }
    }

    @Test
    fun invalidSelectionKeepsPreviouslyAppliedTheme() {
        ActivityScenario.launch(A2UIDemoActivity::class.java).use { home ->
            selectTheme(home, 1)
            home.onActivity { app.selectTheme(Int.MAX_VALUE) }
            instrumentation.waitForIdleSync()
            home.onActivity {
                assertEquals(1, app.selectedThemeIndex)
                assertEquals(1, themeSpinner(it.window.decorView).selectedItemPosition)
            }
            val tokens = app.assets.open(requireNotNull(app.themeOptions[1].assetPath)).bufferedReader().use { it.readText() }
            assertNewPageTheme(home, tokens)
        }
    }

    @Test
    fun dayAndNightSelectionsSurviveThemeChangesAndHomeRecreation() {
        ActivityScenario.launch(A2UIDemoActivity::class.java).use { home ->
            home.onActivity { activity ->
                val spinner = colorModeSpinner(activity.window.decorView)
                assertEquals(listOf("日间", "夜间"), (0 until spinner.count).map { spinner.getItemAtPosition(it) })
                assertEquals(0, spinner.selectedItemPosition)
            }
            for (mode in listOf("dark", "light")) {
                selectColorMode(home, mode)
                for (index in app.themeOptions.indices.reversed()) {
                    selectTheme(home, index)
                    home.recreate()
                    home.onActivity {
                        assertEquals(index, themeSpinner(it.window.decorView).selectedItemPosition)
                        assertEquals(mode, app.colorMode)
                        assertEquals(if (mode == "dark") 1 else 0, colorModeSpinner(it.window.decorView).selectedItemPosition)
                    }
                    val tokens = app.themeOptions[index].assetPath?.let { path ->
                        app.assets.open(path).bufferedReader().use { it.readText() }
                    } ?: A2UIThemeDefaults.JSON
                    assertNewPageTheme(home, tokens, mode)
                    home.onActivity {
                        assertEquals(index, themeSpinner(it.window.decorView).selectedItemPosition)
                        assertEquals(if (mode == "dark") 1 else 0, colorModeSpinner(it.window.decorView).selectedItemPosition)
                    }
                }
            }
        }
    }

    @Test
    fun invalidColorModeKeepsPreviousModeAndTheme() {
        ActivityScenario.launch(A2UIDemoActivity::class.java).use { home ->
            selectTheme(home, 1)
            selectColorMode(home, "dark")
            home.onActivity { app.selectColorMode("invalid") }
            instrumentation.waitForIdleSync()
            home.onActivity {
                assertEquals("dark", app.colorMode)
                assertEquals(1, app.selectedThemeIndex)
                assertEquals(1, colorModeSpinner(it.window.decorView).selectedItemPosition)
            }
            val tokens = app.assets.open(requireNotNull(app.themeOptions[1].assetPath)).bufferedReader().use { it.readText() }
            assertNewPageTheme(home, tokens, "dark")
        }
    }

    private fun assertNewPageTheme(home: ActivityScenario<A2UIDemoActivity>, json: String, mode: String = "light") {
        val expected = JSONObject(json)
        val monitor = instrumentation.addMonitor(A2UIComponentTestActivity::class.java.name, null, false)
        var page: A2UIComponentTestActivity? = null
        try {
            home.onActivity { activity ->
                val title = descendants(activity.window.decorView).filterIsInstance<TextView>()
                    .single { it.text.toString() == "示例展示" }
                assertTrue((title.parent.parent as View).performClick())
            }
            val activity = monitor.waitForActivityWithTimeout(5000) as? A2UIComponentTestActivity
            page = activity
            requireNotNull(activity) { "Home entry must open the existing examples" }
            var surface: A2UISurfaceView? = null
            var text: EditText? = null
            for (attempt in 0 until 100) {
                instrumentation.waitForIdleSync()
                instrumentation.runOnMainSync {
                    val badge = descendants(activity.window.decorView).filterIsInstance<TextView>()
                        .single { it.text.toString() == "scaffold-simple-login-form.json" }
                    val row = badge.parent as View
                    val container = row.parent as ViewGroup
                    surface = ((container.indexOfChild(row) + 1) until container.childCount).asSequence()
                        .flatMap { descendants(container.getChildAt(it)) }
                        .filterIsInstance<A2UISurfaceView>().firstOrNull()?.takeIf { it.childCount > 0 }
                    text = surface?.let { descendants(it).filterIsInstance<EditText>().firstOrNull() }
                }
                if (surface != null && text != null) break
                Thread.sleep(100)
            }
            val rendered = requireNotNull(surface) { "Existing login example must render" }
            assertTrue("Existing login example must render its native input", text != null)
            instrumentation.runOnMainSync {
                val color = expected.getJSONObject("colors").getJSONObject("text_primary").getString(mode)
                assertEquals(Color.parseColor(color), requireNotNull(text).currentTextColor)
            }
            val values = AtomicReference<List<Any?>>()
            val settled = CountDownLatch(1)
            rendered.runOnContextThread {
                val resolver = A2UIThemeResolver()
                values.set(listOf(
                    resolver.color("brand_primary"), resolver.color("bg_primary"),
                    resolver.typography("body")["fontSize"], resolver.shape("card_corner_radius")
                ))
                settled.countDown()
            }
            assertTrue("Theme must be readable on the Context Thread", settled.await(5, TimeUnit.SECONDS))
            val actual = values.get()
            assertEquals(expected.getJSONObject("colors").getJSONObject("brand_primary").getString(mode), actual[0])
            assertEquals(expected.getJSONObject("colors").getJSONObject("bg_primary").getString(mode), actual[1])
            assertEquals(expected.getJSONObject("typography").getJSONObject("body").getDouble("size").toFloat(), (actual[2] as Number).toFloat(), 0.01f)
            assertEquals(expected.getJSONObject("shape").getDouble("card_corner_radius").toFloat(), (actual[3] as Number).toFloat(), 0.01f)
        } finally {
            instrumentation.runOnMainSync { page?.finish() }
            instrumentation.removeMonitor(monitor)
            instrumentation.waitForIdleSync()
        }
    }

    private fun selectTheme(home: ActivityScenario<A2UIDemoActivity>, index: Int) {
        home.onActivity { themeSpinner(it.window.decorView).setSelection(index) }
        instrumentation.waitForIdleSync()
        home.onActivity {
            assertEquals(index, app.selectedThemeIndex)
            assertEquals(index, themeSpinner(it.window.decorView).selectedItemPosition)
        }
    }

    private fun selectColorMode(home: ActivityScenario<A2UIDemoActivity>, mode: String) {
        val index = if (mode == "dark") 1 else 0
        home.onActivity { colorModeSpinner(it.window.decorView).setSelection(index) }
        instrumentation.waitForIdleSync()
        home.onActivity {
            assertEquals(mode, app.colorMode)
            assertEquals(index, colorModeSpinner(it.window.decorView).selectedItemPosition)
        }
    }

    private fun colorModeSpinner(view: View): Spinner = descendants(view).filterIsInstance<Spinner>()
        .single { it.contentDescription == "选择日夜模式" }

    private fun themeSpinner(view: View): Spinner = descendants(view).filterIsInstance<Spinner>()
        .single { it.contentDescription == "选择应用主题" }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) yieldAll(descendants(view.getChildAt(index)))
        }
    }
}
