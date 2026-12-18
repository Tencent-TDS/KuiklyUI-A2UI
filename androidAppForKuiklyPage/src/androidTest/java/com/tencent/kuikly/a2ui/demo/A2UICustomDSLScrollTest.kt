package com.tencent.kuikly.a2ui.demo

import android.app.Activity
import android.content.Intent
import android.content.Context
import com.tencent.kuikly.a2ui.render.android.A2UIAndroidCustomViewRegistry
import com.tencent.kuikly.a2ui.render.android.A2UIKuiklyBaseViewSupport
import com.tencent.kuikly.core.render.android.IKuiklyRenderExport
import com.tencent.kuikly.core.render.android.expand.KuiklyRenderViewBaseDelegatorDelegate
import com.tencent.kuikly.core.render.android.export.IKuiklyRenderViewExport
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.core.render.android.expand.component.list.KRRecyclerView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class A2UICustomDSLScrollTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val observations = mutableListOf<String>()

    @Test
    fun a2uiRegistrationDoesNotReplaceHostListOrScrollerCreators() {
        val creators = linkedMapOf<String, (Context) -> IKuiklyRenderViewExport>()
        val registrations = mutableListOf<String>()
        val export = Proxy.newProxyInstance(IKuiklyRenderExport::class.java.classLoader,
            arrayOf(IKuiklyRenderExport::class.java)) { proxy, method, arguments ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === arguments?.get(0)
                "toString" -> "A2UIRegistrationTestExport"
                "renderViewExport" -> {
                    val name = arguments!![0] as String
                    @Suppress("UNCHECKED_CAST")
                    val creator = arguments[1] as (Context) -> IKuiklyRenderViewExport
                    registrations.add(name)
                    creators[name] = creator
                    null
                }
                "moduleExport" -> null
                else -> error("Unexpected export call: ${method.name}")
            }
        } as IKuiklyRenderExport
        val listCreator: (Context) -> IKuiklyRenderViewExport = { KRRecyclerView(it) }
        val scrollerCreator: (Context) -> IKuiklyRenderViewExport = { KRRecyclerView(it) }
        val delegate = object : KuiklyRenderViewBaseDelegatorDelegate {
            override fun registerExternalRenderView(kuiklyRenderExport: IKuiklyRenderExport) {
                kuiklyRenderExport.renderViewExport(KRRecyclerView.VIEW_NAME, listCreator)
                kuiklyRenderExport.renderViewExport(KRRecyclerView.VIEW_NAME_SCROLL_VIEW, scrollerCreator)
            }
        }
        try {
            A2UIKuiklyBaseViewSupport.wrap(delegate).registerExternalRenderView(export)
            assertSame(listCreator, creators[KRRecyclerView.VIEW_NAME])
            assertSame(scrollerCreator, creators[KRRecyclerView.VIEW_NAME_SCROLL_VIEW])
            assertEquals(1, registrations.count { it == KRRecyclerView.VIEW_NAME })
            assertEquals(1, registrations.count { it == KRRecyclerView.VIEW_NAME_SCROLL_VIEW })
            assertEquals(1, registrations.count { it == "A2UIListScrollView" })
            assertEquals(1, registrations.count { it == "A2UINestedScrollHost" })
            instrumentation.runOnMainSync {
                val dedicated = creators.getValue("A2UIListScrollView")(instrumentation.targetContext)
                assertEquals("A2UIScrollRenderView", dedicated.javaClass.simpleName)
                assertTrue(dedicated.view() is KRRecyclerView)
                assertEquals(KRRecyclerView::class.java, listCreator(instrumentation.targetContext).javaClass)
                assertEquals(KRRecyclerView::class.java, scrollerCreator(instrumentation.targetContext).javaClass)
                for (reserved in listOf("A2UIListScrollView", "A2UINestedScrollHost")) {
                    val installed = creators.getValue(reserved)
                    A2UIAndroidCustomViewRegistry.register(reserved, listCreator)
                    assertFalse(A2UIAndroidCustomViewRegistry.isRegistered(reserved))
                    assertSame(installed, creators[reserved])
                }
            }
        } finally {
            A2UIAndroidCustomViewRegistry.detachExport(export)
        }
    }

    private fun scrollers(view: View): List<KRRecyclerView> {
        val result = mutableListOf<KRRecyclerView>()
        if (view is KRRecyclerView) result.add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) result.addAll(scrollers(view.getChildAt(index)))
        return result
    }

    private fun snapshot(activity: Activity, label: String): List<Int> {
        var offsets = emptyList<Int>()
        instrumentation.runOnMainSync {
            val views = scrollers(activity.window.decorView)
            offsets = views.map { it.computeVerticalScrollOffset() }
            observations.add(label + views.mapIndexed { index, view ->
                val rect = Rect()
                view.getGlobalVisibleRect(rect)
                val content = view.getChildAt(0)
                "\n$index rect=$rect height=${view.height} range=${view.computeVerticalScrollRange()} " +
                    "extent=${view.computeVerticalScrollExtent()} offset=${view.computeVerticalScrollOffset()} " +
                    "reported=${view.contentOffsetY} axes=${view.nestedScrollAxes} nested=${view.isNestedScrollingEnabled} " +
                    "enabled=${view.isScrollEnabled()} withParent=${view.isScrollWithParent()} force=${view.forceOverScroll} " +
                    "up=${view.canScrollVertically(-1)} down=${view.canScrollVertically(1)} " +
                    "contentTop=${content?.top} translation=${content?.translationY}"
            }.joinToString(""))
            android.util.Log.i("A2UIScrollTest", observations.last())
        }
        return offsets
    }

    private fun drag(x: Float, fromY: Float, toY: Float, pauseBeforeRelease: Boolean = true) {
        val downTime = SystemClock.uptimeMillis()
        fun send(action: Int, y: Float) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.sendPointerSync(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, fromY)
        for (step in 1..30) {
            SystemClock.sleep(20)
            send(MotionEvent.ACTION_MOVE, fromY + (toY - fromY) * step / 30f)
        }
        if (pauseBeforeRelease) SystemClock.sleep(180)
        send(MotionEvent.ACTION_UP, toY)
        SystemClock.sleep(350)
        instrumentation.waitForIdleSync()
    }

    private fun dragFromList(activity: Activity, towardTop: Boolean, pauseBeforeRelease: Boolean) {
        val visible = Rect()
        instrumentation.runOnMainSync {
            val list = scrollers(activity.window.decorView).last()
            assertTrue("List must be visible for the boundary gesture", list.getGlobalVisibleRect(visible))
            var ancestor = list.parent
            val chain = mutableListOf<String>()
            while (ancestor is View) {
                chain.add(ancestor.javaClass.name)
                ancestor = ancestor.parent
            }
            android.util.Log.i("A2UIScrollTest", "List ancestors: $chain")
        }
        val x = visible.right - 16f
        val top = visible.top + visible.height() * 0.15f
        val bottom = visible.bottom - visible.height() * 0.1f
        drag(x, if (towardTop) top else bottom, if (towardTop) bottom else top, pauseBeforeRelease)
    }

    @Test
    fun listCanReturnToTheTopAfterReachingTheBottom() = checkReturnToTop(true)

    @Test
    fun listCanReverseDirectionAfterFlingingToTheBottom() = checkReturnToTop(false)

    private fun checkReturnToTop(pauseBeforeRelease: Boolean) {
        val intent = Intent(instrumentation.targetContext, A2UISurfaceDSLDemoActivity::class.java)
            .putExtra("a2uiPageName", "A2UICustomDSL")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent)
        try {
            SystemClock.sleep(1500)
            instrumentation.waitForIdleSync()
            var viewport = Rect()
            instrumentation.runOnMainSync {
                val views = scrollers(activity.window.decorView)
                assertTrue("Expected outer Scroller and protocol List, found ${views.size}", views.size >= 2)
                val list = views.last()
                assertTrue("Card fixture must retain a genuinely overflowing List",
                    list.computeVerticalScrollRange() > list.computeVerticalScrollExtent())
                views.first().getGlobalVisibleRect(viewport)
            }
            snapshot(activity, "initial")
            val x = viewport.centerX().toFloat()
            val top = viewport.top + viewport.height() * 0.25f
            val bottom = viewport.bottom - viewport.height() * 0.1f
            repeat(8) { drag(x, bottom, top, pauseBeforeRelease); snapshot(activity, "toward-bottom-$it") }
            repeat(3) { dragFromList(activity, false, pauseBeforeRelease); snapshot(activity, "list-toward-bottom-$it") }
            val before = snapshot(activity, "at-bottom")
            repeat(2) { dragFromList(activity, true, pauseBeforeRelease); snapshot(activity, "reverse-$it") }
            val reversed = snapshot(activity, "after-two-reverse-drags")
            assertTrue(observations.joinToString("\n"), before.last() > 0)
            assertTrue(observations.joinToString("\n"), reversed.first() < before.first())
            repeat(12) { drag(x, top, bottom, pauseBeforeRelease); snapshot(activity, "toward-top-$it") }
            val after = snapshot(activity, "after-return")
            assertTrue(observations.joinToString("\n"), before.first() > 0 && after.first() < before.first())
            assertTrue(observations.joinToString("\n"), after.first() <= 2)
            assertTrue(observations.joinToString("\n"), reversed.last() <= 2)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
