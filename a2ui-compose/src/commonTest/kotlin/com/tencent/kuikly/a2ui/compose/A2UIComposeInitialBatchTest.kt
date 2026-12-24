package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.snapshots.Snapshot
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class A2UIComposeInitialBatchTest {
    private val create = """{"version":"1.0","createSurface":{"surfaceId":"card","catalogId":"$OFFICIAL_BASIC_CATALOG_ID","components":[{"id":"root","component":"Text","text":{"@path":"/name"}}],"dataModel":{"name":"first"}}}"""
    private fun data(value: String) = """{"version":"1.0","updateDataModel":{"surfaceId":"card","path":"/name","value":"$value"}}"""
    private fun controller() = A2UIComposeController(A2UIComposeRegistry.Builder().standardComponents().build(), { 0L }, { it() })

    @Test fun batchingCommitsEveryEnvelopeAndPublishesComposeStateOnce() {
        val controller = controller()
        try {
            var changes = 0
            val observer = Snapshot.registerApplyObserver { states, _ -> if (controller.rootId in states) changes++ }
            try {
                controller.loadInitialMessages(listOf(create, data("second"), data("third")))
                assertEquals(3L, controller.runtime.snapshot()!!.revision)
                assertEquals("third", controller.state("root")!!.value!!.properties["text"])
                assertEquals(1, changes)
                assertFailsWith<IllegalStateException> { controller.loadInitialMessages(listOf(data("fourth"))) }
            } finally { observer.dispose() }
        } finally { controller.close() }
    }

    @Test fun rejectedMessageKeepsPreviousCommitAndAllowsNextCommit() {
        val controller = controller()
        try {
            val errors = mutableListOf<String>()
            controller.runtime.onProtocolError = { errors += controller.state("root")!!.value!!.properties["text"].toString() }
            val invalid = """{"version":"1.0","updateDataModel":{"surfaceId":"wrong","value":{}}}"""
            controller.loadInitialMessages(listOf(create, data("second"), invalid, data("third")))
            assertEquals(listOf("second"), errors)
            assertEquals("third", controller.state("root")!!.value!!.properties["text"])
        } finally { controller.close() }
    }

    @Test fun throwingCallbackStillPublishesPreviouslyCommittedState() {
        val controller = controller()
        try {
            controller.onStreamError = { throw IllegalStateException("host callback") }
            assertFailsWith<IllegalStateException> { controller.loadInitialMessages(listOf(create, "{")) }
            assertEquals("first", controller.state("root")!!.value!!.properties["text"])
            controller.writeStream(data("after-error"))
            assertEquals("after-error", controller.state("root")!!.value!!.properties["text"])
        } finally { controller.close() }
    }

    @Test fun deletionAndRecreationWithinInitialBatchReleaseOldHandles() {
        val controller = controller()
        try {
            controller.loadInitialMessages(listOf(create, """{"version":"1.0","deleteSurface":{"surfaceId":"card"}}"""))
            assertNull(controller.runtime.snapshot())
            assertNull(controller.rootId.value)
            controller.loadInitialMessages(listOf(create))
            assertEquals("first", controller.state("root")!!.value!!.properties["text"])
        } finally { controller.close() }
    }
}
