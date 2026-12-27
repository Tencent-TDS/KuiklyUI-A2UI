package com.tencent.kuikly.a2ui.demo

import android.app.Activity
import android.content.Intent
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class A2UIComposeDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation get() = instrumentation.uiAutomation

    private fun nodes(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> = buildList {
        add(node)
        for (index in 0 until node.childCount) node.getChild(index)?.let { addAll(nodes(it)) }
    }

    private fun find(label: String): AccessibilityNodeInfo? = automation.rootInActiveWindow?.let { root ->
        nodes(root).firstOrNull { it.text?.toString() == label || it.contentDescription?.toString() == label }
    }

    private fun await(label: String): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 15000
        while (SystemClock.uptimeMillis() < deadline) {
            find(label)?.let { return it }
            SystemClock.sleep(100)
        }
        val contextStacks = Thread.getAllStackTraces().filterKeys { it.name.contains("Context") }
            .entries.joinToString("\n") { (thread, stack) -> "${thread.name}:\n${stack.take(40).joinToString("\n")}" }
        error("Missing device node '$label': ${automation.rootInActiveWindow?.let { nodes(it).map { node -> node.contentDescription ?: node.text } }}\n$contextStacks")
    }

    private fun click(label: String) {
        assertTrue("Could not activate '$label'", await(label).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        SystemClock.sleep(300)
    }

    private fun open(page: String): Activity {
        android.util.Log.i("A2UIComposeDeviceTest", "Opening $page")
        val activity = instrumentation.startActivitySync(Intent(instrumentation.targetContext, ComposePageDemoActivity::class.java)
            .putExtra(ComposePageDemoActivity.PAGE_EXTRA, page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        await("单步")
        return activity
    }

    private fun capture(name: String) {
        val bitmap = automation.takeScreenshot() ?: error("Screenshot unavailable")
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "compose-device").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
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

    @Test
    fun touchRoutesMountUpdateAndReopen() {
        for (page in ComposePageDemoActivity.COMPOSE_PAGES.keys.filter { it != "A2UIComposeWeatherDemo" }) {
            val activity = open(page)
            try {
                capture("$page-touch-mounted")
                touch("单步")
                touch("重建")
                assertTrue(find("单步") != null)
                capture("$page-touch-recreated")
            } finally {
                instrumentation.runOnMainSync { activity.finish() }
                instrumentation.waitForIdleSync()
            }
        }
    }

    @Test
    fun everyPureComposeRouteRendersBusinessContentBeforeAndAfterRebuild() {
        val labels = linkedMapOf(
            "A2UIComposeComponents" to "Kuikly Compose A2UI",
            "A2UIComposeCards" to "深圳",
            "A2UIComposeBinding" to "输入与回写",
            "A2UIComposeCustom" to "业务折叠容器",
            "A2UIComposeList" to "模板行 0",
            "A2UIComposeTheme" to "主题面板一",
            "A2UIComposeProtocol" to "协议错误 / RPC 见下方日志",
            "A2UIComposeCoexistence" to "使用宿主 Composition，未嵌入 DSL Surface",
        )
        for ((page, label) in labels) {
            val activity = open(page)
            try {
                val bounds = Rect()
                await(label).getBoundsInScreen(bounds)
                assertTrue("$page has empty renderer content: $bounds", bounds.width() > 0 && bounds.height() > 0)
                touch("重建")
                await(label).getBoundsInScreen(bounds)
                assertTrue("$page rebuilt empty content: $bounds", bounds.width() > 0 && bounds.height() > 0)
            } finally {
                instrumentation.runOnMainSync { activity.finish() }
                instrumentation.waitForIdleSync()
            }
        }
    }

    @Test
    fun templateMutationsChangeActualTextAndHeight() {
        val activity = open("A2UIComposeList")
        try {
            await("模板行 0")
            touch("追加")
            touch("重排")
            val shortBounds = Rect()
            await("追加行 8").getBoundsInScreen(shortBounds)
            touch("长文")
            val longBounds = Rect()
            await((1..6).joinToString("\n") { "动态高度第 $it 行" }).getBoundsInScreen(longBounds)
            assertTrue("Text must grow on the actual device: $shortBounds -> $longBounds", longBounds.height() > shortBounds.height() * 2)
            capture("List-dynamic-height")
            touch("替换")
            await("替换行 0")
            touch("横向")
            await("替换行 0")
            capture("List-horizontal")
            touch("纵向")
            touch("重建")
            await("模板行 0")
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun themeTabsAndModalUseActualHost() {
        val activity = open("A2UIComposeTheme")
        try {
            await("主题面板一")
            touch("主题二")
            touch("主题")
            capture("Theme-markdown-font")
            touch("清主题")
            touch("打开主题弹层")
            await("主题弹层内容")
            capture("Theme-modal")
            touch("Close")
            assertTrue(find("主题弹层内容") == null)
            touch("主题一")
            await("主题面板一")
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun chartTypesAndTableActionsUseActualHost() {
        val activity = open("A2UIComposeCustom")
        try {
            for (type in listOf("pie", "doughnut", "line", "area", "bar", "scatter", "radar")) {
                touch(type)
                capture("Chart-$type")
                touch("单步")
                capture("Chart-$type-updated")
            }
            touch("table")
            val header = Rect()
            await("商品").getBoundsInScreen(header)
            val row = Rect()
            await("商品 0, 1").getBoundsInScreen(row)
            assertTrue(row.centerY() > header.centerY())
            touch("商品 0, 1")
            val deadline = SystemClock.uptimeMillis() + 5000
            while (SystemClock.uptimeMillis() < deadline && automation.rootInActiveWindow?.let { nodes(it).any { node -> "tableRowTap" in (node.contentDescription ?: node.text ?: "").toString() } } != true) {
                SystemClock.sleep(100)
            }
            assertTrue(automation.rootInActiveWindow?.let { nodes(it).any { node -> "tableRowTap" in (node.contentDescription ?: node.text ?: "").toString() } } == true)
            capture("Table-row-action")
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun audioPlaybackFocusInterruptionAndRemoval() {
        val activity = open("A2UIComposeCustom")
        val manager = instrumentation.targetContext.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).build())
            .setOnAudioFocusChangeListener { }.build()
        try {
            touch("音频")
            val readyDeadline = SystemClock.uptimeMillis() + 40000
            while (SystemClock.uptimeMillis() < readyDeadline && find("Play")?.isEnabled != true) SystemClock.sleep(200)
            assertTrue("Real audio engine must prepare", find("Play")?.isEnabled == true)
            touch("Play")
            await("Pause")
            SystemClock.sleep(1200)
            assertTrue("Real MediaPlayer must be active", manager.isMusicActive)
            capture("Audio-playing")
            assertTrue("Competing system focus must be granted", manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            await("Play")
            val stoppedDeadline = SystemClock.uptimeMillis() + 5000
            while (SystemClock.uptimeMillis() < stoppedDeadline && manager.isMusicActive) SystemClock.sleep(100)
            assertTrue("Audio must pause on actual focus loss", !manager.isMusicActive)
            capture("Audio-focus-interrupted")
            manager.abandonAudioFocusRequest(focus)
            touch("Play")
            await("Pause")
            touch("删除")
            SystemClock.sleep(600)
            assertTrue("Removing surface must stop real playback", !manager.isMusicActive)
            assertTrue(find("Pause") == null)
            capture("Audio-removed")
        } finally {
            manager.abandonAudioFocusRequest(focus)
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    private fun containsText(text: String) = automation.rootInActiveWindow?.let { root ->
        nodes(root).any { text in (it.contentDescription ?: it.text ?: "").toString() }
    } == true

    private fun awaitText(text: String, timeout: Long = 30000) {
        val deadline = SystemClock.uptimeMillis() + timeout
        while (SystemClock.uptimeMillis() < deadline && !containsText(text)) SystemClock.sleep(100)
        assertTrue("Missing actual host text '$text'", containsText(text))
    }

    @Test
    fun imageDecodeCancelReplaceAndRemove() {
        val activity = open("A2UIComposeCustom")
        try {
            touch("图片")
            awaitText("image-decoded=sample")
            await("验收图片")
            capture("Image-decoded")
            touch("慢请求")
            await("图片任务：1")
            SystemClock.sleep(1000)
            touch("图片")
            awaitText("image-cancelled=slow", 5000)
            await("图片任务：0")
            await("验收图片")
            SystemClock.sleep(11000)
            assertTrue(!containsText("image-decoded=slow"))
            capture("Image-cancelled-replaced")
            touch("慢请求")
            await("图片任务：1")
            touch("删除")
            await("图片任务：0")
            assertTrue(find("验收图片") == null)
            capture("Image-removed")
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun pureComposeRoutesMountUpdateAndReopen() {
        for (page in ComposePageDemoActivity.COMPOSE_PAGES.keys.filter { it != "A2UIComposeWeatherDemo" }) {
            val activity = open(page)
            try {
                capture("$page-mounted")
                click("单步")
                click("重建")
                val bounds = Rect()
                await("单步").getBoundsInScreen(bounds)
                assertTrue("Mounted button has no bounds on $page", bounds.width() > 0 && bounds.height() > 0)
                capture("$page-recreated")
            } finally {
                instrumentation.runOnMainSync { activity.finish() }
                instrumentation.waitForIdleSync()
            }
        }
    }
}
