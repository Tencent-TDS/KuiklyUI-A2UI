package com.tencent.kuikly.a2ui.extensions.chart

import com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter
import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class A2UIChartProjectionTest {
    private fun create(adapter: A2UIProtocolAdapter, catalog: String = KUIKLY_BASIC_CATALOG_ID) =
        adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf("surfaceId" to "s", "catalogId" to catalog)))

    private fun flatten(messages: List<A2UIMessage>): List<A2UIMessage> = messages.flatMap { message ->
        if (message.type == A2UIMessageType.BATCH_UPDATE) flatten(message.messages.orEmpty()) else listOf(message)
    }

    @Test fun chartIsBundledOnlyInKuiklyCatalog() {
        val catalogs = A2UICapabilityRegistry.bundled()
        assertTrue(catalogs.supportsComponent(KUIKLY_BASIC_CATALOG_ID, "Chart"))
        assertTrue(KUIKLY_BASIC_CATALOG_ID in ((catalogs.capabilities()["1.0"] as Map<*, *>)["supportedCatalogIds"] as List<*>))
        assertFalse(catalogs.supportsComponent(OFFICIAL_BASIC_CATALOG_ID, "Chart"))
    }

    @Test fun animationOptionsRemainStructuredAndRemovedOptionsResetToDefaults() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        val options = mapOf("animation" to mapOf("enabled" to true, "durationMs" to 400, "animateDataChange" to true))
        fun definition(withOptions: Boolean): Map<String, Any?> = mapOf("id" to "root", "component" to "Chart", "type" to "line", "chartData" to emptyList<Any?>()) +
            if (withOptions) mapOf("options" to options) else emptyMap()
        fun update(withOptions: Boolean) = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s", "components" to listOf(definition(withOptions))))))
        val created = assertNotNull(update(true).firstOrNull { it.type == A2UIMessageType.CREATE_COMPONENT })
        assertEquals(options, created.props?.get("options"))
        val changed = assertNotNull(update(false).firstOrNull { it.type == A2UIMessageType.UPDATE_COMPONENT })
        assertEquals(emptyMap<String, Any?>(), changed.props?.get("options"))
    }

    @Test fun structuredBindingUpdatesAndDeletionKeepStableChartIdentity() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        val initial = listOf(mapOf("label" to "A", "value" to 10))
        adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to "/data", "value" to initial)))
        val messages = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
            "surfaceId" to "s", "components" to listOf(mapOf("id" to "root", "component" to "Chart", "type" to "pie", "chartData" to mapOf("@path" to "/data"))),
        ))))
        val created = assertNotNull(messages.firstOrNull { it.type == A2UIMessageType.CREATE_COMPONENT })
        assertEquals(A2UIChartExtension.VIEW_NAME, created.viewName)
        assertEquals(240f, created.props?.get("height"))
        assertEquals(initial, created.props?.get("chartData"))
        val next = listOf(mapOf("label" to "B", "value" to 20))
        val update = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to "/data", "value" to next))))
        assertEquals(next, assertNotNull(update.firstOrNull { it.type == A2UIMessageType.UPDATE_COMPONENT }, "Expected Chart update, got $update").props?.get("chartData"))
        assertTrue(update.none { it.type == A2UIMessageType.CREATE_COMPONENT })
        val removed = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to "/data", "value" to null))))
        val cleared = assertNotNull(removed.firstOrNull { it.type == A2UIMessageType.UPDATE_COMPONENT })
        assertTrue(cleared.props.orEmpty().containsKey("chartData"))
        assertTrue(A2UIChartData.slices(cleared.props?.get("chartData")).isEmpty())
    }

    @Test fun explicitStylesOverrideDefaultsAndCatalogOverrideSelectsChart() {
        val adapter = A2UIProtocolAdapter()
        create(adapter, OFFICIAL_BASIC_CATALOG_ID)
        val messages = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
            "surfaceId" to "s", "components" to listOf(mapOf("id" to "root", "component" to "Chart", "@catalogId" to KUIKLY_BASIC_CATALOG_ID,
                "type" to "bar", "chartData" to emptyList<Any?>(), "styles" to mapOf("height" to 320, "width" to 280))),
        ))))
        val created = assertNotNull(messages.firstOrNull { it.type == A2UIMessageType.CREATE_COMPONENT })
        assertEquals(A2UIChartExtension.VIEW_NAME, created.viewName)
        assertEquals(320, created.props?.get("height"))
        assertEquals(280, created.props?.get("width"))
    }

    @Test fun radarObjectBindingTracksNestedUpdatesAndDeletion() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        val radar = mapOf("dimensions" to listOf(mapOf("label" to "A", "maxValue" to 100), mapOf("label" to "B", "maxValue" to 100), mapOf("label" to "C", "maxValue" to 100)),
            "series" to listOf(mapOf("name" to "S", "values" to listOf(10, 20, 30))))
        adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to "/radar", "value" to radar)))
        val messages = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s", "components" to listOf(
            mapOf("id" to "root", "component" to "Chart", "type" to "radar", "chartData" to mapOf("@path" to "/radar")),
        )))))
        val created = assertNotNull(messages.firstOrNull { it.type == A2UIMessageType.CREATE_COMPONENT })
        assertEquals(radar, created.props?.get("chartData"))
        val next = listOf(mapOf("name" to "S", "values" to listOf(30, 40, 50)))
        val updates = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to "/radar/series", "value" to next))))
        val changed = assertNotNull(updates.firstOrNull { it.type == A2UIMessageType.UPDATE_COMPONENT })
        assertEquals(next, (changed.props?.get("chartData") as Map<*, *>)["series"])
        assertTrue(updates.none { it.type == A2UIMessageType.CREATE_COMPONENT })
        val replacement = radar + mapOf("series" to listOf(mapOf("name" to "S", "values" to listOf(70, 80, 90))))
        val replaced = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to "/radar", "value" to replacement))))
        assertEquals(replacement, assertNotNull(replaced.firstOrNull { it.type == A2UIMessageType.UPDATE_COMPONENT }).props?.get("chartData"))
        assertTrue(replaced.none { it.type == A2UIMessageType.CREATE_COMPONENT })
        val toggled = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s", "components" to listOf(
            mapOf("id" to "root", "component" to "Chart", "type" to "radar", "chartData" to mapOf("@path" to "/radar"),
                "options" to mapOf("animation" to mapOf("enabled" to false))),
        )))))
        assertEquals(replacement, assertNotNull(toggled.firstOrNull { it.type == A2UIMessageType.UPDATE_COMPONENT }).props?.get("chartData"))
        assertTrue(toggled.none { it.type == A2UIMessageType.UPDATE_DATA })
        val deletion = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to "/radar", "value" to null))))
        val cleared = assertNotNull(deletion.firstOrNull { it.type == A2UIMessageType.UPDATE_COMPONENT })
        assertEquals(A2UIRadarData(), A2UIChartData.radar(cleared.props?.get("chartData")))
    }

    @Test fun chartTemplatesKeepStructuredRelativeDataAndDefaultLayout() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        val slices = listOf(mapOf("label" to "A", "value" to 12))
        adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to "/items", "value" to listOf(mapOf("data" to slices)))))
        val messages = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
            "surfaceId" to "s", "components" to listOf(
                mapOf("id" to "root", "component" to "Column", "children" to mapOf("path" to "/items", "componentId" to "chart")),
                mapOf("id" to "chart", "component" to "Chart", "type" to "pie", "chartData" to mapOf("@path" to "data")),
            ),
        ))))
        val chart = assertNotNull(messages.firstOrNull { it.viewName == A2UIChartExtension.VIEW_NAME && it.type == A2UIMessageType.CREATE_COMPONENT })
        assertEquals(slices, chart.props?.get("chartData"))
        assertEquals(240f, chart.props?.get("height"))
        assertEquals("stretch", chart.props?.get("alignSelf"))
    }
}
