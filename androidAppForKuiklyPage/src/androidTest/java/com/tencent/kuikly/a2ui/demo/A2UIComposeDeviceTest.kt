package com.tencent.kuikly.a2ui.demo

import android.app.Activity
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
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
        error("Missing device node '$label': ${automation.rootInActiveWindow?.let { nodes(it).map { node -> node.contentDescription ?: node.text } }}")
    }

    private fun click(label: String) {
        assertTrue("Could not activate '$label'", await(label).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        SystemClock.sleep(300)
    }

    private fun open(page: String): Activity {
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

    @Test
    fun pureComposeRoutesMountUpdateAndReopen() {
        for (page in ComposePageDemoActivity.COMPOSE_PAGES.keys) {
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
