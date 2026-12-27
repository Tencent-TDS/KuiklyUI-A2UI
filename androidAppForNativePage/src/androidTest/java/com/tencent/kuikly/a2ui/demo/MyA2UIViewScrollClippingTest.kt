package com.tencent.kuikly.a2ui.demo

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MyA2UIViewScrollClippingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private fun descendants(view: View): List<View> = buildList {
        add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(descendants(view.getChildAt(index)))
    }
    private fun rect(view: View): Rect {
        val position = IntArray(2)
        view.getLocationOnScreen(position)
        return Rect(position[0], position[1], position[0] + view.width, position[1] + view.height)
    }
    private fun bitmap(view: View) = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
        view.draw(Canvas(it))
    }
    private fun assertOutsideUnchanged(root: View, target: View, band: Rect) {
        assertTrue("Empty pixel verification area", band.width() > 0 && band.height() > 0)
        assertTrue(band.left >= 0 && band.top >= 0 && band.right <= root.width && band.bottom <= root.height)
        val before = bitmap(root)
        val visibility = target.visibility
        val without = try {
            target.visibility = View.INVISIBLE
            bitmap(root)
        } finally { target.visibility = visibility }
        try {
            var changed = 0
            for (y in band.top until band.bottom) for (x in band.left until band.right) {
                if (before.getPixel(x, y) != without.getPixel(x, y)) changed++
            }
            assertEquals("Native scrolling paints above its viewport: $band", 0, changed)
        } finally { before.recycle(); without.recycle() }
    }
    private fun withPage(block: (View, ScrollView, MyA2UIView) -> Unit) {
        val activity = instrumentation.startActivitySync(Intent(instrumentation.targetContext, A2UIComponentTestActivity::class.java)
            .putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, "a2ui_custom_components")
            .putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, "02_my_view")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            var editor: MyA2UIView? = null
            val deadline = SystemClock.uptimeMillis() + 10000
            while (editor == null && SystemClock.uptimeMillis() < deadline) {
                instrumentation.runOnMainSync {
                    editor = descendants(activity.window.decorView).filterIsInstance<MyA2UIView>().singleOrNull { view ->
                        view.height > 0 && descendants(view).filterIsInstance<TextView>().any { it.text.startsWith("原生编辑 ·") }
                    }
                }
                if (editor == null) SystemClock.sleep(50)
            }
            instrumentation.runOnMainSync {
                val component = requireNotNull(editor) { "NativePage typed editor did not mount" }
                val root = activity.window.decorView
                val outer = descendants(root).filterIsInstance<ScrollView>().first()
                android.util.Log.i("MyA2UIViewClipTest", "component=${rect(component)} clip=${component.clipBounds} clipChildren=${component.clipChildren}")
                block(root, outer, component)
            }
        } finally { instrumentation.runOnMainSync { activity.finish() } }
    }
    @Test fun nativeInnerScrollNeverPaintsOverTheComponentsAboveIt() = withPage { root, outer, editor ->
        outer.scrollBy(0, (rect(editor).top - rect(outer).top - 80).coerceAtLeast(0))
        val panel = descendants(editor).filterIsInstance<ScrollView>().single()
        assertTrue("Native panel must genuinely overflow", panel.getChildAt(0).height > panel.height)
        val rootFrame = rect(root)
        val componentFrame = rect(editor)
        assertTrue(componentFrame.top - 25 > rect(outer).top)
        val band = Rect(componentFrame.left - rootFrame.left + 4, componentFrame.top - rootFrame.top - 25,
            componentFrame.right - rootFrame.left - 4, componentFrame.top - rootFrame.top - 2)
        val originalWidth = editor.width
        for (offset in listOf(60, 120, 180, 60, 0)) {
            panel.scrollTo(0, offset)
            assertEquals(offset, panel.scrollY)
            assertOutsideUnchanged(root, editor, band)
            assertEquals(originalWidth, editor.width)
        }
        assertTrue(editor.isShown)
        assertTrue(descendants(editor).filterIsInstance<TextView>().any { it.text.startsWith("原生编辑 ·") })
    }
    @Test fun nativePageScrollNeverPaintsOverTheFixedHeader() = withPage { root, outer, editor ->
        val viewport = rect(outer)
        val rootFrame = rect(root)
        val band = Rect(viewport.left - rootFrame.left + 2, viewport.top - rootFrame.top - 70,
            viewport.right - rootFrame.left - 2, viewport.top - rootFrame.top - 2)
        outer.scrollBy(0, (rect(editor).top - viewport.top + 100).coerceAtLeast(150))
        assertTrue("Outer page must really scroll", outer.scrollY > 0)
        assertOutsideUnchanged(root, outer, band)
    }
}
