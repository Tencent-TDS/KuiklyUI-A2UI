package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.runtime.A2UISemanticNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class A2UIComposeUiStateTest {
    private fun controller() = A2UIComposeController(A2UIComposeRegistry.Builder().standardComponents().build(), { 0L }, { it() })
    private fun create(controller: A2UIComposeController): A2UISemanticNode = controller.applyMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
        "surfaceId" to "same", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
        "components" to listOf(mapOf("id" to "root", "component" to "Text", "text" to mapOf("@path" to "/text"))),
        "dataModel" to mapOf("text" to "initial"))))!!.nodes.getValue("root")

    @Test fun newMountRestoresLiveStateWithoutSharingControllers() {
        val first = controller(); val second = controller()
        try {
            val a = create(first); val b = create(second); val key = A2UIComposeStateKey<String>()
            val saved = first.uiStates.state(a.handle, key, Unit) { "default" }
            saved.value = "draft"
            assertSame(saved, first.uiStates.state(a.handle, key, Unit) { error("must not recreate") })
            assertEquals("default", second.uiStates.state(b.handle, key, Unit) { "default" }.value)
            assertFailsWith<IllegalStateException> { second.uiStates.state(a.handle, key, Unit) { "bad" } }
        } finally { first.close(); second.close() }
    }

    @Test fun modelUpdateAndStreamFinishRetainInstanceButChangedInputsResetDraft() {
        val controller = controller()
        try {
            val node = create(controller); val key = A2UIComposeStateKey<String>()
            val saved = controller.uiStates.state(node.handle, key, "initial") { "draft" }
            controller.writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"same","path":"/text","value":"next"}}""")
            controller.finishStream()
            assertSame(saved, controller.uiStates.state(node.handle, key, "initial") { "bad" })
            val updated = controller.uiStates.state(node.handle, key, "next") { "next" }
            assertNotSame(saved, updated)
            assertEquals("next", updated.value)
        } finally { controller.close() }
    }

    @Test fun deleteResetAndCloseInvalidateOldHandlesAndReleaseAllState() {
        val controller = controller(); val key = A2UIComposeStateKey<String>()
        try {
            val old = create(controller)
            controller.uiStates.state(old.handle, key, Unit) { "draft" }
            controller.applyMessage(mapOf("version" to "1.0", "deleteSurface" to mapOf("surfaceId" to "same")))
            assertEquals(0, controller.uiStates.size)
            assertFailsWith<IllegalStateException> { controller.uiStates.state(old.handle, key, Unit) { "bad" } }
            val fresh = create(controller)
            assertEquals("fresh", controller.uiStates.state(fresh.handle, key, Unit) { "fresh" }.value)
            controller.reset()
            assertEquals(0, controller.uiStates.size)
            assertFailsWith<IllegalStateException> { controller.uiStates.state(fresh.handle, key, Unit) { "bad" } }
            val last = create(controller)
            controller.uiStates.state(last.handle, key, Unit) { "last" }
            controller.close(); controller.close()
            assertEquals(0, controller.uiStates.size)
            assertFailsWith<IllegalStateException> { controller.uiStates.state(last.handle, key, Unit) { "bad" } }
        } finally { controller.close() }
    }

    @Test fun sameParentReorderRetainsStateButParentMoveAndReplacementResetIt() {
        val controller = controller(); val key = A2UIComposeStateKey<String>()
        try {
            val nodes = listOf(mapOf("id" to "root", "component" to "Column", "children" to listOf("a", "b")),
                mapOf("id" to "a", "component" to "Column", "children" to listOf("child")),
                mapOf("id" to "b", "component" to "Column", "children" to emptyList<String>()),
                mapOf("id" to "child", "component" to "Text", "text" to "hello"))
            val initial = controller.applyMessage(mapOf("version" to "1.0", "createSurface" to mapOf("surfaceId" to "same",
                "catalogId" to OFFICIAL_BASIC_CATALOG_ID, "components" to nodes)))!!.nodes.getValue("child")
            val saved = controller.uiStates.state(initial.handle, key, Unit) { "draft" }
            controller.applyMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "same", "components" to
                listOf(mapOf("id" to "root", "component" to "Column", "children" to listOf("b", "a"))))))
            assertSame(initial.handle, controller.runtime.snapshot()!!.nodes.getValue("child").handle)
            assertSame(saved, controller.uiStates.state(initial.handle, key, Unit) { "bad" })
            val move = listOf(mapOf("id" to "a", "component" to "Column", "children" to emptyList<String>()),
                mapOf("id" to "b", "component" to "Column", "children" to listOf("child")))
            controller.applyMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "same", "components" to move)))
            val moved = controller.runtime.snapshot()!!.nodes.getValue("child")
            assertEquals("b", moved.parentId)
            assertNotSame(initial.handle, moved.handle)
            assertFailsWith<IllegalStateException> { controller.uiStates.state(initial.handle, key, Unit) { "bad" } }
            assertEquals("moved", controller.uiStates.state(moved.handle, key, Unit) { "moved" }.value)
            controller.applyMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "same", "components" to
                listOf(mapOf("id" to "child", "component" to "TextField", "text" to "next")))))
            val replacement = controller.runtime.snapshot()!!.nodes.getValue("child")
            assertNotSame(initial.handle, replacement.handle)
            assertFailsWith<IllegalStateException> { controller.uiStates.state(initial.handle, key, Unit) { "bad" } }
            assertEquals("fresh", controller.uiStates.state(replacement.handle, key, Unit) { "fresh" }.value)
        } finally { controller.close() }
    }

    @Test fun typedKeysDoNotCollideAndInputResetDoesNotDisturbOtherValues() {
        val controller = controller()
        try {
            val node = create(controller); val text = A2UIComposeStateKey<String>(); val selection = A2UIComposeStateKey<Int>()
            val a = controller.uiStates.state(node.handle, text, 0) { "a" }
            val b = controller.uiStates.state(node.handle, selection, Unit) { 2 }
            controller.uiStates.state(node.handle, text, 1) { "next" }
            assertEquals("a", a.value)
            assertSame(b, controller.uiStates.state(node.handle, selection, Unit) { 0 })
        } finally { controller.close() }
    }

    @Test fun scrollPositionRestoresAnchorAndClampsDeletedOrEmptyItems() {
        val saved = A2UIComposeScrollPosition(1, 24, "b")
        assertEquals(A2UIComposeScrollPosition(0, 24, "b"), saved.resolve(listOf("b", "a", "c")))
        assertEquals(A2UIComposeScrollPosition(0, 0, "a"), saved.resolve(listOf("a")))
        assertEquals(A2UIComposeScrollPosition(), saved.resolve(emptyList()))
        assertEquals(A2UIComposeScrollPosition(0, 0), A2UIComposeScrollPosition(-1, -2).resolve(null))
    }
}
