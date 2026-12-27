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
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.core.render.android.expand.component.list.KRRecyclerView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class A2UIMyViewScrollClippingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private fun descendants(view: View): List<View> = buildList {
        add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) addAll(descendants(view.getChildAt(i)))
    }
    private fun rect(view: View): Rect {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
    }
    private fun bitmap(view: View): Bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
        view.draw(Canvas(it))
    }
    private fun assertSamePixels(before: Bitmap, after: Bitmap, region: Rect) {
        var changed = 0
        for (y in region.top until region.bottom) for (x in region.left until region.right) {
            if (before.getPixel(x, y) != after.getPixel(x, y)) changed++
        }
        assertEquals("Scrolled custom content paints outside its viewport in $region", 0, changed)
    }
    private fun awaitViews(activity: Activity): List<View> {
        val deadline = SystemClock.uptimeMillis() + 10000
        while (SystemClock.uptimeMillis() < deadline) {
            var result = emptyList<View>()
            var editorReady = false
            instrumentation.runOnMainSync {
                result = descendants(activity.window.decorView)
                editorReady = result.filterIsInstance<MyA2UIView>().any { component ->
                    component.height > 0 && descendants(component).filterIsInstance<android.widget.TextView>().any {
                        it.text.toString().startsWith("原生编辑 ·")
                    }
                }
            }
            if (editorReady && result.filterIsInstance<KRRecyclerView>().any { it.height > 0 }) return result
            SystemClock.sleep(50)
        }
        error("Typed custom component page did not mount")
    }
    private fun withPage(block: (Activity, View, KRRecyclerView, MyA2UIView) -> Unit) {
        val activity = instrumentation.startActivitySync(Intent(instrumentation.targetContext, A2UIComponentTestActivity::class.java)
            .putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, "a2ui_custom_components")
            .putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, "02_my_view")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            val views = awaitViews(activity)
            instrumentation.runOnMainSync {
                val root = activity.window.decorView
                val scroller = views.filterIsInstance<KRRecyclerView>().first()
                val editor = views.filterIsInstance<MyA2UIView>().single { component ->
                    descendants(component).filterIsInstance<android.widget.TextView>().any { it.text.toString().startsWith("原生编辑 ·") }
                }
                var ancestor: View? = editor
                val chain = mutableListOf<String>()
                while (ancestor != null) {
                    chain.add("${ancestor.javaClass.name} rect=${rect(ancestor)} clip=${ancestor.clipBounds} " +
                        ((ancestor as? ViewGroup)?.let { "children=${it.clipChildren} padding=${it.clipToPadding}" } ?: ""))
                    ancestor = ancestor.parent as? View
                }
                android.util.Log.i("A2UIMyViewClipTest", chain.joinToString("\n"))
                block(activity, root, scroller, editor)
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
    @Test fun outerScrollingDoesNotPaintCustomEditorOverFixedPageText() = withPage { _, root, scroller, editor ->
        val viewport = rect(scroller)
        val rootRect = rect(root)
        val topBand = Rect(viewport.left - rootRect.left + 2, viewport.top - rootRect.top - 70,
            viewport.right - rootRect.left - 2, viewport.top - rootRect.top - 2)
        assertTrue(topBand.top >= 0)
        assertTrue(scroller.computeVerticalScrollRange() > scroller.height)
        scroller.scrollBy(0, (rect(editor).top - viewport.top + 100).coerceAtLeast(150))
        val before = bitmap(root)
        val visibility = scroller.visibility
        scroller.visibility = View.INVISIBLE
        val withoutScroller = bitmap(root)
        scroller.visibility = visibility
        try { assertSamePixels(before, withoutScroller, topBand) } finally { before.recycle(); withoutScroller.recycle() }
    }
    @Test fun innerScrollingDoesNotPaintOutsideNativeComponentFrame() = withPage { _, root, scroller, editor ->
        scroller.scrollBy(0, (rect(editor).top - rect(scroller).top - 80).coerceAtLeast(0))
        val panel = descendants(editor).filterIsInstance<ScrollView>().single()
        assertTrue(panel.getChildAt(0).height > panel.height)
        val rootRect = rect(root)
        val editorRect = rect(editor)
        val top = editorRect.top - rootRect.top
        assertTrue("Component must stay below the page viewport top", top - 25 > rect(scroller).top - rootRect.top)
        val band = Rect(editorRect.left - rootRect.left + 4, top - 25, editorRect.right - rootRect.left - 4, top - 2)
        val originalWidth = editor.width
        for (offset in listOf(60, 120, 180, 60, 0)) {
            panel.scrollTo(0, offset)
            assertEquals("Native panel must genuinely scroll", offset, panel.scrollY)
            val before = bitmap(root)
            editor.visibility = View.INVISIBLE
            val withoutEditor = bitmap(root)
            editor.visibility = View.VISIBLE
            try { assertSamePixels(before, withoutEditor, band) } finally { before.recycle(); withoutEditor.recycle() }
            assertEquals(originalWidth, editor.width)
        }
        assertTrue(descendants(editor).filterIsInstance<android.widget.TextView>().any { it.text.toString().startsWith("原生编辑 ·") })
    }
}
