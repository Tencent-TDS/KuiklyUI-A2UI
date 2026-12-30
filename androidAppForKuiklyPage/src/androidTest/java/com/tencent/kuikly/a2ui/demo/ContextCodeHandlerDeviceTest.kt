package com.tencent.kuikly.a2ui.demo

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.a2ui.render.android.A2UIBridgeModule
import com.tencent.kuikly.core.base.BackPressCallback
import com.tencent.kuikly.core.base.ViewBuilder
import com.tencent.kuikly.core.manager.BridgeManager
import com.tencent.kuikly.core.pager.Pager
import com.tencent.kuikly.core.render.android.KuiklyRenderView
import com.tencent.kuikly.core.render.android.IKuiklyRenderExport
import com.tencent.kuikly.core.render.android.expand.KuiklyRenderViewBaseDelegatorDelegate
import com.tencent.kuikly.core.render.android.expand.component.KRView
import com.tencent.kuikly.core.render.android.scheduler.KuiklyRenderCoreContextScheduler
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContextCodeHandlerDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test
    fun originalDelegatorHostsA2UIAndPreservesBusinessRegistrationsAndLifecycle() {
        val events = mutableListOf<String>()
        lateinit var export: IKuiklyRenderExport
        lateinit var handler: ContextCodeHandler
        val handlerRef = AtomicReference<ContextCodeHandler>()
        lateinit var container: FrameLayout
        lateinit var sibling: View
        lateinit var localView: KRView
        try {
            instrumentation.runOnMainSync {
                localView = KRView(context)
                handler = ContextCodeHandler(object : KuiklyRenderViewBaseDelegatorDelegate {
                    override fun registerExternalRenderView(kuiklyRenderExport: IKuiklyRenderExport) {
                        export = kuiklyRenderExport
                        export.renderViewExport("BusinessLocalView", { localView }, null)
                    }
                    override fun syncSendEvent(event: String): Boolean {
                        events.add(event)
                        return false
                    }
                    override fun enablePreloadClass(): Boolean = false
                })
                handlerRef.set(handler)
                container = FrameLayout(context)
                sibling = View(context)
                container.addView(sibling)
                handler.onResume()
                handler.openPage(container, "", "A2UISurfaceDemo", emptyMap())
                measure(container)
                assertEquals(2, container.childCount)
                assertTrue(container.getChildAt(1) is KuiklyRenderView)
                assertSame(localView, export.createRenderView("BusinessLocalView", context))
                assertEquals("A2UINestedScrollHostView",
                    export.createRenderView("A2UINestedScrollHost", context).javaClass.simpleName)
                assertEquals("A2UIScrollRenderView",
                    export.createRenderView("A2UIListScrollView", context).javaClass.simpleName)
                assertTrue(export.createModule("A2UIBridgeModule") is A2UIBridgeModule)
                assertTrue("Queued resume must reach the original delegator", events.contains("viewDidAppear"))
                handler.onPause()
                assertTrue(events.contains("viewDidDisappear"))
                assertFalse(handler.onBackPressed())
                handler.onDetach()
                handler.onDetach()
                assertEquals(1, container.childCount)
                assertSame(sibling, container.getChildAt(0))
                assertFalse(handler.onBackPressed())
            }
        } finally {
            instrumentation.runOnMainSync { handlerRef.get()?.onDetach() }
        }
    }

    @Test
    fun originalDelegatorReturnsTrueOnlyWhenTheKuiklyPageConsumesBack() {
        val callback = CountDownLatch(1)
        onContext {
            BridgeManager.registerPageRouter(BACK_PAGE) {
                object : Pager() {
                    init {
                        getBackPressHandler().addCallback(object : BackPressCallback() {
                            override fun handleOnBackPressed() { callback.countDown() }
                        })
                    }
                    override fun body(): ViewBuilder = {}
                }
            }
        }
        lateinit var handler: ContextCodeHandler
        val handlerRef = AtomicReference<ContextCodeHandler>()
        try {
            instrumentation.runOnMainSync {
                handler = ContextCodeHandler()
                handlerRef.set(handler)
                val container = FrameLayout(context)
                measure(container)
                handler.openPage(container, "", BACK_PAGE, emptyMap())
                assertTrue(handler.onBackPressed())
            }
            assertTrue("Kuikly must dispatch the consumed back callback", callback.await(10, TimeUnit.SECONDS))
        } finally {
            instrumentation.runOnMainSync { handlerRef.get()?.onDetach() }
        }
    }

    @Test
    fun detachCancelsAnUnmeasuredOpenAndKeepsOtherContainerChildren() {
        instrumentation.runOnMainSync {
            var registrations = 0
            val handler = ContextCodeHandler(object : KuiklyRenderViewBaseDelegatorDelegate {
                override fun registerExternalRenderView(kuiklyRenderExport: IKuiklyRenderExport) {
                    registrations++
                }
            })
            val container = FrameLayout(context)
            val sibling = View(context)
            container.addView(sibling)
            handler.openPage(container, "", "A2UISurfaceDemo", emptyMap())
            assertFalse(handler.onBackPressed())
            handler.onDetach()
            measure(container)
            assertEquals(0, registrations)
            assertEquals(1, container.childCount)
            assertSame(sibling, container.getChildAt(0))
        }
    }

    @Test
    fun duplicateOpenDoesNotCreateAnotherRenderView() {
        instrumentation.runOnMainSync {
            val handler = ContextCodeHandler()
            val container = FrameLayout(context)
            try {
                handler.openPage(container, "", "A2UISurfaceDemo", emptyMap())
                val failure = runCatching {
                    handler.openPage(container, "", "A2UISurfaceDemo", emptyMap())
                }.exceptionOrNull()
                assertNotNull(failure)
                assertTrue(failure is IllegalStateException)
                assertEquals(0, container.childCount)
            } finally {
                handler.onDetach()
            }
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun dslActivityRendersA2UIAndUnconsumedBackFallsThroughToTheHost() {
        val activity = instrumentation.startActivitySync(
            Intent(context, A2UISurfaceDSLDemoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as A2UISurfaceDSLDemoActivity
        try {
            val deadline = SystemClock.uptimeMillis() + 10_000
            var rendered = false
            while (!rendered && SystemClock.uptimeMillis() < deadline) {
                instrumentation.runOnMainSync {
                    rendered = descendants(activity.window.decorView).any {
                        it.javaClass.simpleName == "A2UINestedScrollHostView"
                    }
                }
                if (!rendered) SystemClock.sleep(100)
            }
            assertTrue("DSL A2UI must render through the original delegator", rendered)
            instrumentation.runOnMainSync {
                val views = descendants(activity.window.decorView)
                assertEquals(1, views.count { it is KuiklyRenderView })
                assertFalse(views.any { it.javaClass.simpleName == "KuiklyBaseView" })
                activity.onBackPressed()
            }
            val backDeadline = SystemClock.uptimeMillis() + 5_000
            var finished = false
            while (!finished && SystemClock.uptimeMillis() < backDeadline) {
                instrumentation.runOnMainSync { finished = activity.isFinishing || activity.isDestroyed }
                if (!finished) SystemClock.sleep(50)
            }
            assertTrue("Unconsumed back must reach the Activity", finished)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    private fun descendants(view: View): List<View> {
        val children = if (view is ViewGroup) {
            (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) }
        } else emptyList()
        return listOf(view) + children
    }

    private fun measure(container: ViewGroup) {
        container.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
        container.layout(0, 0, 600, 900)
    }

    private fun onContext(task: () -> Unit) {
        val done = CountDownLatch(1)
        val failure = AtomicReference<Throwable>()
        KuiklyRenderCoreContextScheduler.scheduleTask {
            try { task() } catch (error: Throwable) { failure.set(error) } finally { done.countDown() }
        }
        assertTrue(done.await(10, TimeUnit.SECONDS))
        failure.get()?.let { throw it }
    }

    companion object {
        private const val BACK_PAGE = "ContextCodeHandlerBackDeviceTest"
    }
}
