/*
 * Tencent is pleased to support the open source community by making KuiklyUI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * Licensed under the License of KuiklyUI;
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://github.com/Tencent-TDS/KuiklyUI-A2UI/blob/main/LICENSE
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.dsl

import com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter
import com.tencent.kuikly.a2ui.views.A2UIScrollerView
import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.extensions.A2UIComponentExtension
import com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry
import com.tencent.kuikly.a2ui.extensions.A2UIExtensionView
import com.tencent.kuikly.a2ui.parser.A2UIParseError
import com.tencent.kuikly.a2ui.parser.A2UIStreamParser
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import java.io.File
import com.tencent.kuikly.core.base.CrossPlatFeature
import com.tencent.kuikly.core.manager.BridgeManager
import com.tencent.kuikly.core.manager.KotlinMethod
import com.tencent.kuikly.core.manager.NativeMethod
import com.tencent.kuikly.core.manager.PagerManager
import com.tencent.kuikly.core.nvi.NativeBridge
import com.tencent.kuikly.core.views.CheckBoxView
import com.tencent.kuikly.core.views.DivView
import com.tencent.kuikly.a2ui.views.DateTimeInputView
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import com.tencent.kuikly.core.layout.StyleSpace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@Suppress("DEPRECATION")
class A2UIApplierCoreTest {
    private class RecordingNative : NativeBridge.NativeBridgeDelegate {
        val calls = mutableListOf<Pair<Int, List<Any?>>>()
        override fun callNative(methodId: Int, arg0: Any?, arg1: Any?, arg2: Any?, arg3: Any?, arg4: Any?, arg5: Any?): Any? {
            calls.add(methodId to listOf(arg0, arg1, arg2, arg3, arg4, arg5))
            return when (methodId) {
                NativeMethod.CALCULATE_RENDER_VIEW_SIZE -> "40.0|20.0"
                NativeMethod.FIRE_FATAL_EXCEPTION -> error("Core fatal: $arg1")
                else -> null
            }
        }
    }

    private fun withPager(block: (A2UIPager, A2UIApplier, RecordingNative) -> Unit) {
        val id = "applier-core-test"
        val oldPage = BridgeManager.currentPageId
        val oldCatch = BridgeManager.catchException
        val oldFlat = CrossPlatFeature.isIgnoreRenderViewForFlatLayer
        val oldContext = NativeBridge.isContextThread
        val native = RecordingNative()
        BridgeManager.init(false)
        NativeBridge.isContextThread = true
        CrossPlatFeature.isIgnoreRenderViewForFlatLayer = true
        BridgeManager.registerNativeBridge(id, NativeBridge().apply { delegate = native })
        PagerManager.registerPageRouter(id) { A2UIPager() }
        BridgeManager.currentPageId = id
        try {
            PagerManager.createPager(id, id, """{"rootViewWidth":375.0,"rootViewHeight":10000.0,"nativeBuild":2}""")
            val pager = PagerManager.getPager(id) as A2UIPager
            block(pager, A2UIApplier(pager), native)
        } finally {
            BridgeManager.callKotlinMethod(KotlinMethod.DESTROY_INSTANCE, id)
            BridgeManager.currentPageId = oldPage
            BridgeManager.init(oldCatch)
            CrossPlatFeature.isIgnoreRenderViewForFlatLayer = oldFlat
            NativeBridge.isContextThread = oldContext
        }
    }

    @Test fun completeApplierOperationsRestoreForeignCaller() = withPager { pager, applier, _ ->
        val original = BridgeManager.currentPageId
        BridgeManager.currentPageId = "foreign-caller"
        try {
            applier.createComponent(1, "KRView", 0, -1, mapOf("width" to 100, "height" to 40))
            assertEquals("foreign-caller", BridgeManager.currentPageId)
            applier.updateComponent(1, "KRView", mapOf("height" to 60))
            assertEquals("foreign-caller", BridgeManager.currentPageId)
            applier.performLayout()
            assertEquals("foreign-caller", BridgeManager.currentPageId)
            pager.setSurfaceSize(300f, 200f)
            assertEquals("foreign-caller", BridgeManager.currentPageId)
            applier.removeComponent(1, 0)
            assertNull(pager.registry.getView(1))
            assertEquals("foreign-caller", BridgeManager.currentPageId)
            applier.destroy()
            assertEquals("foreign-caller", BridgeManager.currentPageId)
        } finally { BridgeManager.currentPageId = original }
    }

    @Test fun extensionFactoryAndPropertiesSeeOwnerAndRestoreAfterFailure() = withPager { pager, applier, _ ->
        val catalog = "context-extension"
        val viewName = "ContextExtension"
        var fail = false
        val descriptor = A2UIComponentExtension(catalog, "Probe", viewName, emptyMap()) {
            assertEquals(pager.pagerId, BridgeManager.currentPageId)
            object : DivView(), A2UIExtensionView {
                override fun applyExtensionProps(props: Map<String, Any?>) {
                    assertEquals(pager.pagerId, BridgeManager.currentPageId)
                    if (fail) error("injected property failure")
                }
            }
        }
        assertTrue(A2UIExtensionRegistry.register(descriptor))
        val original = BridgeManager.currentPageId
        BridgeManager.currentPageId = "foreign-caller"
        try {
            applier.createComponent(1, viewName, 0, -1)
            assertEquals("foreign-caller", BridgeManager.currentPageId)
            fail = true
            kotlin.test.assertFailsWith<IllegalStateException> { applier.updateComponent(1, viewName, mapOf("value" to "bad")) }
            assertEquals("foreign-caller", BridgeManager.currentPageId)
            fail = false
            applier.updateComponent(1, viewName, mapOf("value" to "good"))
            assertEquals("foreign-caller", BridgeManager.currentPageId)
        } finally {
            applier.destroy()
            BridgeManager.currentPageId = original
            A2UIExtensionRegistry.unregister(catalog, "Probe")
        }
    }

    private class RecordingExtensionView : DivView(), A2UIExtensionView {
        var props: Map<String, Any?> = emptyMap()
        var propsAtInit: Map<String, Any?>? = null
        var action: (() -> Unit)? = null
        var writer: ((String, Any?) -> Unit)? = null
        val writesDuringApply = mutableListOf<Any?>()

        override fun applyExtensionProps(props: Map<String, Any?>) {
            this.props = this.props + props
            if (props.containsKey("value")) {
                writesDuringApply.add(props["value"])
                writer?.invoke("value", props["value"])
            }
        }

        override fun didInit() {
            propsAtInit = props.toMap()
            super.didInit()
        }

        override fun bindExtensionAction(action: (() -> Unit)?) { this.action = action }
        override fun bindPropertyWriter(writer: ((String, Any?) -> Unit)?) { this.writer = writer }
    }

    private val dslCatalog = "dsl-runtime-core-test"
    private val dslViewName = "DslRuntimeCoreEditor"

    private fun withDslPager(block: (A2UIPager, A2UIApplier, A2UIProtocolAdapter, MutableList<RecordingExtensionView>) -> Unit) {
        val views = mutableListOf<RecordingExtensionView>()
        val descriptor = A2UIComponentExtension(dslCatalog, "Editor", dslViewName,
            mapOf("label" to "default label"), mapOf("value" to "string")) {
            RecordingExtensionView().also { views.add(it) }
        }
        assertTrue(A2UIExtensionRegistry.register(descriptor))
        try {
            withPager { pager, applier, _ ->
                val adapter = A2UIProtocolAdapter(A2UICapabilityRegistry.bundled()).apply {
                    strictV10 = true
                    onProtocolError = { error("Unexpected DSL protocol error: $it") }
                }
                try {
                    block(pager, applier, adapter, views)
                } finally {
                    applier.destroy()
                }
            }
        } finally {
            A2UIExtensionRegistry.unregister(dslCatalog, "Editor")
        }
    }

    private fun applyDslMessages(applier: A2UIApplier, messages: List<A2UIMessage>) {
        messages.forEach { message ->
            when (message.type) {
                A2UIMessageType.CREATE_COMPONENT -> applier.createComponent(message.tag, message.viewName ?: "KRView", message.parentTag, message.index, message.props)
                A2UIMessageType.UPDATE_COMPONENT -> message.props?.let { applier.updateComponent(message.tag, message.viewName ?: "KRView", it) }
                A2UIMessageType.REMOVE_COMPONENT -> applier.removeComponent(message.tag, message.parentTag)
                A2UIMessageType.DESTROY_SURFACE -> applier.destroy()
                else -> Unit
            }
        }
    }

    private fun dslEditor(value: Any?, withAction: Boolean = true): Map<String, Any?> =
        mapOf<String, Any?>("id" to "editor", "component" to "Editor", "@catalogId" to dslCatalog,
            "value" to value, "width" to 120, "height" to 40) +
            if (withAction) mapOf("action" to mapOf("event" to mapOf("name" to "edited",
                "context" to mapOf("value" to mapOf("@path" to "/first"))))) else emptyMap()

    private fun dslRoot(children: List<String> = listOf("editor")): Map<String, Any?> =
        mapOf("id" to "root", "component" to "Column", "children" to children)

    private fun dslCreate(adapter: A2UIProtocolAdapter): List<A2UIMessage> = adapter.convertMessage(mapOf(
        "version" to "1.0", "createSurface" to mapOf("surfaceId" to "dsl-runtime",
            "catalogId" to OFFICIAL_BASIC_CATALOG_ID, "dataModel" to mapOf("first" to "initial", "second" to "rebound"),
            "components" to listOf(dslRoot(), dslEditor(mapOf("@path" to "/first"))))))

    private fun dslComponents(adapter: A2UIProtocolAdapter, vararg definitions: Map<String, Any?>): List<A2UIMessage> =
        adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
            "surfaceId" to "dsl-runtime", "components" to definitions.toList())))

    @Test
    fun realDslViewReceivesPropsBeforeInitAndKeepsItsInstanceAndActionsOnUpdate() = withDslPager { pager, applier, adapter, views ->
        val changes = mutableListOf<List<Any?>>()
        val clicks = mutableListOf<Int>()
        val actions = mutableListOf<JSONObject>()
        applier.onCustomPropertyChanged = { tag, property, value, token -> changes.add(listOf(tag, property, value, token)) }
        applier.onViewClick = { tag ->
            clicks.add(tag)
            val raw = assertNotNull(JSONObject(assertNotNull(adapter.getActionForTag(tag))).optJSONObject("event"))
            assertEquals("edited", raw.optString("name"))
            val envelope = JSONObject(assertNotNull(adapter.getDispatchActionForTag(tag)))
            assertEquals("1.0", envelope.optString("version"))
            actions.add(assertNotNull(envelope.optJSONObject("action")))
        }
        val initial = dslCreate(adapter)
        val created = initial.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == dslViewName }
        assertEquals(true, created.props?.get("__a2uiHasAction"))
        applyDslMessages(applier, initial)
        val view = views.single()
        assertSame(view, pager.registry.getView(created.tag))
        assertEquals("initial", assertNotNull(view.propsAtInit)["value"])
        assertEquals("default label", view.propsAtInit?.get("label"))
        assertEquals(120f, view.flexNode.styleWidth)
        assertTrue(view.writesDuringApply.isNotEmpty())
        assertTrue(changes.isEmpty())
        assertNotNull(view.action).invoke()
        assertEquals(listOf(created.tag), clicks)
        val action = actions.single()
        assertEquals("edited", action.optString("name"))
        assertEquals("dsl-runtime", action.optString("surfaceId"))
        assertEquals("editor", action.optString("sourceComponentId"))
        assertTrue(action.optString("timestamp").isNotBlank())
        assertEquals("initial", assertNotNull(action.optJSONObject("context")).optString("value"))
        val updated = adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf(
            "surfaceId" to "dsl-runtime", "path" to "/first", "value" to "from-model")))
        applyDslMessages(applier, updated)
        assertSame(view, pager.registry.getView(created.tag))
        assertEquals(1, views.size)
        assertEquals("from-model", view.props["value"])
        assertTrue(changes.isEmpty())
        val withoutAction = dslComponents(adapter, dslEditor(mapOf("@path" to "/first"), false))
        assertTrue(withoutAction.any { it.tag == created.tag && it.props?.get("__a2uiHasAction") == false })
        applyDslMessages(applier, withoutAction)
        assertNull(view.action)
        assertNull(adapter.getActionForTag(created.tag))
        assertNull(adapter.getDispatchActionForTag(created.tag))
        assertEquals(1, actions.size)
        applyDslMessages(applier, dslComponents(adapter, dslEditor(mapOf("@path" to "/first"))))
        assertNotNull(view.action).invoke()
        assertEquals(listOf(created.tag, created.tag), clicks)
        assertEquals(2, actions.size)
        assertEquals("from-model", assertNotNull(actions.last().optJSONObject("context")).optString("value"))
        assertSame(view, pager.registry.getView(created.tag))
    }

    @Test
    fun dslWriterClearsOnLiteralRebindsAndRejectsCapturedOldWriters() = withDslPager { pager, applier, adapter, views ->
        val changes = mutableListOf<List<Any?>>()
        applier.onCustomPropertyChanged = { tag, property, value, token -> changes.add(listOf(tag, property, value, token)) }
        val initial = dslCreate(adapter)
        val tag = initial.single { it.viewName == dslViewName }.tag
        applyDslMessages(applier, initial)
        val view = views.single()
        val first = assertNotNull(view.writer)
        val firstToken = adapter.getCustomPropertyBindingTokens(tag).getValue("value")
        first("missing", "ignored")
        assertTrue(changes.isEmpty())
        first("value", "first edit")
        assertEquals<List<Any?>>(listOf(tag, "value", "first edit", firstToken), changes.single())
        val literal = dslComponents(adapter, dslEditor("literal"))
        assertTrue(literal.any { it.tag == tag && it.props?.get("__a2uiBindingTokens") == emptyMap<String, String>() })
        applyDslMessages(applier, literal)
        assertNull(view.writer)
        first("value", "stale after clear")
        assertEquals(1, changes.size)
        applyDslMessages(applier, dslComponents(adapter, dslEditor(mapOf("@path" to "/second"))))
        val second = assertNotNull(view.writer)
        val secondToken = adapter.getCustomPropertyBindingTokens(tag).getValue("value")
        assertTrue(secondToken != firstToken)
        first("value", "stale after rebind")
        assertEquals(1, changes.size)
        second("value", "second edit")
        assertEquals<List<Any?>>(listOf(tag, "value", "second edit", secondToken), changes.last())
        applyDslMessages(applier, dslComponents(adapter, dslRoot(emptyList())))
        assertNull(pager.registry.getView(tag))
        assertNull(view.writer)
        assertNull(view.action)
        second("value", "late after remove")
        assertEquals(2, changes.size)
        applyDslMessages(applier, dslComponents(adapter, dslRoot(), dslEditor(mapOf("@path" to "/second"))))
        assertEquals(2, views.size)
        val replacement = views.last()
        assertTrue(replacement !== view)
        second("value", "late after replacement")
        assertEquals(2, changes.size)
        assertNotNull(replacement.writer).invoke("value", "live replacement")
        assertEquals(3, changes.size)
    }

    @Test
    fun realDslWriterCommitsTheModelAndRendersItselfAndTheOtherReaderWithoutEcho() = withDslPager { pager, applier, adapter, views ->
        val changes = mutableListOf<List<Any?>>()
        applier.onCustomPropertyChanged = { tag, property, value, token ->
            changes.add(listOf(tag, property, value, token))
            adapter.updateCustomPropertyValue(tag, property, value, token)?.let { applyDslMessages(applier, it.messages) }
        }
        val bound = mapOf("@path" to "/value")
        val initial = adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "dsl-runtime", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
            "dataModel" to mapOf("value" to "initial"), "components" to listOf(
                dslRoot(listOf("editor", "reader")), dslEditor(bound), dslEditor(bound) + ("id" to "reader")))))
        val tags = initial.filter { it.viewName == dslViewName }.map { it.tag }
        applyDslMessages(applier, initial)
        assertEquals(2, views.size)
        assertTrue(changes.isEmpty())
        val writer = assertNotNull(views[0].writer)
        writer("value", "committed")
        assertEquals(1, changes.size)
        assertEquals("{\"value\":\"committed\"}", adapter.getDataModelSnapshot())
        views.forEachIndexed { index, view ->
            assertSame(view, pager.registry.getView(tags[index]))
            assertEquals("committed", view.props["value"])
            assertEquals("committed", view.writesDuringApply.last())
        }
        assertEquals(2, views.size)
    }

    @Test
    fun deleteSurfaceUnbindsDslWritersAndActionsAndRejectsCapturedCallbacks() = withDslPager { _, applier, adapter, views ->
        val changes = mutableListOf<List<Any?>>()
        val clicks = mutableListOf<Int>()
        applier.onCustomPropertyChanged = { tag, property, value, token -> changes.add(listOf(tag, property, value, token)) }
        applier.onViewClick = { clicks.add(it) }
        applyDslMessages(applier, dslCreate(adapter))
        val view = views.single()
        val writer = assertNotNull(view.writer)
        val action = assertNotNull(view.action)
        val deleted = adapter.convertMessage(mapOf("version" to "1.0", "deleteSurface" to mapOf("surfaceId" to "dsl-runtime")))
        assertTrue(deleted.any { it.type == A2UIMessageType.DESTROY_SURFACE })
        applyDslMessages(applier, deleted)
        assertNull(view.writer)
        assertNull(view.action)
        assertNull(applier.onCustomPropertyChanged)
        writer("value", "late after destroy")
        action()
        assertTrue(changes.isEmpty())
        assertTrue(clicks.isEmpty())
        applier.destroy()
        assertNull(view.writer)
        assertNull(view.action)
    }

    private fun errorLog(block: () -> Unit): String {
        val previous = System.out
        val output = java.io.ByteArrayOutputStream()
        val stream = java.io.PrintStream(output)
        try {
            System.setOut(stream)
            block()
            stream.flush()
            return output.toString()
        } finally {
            System.setOut(previous)
            stream.close()
        }
    }

    @Test
    fun dslRegistryRejectsConflictsWithoutInvokingOrReplacingCreators() {
        val catalog = "dsl-registry-core-test"
        var creations = 0
        val defaults = mutableMapOf<String, Any?>("label" to "original")
        val writable = mutableMapOf("value" to "string")
        val descriptor = A2UIComponentExtension(catalog, "Editor", "DslRegistryEditor", defaults, writable) {
            creations++
            error("Registration must not invoke creator")
        }
        try {
            assertTrue(A2UIExtensionRegistry.register(descriptor))
            val installed = assertNotNull(A2UIExtensionRegistry.lookup(catalog, "Editor"))
            defaults["label"] = "mutated"
            writable["value"] = "number"
            assertEquals("original", installed.defaultProps["label"])
            assertEquals("string", installed.writableProperties["value"])
            val conflicts = listOf(
                descriptor.copy(viewName = "DslReplacementEditor"),
                descriptor.copy(name = "DuplicateView"),
                descriptor.copy(catalogId = "", name = "BlankCatalog"),
                descriptor.copy(name = ""),
                descriptor.copy(name = "BlankView", viewName = " "),
                descriptor.copy(catalogId = OFFICIAL_BASIC_CATALOG_ID, name = "ReservedOfficial"),
                descriptor.copy(catalogId = KUIKLY_BASIC_CATALOG_ID, name = "ReservedKuikly"),
            ) + listOf("", "@path", "__private", "value").mapIndexed { index, property ->
                descriptor.copy(name = "InvalidProperty$index", viewName = "DslInvalidProperty$index",
                    writableProperties = mapOf(property to if (property == "value") "unsupported" else "string"))
            }
            conflicts.forEach { candidate ->
                val log = errorLog { assertFalse(A2UIExtensionRegistry.register(candidate)) }
                assertTrue(log.contains("[A2UI] error:"))
                assertTrue(log.contains("registration rejected"))
                assertSame(installed, A2UIExtensionRegistry.lookup(catalog, "Editor"))
                if (candidate.catalogId == catalog && candidate.name != "Editor") {
                    assertNull(A2UIExtensionRegistry.lookup(catalog, candidate.name))
                }
            }
            assertEquals(0, creations)
        } finally {
            A2UIExtensionRegistry.unregister(catalog, "Editor")
        }
    }

    @Test
    fun retiredNativeComponentsHaveNoBuiltinDslCreator() = withPager { _, _, _ ->
        val names = listOf("KRBlurView", "KRActivityIndicatorView", "KRHoverView", "KRPAGView", "KRAPNGView", "KRCanvasView")
        for (name in names) {
            assertTrue(A2UIViewFactory.usesNativeCustomView(name), name)
            assertTrue(A2UIViewFactory.isReservedViewName(name), name)
            assertTrue(A2UIViewFactory.create(name) is DivView, name)
        }
    }

    @Test
    fun dslRegistryRejectsStandardAndBuiltinViewNamesWithoutCreatingViews() {
        val catalog = "dsl-reserved-views-core-test"
        var creations = 0
        val reserved = listOf("KRView", "View", "Text", "Row", "Column", "Button", "Image", "List",
            "CheckBox", "TextField", "Slider", "Modal", "KRRichTextView", "KRCanvasView",
            "Chart", "Table", "A2UIBuiltinChart", "A2UIBuiltinTable", "A2UIListScrollView", "A2UINestedScrollHost")
        reserved.forEachIndexed { index, viewName ->
            val descriptor = A2UIComponentExtension(catalog, "Reserved$index", viewName, emptyMap()) {
                creations++
                error("Rejected creator must not run")
            }
            try {
                assertTrue(errorLog { assertFalse(A2UIExtensionRegistry.register(descriptor)) }.contains("[A2UI] error:"))
                assertNull(A2UIExtensionRegistry.lookup(catalog, descriptor.name))
            } finally {
                A2UIExtensionRegistry.unregister(catalog, descriptor.name)
            }
        }
        assertNotNull(A2UIExtensionRegistry.lookup(KUIKLY_BASIC_CATALOG_ID, "Chart"))
        assertNotNull(A2UIExtensionRegistry.lookup(KUIKLY_BASIC_CATALOG_ID, "Table"))
        assertEquals(0, creations)
    }

    @Test
    fun dslAndNativeRegistrationsRejectIdentityAndViewConflictsInBothDirections() {
        val catalog = "dsl-native-conflicts-core-test"
        val nativeCatalog = "dsl-native-existing-core-test"
        val nativeView = "DslConflictNativeEditor"
        val descriptor = A2UIComponentExtension(catalog, "Editor", "DslConflictSharedEditor", emptyMap()) {
            error("Conflict checks must not invoke creator")
        }
        A2UICustomViewRegistry.registerCatalog(nativeCatalog, "Editor", nativeView, mapOf("value" to "string"))
        A2UICustomViewRegistry.register("DslStandaloneNativeEditor")
        try {
            assertTrue(errorLog {
                assertFalse(A2UIExtensionRegistry.register(descriptor.copy(catalogId = nativeCatalog)))
            }.contains("[A2UI] error:"))
            assertTrue(errorLog {
                assertFalse(A2UIExtensionRegistry.register(descriptor.copy(viewName = nativeView)))
            }.contains("[A2UI] error:"))
            assertTrue(errorLog {
                assertFalse(A2UIExtensionRegistry.register(descriptor.copy(viewName = "DslStandaloneNativeEditor")))
            }.contains("[A2UI] error:"))
            assertEquals(nativeView, A2UICustomViewRegistry.lookupCatalog(nativeCatalog, "Editor"))
            assertTrue(A2UIExtensionRegistry.register(descriptor))
            val installed = A2UIExtensionRegistry.lookup(catalog, "Editor")
            assertTrue(errorLog {
                A2UICustomViewRegistry.registerCatalog(catalog, "Editor", "DslRejectedNativeEditor")
            }.contains("[A2UI] error:"))
            assertNull(A2UICustomViewRegistry.lookupCatalog(catalog, "Editor"))
            assertFalse(A2UICustomViewRegistry.isRegistered("DslRejectedNativeEditor"))
            assertTrue(errorLog {
                A2UICustomViewRegistry.registerCatalog(catalog, "Other", descriptor.viewName)
            }.contains("[A2UI] error:"))
            assertNull(A2UICustomViewRegistry.lookupCatalog(catalog, "Other"))
            assertFalse(A2UICustomViewRegistry.isRegistered(descriptor.viewName))
            assertTrue(errorLog { A2UICustomViewRegistry.register(descriptor.viewName) }.contains("[A2UI] error:"))
            assertFalse(A2UICustomViewRegistry.isRegistered(descriptor.viewName))
            assertSame(installed, A2UIExtensionRegistry.lookup(catalog, "Editor"))
            assertEquals("", errorLog {
                A2UICustomViewRegistry.registerCatalog(nativeCatalog, "Editor", nativeView, mapOf("value" to "string"))
                A2UICustomViewRegistry.register(nativeView)
            })
            assertEquals(nativeView, A2UICustomViewRegistry.lookupCatalog(nativeCatalog, "Editor"))
            assertEquals(mapOf("value" to "string"), A2UICustomViewRegistry.writableProperties(nativeCatalog, "Editor"))
        } finally {
            A2UIExtensionRegistry.unregister(catalog, "Editor")
            A2UICustomViewRegistry.unregisterCatalog(catalog, "Editor")
            A2UICustomViewRegistry.unregisterCatalog(catalog, "Other")
            A2UICustomViewRegistry.unregisterCatalog(nativeCatalog, "Editor")
            A2UICustomViewRegistry.unregister("DslStandaloneNativeEditor")
        }
    }

    @Test
    fun publicJvmSignaturesIncludeCustomPropertyCallback() {
        fun signatures(type: Class<*>): Set<String> = type.declaredMethods
            .filter {
                java.lang.reflect.Modifier.isPublic(it.modifiers) &&
                    !(it.isSynthetic && it.name.startsWith("access\$")) &&
                    !it.name.startsWith("acceptDateTimePickerResult\$")
            }
            .map { method ->
                val parameters = method.parameterTypes.joinToString { if (it == type) "Self" else it.name }
                "${method.name}($parameters):${method.returnType.name}"
            }.toSet()
        val additions = setOf(
            "getOnCustomPropertyChanged():kotlin.jvm.functions.Function4",
            "setOnCustomPropertyChanged(kotlin.jvm.functions.Function4):void",
        )
        val internalPickerMethod = A2UIApplier::class.java.declaredMethods.single {
            it.name.startsWith("acceptDateTimePickerResult\$")
        }
        assertEquals(listOf(Int::class.javaPrimitiveType, String::class.java), internalPickerMethod.parameterTypes.toList())
        assertEquals(String::class.java, internalPickerMethod.returnType)
        assertEquals(signatures(A2UILegacyApplier::class.java) + additions, signatures(A2UIApplier::class.java))
        assertEquals(listOf(A2UIHost::class.java), A2UIApplier::class.java.constructors.single().parameterTypes.toList())
    }

    @Test
    fun customPropertiesPreserveJsonAndRouteNativeReferencesToProtocolTags() = withPager { pager, applier, native ->
        A2UICustomViewRegistry.registerCatalog("native-binding-test", "Editor", "BindingNativeView", mapOf("value" to "string"))
        try {
            val changes = mutableListOf<List<Any?>>()
            applier.onCustomPropertyChanged = { tag, property, value, token -> changes.add(listOf(tag, property, value, token)) }
            applier.createComponent(27, "BindingNativeView", 0, 0, mapOf(
                "value" to "old", "payload" to mapOf("selected" to listOf("a", "b"), "enabled" to true),
                "__a2uiBindingTokens" to mapOf("value" to "token-1"),
            ))
            val view = pager.registry.getView(27) as com.tencent.kuikly.a2ui.views.A2UICustomComponentView
            assertTrue(native.calls.any { it.second.getOrNull(2) == "payload" &&
                it.second.getOrNull(3) == "{\"selected\":[\"a\",\"b\"],\"enabled\":true}" })
            assertTrue(native.calls.any { it.second.getOrNull(2) == "__a2uiBindingTokens" &&
                it.second.getOrNull(3) == "{\"value\":\"token-1\"}" })
            assertTrue(native.calls.any { it.second.getOrNull(2) == "__a2uiBindingPagerId" &&
                it.second.getOrNull(3) == "applier-core-test" })
            assertTrue(view.bindingNativeRef > 0)
            assertTrue(native.calls.any { it.second.getOrNull(2) == "__a2uiBindingNativeRef" &&
                it.second.getOrNull(3) == view.nativeRef.toString() })
            val initialValueUpdates = native.calls.count { it.second.getOrNull(2) == "value" }
            applier.updateComponent(27, "BindingNativeView", mapOf("label" to "updated", "payload" to null))
            assertEquals(initialValueUpdates, native.calls.count { it.second.getOrNull(2) == "value" })
            assertTrue(native.calls.any { it.second.getOrNull(2) == "payload" && it.second.getOrNull(3) == "" })
            val nullTypes = native.calls.last { it.second.getOrNull(2) == "__a2uiPropertyValueTypes" }.second[3].toString()
            assertEquals("null", (com.tencent.kuikly.a2ui.adapter.A2UIPropertyJson.parse(nullTypes) as Map<*, *>)["payload"])
            applier.updateComponent(27, "BindingNativeView", mapOf("payload" to "true"))
            val stringTypes = native.calls.last { it.second.getOrNull(2) == "__a2uiPropertyValueTypes" }.second[3].toString()
            assertEquals("string", (com.tencent.kuikly.a2ui.adapter.A2UIPropertyJson.parse(stringTypes) as Map<*, *>)["payload"])
            assertTrue(native.calls.any { it.second.getOrNull(2) == "payload" && it.second.getOrNull(3) == "true" })
            applier.updateComponent(27, "BindingNativeView", mapOf("payload" to true))
            val booleanTypes = native.calls.last { it.second.getOrNull(2) == "__a2uiPropertyValueTypes" }.second[3].toString()
            assertEquals("boolean", (com.tencent.kuikly.a2ui.adapter.A2UIPropertyJson.parse(booleanTypes) as Map<*, *>)["payload"])
            com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager.notifyCustomPropertyChanged(
                "applier-core-test", view.nativeRef, "value", "\"new\"", "token-1")
            assertEquals<List<List<Any?>>>(listOf(listOf(27, "value", "new", "token-1")), changes)
            com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager.notifyCustomPropertyChanged(
                "applier-core-test", view.nativeRef, "value", "true trailing", "token-1")
            assertEquals(1, changes.size)
            view.applyingProperties = true
            view.handleNativePropertyChanged("value", "echo", "token-1")
            assertEquals(1, changes.size)
            view.applyingProperties = false
            com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager.callKotlinMethod(
                com.tencent.kuikly.a2ui.bridge.A2UIKotlinMethod.CUSTOM_PROPERTY_CHANGED, "applier-core-test",
                "{\"nativeRef\":${view.nativeRef},\"property\":\"value\",\"value\":false,\"token\":\"token-1\"}", null)
            assertEquals<List<Any?>>(listOf(27, "value", false, "token-1"), changes.last())
            com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager.callKotlinMethod(
                com.tencent.kuikly.a2ui.bridge.A2UIKotlinMethod.CUSTOM_PROPERTY_CHANGED, "applier-core-test",
                "{\"nativeRef\":${view.nativeRef},\"property\":\"value\",\"token\":\"token-1\"}", null)
            assertEquals(2, changes.size)
            applier.removeComponent(27, 0)
            com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager.notifyCustomPropertyChanged(
                "applier-core-test", view.nativeRef, "value", "\"late\"", "token-1")
            assertEquals(2, changes.size)
        } finally {
            A2UICustomViewRegistry.unregisterCatalog("native-binding-test", "Editor")
        }
    }

    @Test
    fun realCoreCreatesUpdatesAndRemovesTheSameView() = withPager { pager, applier, native ->
        applier.createComponent(1, "KRView", 0, 0, mapOf("width" to 120, "height" to 40, "backgroundColor" to "#FF0000"))
        val view = assertNotNull(pager.registry.getView(1))
        assertTrue(view is DivView)
        assertTrue(pager.getSubviews().contains(view))
        assertEquals(120f, view.flexNode.styleWidth)
        applier.updateComponent(1, "Text", mapOf("width" to 80))
        assertSame(view, pager.registry.getView(1))
        assertEquals(80f, view.flexNode.styleWidth)
        applier.performLayout()
        assertTrue(native.calls.any { it.first == NativeMethod.CREATE_RENDER_VIEW })
        applier.removeComponent(1, 0)
        assertNull(pager.registry.getView(1))
        assertFalse(pager.getSubviews().contains(view))
        assertNull(pager.registry.getTagByNativeRef(view.nativeRef))
    }

    @Test
    fun explicitResetRestoresAutoDimensionsAndDefaultLayoutOnTheSameView() = withPager { pager, applier, _ ->
        val previous = mapOf("width" to 120, "height" to 40, "minWidth" to 30, "maxWidth" to 200,
            "flex" to 2, "marginLeft" to 5, "paddingRight" to 8, "alignSelf" to "center", "left" to 10)
        applier.createComponent(1, "KRView", 0, 0, previous)
        val view = assertNotNull(pager.registry.getView(1))
        applier.updateComponent(1, "KRView", com.tencent.kuikly.a2ui.runtime.A2UIPropertyPatch.fromSnapshot(previous, emptyMap()))
        assertSame(view, pager.registry.getView(1))
        assertTrue(view.flexNode.styleWidth.isNaN())
        assertTrue(view.flexNode.styleHeight.isNaN())
        assertTrue(view.flexNode.styleMinWidth.isNaN())
        assertTrue(view.flexNode.styleMaxWidth.isNaN())
        assertEquals(0f, view.flexNode.flex)
        assertEquals(0f, view.flexNode.getMargin(StyleSpace.Type.LEFT))
        assertEquals(0f, view.flexNode.getPadding(StyleSpace.Type.RIGHT))
        assertEquals(com.tencent.kuikly.core.layout.FlexAlign.AUTO, view.flexNode.alignSelf)
        applier.updateComponent(1, "KRView", mapOf("backgroundColor" to "#FF0000"))
        assertTrue(view.flexNode.styleWidth.isNaN())
    }

    @Test
    fun gapLinePlanningIncludesOnlyInterItemSpacing() {
        assertEquals(listOf(0, 0, 0), A2UIRenderValues.gapLines(listOf(20f, 20f, 20f), 100f, 8f, true))
        assertEquals(listOf(0, 0, 1), A2UIRenderValues.gapLines(listOf(40f, 40f, 40f), 100f, 8f, true))
        assertEquals(listOf(0, 0, 0), A2UIRenderValues.gapLines(listOf(40f, 40f, 40f), 100f, 8f, false))
        for (weight in listOf("400", "500", "600", "700", "800", "900")) assertEquals(weight, A2UIRenderValues.fontWeight(weight))
    }

    @Test
    fun gapsRespectExplicitMarginsAndDoNotAccumulateAcrossLayoutOrUpdates() = withPager { pager, applier, _ ->
        applier.createComponent(1, "KRView", 0, 0, mapOf("width" to 200, "height" to 40, "flexDirection" to "row", "gap" to 8))
        applier.createComponent(2, "KRView", 1, 0, mapOf("width" to 20, "height" to 20))
        applier.createComponent(3, "KRView", 1, 1, mapOf("width" to 20, "height" to 20, "marginLeft" to 3))
        val child = assertNotNull(pager.registry.getView(3))
        applier.performLayout()
        assertEquals(11f, child.flexNode.getMargin(StyleSpace.Type.LEFT))
        applier.performLayout()
        assertEquals(11f, child.flexNode.getMargin(StyleSpace.Type.LEFT))
        applier.updateComponent(3, "KRView", mapOf("marginLeft" to 5))
        applier.performLayout()
        assertEquals(13f, child.flexNode.getMargin(StyleSpace.Type.LEFT))
        applier.updateComponent(1, "KRView", mapOf("gap" to 0))
        applier.performLayout()
        assertEquals(5f, child.flexNode.getMargin(StyleSpace.Type.LEFT))
    }

    @Test
    fun checkboxThemeRefreshUpdatesExistingBoxAndKeepsSelection() = withPager { pager, applier, _ ->
        val resolver = A2UIThemeResolver()
        applier.createComponent(1, "CheckBox", 0, 0, mapOf("width" to 36, "height" to 36, "checked" to true, "__theme" to resolver))
        val check = pager.registry.getView(1) as CheckBoxView
        val box = check.getSubviews().first()
        resolver.patch("""{"shape":{"check_box_size":30,"check_box_corner_radius":6}}""")
        applier.updateComponent(1, "CheckBox", mapOf("__theme" to resolver, "__themeRevision" to resolver.revision))
        assertSame(box, check.getSubviews().first())
        assertEquals(30f, box.flexNode.styleWidth)
        assertEquals(30f, box.flexNode.styleHeight)
    }

    @Test
    fun composeControlsReceivePropertiesBeforeCoreBodyInitialization() = withPager { pager, applier, _ ->
        applier.createComponent(1, "CheckBox", 0, 0, mapOf("width" to 24, "height" to 24, "checked" to true, "checkedColor" to "#FF0000"))
        val check = pager.registry.getView(1) as CheckBoxView
        assertEquals(24f, check.flexNode.styleWidth)
        assertTrue(check.getSubviews().isNotEmpty())
        applier.createComponent(2, "DateTimeInput", 0, 1, mapOf("width" to 200, "height" to 40, "enableDate" to true, "enableTime" to false, "value" to "2026-11-23", "__dateTimeBindingPath" to "date"))
        val date = pager.registry.getView(2) as DateTimeInputView
        assertTrue(date.getEnableDate())
        assertFalse(date.getEnableTime())
        assertEquals("2026-11-23", date.getISOString())
        assertEquals("date", applier.getDateTimeBindingPath(2))
        assertTrue(date.getSubviews().isNotEmpty())
    }

    @Test
    fun inlineCartAssetCreatesThreeRowsInRealScrollerContent() = withPager { pager, applier, _ ->
        val roots = listOf(File("androidAppForTest/src/main/assets"), File("../androidAppForTest/src/main/assets"))
        val asset = roots.map { File(it, "v1_0/a2ui_v10_tests/02_pr3_createsurface_inline_datamodel.json") }.first { it.isFile }
        val envelopes = JSONObject(asset.readText()).optJSONArray("messages")!!
        val parsed = mutableListOf<A2UIMessage>()
        val parser = A2UIStreamParser()
        parser.protocolAdapter.strictV10 = true
        parser.setListener(object : A2UIStreamParser.A2UIStreamListener {
            override fun onMessageParsed(message: A2UIMessage) {
                parsed.add(message)
                when (message.type) {
                    A2UIMessageType.CREATE_COMPONENT -> applier.createComponent(message.tag, message.viewName ?: "KRView", message.parentTag, message.index, message.props)
                    A2UIMessageType.UPDATE_COMPONENT -> message.props?.let { applier.updateComponent(message.tag, message.viewName ?: "KRView", it) }
                    A2UIMessageType.REMOVE_COMPONENT -> applier.removeComponent(message.tag, message.parentTag)
                    A2UIMessageType.STREAM_END -> applier.performLayout()
                    else -> Unit
                }
            }
            override fun onError(error: A2UIParseError) { error(error.message) }
            override fun onStreamEnd() = Unit
        })
        for (index in 0 until envelopes.length()) parser.feed(envelopes.optJSONObject(index)!!.toString())
        parser.finish()
        val creates = parsed.filter { it.type == A2UIMessageType.CREATE_COMPONENT }
        val list = creates.single { it.viewName == "KRScrollView" }
        val rows = creates.filter { it.parentTag == list.tag }
        val container = assertNotNull(pager.registry.getContainer(list.tag)).realContainerView()
        assertEquals(3, rows.size)
        assertEquals(3, container.getSubviews().size)
        rows.forEach { row ->
            assertTrue(container.getSubviews().contains(pager.registry.getView(row.tag)))
            assertEquals(3, assertNotNull(pager.registry.getContainer(row.tag)).getSubviews().size)
        }
        assertEquals(listOf("Your cart", "1", "Espresso", "3.5", "2", "Croissant", "2.8", "3", "Tea latte", "4.2"),
            creates.mapNotNull { it.props?.get("text")?.toString() })
    }

    private fun withMigrationAsset(relative: String, check: (A2UIPager, List<A2UIMessage>) -> Unit) = withPager { pager, applier, _ ->
        val roots = listOf(File("androidAppForTest/src/main/assets/v1_0"), File("../androidAppForTest/src/main/assets/v1_0"))
        val asset = roots.map { File(it, relative) }.first { it.isFile }
        val envelopes = JSONObject(asset.readText()).optJSONArray("messages")!!
        val output = mutableListOf<A2UIMessage>()
        val parser = A2UIStreamParser()
        parser.protocolAdapter.strictV10 = true
        parser.setListener(object : A2UIStreamParser.A2UIStreamListener {
            override fun onMessageParsed(message: A2UIMessage) {
                output.add(message)
                when (message.type) {
                    A2UIMessageType.CREATE_COMPONENT -> applier.createComponent(message.tag, message.viewName ?: "KRView", message.parentTag, message.index, message.props)
                    A2UIMessageType.UPDATE_COMPONENT -> message.props?.let { applier.updateComponent(message.tag, message.viewName ?: "KRView", it) }
                    A2UIMessageType.REMOVE_COMPONENT -> applier.removeComponent(message.tag, message.parentTag)
                    A2UIMessageType.STREAM_END -> applier.performLayout()
                    else -> Unit
                }
            }
            override fun onError(error: A2UIParseError) { error(error.message) }
            override fun onStreamEnd() = Unit
        })
        for (index in 0 until envelopes.length()) parser.feed(envelopes.optJSONObject(index)!!.toString())
        parser.finish()
        check(pager, output.filter { it.type == A2UIMessageType.CREATE_COMPONENT })
    }

    @Test
    fun migratedWeatherMountsAllFiveForecastRowsAndFifteenTexts() = withMigrationAsset("a2ui_examples/weather-current.json") { pager, creates ->
        val forecast = creates.single { parent -> creates.count { it.parentTag == parent.tag && it.viewName == "KRView" } == 5 }
        val days = creates.filter { it.parentTag == forecast.tag }
        val parent = assertNotNull(pager.registry.getContainer(forecast.tag)).realContainerView()
        assertEquals(5, parent.getSubviews().size)
        days.forEach { day ->
            val children = creates.filter { it.parentTag == day.tag }
            val container = assertNotNull(pager.registry.getContainer(day.tag)).realContainerView()
            assertTrue(parent.getSubviews().contains(pager.registry.getView(day.tag)))
            assertEquals(3, children.size)
            assertEquals(3, container.getSubviews().size)
            children.forEach { assertTrue(container.getSubviews().contains(pager.registry.getView(it.tag))) }
        }
    }

    @Test
    fun onlyAndroidA2uiListsUseTheDedicatedNativeViewName() {
        for (platform in listOf("android", "iOS", "ohos")) {
            withPager { pager, applier, native ->
                pager.pageData.init(JSONObject("""{"rootViewWidth":375,"rootViewHeight":10000,"platform":"$platform","nativeBuild":2}"""))
                val expected = if (platform == "android") "A2UIListScrollView" else "KRScrollView"
                for ((index, name) in listOf("List", "Scroller", "KRListView", "KRScrollView").withIndex()) {
                    val tag = index + 1
                    applier.createComponent(tag, name, 0, index, mapOf("width" to 200, "height" to 120))
                    val view = assertNotNull(pager.registry.getView(tag))
                    assertTrue(view is A2UIScrollerView)
                    assertEquals(expected, view.viewName())
                    applier.performLayout()
                    assertTrue(native.calls.any { it.first == NativeMethod.CREATE_RENDER_VIEW &&
                        it.second[1] == view.nativeRef && it.second[2] == expected })
                }
            }
        }
    }

    @Test
    fun listsKeepScrollingAndDefaultToChildFirstInBothDirections() = withPager { pager, applier, _ ->
        applier.createComponent(1, "List", 0, 0, mapOf("width" to 200, "height" to 120))
        applier.createComponent(2, "List", 1, 0, mapOf("width" to 200, "height" to 60))
        applier.createComponent(3, "List", 0, 1, mapOf("width" to 200, "flexDirection" to "row"))
        for (tag in 1..3) {
            val attr = assertNotNull(pager.registry.getView(tag)).getViewAttr()
            val nested = JSONObject(attr.getProp("nestedScroll") as String)
            assertEquals("SELF_FIRST", nested.optString("forward"))
            assertEquals("SELF_FIRST", nested.optString("backward"))
            assertEquals(1, attr.getProp("scrollWithParent"))
            assertTrue(attr.getProp("scrollEnabled") != 0)
            assertTrue(attr.getProp("bouncesEnable") != 0)
        }
    }

    @Test
    fun nonOverflowingAndroidListYieldsAndRegainsScrollingAsContentChanges() = withPager { pager, applier, _ ->
        pager.pageData.init(JSONObject("""{"rootViewWidth":375,"rootViewHeight":10000,"platform":"android","nativeBuild":2}"""))
        applier.createComponent(1, "List", 0, 0, mapOf("width" to 200, "height" to 100))
        applier.createComponent(2, "List", 1, 0, mapOf("width" to 200, "height" to 60))
        applier.createComponent(3, "Text", 2, 0, mapOf("text" to "List content"))
        val outer = pager.registry.getView(1) as A2UIScrollerView
        val inner = pager.registry.getView(2) as A2UIScrollerView
        outer.flexNode.layoutFrame = outer.flexNode.layoutFrame.copy(height = 100f)
        assertNotNull(outer.contentView).let { it.flexNode.layoutFrame = it.flexNode.layoutFrame.copy(height = 200f) }
        inner.flexNode.layoutFrame = inner.flexNode.layoutFrame.copy(height = 60f)
        val content = assertNotNull(inner.contentView)
        content.flexNode.layoutFrame = content.flexNode.layoutFrame.copy(height = 60f)
        inner.updateScrollParticipation()
        assertEquals(0, inner.getViewAttr().getProp("scrollEnabled"))
        assertTrue(inner.getViewAttr().getProp("bouncesEnable") != 0)
        content.flexNode.layoutFrame = content.flexNode.layoutFrame.copy(height = 160f)
        inner.updateScrollParticipation()
        assertEquals(1, inner.getViewAttr().getProp("scrollEnabled"))
        content.flexNode.layoutFrame = content.flexNode.layoutFrame.copy(height = 50f)
        inner.updateScrollParticipation()
        assertEquals(0, inner.getViewAttr().getProp("scrollEnabled"))
        applier.updateComponent(2, "List", mapOf("scrollWithParent" to false))
        inner.updateScrollParticipation()
        assertEquals(1, inner.getViewAttr().getProp("scrollEnabled"))
        applier.updateComponent(2, "List", mapOf("scrollEnable" to false))
        content.flexNode.layoutFrame = content.flexNode.layoutFrame.copy(height = 160f)
        inner.updateScrollParticipation()
        assertEquals(0, inner.getViewAttr().getProp("scrollEnabled"))
    }

    @Test
    fun reverseAxisListsReevaluateParticipationAtTheOverflowBoundary() = withPager { pager, applier, _ ->
        pager.pageData.init(JSONObject("""{"rootViewWidth":375,"rootViewHeight":10000,"platform":"android","nativeBuild":2}"""))
        applier.createComponent(1, "List", 0, 0, mapOf("width" to 200, "height" to 100, "flexDirection" to "row-reverse"))
        applier.createComponent(2, "List", 1, 0, mapOf("width" to 60, "height" to 60, "flexDirection" to "row"))
        applier.createComponent(3, "View", 2, 0, mapOf("width" to 60, "height" to 20))
        val inner = pager.registry.getView(2) as A2UIScrollerView
        inner.flexNode.layoutFrame = inner.flexNode.layoutFrame.copy(width = 60f, height = 60f)
        val content = assertNotNull(inner.contentView)
        for ((width, enabled) in listOf(60f to 0, 60.5f to 0, 61f to 1, 59f to 0)) {
            content.flexNode.layoutFrame = content.flexNode.layoutFrame.copy(width = width, height = 20f)
            inner.updateScrollParticipation()
            assertEquals(enabled, inner.getViewAttr().getProp("scrollEnabled"))
        }
        applier.updateComponent(2, "List", mapOf("flexDirection" to "column-reverse"))
        inner.updateScrollParticipation()
        assertEquals(1, inner.getViewAttr().getProp("scrollEnabled"))
        applier.updateComponent(2, "List", mapOf("scrollEnable" to false))
        inner.updateScrollParticipation()
        assertEquals(0, inner.getViewAttr().getProp("scrollEnabled"))
    }

    @Test
    fun standaloneCrossAxisAndIosListsKeepTheirRequestedScrolling() = withPager { pager, applier, _ ->
        fun platform(value: String) {
            pager.pageData.init(JSONObject("""{"rootViewWidth":375,"rootViewHeight":10000,"platform":"$value","nativeBuild":2}"""))
        }
        platform("android")
        applier.createComponent(1, "List", 0, 0, mapOf("width" to 200, "height" to 100))
        applier.createComponent(2, "List", 1, 0, mapOf("width" to 60, "height" to 60, "flexDirection" to "row"))
        applier.createComponent(3, "List", 1, 1, mapOf("width" to 100, "height" to 60))
        applier.createComponent(4, "Text", 2, 0, mapOf("text" to "Horizontal content"))
        applier.createComponent(5, "Text", 3, 0, mapOf("text" to "Vertical content"))
        for (tag in 1..3) {
            val view = pager.registry.getView(tag) as A2UIScrollerView
            view.flexNode.layoutFrame = view.flexNode.layoutFrame.copy(width = 100f, height = 60f)
            assertNotNull(view.contentView).let {
                it.flexNode.layoutFrame = it.flexNode.layoutFrame.copy(width = 100f, height = 60f)
            }
        }
        (pager.registry.getView(1) as A2UIScrollerView).updateScrollParticipation()
        (pager.registry.getView(2) as A2UIScrollerView).updateScrollParticipation()
        assertTrue(assertNotNull(pager.registry.getView(1)).getViewAttr().getProp("scrollEnabled") != 0)
        assertTrue(assertNotNull(pager.registry.getView(2)).getViewAttr().getProp("scrollEnabled") != 0)
        platform("iOS")
        (pager.registry.getView(3) as A2UIScrollerView).updateScrollParticipation()
        assertTrue(assertNotNull(pager.registry.getView(3)).getViewAttr().getProp("scrollEnabled") != 0)
    }

    @Test
    fun nestedScrollUsesTypedJsonAndPreservesExplicitModesOnUpdates() = withPager { pager, applier, native ->
        applier.createComponent(1, "List", 0, 0, mapOf("width" to 200, "height" to 120,
            "scrollWithParent" to false,
            "nestedScroll" to mapOf("forward" to "PARENT_FIRST", "backward" to "SELF_ONLY")))
        val attr = assertNotNull(pager.registry.getView(1)).getViewAttr()
        fun assertModes(forward: String, backward: String) {
            val nested = JSONObject(attr.getProp("nestedScroll") as String)
            assertEquals(forward, nested.optString("forward"))
            assertEquals(backward, nested.optString("backward"))
        }
        assertModes("PARENT_FIRST", "SELF_ONLY")
        assertEquals(0, attr.getProp("scrollWithParent"))
        applier.updateComponent(1, "List", mapOf("backgroundColor" to "#112233"))
        assertModes("PARENT_FIRST", "SELF_ONLY")
        applier.updateComponent(1, "List", mapOf("nestedScroll" to mapOf("forward" to "SELF_ONLY")))
        assertModes("SELF_ONLY", "SELF_FIRST")
        applier.updateComponent(1, "List", mapOf("nestedScroll" to null, "scrollWithParent" to null))
        assertModes("SELF_FIRST", "SELF_FIRST")
        assertEquals(1, attr.getProp("scrollWithParent"))
        val forwarded = native.calls.filter { it.first == NativeMethod.SET_VIEW_PROP && it.second[2] == "nestedScroll" }
        assertTrue(forwarded.isNotEmpty())
        forwarded.forEach {
            val json = JSONObject(it.second[3] as String)
            assertTrue(json.optString("forward") in setOf("SELF_FIRST", "SELF_ONLY", "PARENT_FIRST"))
            assertTrue(json.optString("backward") in setOf("SELF_FIRST", "SELF_ONLY", "PARENT_FIRST"))
        }
    }

    @Test
    fun invalidNestedScrollNeverReachesTheNativeParser() = withPager { pager, applier, native ->
        applier.createComponent(1, "List", 0, 0, mapOf("width" to 200))
        val attr = assertNotNull(pager.registry.getView(1)).getViewAttr()
        val original = attr.getProp("nestedScroll")
        val before = native.calls.count { it.first == NativeMethod.SET_VIEW_PROP && it.second[2] == "nestedScroll" }
        for (invalid in listOf<Any>(mapOf("forward" to "unknown"), mapOf("backward" to 1), "{forward=SELF_FIRST}")) {
            applier.updateComponent(1, "List", mapOf("nestedScroll" to invalid))
            assertEquals(original, attr.getProp("nestedScroll"))
        }
        assertEquals(before, native.calls.count { it.first == NativeMethod.SET_VIEW_PROP && it.second[2] == "nestedScroll" })
    }

    @Test
    fun scrollerChildrenUseTheRealContentContainer() = withPager { pager, applier, _ ->
        applier.createComponent(1, "List", 0, 0, mapOf("width" to 200, "height" to 120))
        applier.createComponent(2, "View", 1, 0, mapOf("width" to 80, "height" to 30))
        val container = assertNotNull(pager.registry.getContainer(1)).realContainerView()
        val child = assertNotNull(pager.registry.getView(2))
        assertTrue(container.getSubviews().contains(child))
        applier.removeComponent(2, 1)
        assertFalse(container.getSubviews().contains(child))
        assertNull(pager.registry.getView(2))
    }
}
