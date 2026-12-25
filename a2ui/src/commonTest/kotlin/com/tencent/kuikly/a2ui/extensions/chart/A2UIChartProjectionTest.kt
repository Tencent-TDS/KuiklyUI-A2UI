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

    @Test fun boundChartDataRejectsRemovedColorFieldsOnInitialAndNestedUpdatesForEveryKind() {
        for (type in A2UIChartData.types) {
            val valid: Any = when (type) {
                "pie", "doughnut" -> listOf(mapOf("label" to "A", "value" to 10))
                "radar" -> mapOf("dimensions" to (1..3).map { mapOf("label" to "D$it", "maxValue" to 100) },
                    "series" to listOf(mapOf("name" to "S", "values" to listOf(10, 20, 30))))
                else -> listOf(mapOf("name" to "S", "points" to listOf(mapOf("x" to 0, "y" to 1))))
            }
            val colorPaths = when (type) {
                "pie", "doughnut" -> listOf("/data/0/color")
                "radar" -> listOf("/data/series/0/color")
                else -> listOf("/data/0/color", "/data/0/points/0/color")
            }
            fun define(adapter: A2UIProtocolAdapter) = adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
                "surfaceId" to "s", "components" to listOf(mapOf("id" to "root", "component" to "Chart", "type" to type,
                    "chartData" to mapOf("@path" to "/data"))),
            )))
            for (path in colorPaths) for (color in listOf(null, "chart_series_1")) {
                val updatePath = if (color == null) path.substringBeforeLast('/') else path
                val updateValue = if (color == null) {
                    val parent = updatePath.removePrefix("/data/").split('/').fold(valid) { item, segment ->
                        when (item) {
                            is List<*> -> assertNotNull(item[segment.toInt()])
                            is Map<*, *> -> assertNotNull(item[segment])
                            else -> error("Invalid test data path $updatePath")
                        }
                    } as Map<*, *>
                    parent + mapOf("color" to null)
                } else color
                val adapter = A2UIProtocolAdapter()
                val errors = mutableListOf<Map<String, Any?>>()
                adapter.onProtocolError = { errors.add(it) }
                create(adapter)
                adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to "/data", "value" to valid)))
                val created = flatten(define(adapter))
                assertTrue(errors.isEmpty(), "$type valid binding must not report an error: $errors")
                assertTrue(created.any { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == A2UIChartExtension.VIEW_NAME })
                val rejected = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to updatePath, "value" to updateValue))))
                val error = assertNotNull(errors.singleOrNull(), "$type binding must report an error for $path: $errors")
                assertEquals("VALIDATION_FAILED", error["code"])
                assertEquals("s", error["surfaceId"])
                val detail = error["message"].toString()
                assertTrue(detail.contains("chartData") && detail.contains("color"), detail)
                assertTrue(rejected.none { it.type == A2UIMessageType.CREATE_COMPONENT || it.type == A2UIMessageType.UPDATE_COMPONENT }, "$type rejected binding must not reach the renderer")
                val initialAdapter = A2UIProtocolAdapter()
                val initialErrors = mutableListOf<Map<String, Any?>>()
                initialAdapter.onProtocolError = { initialErrors.add(it) }
                create(initialAdapter)
                initialAdapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to "/data", "value" to valid)))
                initialAdapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to updatePath, "value" to updateValue)))
                assertTrue(initialErrors.isEmpty(), "Unbound data model values must not be treated as Chart properties")
                val initialRejected = flatten(define(initialAdapter))
                val initialError = assertNotNull(initialErrors.singleOrNull(), "$type initial binding must report an error for $path: $initialErrors")
                assertEquals("VALIDATION_FAILED", initialError["code"])
                assertEquals("s", initialError["surfaceId"])
                val initialDetail = initialError["message"].toString()
                assertTrue(initialDetail.contains("chartData") && initialDetail.contains("color"), initialDetail)
                assertTrue(initialRejected.none { it.type == A2UIMessageType.CREATE_COMPONENT || it.type == A2UIMessageType.UPDATE_COMPONENT }, "$type rejected initial binding must not reach the renderer")
            }
        }
    }

    @Test fun dataModelColorKeyUsedAsTextIsNotTreatedAsAChartColorProperty() {
        val adapter = A2UIProtocolAdapter()
        val errors = mutableListOf<Map<String, Any?>>()
        adapter.onProtocolError = { errors.add(it) }
        create(adapter)
        adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to "/data",
            "value" to mapOf("color" to "ordinary body text, not a theme token", "unused" to mapOf("color" to null)))))
        val created = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s",
            "components" to listOf(mapOf("id" to "root", "component" to "Text", "text" to mapOf("@path" to "/data/color")))))))
        assertEquals("ordinary body text, not a theme token", assertNotNull(created.firstOrNull { it.type == A2UIMessageType.CREATE_COMPONENT }).props?.get("text"))
        assertTrue(errors.isEmpty(), "Data model key 'color' is ordinary data when bound to text: $errors")
        val updated = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s",
            "path" to "/data/color", "value" to "updated ordinary body text"))))
        assertEquals("updated ordinary body text", assertNotNull(updated.firstOrNull { it.type == A2UIMessageType.UPDATE_COMPONENT }).props?.get("text"))
        assertTrue(errors.isEmpty(), "Text binding updates must not validate data model key names as color properties: $errors")
    }

    @Test fun chartIsBundledOnlyInKuiklyCatalog() {
        val catalogs = A2UICapabilityRegistry.bundled()
        assertTrue(catalogs.supportsComponent(KUIKLY_BASIC_CATALOG_ID, "Chart"))
        assertTrue(KUIKLY_BASIC_CATALOG_ID in ((catalogs.capabilities()["1.0"] as Map<*, *>)["supportedCatalogIds"] as List<*>))
        assertFalse(catalogs.supportsComponent(OFFICIAL_BASIC_CATALOG_ID, "Chart"))
    }

    @Test fun nativeChartInteractionRemainsEnabledWithoutProtocolAction() {
        for (type in A2UIChartData.types) {
            val adapter = A2UIProtocolAdapter()
            create(adapter)
            fun update(action: Map<String, Any?>?) = flatten(adapter.convertMessage(mapOf(
                "version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s", "components" to listOf(
                    mapOf("id" to "root", "component" to "Chart", "type" to type, "chartData" to emptyList<Any?>()) +
                        if (action != null) mapOf("action" to action) else emptyMap(),
                )),
            )))
            val created = assertNotNull(update(null).firstOrNull { it.type == A2UIMessageType.CREATE_COMPONENT })
            assertEquals(1, created.props?.get("touchEnable"), type)
            assertEquals(null, adapter.getDispatchActionForTag(created.tag), type)
            update(mapOf("event" to mapOf("name" to "chartSelected")))
            assertNotNull(adapter.getDispatchActionForTag(created.tag), type)
            update(null)
            assertEquals(null, adapter.getDispatchActionForTag(created.tag), type)
            assertEquals(1, A2UIChartExtension.descriptor.defaultProps["touchEnable"], type)
        }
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
