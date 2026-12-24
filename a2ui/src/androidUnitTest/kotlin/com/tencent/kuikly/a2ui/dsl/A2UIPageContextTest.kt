package com.tencent.kuikly.a2ui.dsl

import com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager
import com.tencent.kuikly.core.manager.BridgeManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@Suppress("DEPRECATION")
class A2UIPageContextTest {
    private inline fun caller(block: () -> Unit) {
        val previous = BridgeManager.currentPageId
        try {
            BridgeManager.currentPageId = "caller"
            block()
            assertEquals("caller", BridgeManager.currentPageId)
        } finally {
            BridgeManager.currentPageId = previous
        }
    }

    @Test fun nestedHostsRestoreCallerAndPreserveResult() = caller {
        val result = withA2UIPageContext("A") {
            assertEquals("A", BridgeManager.currentPageId)
            withA2UIPageContext("B") { assertEquals("B", BridgeManager.currentPageId) }
            assertEquals("A", BridgeManager.currentPageId)
            42
        }
        assertEquals(42, result)
    }

    @Test fun exceptionAndNonLocalReturnRestoreContext() = caller {
        assertFailsWith<IllegalStateException> {
            withA2UIPageContext("A") {
                withA2UIPageContext("B") { error("failure") }
            }
        }
        assertEquals("caller", BridgeManager.currentPageId)
        fun early(): Int {
            withA2UIPageContext("A") { return 7 }
        }
        assertEquals(7, early())
    }

    @Test fun delayedCallbacksEnterOwnerAtExecutionAndRestoreOnThrow() = caller {
        val callback = pageCallback("A") { value: Int ->
            assertEquals("A", BridgeManager.currentPageId)
            withA2UIPageContext("B") { assertEquals("B", BridgeManager.currentPageId) }
            assertEquals("A", BridgeManager.currentPageId)
            check(value > 0)
        }!!
        callback(1)
        assertEquals("caller", BridgeManager.currentPageId)
        assertFailsWith<IllegalStateException> { callback(0) }
        assertNull(pageCallback<Int>("A", null))
    }

    @Test fun multiArgumentCallbacksPreservePayloadAndScope() = caller {
        val callback = pageCallback("A") { tag: Int, path: String, value: String ->
            assertEquals("A", BridgeManager.currentPageId)
            assertEquals(3, tag)
            assertEquals("/value", path)
            assertEquals("new", value)
        }!!
        callback(3, "/value", "new")
    }

    @Test fun platformEarlyExitDoesNotLeakInstanceContext() = caller {
        A2UIBridgeManager.callKotlinMethod(-1, "missing-instance", null, null)
    }

    private fun withTwoPagers(block: (A2UIPager, A2UIApplier, A2UIPager, A2UIApplier) -> Unit) {
        val oldCatch = BridgeManager.catchException
        val oldThread = com.tencent.kuikly.core.nvi.NativeBridge.isContextThread
        val oldFlat = com.tencent.kuikly.core.base.CrossPlatFeature.isIgnoreRenderViewForFlatLayer
        val ids = listOf("context-host-A", "context-host-B")
        BridgeManager.init(false)
        com.tencent.kuikly.core.nvi.NativeBridge.isContextThread = true
        com.tencent.kuikly.core.base.CrossPlatFeature.isIgnoreRenderViewForFlatLayer = true
        try {
            ids.forEach { id ->
                BridgeManager.registerNativeBridge(id, com.tencent.kuikly.core.nvi.NativeBridge())
                com.tencent.kuikly.core.manager.PagerManager.registerPageRouter(id) { A2UIPager() }
                withA2UIPageContext(id) {
                    com.tencent.kuikly.core.manager.PagerManager.createPager(id, id,
                        """{"rootViewWidth":375.0,"rootViewHeight":10000.0,"nativeBuild":2}""")
                }
            }
            val a = com.tencent.kuikly.core.manager.PagerManager.getPager(ids[0]) as A2UIPager
            val b = com.tencent.kuikly.core.manager.PagerManager.getPager(ids[1]) as A2UIPager
            val aa = A2UIApplier(a)
            val bb = A2UIApplier(b)
            try { block(a, aa, b, bb) } finally { aa.destroy(); bb.destroy() }
        } finally {
            ids.forEach { id -> withA2UIPageContext(id) {
                BridgeManager.callKotlinMethod(com.tencent.kuikly.core.manager.KotlinMethod.DESTROY_INSTANCE, id)
            } }
            BridgeManager.init(oldCatch)
            com.tencent.kuikly.core.nvi.NativeBridge.isContextThread = oldThread
            com.tencent.kuikly.core.base.CrossPlatFeature.isIgnoreRenderViewForFlatLayer = oldFlat
        }
    }

    @Test fun realHostsNestedCallbacksAndDestroyRemainIndependent() = caller {
        withTwoPagers { a, aa, b, bb ->
            aa.createComponent(1, "KRView", 0, -1, mapOf("height" to 40))
            bb.createComponent(1, "KRView", 0, -1, mapOf("height" to 60))
            var received = false
            aa.onSliderValueChanged = { _, _, value ->
                assertEquals(a.pagerId, BridgeManager.currentPageId)
                bb.updateComponent(1, "KRView", mapOf("height" to value))
                bb.performLayout()
                assertEquals(a.pagerId, BridgeManager.currentPageId)
                received = true
            }
            aa.onSliderValueChanged!!.invoke(1, "/value", 90f)
            assertEquals(true, received)
            assertEquals("caller", BridgeManager.currentPageId)
            aa.removeComponent(1, 0)
            aa.destroy()
            assertNull(a.registry.getView(1))
            kotlin.test.assertNotNull(b.registry.getView(1))
            bb.updateComponent(1, "KRView", mapOf("height" to 100))
        }
    }

    @Test fun embeddedBridgeDestroyDoesNotDestroyEitherHostPager() = caller {
        withTwoPagers { a, _, b, _ ->
            val bridge = A2UIDSLBridge("embedded-context", null, a)
            bridge.initialize()
            assertEquals("caller", BridgeManager.currentPageId)
            bridge.writeStream("""{"version":"1.0","createSurface":{"surfaceId":"same","components":[{"id":"root","component":"Text","text":"A"}]}}""")
            bridge.finishStream()
            assertEquals("caller", BridgeManager.currentPageId)
            bridge.destroy()
            kotlin.test.assertSame(a, com.tencent.kuikly.core.manager.PagerManager.getPager(a.pagerId))
            kotlin.test.assertSame(b, com.tencent.kuikly.core.manager.PagerManager.getPager(b.pagerId))
        }
    }

    @Test fun pendingThemeFailureRestoresBridgeCaller() = caller {
        val bridge = A2UIDSLBridge("pending-theme", null)
        assertFailsWith<IllegalArgumentException> { bridge.setTheme("invalid-json") }
        bridge.destroy()
    }
}
