package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.compose.ui.Modifier
import kotlin.test.*

class A2UIComposeDateVersionTest {
    @Test fun oldPickerCannotCommitAfterModeOrBoundsChangedBeforeRecomposition() {
        val controller = A2UIComposeController(A2UIComposeRegistry.Builder().standardComponents().build(), { 0L }, { it() })
        fun definition(max: String) = mapOf("id" to "root", "component" to "DateTimeInput", "enableDate" to true, "enableTime" to false,
            "value" to "2026-12-24", "min" to "2026-01-01", "max" to max)
        val keys = listOf("value", "enableDate", "enableTime", "min", "max")
        try {
            val snapshot = assertNotNull(controller.applyMessage(mapOf("version" to "1.0", "createSurface" to mapOf("surfaceId" to "s",
                "catalogId" to OFFICIAL_BASIC_CATALOG_ID, "components" to listOf(definition("2026-12-31"))))))
            val old = A2UIComposeComponentScope(controller, snapshot.nodes.getValue("root"), Modifier, 0L)
            assertTrue(old.propertiesCurrent(keys))
            val latest = assertNotNull(controller.applyMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s",
                "components" to listOf(definition("2026-12-25"))))))
            assertSame(old.node.handle, latest.nodes.getValue("root").handle)
            assertFalse(old.propertiesCurrent(keys))
            var writes = 0
            assertFalse(A2UIComposeDatePickerValues.commit("2026-12-24", { old.propertiesCurrent(keys) }, { writes++; true }, { error("stale dispatch") }))
            assertEquals(0, writes)
            assertTrue(A2UIComposeComponentScope(controller, latest.nodes.getValue("root"), Modifier, 0L).propertiesCurrent(keys))
            controller.close()
            assertFalse(old.propertiesCurrent(keys))
        } finally { controller.close() }
    }
}
