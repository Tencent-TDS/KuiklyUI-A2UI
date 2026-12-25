package com.tencent.kuikly.a2ui.demo

import android.app.Activity
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class A2UIComposeReplicaDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation get() = instrumentation.uiAutomation

    private fun nodes(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> = buildList {
        add(node)
        for (index in 0 until node.childCount) node.getChild(index)?.let { addAll(nodes(it)) }
    }

    private fun find(label: String, exact: Boolean = true): AccessibilityNodeInfo? = automation.rootInActiveWindow?.let { root ->
        nodes(root).firstOrNull { node ->
            listOfNotNull(node.text?.toString(), node.contentDescription?.toString()).any { if (exact) it == label else label in it }
        }
    }

    private fun await(label: String, exact: Boolean = true): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 15000
        while (SystemClock.uptimeMillis() < deadline) {
            find(label, exact)?.let { return it }
            SystemClock.sleep(100)
        }
        error("Missing '$label': ${automation.rootInActiveWindow?.let { nodes(it).map { node -> node.contentDescription ?: node.text } }}")
    }

    private fun touch(label: String) {
        val bounds = Rect()
        await(label).getBoundsInScreen(bounds)
        val time = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, bounds.exactCenterX(), bounds.exactCenterY(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.sendPointerSync(event)
            event.recycle()
        }
        SystemClock.sleep(400)
    }

    private fun capture(name: String) {
        val bitmap = requireNotNull(automation.takeScreenshot())
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "compose-replicas").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun open(type: Class<out Activity>, extras: Map<String, String> = emptyMap()): Activity {
        val intent = Intent(instrumentation.targetContext, type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        extras.forEach { (key, value) -> intent.putExtra(key, value) }
        return instrumentation.startActivitySync(intent).also { instrumentation.waitForIdleSync(); SystemClock.sleep(1000) }
    }

    private fun runPage(type: Class<out Activity>, extras: Map<String, String> = emptyMap(), test: () -> Unit) {
        val activity = open(type, extras)
        try { test() } catch (failure: Throwable) {
            capture("failed-${type.simpleName}-${extras["a2uiPageName"] ?: extras[A2UIComponentTestActivity.EXTRA_COMPONENT_DIR] ?: "default"}")
            throw failure
        } finally { instrumentation.runOnMainSync { activity.finish() }; instrumentation.waitForIdleSync() }
    }

    @Test
    fun onlyComposeRoutesCanBeAttached() {
        val replicas = mapOf(
            "A2UISurfaceDemo" to "A2UIComposeSurfaceDemo", "A2UICaseList" to "A2UIComposeCaseList",
            "A2UIChartDemo" to "A2UIComposeChartDemo", "A2UITableDemo" to "A2UIComposeTableDemo",
            "A2UIRpcDemo" to "A2UIComposeRpcDemo", "A2UICustomDSL" to "A2UIComposeCustomDSL"
        )
        assertEquals(replicas, ComposePageRoutes.replicas)
        replicas.forEach { (alias, page) ->
            assertEquals(page, ComposePageRoutes.resolve(alias))
            assertEquals(page, ComposePageRoutes.resolve(page))
        }
        ComposePageDemoActivity.COMPOSE_PAGES.keys.forEach { page -> assertEquals(page, ComposePageRoutes.resolve(page)) }
        for (page in listOf("ComposeSamplePager", "A2UIComposeSample", "A2UICustomDSLPager", "A2UISurfaceDemoPager", "A2UIComposeUnknown", "")) {
            assertTrue("Must reject unlisted/legacy page: $page", runCatching { ComposePageRoutes.resolve(page) }.exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test
    fun migratedExamplesHaveOneDirectoryAndWeatherIsPureCompose() {
        assertEquals(9, ComposePageDemoActivity.COMPOSE_PAGES.size)
        runPage(A2UIDemoActivity::class.java) {
            await("A2UI · Compose Page")
            assertTrue(find("Kuikly Page", false) == null)
        }
        runPage(ComposeExamplesActivity::class.java) {
            touch("Compose 天气卡片接入")
            await("宿主：Compose Page", false)
            await("深圳 · 今日天气", false)
            capture("weather")
            automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            await("Compose 页面接入示例")
        }
    }

    @Test
    fun originalCardSceneKeepsControlSizeAndAppends() {
        runPage(A2UISurfaceDSLDemoActivity::class.java) {
            val bounds = Rect()
            await("+ Add new AI card").getBoundsInScreen(bounds)
            val density = instrumentation.targetContext.resources.displayMetrics.density
            assertTrue("Original control height must remain 44dp: $bounds", kotlin.math.abs(bounds.height() / density - 44f) < 2f)
            val temperature = Rect()
            await("15").getBoundsInScreen(temperature)
            assertTrue("Negative letter spacing must not collapse temperature: $temperature", temperature.width() / density > 40f)
            val day = Rect()
            await("28").getBoundsInScreen(day)
            assertTrue("Calendar digits must retain both glyphs: $day", day.width() / density > 30f)
            capture("cards-initial")
            touch("+ Add new AI card")
            await("Last A2UI action:", false)
            capture("cards-appended")
        }
    }

    @Test
    fun sharedThemeAndColorModeUpdateMountedComposeCards() {
        val app = instrumentation.targetContext.applicationContext as A2UIDemoApplication
        assertTrue(app.themeOptions.size > 1)
        fun select(index: Int, mode: String) {
            instrumentation.runOnMainSync { app.selectTheme(index); app.selectColorMode(mode) }
            val completed = java.util.concurrent.CountDownLatch(1)
            val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>()
            com.tencent.kuikly.core.render.android.scheduler.KuiklyRenderCoreContextScheduler.scheduleTask {
                try {
                    val expected = app.themeOptions[index].assetPath?.let { app.assets.open(it).bufferedReader().use { reader -> reader.readText() } }
                        ?: com.tencent.kuikly.a2ui.theme.A2UIThemeDefaults.JSON
                    assertEquals(expected, com.tencent.kuikly.a2ui.demo.pages.A2UIComposeDemoHost.themeTokens)
                    assertEquals(mode, com.tencent.kuikly.a2ui.theme.A2UITheme.mode)
                } catch (error: Throwable) { failure.set(error) } finally { completed.countDown() }
            }
            assertTrue("Theme context update timed out", completed.await(10, java.util.concurrent.TimeUnit.SECONDS))
            failure.get()?.let { throw it }
            instrumentation.waitForIdleSync()
            SystemClock.sleep(500)
        }
        try {
            runPage(A2UISurfaceDSLDemoActivity::class.java) {
                await("+ Add new AI card")
                select(1, "dark")
                await("+ Add new AI card")
                capture("cards-theme-dark")
                select(0, "light")
                touch("+ Add new AI card")
                await("Last A2UI action:", false)
                capture("cards-theme-restored")
            }
        } finally { select(0, "light") }
    }

    @Test
    fun originalChartControlsUpdateAndClear() {
        runPage(A2UISurfaceDSLDemoActivity::class.java, mapOf("a2uiPageName" to "A2UIChartDemo")) {
            await("动画开关")
            capture("chart-initial")
            touch("更新数据")
            await("数据已更新；更新动画是重播入场，不是旧值插值")
            touch("清空数据")
            await("数据已清空；点更新数据重新填充")
            capture("chart-cleared")
        }
    }

    @Test
    fun originalTableControlsAndNaturalHeightRender() {
        runPage(A2UISurfaceDSLDemoActivity::class.java, mapOf("a2uiPageName" to "A2UITableDemo")) {
            await("内置 Table · 轻量文本表格")
            await("苹果, 12, true")
            capture("table-initial")
            touch("更新数据")
            await("已更新第 1 轮数据；全部单元格按字符串展示")
            touch("清空")
            capture("table-cleared")
        }
    }

    @Test
    fun originalRpcUsesBothWireDirections() {
        runPage(A2UIRpcDemoActivity::class.java) {
            touch("Mock agent → getGreeting(\"Ada\")")
            await("Inbound getGreeting", false)
            touch("Fetch user from agent (id=42)")
            await("fetchUser result:", false)
            capture("rpc-roundtrip")
        }
    }

    @Test
    fun originalCustomDslControlsAndModelRemainInteractive() {
        runPage(A2UISurfaceDSLDemoActivity::class.java, mapOf("a2uiPageName" to "A2UICustomDSL")) {
            await("模型更新")
            capture("custom-initial")
            touch("模型更新")
            await("已发送第 1 轮 updateDataModel", false)
            touch("切换绑定路径")
            await("编辑器绑定 /alternate", false)
            touch("字面量 / 恢复")
            await("编辑器已换成字面量", false)
            capture("custom-literal")
        }
    }

    @Test
    fun originalFormalCasesAndIconsUseSameResources() {
        runPage(A2UIComponentTestActivity::class.java, mapOf(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME to "Text",
            A2UIComponentTestActivity.EXTRA_COMPONENT_DIR to "text")) {
            await("Text 组件测试")
            await("Last A2UI action:", false)
            capture("formal-text")
        }
        runPage(CustomIconDemoActivity::class.java) {
            await("宿主：Compose Page（A2UIComposeCaseList）", false)
            assertTrue(find("Kuikly Page", false) == null)
            await("已注册 Icon（Compose Image）", false)
            await("Last A2UI action:", false)
            val icon = Rect()
            await("star").getBoundsInScreen(icon)
            val density = instrumentation.targetContext.resources.displayMetrics.density
            assertTrue("Registered Icon must preserve explicit 48dp size: $icon", kotlin.math.abs(icon.width() / density - 48f) < 2f)
            await("camera")
            capture("registered-icons")
        }
        runPage(A2UIComponentTestActivity::class.java, mapOf(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME to "MyA2UIView",
            A2UIComponentTestActivity.EXTRA_COMPONENT_DIR to "02_my_view", A2UIComponentTestActivity.EXTRA_ROOT_DIR to "a2ui_custom_components",
            A2UIComponentTestActivity.EXTRA_TITLE_SUFFIX to "自定义组件")) {
            await("Hello from MyA2UIView!", false)
            capture("formal-custom-view")
        }
    }

    @Test
    fun functionMetadataExecutesOriginalFormalCases() {
        runPage(A2UIComponentTestActivity::class.java, mapOf(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME to "String 返回值",
            A2UIComponentTestActivity.EXTRA_COMPONENT_DIR to "01_string_return",
            A2UIComponentTestActivity.EXTRA_ROOT_DIR to "a2ui_custom_functions",
            A2UIComponentTestActivity.EXTRA_TITLE_SUFFIX to "自定义函数")) {
            await("Last A2UI action:", false)
            await("Hello,", false)
            assertTrue("Function execution must not fail", find("No pure Compose function implementation", false) == null)
            capture("formal-functions")
        }
    }
}
