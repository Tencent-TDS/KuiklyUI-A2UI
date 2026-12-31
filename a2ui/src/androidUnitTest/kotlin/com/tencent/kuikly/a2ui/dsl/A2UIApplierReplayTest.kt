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

import com.tencent.kuikly.a2ui.golden.A2UIGoldenCorpus
import com.tencent.kuikly.a2ui.parser.A2UIParseError
import com.tencent.kuikly.a2ui.parser.A2UIStreamParser
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.a2ui.views.A2UISliderView
import com.tencent.kuikly.core.base.CrossPlatFeature
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.base.event.PanGestureParams
import com.tencent.kuikly.core.layout.FlexDirection
import com.tencent.kuikly.core.layout.FlexWrap
import com.tencent.kuikly.core.layout.StyleSpace
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import com.tencent.kuikly.core.manager.BridgeManager
import com.tencent.kuikly.core.manager.KotlinMethod
import com.tencent.kuikly.core.manager.NativeMethod
import com.tencent.kuikly.core.manager.PagerManager
import com.tencent.kuikly.core.nvi.NativeBridge
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import com.tencent.kuikly.core.views.DivView
import com.tencent.kuikly.core.views.ImageEvent
import com.tencent.kuikly.core.views.InputEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Isolated old/new executions through real DSL/Flex/shadow; no native UI is presented. */
@Suppress("DEPRECATION")
class A2UIApplierReplayTest {
    private class Recorder : NativeBridge.NativeBridgeDelegate {
        val trace = mutableListOf<String>()
        val viewProps = mutableListOf<Triple<Int, String, Any?>>()
        val frameCallbacks = mutableListOf<Pair<String, String>>()
        val sliderCallbacks = mutableListOf<Pair<String, String>>()
        private val callbackIds = linkedMapOf<String, Int>()
        private val refs = linkedMapOf<Int, Int>()
        fun ref(value: Int): String = if (value < 0) "root:$value" else "ref-${refs.getOrPut(value) { refs.size }}"
        override fun callNative(methodId: Int, arg0: Any?, arg1: Any?, arg2: Any?, arg3: Any?, arg4: Any?, arg5: Any?): Any? {
            val args = mutableListOf(arg0, arg1, arg2, arg3, arg4, arg5)
            if (methodId == NativeMethod.SET_VIEW_PROP) {
                viewProps.add(Triple(arg1 as Int, arg2 as String, arg3))
            }
            when (methodId) {
                NativeMethod.CREATE_RENDER_VIEW, NativeMethod.REMOVE_RENDER_VIEW, NativeMethod.SET_VIEW_PROP,
                NativeMethod.SET_RENDER_VIEW_FRAME, NativeMethod.CALCULATE_RENDER_VIEW_SIZE, NativeMethod.CALL_VIEW_METHOD,
                NativeMethod.CREATE_SHADOW, NativeMethod.REMOVE_SHADOW, NativeMethod.SET_SHADOW_PROP,
                NativeMethod.SET_SHADOW_FOR_VIEW, NativeMethod.CALL_SHADOW_METHOD -> args[1] = ref(arg1 as Int)
                NativeMethod.INSERT_SUB_RENDER_VIEW -> {
                    args[1] = ref(arg1 as Int)
                    args[2] = ref(arg2 as Int)
                }
            }
            if (methodId == NativeMethod.SET_TIMEOUT) {
                val callback = args[2] as String
                if ((arg1 as? Number)?.toInt() == 16) frameCallbacks.add((arg0 as String) to callback)
                if ((arg1 as? Number)?.toInt() == 100) sliderCallbacks.add((arg0 as String) to callback)
                args[2] = "callback-${callbackIds.getOrPut(callback) { callbackIds.size }}"
            }
            if (methodId == NativeMethod.CALL_VIEW_METHOD || methodId == NativeMethod.CALL_MODULE_METHOD) {
                val callback = args[4] as? String
                if (callback != null) args[4] = "callback-${callbackIds.getOrPut(callback) { callbackIds.size }}"
            }
            trace.add("native:$methodId:${args.joinToString("|") { it?.toString() ?: "<null>" }}")
            return when (methodId) {
                NativeMethod.CALCULATE_RENDER_VIEW_SIZE -> "40.0|20.0"
                NativeMethod.FIRE_FATAL_EXCEPTION -> error("Core fatal: $arg1")
                else -> null
            }
        }
    }

    private class RecordingHost(private val pager: A2UIPager, private val recorder: Recorder, embedded: Boolean) : A2UIHost {
        override val hostPagerId get() = pager.hostPagerId
        override val registry = if (embedded) A2UIViewRegistry() else pager.registry
        override val surfaceWidth get() = 375f
        override val rootContainer: ViewContainer<*, *> = if (embedded) DivView().also { root ->
            pager.addChild(root, { attr { width(375f) } })
            pager.insertDomSubView(root, pager.getSubviews().size - 1)
        } else pager
        private var taskId = 0
        override fun fullScreenModalSize(): Pair<Float, Float> = 375f to 812f
        override fun addTaskWhenLayoutFinish(task: () -> Unit) {
            val id = taskId++
            recorder.trace.add("enqueue:$id")
            pager.addTaskWhenLayoutFinish {
                recorder.trace.add("run:$id")
                task()
            }
        }
        override fun performLayoutAndReportHeight() {
            recorder.trace.add("layout")
            pager.performLayoutAndReportHeight()
        }
    }

    private class Execution(val host: A2UIHost, legacy: Boolean, private val recorder: Recorder) {
        private val old = if (legacy) A2UILegacyApplier(host) else null
        private val current = if (legacy) null else A2UIApplier(host)
        val registry = host.registry
        fun create(tag: Int, type: String, parent: Int = 0, props: Map<String, Any?>? = null) {
            if (old != null) old.createComponent(tag, type, parent, -1, props)
            else current!!.createComponent(tag, type, parent, -1, props)
        }
        fun update(tag: Int, props: Map<String, Any?>) {
            if (old != null) old.updateComponent(tag, "IgnoredUpdateType", props)
            else current!!.updateComponent(tag, "IgnoredUpdateType", props)
        }
        fun remove(tag: Int, parent: Int = 0) {
            if (old != null) old.removeComponent(tag, parent) else current!!.removeComponent(tag, parent)
        }
        fun consume(message: A2UIMessage) {
            when (message.type) {
                A2UIMessageType.CREATE_COMPONENT -> {
                    if (old != null) old.createComponent(message.tag, message.viewName ?: "KRView", message.parentTag, message.index, message.props)
                    else current!!.createComponent(message.tag, message.viewName ?: "KRView", message.parentTag, message.index, message.props)
                }
                A2UIMessageType.UPDATE_COMPONENT -> message.props?.let { update(message.tag, it) }
                A2UIMessageType.REMOVE_COMPONENT -> remove(message.tag, message.parentTag)
                A2UIMessageType.BATCH_UPDATE -> message.messages?.forEach(::consume)
                A2UIMessageType.STREAM_END -> layout()
                else -> Unit
            }
        }
        fun layout() { if (old != null) old.performLayout() else current!!.performLayout() }
        fun destroy() { if (old != null) old.destroy() else current!!.destroy() }
        fun installClickCallback(callback: (Int) -> Unit) { current!!.onViewClick = callback }
        fun installSliderCallback(callback: (Int, String, Float) -> Unit) { current!!.onSliderValueChanged = callback }
        fun installTabCallback(callback: (String, Int) -> Unit) { current!!.onTabSelected = callback }
        fun installChoiceCallback(callback: (Int, String, String) -> Unit) { current!!.onChoicePickerValueChanged = callback }
        fun installFilterCallback(callback: (String, String) -> Unit) { current!!.onChoicePickerFilter = callback }
        fun installModalCallbacks(open: (String) -> Unit, close: (String) -> Unit) {
            current!!.onModalOpen = open
            current.onModalClose = close
        }
        fun installCallbacks(label: String) {
            val input: (Int, String, String) -> Unit = { tag, key, value -> recorder.trace.add("$label:input:$tag:$key:$value") }
            val choice: (Int, String, String) -> Unit = { tag, parent, option -> recorder.trace.add("$label:choice:$tag:$parent:$option") }
            val slider: (Int, String, Float) -> Unit = { tag, key, value -> recorder.trace.add("$label:slider:$tag:$key:$value") }
            val tab: (String, Int) -> Unit = { id, index -> recorder.trace.add("$label:tab:$id:$index") }
            val modal: (String) -> Unit = { id -> recorder.trace.add("$label:modal:$id") }
            val link: (String) -> Unit = { href -> recorder.trace.add("$label:link:$href") }
            if (old != null) {
                old.onTextFieldValueChanged = input
                old.onChoicePickerValueChanged = choice
                old.onSliderValueChanged = slider
                old.onTabSelected = tab
                old.onModalOpen = modal
                old.onModalClose = modal
                old.onMarkdownLinkClick = link
            } else {
                current!!.onTextFieldValueChanged = input
                current.onChoicePickerValueChanged = choice
                current.onSliderValueChanged = slider
                current.onTabSelected = tab
                current.onModalOpen = modal
                current.onModalClose = modal
                current.onMarkdownLinkClick = link
            }
        }
        fun fire(tag: Int, name: String, payload: JSONObject = JSONObject()) {
            val view = assertNotNull(registry.getView(tag))
            recorder.trace.add("event:$tag:$name:$payload")
            view.onFireEvent(name, payload)
        }
        fun snapshot(tags: Iterable<Int>) {
            for (tag in tags) {
                val view = registry.getView(tag)
                recorder.trace.add(if (view == null) "view:$tag:<removed>" else {
                    val node = view.flexNode
                    "view:$tag:${view::class.simpleName}:${recorder.ref(view.nativeRef)}:${registry.getTagByNativeRef(view.nativeRef)}:${node.styleWidth}:${node.styleHeight}:${node.styleMaxWidth}:${node.layoutFrame}"
                })
            }
        }
    }

    private fun replay(legacy: Boolean, embedded: Boolean, scenario: (Execution, Recorder) -> Unit): List<String> {
        val id = "applier-replay"
        val oldPage = BridgeManager.currentPageId
        val oldCatch = BridgeManager.catchException
        val oldContext = NativeBridge.isContextThread
        val oldFlat = CrossPlatFeature.isIgnoreRenderViewForFlatLayer
        val recorder = Recorder()
        BridgeManager.init(false)
        NativeBridge.isContextThread = true
        CrossPlatFeature.isIgnoreRenderViewForFlatLayer = true
        BridgeManager.registerNativeBridge(id, NativeBridge().apply { delegate = recorder })
        PagerManager.registerPageRouter(id) { A2UIPager() }
        BridgeManager.currentPageId = id
        try {
            PagerManager.createPager(id, id, """{"rootViewWidth":375.0,"rootViewHeight":10000.0,"nativeBuild":2}""")
            val pager = PagerManager.getPager(id) as A2UIPager
            val host = RecordingHost(pager, recorder, embedded)
            val execution = Execution(host, legacy, recorder)
            scenario(execution, recorder)
            execution.destroy()
        } finally {
            BridgeManager.callKotlinMethod(KotlinMethod.DESTROY_INSTANCE, id)
            BridgeManager.currentPageId = oldPage
            BridgeManager.init(oldCatch)
            NativeBridge.isContextThread = oldContext
            CrossPlatFeature.isIgnoreRenderViewForFlatLayer = oldFlat
        }
        return recorder.trace.toList()
    }

    private fun currentOnly(scenario: (Execution, Recorder) -> Unit) {
        for (embedded in listOf(false, true)) replay(false, embedded, scenario)
    }

    private fun compare(scenario: (Execution, Recorder) -> Unit) {
        fun normalizeJsonProperties(trace: List<String>) = trace.map { operation ->
            if (!operation.contains("|customProp|")) operation else {
                val fields = operation.split('|').toMutableList()
                fields[3] = com.tencent.kuikly.a2ui.adapter.A2UIPropertyJson.stringify(
                    com.tencent.kuikly.a2ui.adapter.A2UIPropertyJson.parse(fields[3]))
                fields.joinToString("|")
            }
        }
        for (embedded in listOf(false, true)) {
            val before = normalizeJsonProperties(replay(true, embedded, scenario))
            val after = normalizeJsonProperties(replay(false, embedded, scenario))
            assertTrue(before.any { it.startsWith("native:${NativeMethod.CREATE_RENDER_VIEW}:") })
            val firstDifference = (0 until minOf(before.size, after.size)).firstOrNull { before[it] != after[it] }
            assertEquals(before.size, after.size, "trace length, external root=$embedded; first difference=$firstDifference; before=${firstDifference?.let { before.drop(it).take(8) }}; after=${firstDifference?.let { after.drop(it).take(8) }}")
            before.indices.forEach { index -> assertEquals(before[index], after[index], "operation $index, external root=$embedded") }
        }
    }

    @Test
    fun treeLifecycleAndIncrementalPropertiesMatchLegacyNativeTrace() = compare { execution, _ ->
        execution.create(1, "List", props = mapOf("width" to 200, "height" to 120))
        execution.create(2, "Text", 1, mapOf("text" to "first", "fontSize" to 14, "width" to 100))
        execution.update(2, linkedMapOf("text" to "next", "width" to 80, "opacity" to 0.7, "__disabled" to true))
        execution.create(3, "UnknownFactoryName", props = mapOf("width" to 90, "customProp" to listOf(1, 2), "__private" to "ignored"))
        execution.layout()
        execution.snapshot(1..3)
        execution.remove(2, 1)
        execution.create(2, "Text", 1, mapOf("text" to "recreated"))
        execution.update(999, emptyMap())
        execution.remove(999)
        execution.layout()
        execution.snapshot(1..3)
    }

    private fun legacyTextMarkdownScenario(execution: Execution, recorder: Recorder) {
        execution.create(1, "View", props = mapOf("flexDirection" to "row", "width" to 300, "paddingLeft" to 12, "paddingRight" to 8))
        execution.create(2, "Text", 1, mapOf("text" to "A long streaming text", "fontSize" to 16, "__textInRowPostLayout" to "true"))
        execution.create(3, "View", 1, mapOf("width" to 40, "height" to 80))
        execution.create(4, "Divider", 1, mapOf("width" to 1, "__verticalDividerFollowParent" to true))
        assertTrue(recorder.trace.any { it.startsWith("enqueue:") })
        execution.layout()
        execution.update(2, mapOf("text" to "# Heading\n**bold** [link](https://example.com)", "markdown" to true, "__textInRowPostLayout" to "true"))
        execution.installCallbacks("latest")
        execution.layout()
        execution.update(2, mapOf("text" to "plain again", "markdown" to false, "__textAlignPostLayout" to "center"))
        execution.layout()
        assertTrue(recorder.trace.any { it.startsWith("run:") })
        execution.snapshot(1..4)
    }

    @Test
    fun legacyTextMarkdownPostLayoutCompatibilityIsDeterministic() {
        for (embedded in listOf(false, true)) {
            val first = replay(true, embedded, ::legacyTextMarkdownScenario)
            val second = replay(true, embedded, ::legacyTextMarkdownScenario)
            assertEquals(first, second)
            assertTrue(first.any { it.contains("|opacity|0.0|") })
        }
    }

    @Test
    fun textMarkdownUsesFinalProtocolBudgetAndPreservesLatestContentAndSideEffects() = currentOnly { execution, recorder ->
        execution.create(1, "View", props = mapOf("flexDirection" to "row", "width" to 300, "paddingLeft" to 12,
            "paddingRight" to 8, "gap" to 8, "__a2uiLinear" to true, "alignItems" to "flex-start"))
        execution.create(2, "Text", 1, mapOf("text" to "A long streaming text", "fontSize" to 16,
            "numberOfLines" to 2, "lineHeight" to 24, "opacity" to 0.4, "minWidth" to 0,
            "flex" to 1, "__a2uiWeight" to 1, "__textInRowPostLayout" to "true"))
        execution.create(3, "View", 1, mapOf("width" to 40, "height" to 80))
        execution.create(4, "Divider", 1, mapOf("width" to 1, "__verticalDividerFollowParent" to true))
        val text = execution.registry.getView(2) as com.tencent.kuikly.core.views.RichTextView
        execution.layout()
        assertEquals(223f, text.flexNode.layoutFrame.width)
        assertEquals(12f, text.flexNode.layoutFrame.x)
        assertEquals(2, text.getViewAttr().getProp("numberOfLines"))
        assertEquals(24f, text.getViewAttr().getProp("lineHeight"))
        execution.installCallbacks("old")
        execution.update(2, mapOf("text" to "# Heading\n**bold** [link](https://example.com)", "markdown" to true))
        execution.installCallbacks("latest")
        execution.layout()
        assertTrue(text.getViewAttr().getSpans().isNotEmpty())
        val link = text.getViewAttr().getSpans().first { it.hasClickEvent() }
        assertTrue(link.performClickHandler(com.tencent.kuikly.core.base.event.ClickParams(0f, 0f, 0f, 0f)))
        assertTrue(recorder.trace.any { it == "latest:link:https://example.com" })
        assertTrue(recorder.trace.none { it == "old:link:https://example.com" })
        execution.update(2, mapOf("text" to "plain again", "markdown" to false, "__textAlignPostLayout" to "center"))
        execution.layout()
        assertTrue(execution.registry.getView(2) === text)
        assertEquals("plain again", text.getViewAttr().getProp("text"))
        assertTrue(text.getViewAttr().getSpans().isEmpty())
        assertEquals(223f, text.flexNode.layoutFrame.width)
        assertEquals(2, text.getViewAttr().getProp("numberOfLines"))
        assertEquals(24f, text.getViewAttr().getProp("lineHeight"))
        val frame = text.flexNode.layoutFrame
        repeat(3) { execution.layout() }
        assertEquals(frame, text.flexNode.layoutFrame)
        assertTrue(recorder.trace.any { it.startsWith("run:") })
        assertTrue(recorder.viewProps.filter { it.first == text.nativeRef && it.second == "opacity" }
            .all { (it.third as Number).toFloat() == 0.4f })
        assertEquals(8f, assertNotNull(execution.registry.getView(3)).flexNode.getMargin(StyleSpace.Type.LEFT))
        execution.snapshot(1..4)
    }

    @Test
    fun nativeTextProbeJsonPreservesNestedSpanValues() {
        val value = dslShadowJsonValue(mapOf("nested" to listOf(mapOf("size" to 12)),
            "existing" to com.tencent.kuikly.core.nvi.serialization.json.JSONArray("[1,2]"))) as JSONObject
        assertEquals(12, value.optJSONArray("nested")!!.optJSONObject(0)!!.optInt("size"))
        assertEquals(2, value.optJSONArray("existing")!!.length())
        assertEquals("alpha\nbeta", dslMinContentText("alpha beta"))
        assertEquals("中\n文", dslMinContentText("中文"))
        assertEquals("alpha\u00A0beta", dslMinContentText("alpha\u00A0beta"))
    }

    @Test
    fun controlInitializationAndValueOnlyUpdatesMatchLegacyTrace() {
        fun scenario(execution: Execution, updateRange: Boolean) {
            execution.create(1, "CheckBox", props = mapOf("width" to 24, "height" to 24, "checked" to true, "checkedColor" to "#FF0000", "__checkBoxBindingPath" to "checked"))
            execution.update(1, mapOf("checked" to false))
            execution.update(1, mapOf("opacity" to 0.8))
            execution.create(2, "Slider", props = mapOf("width" to 200, "height" to 40, "min" to 10, "max" to 20, "steps" to 5, "value" to 13, "__sliderBindingPath" to "range"))
            execution.layout()
            execution.update(2, mapOf("value" to 18))
            if (updateRange) {
                execution.update(2, mapOf("max" to 30))
                val slider = execution.registry.getView(2) as A2UISliderView
                assertEquals(10f, slider.getProtocolMin())
                assertEquals(30f, slider.getProtocolMax())
                assertEquals(5, slider.getProtocolSteps())
                assertEquals(0.4f, slider.getCurrentProgress())
                assertEquals(18f, slider.getProtocolMin() + slider.getCurrentProgress() *
                    (slider.getProtocolMax() - slider.getProtocolMin()))
            }
            execution.create(3, "DateTimeInput", props = mapOf("width" to 200, "height" to 40, "enableDate" to true, "value" to "2026-11-23"))
            val date = execution.registry.getView(3) as com.tencent.kuikly.a2ui.views.DateTimeInputView
            assertEquals("2026-11-23", date.getISOString())
            execution.update(3, mapOf("__dateTimeBindingPath" to "date", "enableTime" to true))
            assertTrue(date.getEnableDate() && date.getEnableTime())
            assertEquals("", date.getISOString(), "Enabling time must not fabricate a missing clock or timezone")
            execution.layout()
            execution.snapshot(1..3)
        }
        compare { execution, _ -> scenario(execution, false) }
        for (embedded in listOf(false, true)) {
            val currentTrace = replay(false, embedded) { execution, _ -> scenario(execution, true) }
            assertEquals(currentTrace, replay(false, embedded) { execution, _ -> scenario(execution, true) },
                "Current range-update native trace must be deterministic, external root=$embedded")
        }
    }

    @Test
    fun callbackReplacementBindingChangesAndCompositeClicksUseLatestTargets() = currentOnly { execution, recorder ->
        execution.create(1, "TextField", props = mapOf("width" to 200, "height" to 40, "text" to "start", "__textFieldBindingPath" to "old"))
        execution.installCallbacks("first")
        execution.fire(1, InputEvent.TEXT_DID_CHANGE, JSONObject().put("text", "one"))
        assertEquals(1, recorder.trace.count { it == "first:input:1:old:one" })
        execution.create(5, "Slider", props = mapOf("min" to 10, "max" to 20, "value" to 10, "__sliderBindingPath" to "range"))
        (execution.registry.getView(5) as A2UISliderView).getViewEvent().progressDidChangedHandlerFn?.invoke(0.5f)
        assertEquals(1, recorder.trace.count { it == "first:slider:5:range:15.0" })
        execution.update(1, mapOf("__textFieldBindingPath" to "new"))
        execution.installCallbacks("replacement")
        execution.fire(1, InputEvent.TEXT_DID_CHANGE, JSONObject().put("text", "two"))
        execution.create(2, "View", props = mapOf("touchEnable" to true, "__choicePickerParentId" to "choice", "__choiceOptionValue" to "a"))
        execution.fire(2, "click")
        execution.update(2, mapOf("__choiceOptionValue" to "b", "__choicePickerParentId" to "other"))
        execution.fire(2, "click")
        execution.create(3, "View", props = mapOf("touchEnable" to true, "__tabsParentId" to "tabs", "__tabIndex" to 1))
        execution.fire(3, "click")
        execution.update(3, mapOf("__tabsParentId" to "otherTabs", "__tabIndex" to 2))
        execution.fire(3, "click")
        execution.create(4, "View", props = mapOf("touchEnable" to true, "__modalTriggerId" to "modal"))
        execution.fire(4, "click")
        assertTrue(recorder.trace.contains("replacement:input:1:new:two"))
        assertEquals(listOf("replacement:choice:2:choice:a", "replacement:choice:2:other:b"),
            recorder.trace.filter { it.startsWith("replacement:choice:") })
        assertEquals(listOf("replacement:tab:tabs:1", "replacement:tab:otherTabs:2"),
            recorder.trace.filter { it.startsWith("replacement:tab:") })
        assertTrue(recorder.trace.contains("replacement:modal:modal"))
    }

    @Test
    fun tabHeaderClicksKeepSwitchingAfterSelectionUpdates() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, _ ->
                val adapter = com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter()
                adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
                    "surfaceId" to "s",
                    "catalogId" to com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID,
                ))).forEach(execution::consume)
                val created = adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
                    "surfaceId" to "s", "components" to listOf(
                        mapOf("id" to "root", "component" to "Column", "children" to listOf("tabs")),
                        mapOf("id" to "tabs", "component" to "Tabs", "tabs" to listOf(
                            mapOf("title" to "One", "child" to "one"),
                            mapOf("title" to "Two", "child" to "two"),
                            mapOf("title" to "Three", "child" to "three"),
                        )),
                        mapOf("id" to "one", "component" to "Text", "text" to "First"),
                        mapOf("id" to "two", "component" to "Text", "text" to "Second"),
                        mapOf("id" to "three", "component" to "Text", "text" to "Third"),
                    ),
                )))
                created.forEach(execution::consume)
                val headers = created.filter { adapter.getTabsIdForHeaderTag(it.tag) == "tabs" }
                    .sortedBy { adapter.getTabIndexForHeaderTag(it.tag) }
                assertEquals(3, headers.size)
                val panels = listOf("First", "Second", "Third").map { text ->
                    assertNotNull(execution.registry.getView(created.single { it.props?.get("text") == text }.parentTag))
                }
                val selected = mutableListOf<Int>()
                val genericClicks = mutableListOf<Int>()
                execution.installClickCallback { genericClicks.add(it) }
                execution.installTabCallback { id, index ->
                    selected.add(index)
                    adapter.switchTab(id, index).forEach(execution::consume)
                    execution.layout()
                }
                val data = adapter.getDataModelSnapshot()
                val sequence = listOf(1, 2, 0, 2, 1, 0)
                sequence.forEachIndexed { step, index ->
                    execution.fire(headers[index].tag, "click")
                    assertEquals(sequence.take(step + 1), selected)
                    assertTrue(genericClicks.isEmpty())
                    panels.forEachIndexed { panelIndex, panel ->
                        if (panelIndex == index) assertTrue(panel.flexNode.styleHeight.isNaN())
                        else assertEquals(0f, panel.flexNode.styleHeight)
                    }
                    assertEquals(data, adapter.getDataModelSnapshot())
                }
                execution.fire(headers[0].tag, "click")
                assertEquals(sequence + 0, selected)
            }
        }
    }

    @Test
    fun recreatedTabHeaderRegistersItsClickHandlerAgain() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, recorder ->
                val props = mapOf("touchEnable" to 1, "__tabsParentId" to "tabs", "__tabIndex" to 1)
                execution.installCallbacks("tabs")
                execution.create(1, "View", props = props)
                execution.fire(1, "click")
                execution.remove(1)
                execution.create(1, "View", props = props)
                execution.fire(1, "click")
                assertEquals(2, recorder.trace.count { it == "tabs:tab:tabs:1" })
            }
        }
    }

    @Test
    fun mediaResolutionAndSizingUseCurrentVariant() = currentOnly { execution, recorder ->
        execution.create(1, "Image", props = mapOf("src" to "https://example.com/a.png", "__featureAutoSizeMaxWidthDp" to 180, "__featureAutoSizeMaxHeightDp" to 120))
        execution.fire(1, ImageEvent.LOAD_RESOLUTION, JSONObject().put("imageWidth", 600).put("imageHeight", 300))
        val image = assertNotNull(execution.registry.getView(1))
        assertEquals(180f, image.flexNode.styleWidth)
        assertEquals(90f, image.flexNode.styleHeight)
        execution.update(1, mapOf("src" to "https://example.com/b.png", "__featureAutoSizeHeader" to true, "__featureAutoSizeMaxHeightDp" to 80))
        execution.fire(1, ImageEvent.LOAD_RESOLUTION, JSONObject().put("imageWidth", 300).put("imageHeight", 600))
        assertEquals(80f, image.flexNode.styleHeight)
        execution.create(2, "Video", props = mapOf("src" to "video.mp4", "resizeMode" to "contain", "muted" to true))
        execution.update(2, mapOf("muted" to false))
        execution.create(3, "AudioPlayer", props = mapOf("src" to "audio.mp3", "playControl" to "pause"))
        execution.create(4, "Image", props = mapOf("src" to "header.png", "__featureAutoSizeHeader" to true, "__featureAutoSizeMaxHeightDp" to 200))
        execution.fire(4, ImageEvent.LOAD_RESOLUTION, JSONObject().put("imageWidth", 300).put("imageHeight", 100))
        assertEquals(125f, assertNotNull(execution.registry.getView(4)).flexNode.styleHeight)
        execution.layout()
        assertTrue(recorder.trace.count { it == "layout" } >= 4)
        execution.snapshot(1..4)
    }

    @Test
    fun fixedCoverKeepsItsBoundsWhenResolutionArrives() = currentOnly { execution, _ ->
        val adapter = com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter()
        val created = adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "cover", "catalogId" to "kuikly_a2ui_catalog_v1_0.json",
            "components" to listOf(
                mapOf("id" to "root", "component" to "Column", "children" to listOf("cover"),
                    "styles" to mapOf("width" to 416, "height" to 278, "paddingLeft" to 8, "paddingRight" to 8)),
                mapOf("id" to "cover", "component" to "Image", "url" to "cover.png", "variant" to "largeFeature",
                    "styles" to mapOf("positionType" to "absolute", "left" to 0, "right" to 0, "top" to 0, "height" to 278, "margin" to 0)),
            ),
        )))
        created.forEach(execution::consume)
        execution.layout()
        val message = created.single { it.viewName == "KRImageView" }
        val image = assertNotNull(execution.registry.getView(message.tag))
        val before = image.flexNode.layoutFrame.copy()
        assertEquals(416f, before.width)
        assertEquals(278f, before.height)
        for ((width, height) in listOf(1200 to 822, 300 to 600)) {
            execution.fire(message.tag, ImageEvent.LOAD_RESOLUTION, JSONObject().put("imageWidth", width).put("imageHeight", height))
            execution.layout()
            assertTrue(image.flexNode.styleWidth.isNaN())
            assertEquals(278f, image.flexNode.styleHeight)
            assertEquals(before, image.flexNode.layoutFrame)
        }
    }

    @Test
    fun lateResolutionDoesNotOverrideAnUpdatedFixedHeight() = currentOnly { execution, _ ->
        execution.create(1, "Image", props = mapOf("__featureAutoSizeMaxHeightDp" to 400))
        execution.update(1, mapOf("width" to 416, "height" to 278, "__explicitStyleKeys" to setOf("width", "height")))
        execution.fire(1, ImageEvent.LOAD_RESOLUTION, JSONObject().put("imageWidth", 1200).put("imageHeight", 822))
        val image = assertNotNull(execution.registry.getView(1))
        assertEquals(416f, image.flexNode.styleWidth)
        assertEquals(278f, image.flexNode.styleHeight)
    }

    @Test
    fun imageResolutionPreservesEachExplicitAxisAndFitDoesNotResizeTheBox() = currentOnly { execution, _ ->
        execution.create(9, "View", props = mapOf("width" to 200, "alignItems" to "stretch"))
        val cases = listOf(
            Triple(setOf("width", "height"), 120f, 40f),
            Triple(setOf("width"), 120f, 60f),
            Triple(setOf("height"), 80f, 40f),
            Triple(emptySet(), 200f, 100f),
        )
        cases.forEachIndexed { index, (keys, width, height) ->
            val tag = index + 1
            execution.create(tag, "Image", 9, mapOf("src" to "$tag.png", "width" to if ("width" in keys) 120 else 1,
                "height" to if ("height" in keys) 40 else 1, "__explicitStyleKeys" to keys,
                "__featureAutoSizeMaxWidthDp" to 300, "__featureAutoSizeMaxHeightDp" to 400))
            execution.fire(tag, ImageEvent.LOAD_RESOLUTION, JSONObject().put("imageWidth", 600).put("imageHeight", 300))
            execution.layout()
            val image = assertNotNull(execution.registry.getView(tag))
            assertEquals(width, image.flexNode.styleWidth)
            assertEquals(height, image.flexNode.styleHeight)
            val before = image.flexNode.layoutFrame.copy()
            for (fit in listOf("cover", "contain", "stretch", "none", "scale-down")) {
                execution.update(tag, mapOf("resizeMode" to fit))
                execution.layout()
                assertEquals(before, image.flexNode.layoutFrame)
            }
        }
    }

    @Test
    fun imageKeepsResolutionRatioWhenParentConstraintsOrThemeCapsChange() = currentOnly { execution, _ ->
        execution.create(9, "View", props = mapOf("width" to 300, "padding" to 10, "alignItems" to "stretch"))
        execution.create(1, "Image", 9, mapOf("src" to "same.png", "height" to 1, "margin" to 5,
            "__explicitStyleKeys" to emptySet<String>(), "__featureAutoSizeMaxWidthDp" to 200, "__featureAutoSizeMaxHeightDp" to 300))
        execution.fire(1, ImageEvent.LOAD_RESOLUTION, JSONObject().put("imageWidth", 1200).put("imageHeight", 600))
        execution.layout()
        val image = assertNotNull(execution.registry.getView(1))
        assertEquals(200f, image.flexNode.styleWidth)
        assertEquals(100f, image.flexNode.styleHeight)
        execution.update(9, mapOf("width" to 100))
        execution.layout()
        assertEquals(70f, image.flexNode.styleWidth)
        assertEquals(35f, image.flexNode.styleHeight)
        execution.update(1, mapOf("__featureAutoSizeMaxWidthDp" to 40))
        execution.layout()
        assertEquals(40f, image.flexNode.styleWidth)
        assertEquals(20f, image.flexNode.styleHeight)
        val stable = image.flexNode.layoutFrame.copy()
        repeat(3) { execution.layout(); assertEquals(stable, image.flexNode.layoutFrame) }
    }

    @Test
    fun imageUsesConstrainedFixedAxisWithoutOverwritingIt() = currentOnly { execution, _ ->
        execution.create(1, "Image", props = mapOf("src" to "fixed-width.png", "width" to 120, "height" to 1,
            "maxWidth" to 80, "__explicitStyleKeys" to setOf("width", "maxWidth"), "__featureAutoSizeMaxHeightDp" to 400))
        execution.fire(1, ImageEvent.LOAD_RESOLUTION, JSONObject().put("imageWidth", 600).put("imageHeight", 300))
        execution.layout()
        val image = assertNotNull(execution.registry.getView(1))
        assertEquals(120f, image.flexNode.styleWidth)
        assertEquals(80f, image.flexNode.layoutFrame.width)
        assertEquals(40f, image.flexNode.styleHeight)
        execution.update(1, mapOf("width" to null, "maxWidth" to null, "__explicitStyleKeys" to emptySet<String>(),
            "__a2uiResetKeys" to setOf("width", "maxWidth"), "__featureAutoSizeMaxWidthDp" to 150))
        execution.layout()
        assertEquals(150f, image.flexNode.styleWidth)
        assertEquals(75f, image.flexNode.styleHeight)
    }

    @Test
    fun oldImageInstanceCannotResizeAReplacementAndInvalidResolutionKeepsOnlyTheSeed() = currentOnly { execution, _ ->
        val props = mapOf("src" to "one.png", "width" to 1, "height" to 1,
            "__explicitStyleKeys" to emptySet<String>(), "__featureAutoSizeMaxWidthDp" to 180, "__featureAutoSizeMaxHeightDp" to 120)
        execution.create(1, "Image", props = props)
        execution.fire(1, ImageEvent.LOAD_RESOLUTION, JSONObject().put("imageWidth", 0).put("imageHeight", 300))
        val old = assertNotNull(execution.registry.getView(1))
        assertEquals(1f, old.flexNode.styleHeight)
        execution.remove(1)
        execution.create(1, "Image", props = props + ("src" to "two.png"))
        val replacement = assertNotNull(execution.registry.getView(1))
        old.onFireEvent(ImageEvent.LOAD_RESOLUTION, JSONObject().put("imageWidth", 600).put("imageHeight", 300))
        assertEquals(1f, replacement.flexNode.styleHeight)
        execution.fire(1, ImageEvent.LOAD_RESOLUTION, JSONObject().put("imageWidth", 600).put("imageHeight", 300))
        assertEquals(180f, replacement.flexNode.styleWidth)
        assertEquals(90f, replacement.flexNode.styleHeight)
    }

    @Test
    fun listNaturalHeightIsNotCappedByItsWidthAndTracksEmptyContent() = currentOnly { execution, _ ->
        execution.create(1, "List", props = mapOf("width" to 80, "flexDirection" to "column"))
        execution.create(2, "View", 1, mapOf("width" to 60, "height" to 220))
        execution.layout()
        val list = assertNotNull(execution.registry.getView(1)) as com.tencent.kuikly.a2ui.views.A2UIScrollerView
        assertEquals(220f, list.flexNode.styleHeight)
        assertEquals(220f, list.realContainerView().flexNode.layoutFrame.height)
        execution.update(2, mapOf("height" to 310))
        execution.layout()
        assertEquals(310f, list.flexNode.styleHeight)
        execution.remove(2, 1)
        execution.layout()
        assertEquals(0f, list.flexNode.styleHeight)
    }

    @Test
    fun listExplicitViewportSurvivesContentChangesAndCanReturnToNaturalHeight() = currentOnly { execution, _ ->
        execution.create(1, "List", props = mapOf("width" to 80, "height" to 75, "__explicitStyleKeys" to setOf("width", "height")))
        execution.create(2, "View", 1, mapOf("width" to 60, "height" to 180))
        execution.layout()
        val list = assertNotNull(execution.registry.getView(1)) as com.tencent.kuikly.a2ui.views.A2UIScrollerView
        assertEquals(75f, list.flexNode.styleHeight)
        assertEquals(180f, list.realContainerView().flexNode.layoutFrame.height)
        execution.update(2, mapOf("height" to 240))
        execution.layout()
        assertEquals(75f, list.flexNode.styleHeight)
        execution.update(1, mapOf("height" to null, "__a2uiResetKeys" to setOf("height"), "__explicitStyleKeys" to setOf("width")))
        execution.layout()
        assertEquals(240f, list.flexNode.styleHeight)
    }

    @Test
    fun listMinMaxAndParentViewportConstrainOnlyTheViewport() = currentOnly { execution, _ ->
        execution.create(9, "View", props = mapOf("width" to 200, "height" to 100, "alignItems" to "stretch"))
        execution.create(1, "List", 9, mapOf("minHeight" to 30, "maxHeight" to 150))
        execution.create(2, "View", 1, mapOf("width" to 60, "height" to 220))
        execution.layout()
        val list = assertNotNull(execution.registry.getView(1)) as com.tencent.kuikly.a2ui.views.A2UIScrollerView
        assertEquals(100f, list.flexNode.styleHeight)
        assertEquals(220f, list.realContainerView().flexNode.layoutFrame.height)
        execution.update(9, mapOf("height" to 200))
        execution.layout()
        assertEquals(150f, list.flexNode.styleHeight)
        execution.update(2, mapOf("height" to 20))
        execution.layout()
        assertEquals(30f, list.flexNode.styleHeight)
        assertEquals(20f, list.realContainerView().flexNode.layoutFrame.height)
    }

    @Test
    fun listDirectionChangesReleaseOldContentConstraintsAndPreserveTheListInstance() = currentOnly { execution, _ ->
        execution.create(1, "List", props = mapOf("width" to 100, "flexDirection" to "row"))
        execution.create(2, "View", 1, mapOf("width" to 60, "height" to 20))
        execution.create(3, "View", 1, mapOf("width" to 70, "height" to 45))
        execution.layout()
        val list = assertNotNull(execution.registry.getView(1)) as com.tencent.kuikly.a2ui.views.A2UIScrollerView
        val content = list.realContainerView()
        assertEquals(45f, list.flexNode.styleHeight)
        assertEquals(130f, content.flexNode.layoutFrame.width)
        execution.update(1, mapOf("flexDirection" to "column"))
        execution.layout()
        assertTrue(list === execution.registry.getView(1))
        assertTrue(content === list.realContainerView())
        assertEquals(65f, list.flexNode.styleHeight)
        assertEquals(100f, content.flexNode.styleWidth)
        execution.update(1, mapOf("flexDirection" to "row-reverse"))
        execution.layout()
        assertEquals(45f, list.flexNode.styleHeight)
        assertTrue(content.flexNode.styleWidth.isNaN())
        assertEquals(130f, content.flexNode.layoutFrame.width)
        val stable = list.flexNode.layoutFrame.copy()
        repeat(3) { execution.layout(); assertEquals(stable, list.flexNode.layoutFrame) }
    }

    @Test
    fun listAllocatedZeroWeightViewportIsNotReplacedByContentHeight() = currentOnly { execution, _ ->
        execution.create(9, "View", props = mapOf("width" to 100, "height" to 180,
            "flexDirection" to "column", "alignItems" to "stretch", "__a2uiLinear" to true))
        execution.create(1, "List", 9, mapOf("minHeight" to 30, "__a2uiWeight" to 0))
        execution.create(2, "View", 1, mapOf("width" to 60, "height" to 180))
        execution.create(3, "View", 9, mapOf("height" to 44))
        execution.layout()
        val list = assertNotNull(execution.registry.getView(1)) as com.tencent.kuikly.a2ui.views.A2UIScrollerView
        val sibling = assertNotNull(execution.registry.getView(3))
        assertEquals(30f, list.flexNode.layoutFrame.height)
        assertEquals(30f, sibling.flexNode.layoutFrame.y)
        assertEquals(180f, list.realContainerView().flexNode.layoutFrame.height)

        execution.update(2, mapOf("height" to 240))
        execution.layout()
        assertEquals(30f, list.flexNode.layoutFrame.height)
        assertEquals(240f, list.realContainerView().flexNode.layoutFrame.height)

        execution.update(1, mapOf("__a2uiWeight" to 1))
        execution.layout()
        assertEquals(136f, list.flexNode.layoutFrame.height)
        assertEquals(136f, sibling.flexNode.layoutFrame.y)

        execution.update(9, mapOf("height" to null, "__a2uiResetKeys" to setOf("height")))
        execution.update(1, mapOf("__a2uiResetKeys" to setOf("__a2uiWeight")))
        execution.layout()
        assertEquals(240f, list.flexNode.layoutFrame.height)
        assertEquals(240f, sibling.flexNode.layoutFrame.y)
    }

    @Test
    fun removalAndLateLayoutAllowCompositeRecreation() = currentOnly { execution, recorder ->
        execution.create(1, "View", props = mapOf("width" to 300))
        execution.create(2, "Text", 1, mapOf("text" to "queued", "__textAlignPostLayout" to "center"))
        execution.remove(2, 1)
        execution.layout()
        execution.create(3, "View", props = mapOf("__choicePickerParentId" to "choice", "__choiceOptionValue" to "a"))
        execution.installCallbacks("before")
        execution.fire(3, "click")
        execution.remove(3)
        execution.create(3, "View", props = mapOf("__choicePickerParentId" to "choice", "__choiceOptionValue" to "b"))
        execution.installCallbacks("after")
        execution.fire(3, "click")
        assertTrue(recorder.trace.contains("before:choice:3:choice:a"))
        assertEquals(1, recorder.trace.count { it == "after:choice:3:choice:b" })
        execution.create(4, "Modal", props = mapOf("__modalId" to "modal"))
        assertEquals(812f, assertNotNull(execution.registry.getView(4)).flexNode.styleHeight)
        execution.remove(4)
        execution.create(4, "Modal", props = mapOf("__modalId" to "modal"))
        assertEquals(812f, assertNotNull(execution.registry.getView(4)).flexNode.styleHeight)
        execution.layout()
        execution.snapshot(1..4)
    }

    @Test
    fun choiceChipsKeepSelectingAndDeselectingAfterStyleAndThemeUpdates() = currentOnly { execution, _ ->
        val adapter = com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter()
        adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "s", "catalogId" to com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID,
        ))).forEach(execution::consume)
        adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf(
            "surfaceId" to "s", "value" to mapOf("selected" to emptyList<String>()),
        ))).forEach(execution::consume)
        val created = adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
            "surfaceId" to "s", "components" to listOf(
                mapOf("id" to "root", "component" to "Column", "children" to listOf("picker")),
                mapOf("id" to "picker", "component" to "ChoicePicker", "variant" to "mutuallyExclusive",
                    "value" to mapOf("@path" to "/selected"), "options" to listOf(
                        mapOf("label" to "Alpha", "value" to "a"), mapOf("label" to "Beta", "value" to "b"))),
            ),
        )))
        created.forEach(execution::consume)
        val chips = created.filter { adapter.getChoicePickerIdForChipTag(it.tag) == "picker" }
            .associateBy { adapter.getChoiceOptionValueForChipTag(it.tag) }
        assertEquals(2, chips.size)
        val selected = mutableListOf<String>()
        val generic = mutableListOf<Int>()
        execution.installClickCallback { generic.add(it) }
        execution.installChoiceCallback { _, id, value ->
            selected.add(value)
            adapter.updateChoicePickerSelection(id, value).forEach(execution::consume)
            execution.layout()
        }
        val sequence = listOf("a", "b", "b", "a", "a", "b")
        val expected = listOf("[\"a\"]", "[\"b\"]", "[]", "[\"a\"]", "[]", "[\"b\"]")
        sequence.forEachIndexed { step, value ->
            if (step == 2) adapter.setTheme("""{"color":{"choice_selected_bg":"#123456"}}""").forEach(execution::consume)
            execution.fire(assertNotNull(chips[value]).tag, "click")
            assertEquals(sequence.take(step + 1), selected)
            assertTrue(adapter.getDataModelSnapshot().contains("\"selected\":${expected[step]}"))
            assertTrue(generic.isEmpty())
        }
    }

    @Test
    fun clickRoutesConsumeModalEventsAndRespectLatestActionAndTouchState() = currentOnly { execution, recorder ->
        execution.installCallbacks("route")
        val generic = mutableListOf<Int>()
        execution.installClickCallback { generic.add(it) }
        execution.create(1, "View", props = mapOf("touchEnable" to 1, "__modalTriggerId" to "first"))
        repeat(3) {
            execution.fire(1, "click")
            execution.update(1, mapOf("opacity" to 0.9))
        }
        execution.update(1, mapOf("__modalTriggerId" to "second"))
        execution.fire(1, "click")
        execution.update(1, mapOf("__modalClose" to "closed"))
        execution.fire(1, "click")
        execution.update(1, mapOf("__modalAbsorb" to 1))
        execution.fire(1, "click")
        assertEquals(listOf("first", "first", "first", "second", "closed"),
            recorder.trace.filter { it.startsWith("route:modal:") }.map { it.substringAfter("route:modal:") })
        assertTrue(generic.isEmpty())
        execution.update(1, mapOf("__modalAbsorb" to null, "__modalClose" to null, "__modalTriggerId" to null))
        execution.fire(1, "click")
        assertEquals(listOf(1), generic)
        execution.update(1, mapOf("__a2uiHasAction" to false))
        execution.fire(1, "click")
        execution.update(1, mapOf("__a2uiHasAction" to true, "touchEnable" to 0))
        execution.fire(1, "click")
        execution.update(1, mapOf("touchEnable" to true, "__disabled" to true))
        execution.fire(1, "click")
        assertEquals(listOf(1), generic)
        execution.update(1, mapOf("__disabled" to false))
        execution.fire(1, "click")
        assertEquals(listOf(1, 1), generic)
        execution.update(1, mapOf("__tabsParentId" to "tabs", "__tabIndex" to 1, "__disabled" to true))
        execution.fire(1, "click")
        assertTrue(recorder.trace.none { it.startsWith("route:tab:") })
        execution.update(1, mapOf("__disabled" to false))
        execution.fire(1, "click")
        assertEquals(1, recorder.trace.count { it == "route:tab:tabs:1" })
        execution.update(1, mapOf("__tabsParentId" to null, "__tabIndex" to null))
        execution.fire(1, "click")
        assertEquals(listOf(1, 1, 1), generic)
        val ref = recorder.ref(assertNotNull(execution.registry.getView(1)).nativeRef)
        assertEquals(1, recorder.trace.count { it.startsWith("native:") && it.contains("|$ref|click|") })
        execution.create(2, "View", props = mapOf("touchEnable" to 1, "__disabled" to true,
            "__tabsParentId" to "initiallyDisabled", "__tabIndex" to 0))
        execution.fire(2, "click")
        assertTrue(recorder.trace.none { it == "route:tab:initiallyDisabled:0" })
        execution.update(2, mapOf("__disabled" to false))
        execution.fire(2, "click")
        execution.update(2, mapOf("opacity" to 0.9))
        execution.fire(2, "click")
        assertEquals(2, recorder.trace.count { it == "route:tab:initiallyDisabled:0" })
        val enabledRef = recorder.ref(assertNotNull(execution.registry.getView(2)).nativeRef)
        assertEquals(1, recorder.trace.count { it.startsWith("native:") && it.contains("|$enabledRef|click|") })
    }

    @Test
    fun zIndexRemainsNumericAcrossCreationAndUpdates() = currentOnly { execution, recorder ->
        execution.create(1, "View", props = mapOf("zIndex" to 0))
        execution.layout()
        for (value in listOf<Any>(1, "2", -1, 3.0)) {
            execution.update(1, mapOf("zIndex" to value))
            execution.layout()
        }
        val values = recorder.viewProps.filter { it.second == "zIndex" }.map { it.third }
        assertTrue(values.isNotEmpty())
        assertTrue(values.all { it is Number }, "Native zIndex must be numeric: $values")
        assertEquals(listOf(0, 1, 2, -1, 3), values.map { (it as Number).toInt() })
    }

    @Test
    fun modalReopensAfterThemeUpdatesAndClosesThroughEachDedicatedRoute() = currentOnly { execution, recorder ->
        val adapter = com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter()
        adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "s", "catalogId" to com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID,
        ))).forEach(execution::consume)
        val created = adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
            "surfaceId" to "s", "components" to listOf(
                mapOf("id" to "root", "component" to "Column", "children" to listOf("modal")),
                mapOf("id" to "modal", "component" to "Modal", "trigger" to "trigger", "content" to "body"),
                mapOf("id" to "trigger", "component" to "Column", "children" to listOf("label")),
                mapOf("id" to "label", "component" to "Text", "text" to "Open"),
                mapOf("id" to "body", "component" to "Text", "text" to "Body"),
            ),
        )))
        created.forEach(execution::consume)
        val trigger = created.single { adapter.getModalIdForTriggerTag(it.tag) == "modal" }
        var opened = emptyList<A2UIMessage>()
        var opens = 0
        var closes = 0
        val generic = mutableListOf<Int>()
        val stale = mutableListOf<DeclarativeBaseView<*, *>>()
        execution.installClickCallback { generic.add(it) }
        execution.installModalCallbacks({ id ->
            opens++
            opened = adapter.openModal(id)
            opened.forEach(execution::consume)
            execution.layout()
        }, { id ->
            closes++
            adapter.closeModal(id).forEach(execution::consume)
            execution.layout()
        })
        repeat(3) { round ->
            execution.update(trigger.tag, mapOf("opacity" to 0.9))
            execution.fire(trigger.tag, "click")
            assertEquals(round + 1, opens)
            val window = opened.single { it.props?.get("__modalId") == "modal" }
            val dialog = opened.single { it.props?.get("__modalAbsorb") == 1 }
            val backdrop = opened.single { it.props?.get("__modalClose") == "modal" && it.parentTag == window.tag }
            val close = opened.single { it.props?.get("__modalClose") == "modal" && it.parentTag == dialog.tag }
            val closeButton = opened.single { it.parentTag == close.tag && it.props?.get("zIndex") == 1 }
            val zIndices = recorder.viewProps.filter { it.second == "zIndex" }.associate { it.first to it.third }
            for ((message, expected) in listOf(backdrop to 0, dialog to 1, closeButton to 1)) {
                val view = assertNotNull(execution.registry.getView(message.tag))
                val value = zIndices[view.nativeRef]
                assertTrue(value is Number, "Modal zIndex must reach native as Number, tag=${message.tag}, value=$value")
                assertEquals(expected, value.toInt())
            }
            adapter.setTheme("""{"color":{"modal_backdrop_bg":"#${if (round == 1) "222222" else "111111"}"}}""")
                .forEach(execution::consume)
            listOf(dialog, backdrop, close).forEach { execution.update(it.tag, mapOf("opacity" to 0.8)) }
            stale.forEach { it.onFireEvent("click", JSONObject()) }
            execution.fire(dialog.tag, "click")
            assertEquals(round, closes)
            stale.add(assertNotNull(execution.registry.getView(close.tag)))
            when (round) {
                0 -> execution.fire(close.tag, "click")
                1 -> execution.fire(backdrop.tag, "click")
                else -> execution.fire(window.tag, "onWillDismiss")
            }
            assertEquals(round + 1, closes)
            assertEquals(null, execution.registry.getView(window.tag))
            assertTrue(generic.isEmpty())
        }
    }

    @Test
    fun choiceFilterUsesLatestIdAndRejectsRemovedAndDestroyedInstances() = currentOnly { execution, _ ->
        val filters = mutableListOf<Pair<String, String>>()
        execution.installFilterCallback { id, text -> filters.add(id to text) }
        execution.create(1, "TextField", props = mapOf("__choicePickerFilterId" to "first"))
        execution.fire(1, InputEvent.TEXT_DID_CHANGE, JSONObject().put("text", "a"))
        execution.update(1, mapOf("__choicePickerFilterId" to "second"))
        execution.fire(1, InputEvent.TEXT_DID_CHANGE, JSONObject().put("text", "b"))
        execution.update(1, mapOf("__choicePickerFilterId" to null))
        execution.fire(1, InputEvent.TEXT_DID_CHANGE, JSONObject().put("text", "ignored"))
        val stale = assertNotNull(execution.registry.getView(1))
        execution.remove(1)
        execution.create(1, "TextField", props = mapOf("__choicePickerFilterId" to "third"))
        stale.onFireEvent(InputEvent.TEXT_DID_CHANGE, JSONObject().put("text", "stale"))
        execution.fire(1, InputEvent.TEXT_DID_CHANGE, JSONObject().put("text", "c"))
        assertEquals(listOf("first" to "a", "second" to "b", "third" to "c"), filters)
        execution.destroy()
        execution.installFilterCallback { id, text -> filters.add(id to text) }
        execution.fire(1, InputEvent.TEXT_DID_CHANGE, JSONObject().put("text", "destroyed"))
        assertEquals(3, filters.size)
    }

    @Test
    fun deletingOnlyAParentInvalidatesDescendantClicksAndPendingSliderUpdates() = currentOnly { execution, recorder ->
        execution.installCallbacks("tree")
        execution.create(1, "List", props = mapOf("height" to 200))
        execution.create(2, "View", 1, mapOf("__tabsParentId" to "tabs", "__tabIndex" to 0))
        execution.create(3, "Slider", 1, mapOf("min" to 0, "max" to 20, "value" to 4, "__sliderBindingPath" to "range"))
        val stale = assertNotNull(execution.registry.getView(2))
        val slider = (execution.registry.getView(3) as A2UISliderView).getViewEvent()
        slider.beginDragSliderHandlerFn?.invoke(PanGestureParams(0f, 0f, "start", 0f, 0f))
        slider.progressDidChangedHandlerFn?.invoke(0.8f)
        val pending = recorder.sliderCallbacks.last()
        execution.remove(1)
        assertEquals(null, execution.registry.getView(2))
        assertEquals(null, execution.registry.getView(3))
        assertEquals(null, execution.registry.getTagByNativeRef(stale.nativeRef))
        execution.remove(2, 1)
        execution.create(2, "View", props = mapOf("__tabsParentId" to "new", "__tabIndex" to 1))
        stale.onFireEvent("click", JSONObject())
        BridgeManager.callKotlinMethod(KotlinMethod.FIRE_CALLBACK, pending.first, pending.second)
        slider.endDragSliderHandlerFn?.invoke(PanGestureParams(0f, 0f, "end", 0f, 0f))
        execution.fire(2, "click")
        assertEquals(listOf("tree:tab:new:1"), recorder.trace.filter { it.startsWith("tree:tab:") })
        assertTrue(recorder.trace.none { it.startsWith("tree:slider:") })
        val current = assertNotNull(execution.registry.getView(2))
        execution.destroy()
        execution.installCallbacks("late")
        current.onFireEvent("click", JSONObject())
        execution.update(2, mapOf("__tabIndex" to 2))
        current.onFireEvent("click", JSONObject())
        assertTrue(recorder.trace.none { it.startsWith("late:tab:") })
    }

    @Test
    fun modalDismissUsesLatestIdAndIgnoresClearedAndRecreatedViews() = currentOnly { execution, recorder ->
        execution.installCallbacks("dismiss")
        execution.create(1, "Modal", props = mapOf("__modalId" to "first", "width" to 100, "height" to 200))
        execution.update(1, mapOf("opacity" to 0.9))
        execution.update(1, mapOf("width" to 120, "height" to 220))
        val window = assertNotNull(execution.registry.getView(1))
        assertEquals(375f, window.flexNode.styleWidth)
        assertEquals(812f, window.flexNode.styleHeight)
        execution.fire(1, "onWillDismiss")
        execution.update(1, mapOf("__modalId" to "second"))
        execution.fire(1, "onWillDismiss")
        execution.update(1, mapOf("__modalId" to null))
        execution.fire(1, "onWillDismiss")
        val stale = assertNotNull(execution.registry.getView(1))
        execution.remove(1)
        execution.create(1, "Modal", props = mapOf("__modalId" to "third"))
        stale.onFireEvent("onWillDismiss", JSONObject())
        execution.fire(1, "onWillDismiss")
        assertEquals(listOf("dismiss:modal:first", "dismiss:modal:second", "dismiss:modal:third"),
            recorder.trace.filter { it.startsWith("dismiss:modal:") }, recorder.trace.joinToString("\n"))
        execution.destroy()
        execution.installCallbacks("late")
        execution.fire(1, "onWillDismiss")
        assertTrue(recorder.trace.none { it.startsWith("late:modal:") })
    }

    @Test
    fun parsedGoldenStreamRetainsWholeAndChunkedCoreExecutionTrace() {
        val case = A2UIGoldenCorpus.cases.single {
            it.protocolVersion == "1.0" && it.sourcePath == "a2ui_components/audioplayer/1_audioplayer_literal_url.json"
        }
        fun run(legacy: Boolean, embedded: Boolean, chunkSize: Int) = replay(legacy, embedded) { execution, _ ->
            val parser = A2UIStreamParser()
            val tags = linkedSetOf<Int>()
            val errors = mutableListOf<String>()
            parser.setListener(object : A2UIStreamParser.A2UIStreamListener {
                override fun onMessageParsed(message: A2UIMessage) {
                    if (message.type == A2UIMessageType.CREATE_COMPONENT) tags.add(message.tag)
                    execution.consume(message)
                }
                override fun onError(error: A2UIParseError) { errors.add(error.message) }
                override fun onStreamEnd() = Unit
            })
            if (chunkSize == Int.MAX_VALUE) parser.feed(case.stream)
            else case.stream.chunked(chunkSize).forEach(parser::feed)
            parser.finish()
            assertEquals(emptyList(), errors)
            assertTrue(tags.isNotEmpty())
            execution.snapshot(tags)
        }
        for (embedded in listOf(false, true)) {
            val legacyWhole = run(true, embedded, Int.MAX_VALUE)
            val currentWhole = run(false, embedded, Int.MAX_VALUE)
            assertEquals(legacyWhole, run(true, embedded, 17), "Legacy whole/chunk trace, external root=$embedded")
            assertEquals(currentWhole, run(false, embedded, 17), "Current whole/chunk trace, external root=$embedded")
            assertTrue(currentWhole.none { it.startsWith("native:${NativeMethod.SET_VIEW_PROP}:") &&
                it.contains("|a2uiMediaDescription|") }, "Native audio must not receive Web-only description properties")
            assertEquals(1, currentWhole.count { it.startsWith("native:${NativeMethod.SET_SHADOW_PROP}:") &&
                it.contains("|text|Sample audio track|") }, "Native audio keeps the visible description text")
            assertEquals(legacyWhole, currentWhole, "Unchanged audio operations, case=${case.sourcePath}, external root=$embedded")
        }
    }

    @Test
    fun sliderBindingsPreserveStoredRangeAndSnapOnLatestCallback() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, recorder ->
                val adapter = com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter()
                adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
                    "surfaceId" to "slider-range", "catalogId" to com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID,
                    "dataModel" to mapOf("range" to 13),
                )))
                execution.create(1, "Slider", props = mapOf("width" to 200, "height" to 40, "min" to 10, "max" to 20, "steps" to 5, "value" to 13, "__sliderBindingPath" to "range"))
                execution.installSliderCallback { tag, key, value ->
                    assertEquals(1, tag)
                    assertEquals("range", key)
                    recorder.trace.add("late:slider:$tag:$key:$value")
                    adapter.updateDataModelValue(key, value).forEach(execution::consume)
                    execution.update(tag, mapOf("value" to value))
                }
                execution.update(1, mapOf("max" to 30))
                val view = execution.registry.getView(1) as A2UISliderView
                assertEquals(10f, view.getProtocolMin())
                assertEquals(30f, view.getProtocolMax())
                assertEquals(5, view.getProtocolSteps())
                assertEquals(0.2f, view.getCurrentProgress())
                view.getViewEvent().progressDidChangedHandlerFn?.invoke(0.31f)
                assertEquals(listOf("late:slider:1:range:18.0"), recorder.trace.filter { it.startsWith("late:slider:") })
                assertEquals(18.0, JSONObject(adapter.getDataModelSnapshot()).optDouble("range"))
                assertEquals(0.4f, view.getCurrentProgress())
                execution.layout()
                repeat(4) {
                    val frames = recorder.frameCallbacks.toList()
                    recorder.frameCallbacks.clear()
                    frames.forEach { BridgeManager.callKotlinMethod(KotlinMethod.FIRE_CALLBACK, it.first, it.second) }
                }
                fun findSlider(node: DeclarativeBaseView<*, *>): com.tencent.kuikly.core.views.SliderView? =
                    if (node is com.tencent.kuikly.core.views.SliderView) node
                    else (node as? ViewContainer<*, *>)?.getSubviews()?.firstNotNullOfOrNull(::findSlider)
                val thumb = assertNotNull(findSlider(view))
                assertEquals(0.4f, thumb.getCurrentProgress())
                assertEquals(18f, view.getProtocolMin() + thumb.getCurrentProgress() *
                    (view.getProtocolMax() - view.getProtocolMin()))
                assertEquals(listOf("late:slider:1:range:18.0"), recorder.trace.filter { it.startsWith("late:slider:") })
            }
        }
    }

    @Test
    fun partialSliderRangeAndStepUpdatesKeepBindingThroughDragEndAndRealLayout() {
        data class Case(val update: Map<String, Any?>, val min: Float, val max: Float,
            val steps: Int?, val value: Float, val progress: Float)
        val cases = listOf(
            Case(mapOf("max" to 30), 10f, 30f, 5, 18f, 0.4f),
            Case(mapOf("min" to 0), 0f, 20f, 5, 8f, 0.4f),
            Case(mapOf("steps" to null), 10f, 20f, null, 13.1f, 0.31000003f),
        )
        for (embedded in listOf(false, true)) for (case in cases) {
            replay(false, embedded) { execution, recorder ->
                val adapter = com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter()
                adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
                    "surfaceId" to "partial-slider", "catalogId" to com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID,
                    "dataModel" to mapOf("range" to 15),
                )))
                val writes = mutableListOf<Pair<String, Float>>()
                execution.create(1, "Slider", props = mapOf("width" to 200, "height" to 40,
                    "min" to 10, "max" to 20, "steps" to 5, "value" to 15, "__sliderBindingPath" to "range"))
                execution.installSliderCallback { tag, path, value ->
                    assertEquals(1, tag)
                    writes.add(path to value)
                    adapter.updateDataModelValue(path, value).forEach(execution::consume)
                    execution.update(tag, mapOf("value" to value))
                }
                execution.update(1, case.update)
                val view = execution.registry.getView(1) as A2UISliderView
                assertEquals(case.min, view.getProtocolMin())
                assertEquals(case.max, view.getProtocolMax())
                assertEquals(case.steps, view.getProtocolSteps())
                fun layoutFrames() {
                    execution.layout()
                    repeat(4) {
                        val frames = recorder.frameCallbacks.toList()
                        recorder.frameCallbacks.clear()
                        frames.forEach { BridgeManager.callKotlinMethod(KotlinMethod.FIRE_CALLBACK, it.first, it.second) }
                    }
                }
                layoutFrames()
                assertTrue(writes.isEmpty())
                val event = view.getViewEvent()
                event.beginDragSliderHandlerFn?.invoke(PanGestureParams(0f, 0f, "start", 0f, 0f))
                event.progressDidChangedHandlerFn?.invoke(0.31f)
                assertTrue(writes.isEmpty())
                val pending = recorder.sliderCallbacks.last()
                event.endDragSliderHandlerFn?.invoke(PanGestureParams(0f, 0f, "end", 0f, 0f))
                assertEquals(listOf("range" to case.value), writes)
                assertEquals(case.value, JSONObject(adapter.getDataModelSnapshot()).optDouble("range").toFloat())
                assertEquals(case.progress, view.getCurrentProgress())
                layoutFrames()
                fun findSlider(node: DeclarativeBaseView<*, *>): com.tencent.kuikly.core.views.SliderView? =
                    if (node is com.tencent.kuikly.core.views.SliderView) node
                    else (node as? ViewContainer<*, *>)?.getSubviews()?.firstNotNullOfOrNull(::findSlider)
                val inner = assertNotNull(findSlider(view))
                assertEquals(200f, view.flexNode.layoutFrame.width)
                assertEquals(40f, view.flexNode.layoutFrame.height)
                assertEquals(200f, inner.flexNode.layoutFrame.width)
                assertEquals(40f, inner.flexNode.layoutFrame.height)
                assertEquals(case.progress, inner.getCurrentProgress())
                assertTrue(recorder.trace.any { it.startsWith("native:${NativeMethod.SET_RENDER_VIEW_FRAME}:") &&
                    it.contains("|${recorder.ref(inner.nativeRef)}|") })
                BridgeManager.callKotlinMethod(KotlinMethod.FIRE_CALLBACK, pending.first, pending.second)
                assertEquals(listOf("range" to case.value), writes)
            }
        }
    }

    @Test
    fun sliderDragCoalescesUpdatesOnTheOwningPagerAndFlushesTheTail() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, recorder ->
                execution.create(1, "Slider", props = mapOf("width" to 200, "height" to 40,
                    "min" to 10, "max" to 20, "steps" to 5, "value" to 10, "__sliderBindingPath" to "range"))
                execution.installCallbacks("drag")
                val event = (execution.registry.getView(1) as A2UISliderView).getViewEvent()
                event.beginDragSliderHandlerFn?.invoke(PanGestureParams(0f, 0f, "start", 0f, 0f))
                val before = recorder.sliderCallbacks.size
                repeat(50) { event.progressDidChangedHandlerFn?.invoke(it / 100f) }
                assertEquals(before + 1, recorder.sliderCallbacks.size)
                assertTrue(recorder.trace.none { it.startsWith("drag:slider:") })
                val frame = recorder.sliderCallbacks.last()
                assertEquals("applier-replay", frame.first)
                BridgeManager.callKotlinMethod(KotlinMethod.FIRE_CALLBACK, frame.first, frame.second)
                assertEquals(listOf("drag:slider:1:range:14.0"), recorder.trace.filter { it.startsWith("drag:slider:") })
                event.progressDidChangedHandlerFn?.invoke(0.91f)
                val tail = recorder.sliderCallbacks.last()
                event.endDragSliderHandlerFn?.invoke(PanGestureParams(0f, 0f, "end", 0f, 0f))
                assertEquals(listOf("drag:slider:1:range:14.0", "drag:slider:1:range:20.0"),
                    recorder.trace.filter { it.startsWith("drag:slider:") })
                BridgeManager.callKotlinMethod(KotlinMethod.FIRE_CALLBACK, tail.first, tail.second)
                assertEquals(2, recorder.trace.count { it.startsWith("drag:slider:") })
            }
        }
    }

    @Test
    fun sliderPendingDragDoesNotOverwriteExternalUpdatesOrOutliveItsBinding() {
        for (embedded in listOf(false, true)) {
            for (change in listOf("value", "path", "remove", "destroy")) {
                replay(false, embedded) { execution, recorder ->
                    execution.create(1, "Slider", props = mapOf("width" to 200, "height" to 40,
                        "min" to 0, "max" to 20, "value" to 4, "__sliderBindingPath" to "range"))
                    execution.installCallbacks("drag")
                    val view = execution.registry.getView(1) as A2UISliderView
                    val event = view.getViewEvent()
                    event.beginDragSliderHandlerFn?.invoke(PanGestureParams(0f, 0f, "start", 0f, 0f))
                    event.progressDidChangedHandlerFn?.invoke(0.8f)
                    val pending = recorder.sliderCallbacks.last()
                    when (change) {
                        "value" -> execution.update(1, mapOf("value" to 6))
                        "path" -> execution.update(1, mapOf("__sliderBindingPath" to "other"))
                        "remove" -> execution.remove(1)
                        "destroy" -> execution.destroy()
                    }
                    BridgeManager.callKotlinMethod(KotlinMethod.FIRE_CALLBACK, pending.first, pending.second)
                    event.endDragSliderHandlerFn?.invoke(PanGestureParams(0f, 0f, "end", 0f, 0f))
                    assertTrue(recorder.trace.none { it.startsWith("drag:slider:") }, "Stale write after $change, embedded=$embedded")
                    if (change == "value") assertEquals(0.3f, view.getCurrentProgress())
                }
            }
        }
    }

    @Test
    fun programmaticSliderProgressDoesNotEchoBackIntoTheModel() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, recorder ->
                execution.create(1, "Slider", props = mapOf("width" to 200, "height" to 40,
                    "min" to 0, "max" to 20, "value" to 4, "__sliderBindingPath" to "range"))
                execution.installCallbacks("model")
                val view = execution.registry.getView(1) as A2UISliderView
                fun runFrames() {
                    repeat(4) {
                        val frames = recorder.frameCallbacks.toList()
                        recorder.frameCallbacks.clear()
                        frames.forEach { BridgeManager.callKotlinMethod(KotlinMethod.FIRE_CALLBACK, it.first, it.second) }
                    }
                }
                execution.layout()
                runFrames()
                fun findSlider(node: DeclarativeBaseView<*, *>): com.tencent.kuikly.core.views.SliderView? =
                    if (node is com.tencent.kuikly.core.views.SliderView) node
                    else (node as? ViewContainer<*, *>)?.getSubviews()?.firstNotNullOfOrNull(::findSlider)
                val slider = assertNotNull(findSlider(view))
                execution.update(1, mapOf("value" to 16))
                execution.layout()
                runFrames()
                assertEquals(0.8f, slider.getCurrentProgress())
                assertTrue(recorder.trace.none { it.startsWith("model:slider:") })
            }
        }
    }

    @Test
    fun chartLegendPaddingRestoresFromZeroWithoutReplacingChart() {
        replay(false, false) { execution, _ ->
            val resolver = A2UIThemeResolver()
            resolver.patch("""{"shape":{"chart_legend_padding":0}}""")
            execution.create(1, com.tencent.kuikly.a2ui.extensions.chart.A2UIChartExtension.VIEW_NAME,
                props = mapOf("width" to 320, "height" to 240, "type" to "pie", "__theme" to resolver,
                    "options" to mapOf("animation" to mapOf("enabled" to false)),
                    "chartData" to listOf(mapOf("label" to "A", "value" to 10))))
            val container = execution.registry.getView(1) as com.tencent.kuikly.a2ui.extensions.chart.A2UIChartView
            val chart = container.getSubviews().single()
            fun findLegend(view: DeclarativeBaseView<*, *>): ViewContainer<*, *>? {
                if (view !is ViewContainer<*, *>) return null
                if (view.flexNode.flexDirection == FlexDirection.ROW && view.flexNode.flexWrap == FlexWrap.WRAP) return view
                return view.getSubviews().firstNotNullOfOrNull(::findLegend)
            }
            val legend = assertNotNull(findLegend(chart))
            assertEquals(0f, legend.flexNode.getPadding(StyleSpace.Type.TOP))
            resolver.patch("""{"shape":{"chart_legend_padding":8}}""")
            execution.update(1, mapOf("__themeRevision" to resolver.revision))
            assertTrue(chart === container.getSubviews().single())
            assertTrue(legend === findLegend(chart))
            assertEquals(8f, legend.flexNode.getPadding(StyleSpace.Type.TOP))
            assertEquals(8f, legend.flexNode.getPadding(StyleSpace.Type.LEFT))
        }
    }

    @Test
    fun builtinChartMountsUpdatesSwitchesAndDestroysWithRealCore() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, _ ->
                val data = listOf(mapOf("label" to "A", "value" to 10))
                execution.create(1, com.tencent.kuikly.a2ui.extensions.chart.A2UIChartExtension.VIEW_NAME,
                    props = mapOf("width" to 320, "height" to 240, "type" to "pie", "title" to "Initial", "chartData" to data))
                val container = execution.registry.getView(1) as com.tencent.kuikly.a2ui.extensions.chart.A2UIChartView
                val pie = container.getSubviews().single() as com.tencent.kuiklybase.chart.pie.PieChartView
                assertEquals("Initial", pie.getViewAttr().title)
                var clicks = 0
                execution.installClickCallback { tag -> assertEquals(1, tag); clicks++ }
                execution.update(1, mapOf("touchEnable" to 1))
                pie.getViewEvent().onSliceClick?.invoke(com.tencent.kuiklybase.chart.model.ChartSlice("A", 10f, 0xFF5470C6L), 0)
                assertEquals(1, clicks)
                execution.update(1, mapOf("touchEnable" to 0))
                pie.getViewEvent().onSliceClick?.invoke(com.tencent.kuiklybase.chart.model.ChartSlice("A", 10f, 0xFF5470C6L), 0)
                assertEquals(1, clicks)
                execution.update(1, mapOf("chartData" to listOf(mapOf("label" to "B", "value" to 20)), "title" to "Updated"))
                assertTrue(pie === container.getSubviews().single())
                assertEquals("Updated", pie.getViewAttr().title)
                execution.update(1, mapOf("chartData" to null))
                assertTrue(container.getSubviews().isEmpty(), "Default animated chart must unmount on empty data")
                val series = listOf(mapOf("name" to "S", "points" to listOf(mapOf("x" to 0, "y" to 1))))
                for (type in listOf("line", "area", "bar", "scatter", "doughnut")) {
                    execution.update(1, mapOf("type" to type, "chartData" to if (type == "doughnut") data else series))
                    assertEquals(1, container.getSubviews().size)
                    execution.layout()
                }
                val dimensions = listOf(mapOf("label" to "A", "maxValue" to 100), mapOf("label" to "B", "maxValue" to 80), mapOf("label" to "C", "maxValue" to 60))
                val radarData = mapOf("dimensions" to dimensions, "series" to listOf(mapOf("name" to "S", "values" to listOf(80, 60, 40))))
                execution.update(1, mapOf("type" to "radar", "chartData" to radarData, "touchEnable" to 1))
                val radar = container.getSubviews().single() as com.tencent.kuiklybase.chart.radar.RadarChartView
                assertEquals(3, radar.getViewAttr().dimensions.size)
                assertEquals(listOf("A", "B", "C"), radar.getViewAttr().dimensions.map { it.label })
                radar.getViewEvent().onRadarClick?.invoke(0, 0, "A")
                assertEquals(2, clicks)
                execution.update(1, mapOf("touchEnable" to 0))
                radar.getViewEvent().onRadarClick?.invoke(0, 0, "A")
                assertEquals(2, clicks)
                radar.selection = com.tencent.kuiklybase.chart.model.ChartSelection.Radar(0, 0)
                val nextData = mapOf("dimensions" to dimensions + mapOf("label" to "D", "maxValue" to 50),
                    "series" to listOf(mapOf("name" to "S", "values" to listOf(70, 50, 30, 20))))
                execution.update(1, mapOf("chartData" to nextData, "title" to "Radar updated"))
                assertTrue(radar === container.getSubviews().single())
                assertEquals(4, radar.getViewAttr().dimensions.size)
                assertEquals("Radar updated", radar.getViewAttr().title)
                assertEquals(null, radar.selection)
                execution.layout()
                execution.update(1, mapOf("chartData" to null))
                assertTrue(container.getSubviews().isEmpty(), "Default animated radar must unmount on empty data")
                execution.update(1, mapOf("chartData" to radarData, "options" to mapOf("showLegend" to false)))
                val rebuilt = container.getSubviews().single() as com.tencent.kuiklybase.chart.radar.RadarChartView
                assertTrue(radar !== rebuilt)
                assertEquals(false, rebuilt.getViewAttr().legend.show)
                assertEquals(3, rebuilt.getViewAttr().dimensions.size)
                execution.layout()
                execution.remove(1)
                assertEquals(null, execution.registry.getView(1))
            }
        }
    }

    @Test
    fun builtinChartAnimationIsConfiguredBeforeMountAndWaitsForData() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, _ ->
                val slices = listOf(mapOf("label" to "A", "value" to 10))
                val series = listOf(mapOf("name" to "S", "points" to listOf(mapOf("x" to 0, "y" to 10))))
                val radar = mapOf("dimensions" to listOf(mapOf("label" to "A", "maxValue" to 100), mapOf("label" to "B", "maxValue" to 100), mapOf("label" to "C", "maxValue" to 100)),
                    "series" to listOf(mapOf("name" to "S", "values" to listOf(10, 20, 30))))
                val options = mapOf("animation" to mapOf("enabled" to true, "durationMs" to 400, "animateDataChange" to true))
                for ((index, type) in com.tencent.kuikly.a2ui.extensions.chart.A2UIChartData.types.withIndex()) {
                    val tag = index + 1
                    val data: Any = when (type) { "pie", "doughnut" -> slices; "radar" -> radar; else -> series }
                    execution.create(tag, com.tencent.kuikly.a2ui.extensions.chart.A2UIChartExtension.VIEW_NAME,
                        props = mapOf("width" to 320, "height" to 240, "type" to type, "chartData" to null, "options" to options))
                    val container = execution.registry.getView(tag) as com.tencent.kuikly.a2ui.extensions.chart.A2UIChartView
                    assertTrue(container.getSubviews().isEmpty())
                    execution.update(tag, mapOf("chartData" to data))
                    val child = container.getSubviews().single()
                    val config = when (child) {
                        is com.tencent.kuiklybase.chart.core.cartesian.CartesianChartView<*> -> child.getViewAttr().animation
                        is com.tencent.kuiklybase.chart.pie.PieChartView -> child.getViewAttr().animation
                        is com.tencent.kuiklybase.chart.radar.RadarChartView -> child.getViewAttr().animation
                        else -> error("Unexpected chart")
                    }
                    assertTrue(config.enabled)
                    assertTrue(config.animateDataChange)
                    assertEquals(400, config.durationMs)
                    assertEquals(when (type) {
                        "pie", "doughnut" -> com.tencent.kuiklybase.chart.core.animation.ChartAnimationMode.RADIAL_SWEEP
                        "radar" -> com.tencent.kuiklybase.chart.core.animation.ChartAnimationMode.RADAR_GROW
                        else -> com.tencent.kuiklybase.chart.core.animation.ChartAnimationMode.Y_GROW
                    }, config.mode)
                    execution.update(tag, mapOf("chartData" to data, "title" to "Same data"))
                    assertTrue(child === container.getSubviews().single())
                    execution.layout()
                    execution.update(tag, mapOf("chartData" to null))
                    assertTrue(container.getSubviews().isEmpty())
                    execution.update(tag, mapOf("chartData" to data))
                    assertTrue(child !== container.getSubviews().single())
                    execution.update(tag, mapOf("options" to null))
                    val defaultChild = container.getSubviews().single()
                    val defaultConfig = when (defaultChild) {
                        is com.tencent.kuiklybase.chart.core.cartesian.CartesianChartView<*> -> defaultChild.getViewAttr().animation
                        is com.tencent.kuiklybase.chart.pie.PieChartView -> defaultChild.getViewAttr().animation
                        is com.tencent.kuiklybase.chart.radar.RadarChartView -> defaultChild.getViewAttr().animation
                        else -> error("Unexpected chart")
                    }
                    assertTrue(defaultConfig.enabled)
                    assertTrue(defaultConfig.animateDataChange)
                    assertEquals(800, defaultConfig.durationMs)
                    execution.update(tag, mapOf("chartData" to null))
                    assertTrue(container.getSubviews().isEmpty())
                    execution.update(tag, mapOf("chartData" to data, "options" to mapOf("animation" to mapOf("enabled" to false))))
                    val staticChild = container.getSubviews().single()
                    execution.update(tag, mapOf("chartData" to null))
                    assertTrue(staticChild === container.getSubviews().single())
                    execution.remove(tag)
                }
            }
        }
    }

    @Test
    fun builtinChartAnimationFrameTimersReplayOnceAndStopOnClear() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, recorder ->
                val data = listOf(mapOf("label" to "A", "value" to 10))
                execution.create(1, com.tencent.kuikly.a2ui.extensions.chart.A2UIChartExtension.VIEW_NAME,
                    props = mapOf("width" to 320, "height" to 240, "type" to "pie", "chartData" to data))
                execution.layout()
                assertTrue(recorder.frameCallbacks.isNotEmpty(), "Default animation must schedule real frame callbacks")
                val defaultCount = recorder.frameCallbacks.size
                execution.update(1, mapOf("chartData" to data))
                execution.layout()
                assertEquals(defaultCount, recorder.frameCallbacks.size, "Repeated default data must not replay")
                execution.update(1, mapOf("chartData" to listOf(mapOf("label" to "A", "value" to 20))))
                execution.layout()
                assertEquals(defaultCount + 1, recorder.frameCallbacks.size, "Data changes must replay by default")
                execution.update(1, mapOf("chartData" to data, "options" to mapOf("animation" to mapOf("durationMs" to 10000))))
                execution.layout()
                assertTrue(recorder.frameCallbacks.isNotEmpty(), "Animated canvas must schedule real frame callbacks")
                val initialCount = recorder.frameCallbacks.size
                execution.update(1, mapOf("chartData" to data))
                execution.layout()
                assertEquals(initialCount, recorder.frameCallbacks.size)
                val nextData = listOf(mapOf("label" to "A", "value" to 30))
                execution.update(1, mapOf("chartData" to nextData))
                execution.layout()
                assertEquals(initialCount + 1, recorder.frameCallbacks.size)
                val (pagerId, callback) = recorder.frameCallbacks.last()
                com.tencent.kuikly.core.global.GlobalFunctions.invokeFunction(pagerId, callback)
                assertEquals(initialCount + 2, recorder.frameCallbacks.size)
                val pending = recorder.frameCallbacks.toList()
                execution.update(1, mapOf("chartData" to null))
                val stoppedCount = recorder.frameCallbacks.size
                pending.forEach { (pager, ref) -> com.tencent.kuikly.core.global.GlobalFunctions.invokeFunction(pager, ref) }
                assertEquals(stoppedCount, recorder.frameCallbacks.size)
                execution.update(1, mapOf("chartData" to data))
                execution.layout()
                assertTrue(recorder.frameCallbacks.size > stoppedCount)
                execution.update(1, mapOf("options" to mapOf("animation" to mapOf("enabled" to true, "durationMs" to 10000, "animateDataChange" to false))))
                execution.layout()
                val entranceOnlyCount = recorder.frameCallbacks.size
                execution.update(1, mapOf("chartData" to nextData))
                execution.layout()
                assertEquals(entranceOnlyCount, recorder.frameCallbacks.size)
                val restored = recorder.frameCallbacks.toList()
                execution.remove(1)
                val removedCount = recorder.frameCallbacks.size
                restored.forEach { (pager, ref) -> com.tencent.kuikly.core.global.GlobalFunctions.invokeFunction(pager, ref) }
                assertEquals(removedCount, recorder.frameCallbacks.size)
            }
        }
    }

    @Test
    fun everyChartKindRefreshesClientPaletteWithoutRebuildingOrReplayingDataAnimation() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, recorder ->
                for (type in com.tencent.kuikly.a2ui.extensions.chart.A2UIChartData.types) {
                    val resolver = A2UIThemeResolver()
                    fun data(value: Int): Any = when (type) {
                        "pie", "doughnut" -> (0 until 12).map { mapOf("label" to "Slice$it", "value" to value + it) }
                        "radar" -> mapOf("dimensions" to (1..3).map { mapOf("label" to "D$it", "maxValue" to 100) },
                            "series" to (0 until 12).map { mapOf("name" to "S$it", "values" to listOf(value + it, 40, 60)) })
                        else -> (0 until 12).map { mapOf("name" to "S$it", "points" to listOf(mapOf("x" to 0, "y" to value + it), mapOf("x" to 1, "y" to 50))) }
                    }
                    execution.create(1, com.tencent.kuikly.a2ui.extensions.chart.A2UIChartExtension.VIEW_NAME,
                        props = mapOf("width" to 320, "height" to 260, "type" to type, "chartData" to data(20), "__theme" to resolver,
                            "options" to mapOf("animation" to mapOf("enabled" to true, "durationMs" to 10000, "animateDataChange" to true))))
                    execution.layout()
                    val container = execution.registry.getView(1) as com.tencent.kuikly.a2ui.extensions.chart.A2UIChartView
                    val child = container.getSubviews().single()
                    val animation = when (child) {
                        is com.tencent.kuiklybase.chart.core.cartesian.CartesianChartView<*> -> child.getViewAttr().animation
                        is com.tencent.kuiklybase.chart.pie.PieChartView -> child.getViewAttr().animation
                        is com.tencent.kuiklybase.chart.radar.RadarChartView -> child.getViewAttr().animation
                        else -> error("Unexpected chart")
                    }
                    val timers = recorder.frameCallbacks.size
                    assertTrue(timers > 0, "$type must schedule real frame callbacks")
                    resolver.patch("""{"colors":{"chart_series_1":{"light":"#123456","dark":"#123456"},"chart_series_10":{"light":"#ABCDEF","dark":"#ABCDEF"},"chart_series_others":{"light":"#80442211","dark":"#80442211"}},"shape":{"chart_ring_width":24}}""")
                    execution.update(1, mapOf("__themeRevision" to resolver.revision))
                    execution.layout()
                    assertTrue(child === container.getSubviews().single(), "$type theme refresh must preserve chart identity")
                    assertEquals(timers, recorder.frameCallbacks.size, "$type palette refresh must not replay data animation")
                    assertEquals(false, animation.animateDataChange)
                    if (type == "doughnut") assertEquals(24f, (child as com.tencent.kuiklybase.chart.pie.PieChartView).getViewAttr().ringWidth)
                    execution.update(1, mapOf("chartData" to data(30)))
                    execution.layout()
                    assertTrue(child === container.getSubviews().single(), "$type real data update must not rebuild")
                    assertEquals(true, animation.animateDataChange)
                    assertEquals(timers + 1, recorder.frameCallbacks.size, "$type real data changes must replay exactly once")
                    execution.update(1, mapOf("chartData" to data(30)))
                    execution.layout()
                    assertEquals(timers + 1, recorder.frameCallbacks.size, "$type repeated data must not replay")
                    execution.remove(1)
                }
            }
        }
    }

    @Test
    fun radarThemePaintKeepsSelectionAndOnlyRealDataChangesReplayAnimation() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, recorder ->
                val resolver = A2UIThemeResolver()
                val dimensions = (1..5).map { mapOf("label" to "D$it", "maxValue" to 100) }
                fun data(value: Int) = mapOf("dimensions" to dimensions,
                    "series" to listOf(mapOf("name" to "S", "values" to listOf(value, 80, 75, 70, 65))))
                execution.create(1, com.tencent.kuikly.a2ui.extensions.chart.A2UIChartExtension.VIEW_NAME,
                    props = mapOf("width" to 320, "height" to 260, "type" to "radar", "chartData" to data(20),
                        "__theme" to resolver, "__themeRevision" to resolver.revision,
                        "options" to mapOf("animation" to mapOf("enabled" to true, "durationMs" to 10000, "animateDataChange" to true))))
                execution.layout()
                val container = execution.registry.getView(1) as com.tencent.kuikly.a2ui.extensions.chart.A2UIChartView
                val child = container.getSubviews().single() as com.tencent.kuiklybase.chart.radar.RadarChartView
                val selected = com.tencent.kuiklybase.chart.model.ChartSelection.Radar(0, 0)
                child.selection = selected
                val timers = recorder.frameCallbacks.size
                val dimensionState = child.getViewAttr().dimensions
                resolver.patch("""{"colors":{"chart_series_1":{"light":"#ABCDEF","dark":"#ABCDEF"}}}""")
                execution.update(1, mapOf("__themeRevision" to resolver.revision))
                assertTrue(child === container.getSubviews().single())
                assertTrue(dimensionState === child.getViewAttr().dimensions)
                assertEquals(selected, child.selection)
                assertEquals(timers, recorder.frameCallbacks.size, "Pure theme paint must not restart data animation")
                assertEquals(false, child.getViewAttr().animation.animateDataChange)
                execution.update(1, mapOf("chartData" to data(90)))
                assertTrue(child === container.getSubviews().single())
                assertEquals(true, child.getViewAttr().animation.animateDataChange)
                assertEquals(timers + 1, recorder.frameCallbacks.size, "Real data changes must still replay")
            }
        }
    }

    @Test
    fun chartHeightUsesSurfaceDefaultAndExplicitHeightWinsRefresh() {
        replay(false, false) { execution, _ ->
            val resolver = A2UIThemeResolver()
            resolver.patch("""{"shape":{"chart_height":280}}""")
            execution.create(1, com.tencent.kuikly.a2ui.extensions.chart.A2UIChartExtension.VIEW_NAME,
                props = mapOf("width" to 320, "__theme" to resolver, "options" to mapOf("animation" to mapOf("enabled" to false))))
            val chart = assertNotNull(execution.registry.getView(1))
            assertEquals(280f, chart.flexNode.styleHeight)
            resolver.patch("""{"shape":{"chart_height":320}}""")
            execution.update(1, mapOf("__themeRevision" to resolver.revision))
            assertEquals(320f, chart.flexNode.styleHeight)
            execution.update(1, mapOf("height" to 180))
            resolver.patch("""{"shape":{"chart_height":400}}""")
            execution.update(1, mapOf("__themeRevision" to resolver.revision))
            assertEquals(180f, chart.flexNode.styleHeight)
        }
    }

    @Test
    fun radarValuesUpdateDrawsAndReplaysWithoutChangingDimensionsOrRebuilding() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, recorder ->
                val dimensions = (1..5).map { mapOf("label" to "D$it", "maxValue" to 100) }
                fun data(value: Int) = mapOf("dimensions" to dimensions,
                    "series" to listOf(mapOf("name" to "S", "values" to listOf(value, 80, 75, 70, 65))))
                execution.create(1, com.tencent.kuikly.a2ui.extensions.chart.A2UIChartExtension.VIEW_NAME,
                    props = mapOf("width" to 320, "height" to 260, "type" to "radar", "chartData" to data(20),
                        "options" to mapOf("animation" to mapOf("enabled" to true, "durationMs" to 10000, "animateDataChange" to true))))
                execution.layout()
                val container = execution.registry.getView(1) as com.tencent.kuikly.a2ui.extensions.chart.A2UIChartView
                val child = container.getSubviews().single() as com.tencent.kuiklybase.chart.radar.RadarChartView
                val timers = recorder.frameCallbacks.size
                assertTrue(timers > 0)
                val before = recorder.trace.size
                execution.update(1, mapOf("chartData" to data(90)))
                assertTrue(child === container.getSubviews().single())
                assertEquals(5, child.getViewAttr().dimensions.size)
                assertTrue(recorder.trace.drop(before).any { it.startsWith("native:${NativeMethod.CALL_VIEW_METHOD}:") }, "Radar data update must redraw without an extra layout")
                assertEquals(timers + 1, recorder.frameCallbacks.size, "Radar data update must replay once")
                execution.update(1, mapOf("chartData" to data(90)))
                assertEquals(timers + 1, recorder.frameCallbacks.size)
                execution.update(1, mapOf("options" to mapOf("animation" to mapOf("enabled" to false))))
                val staticRadar = container.getSubviews().single() as com.tencent.kuiklybase.chart.radar.RadarChartView
                assertEquals(5, staticRadar.getViewAttr().dimensions.size)
                assertEquals((1..5).map { "D$it" }, staticRadar.getViewAttr().dimensions.map { it.label })
                execution.layout()
                assertEquals(timers + 1, recorder.frameCallbacks.size)
                execution.remove(1)
            }
        }
    }

    @Test
    fun builtinTableAdaptsNarrowWidthShortHeightTypesAndParentResize() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, _ ->
                val columns = listOf(mapOf("title" to "Name"), mapOf("title" to "Count", "type" to "number"), mapOf("title" to "Active", "type" to "boolean"))
                execution.create(9, "KRView", props = mapOf("width" to 300, "alignItems" to "stretch"))
                execution.create(1, "A2UIBuiltinTable", parent = 9, props = mapOf("columns" to columns, "rows" to listOf(listOf("A", "12", "false"), listOf("B", "0", "true"))))
                execution.create(10, "KRView", parent = 9, props = mapOf("height" to 20))
                execution.layout()
                val table = execution.registry.getView(1) as com.tencent.kuikly.a2ui.extensions.table.A2UITableView
                fun content(): DivView = (table.getSubviews().single() as com.tencent.kuikly.core.views.ScrollerView<*, *>).realContainerView().getSubviews().single() as DivView
                fun body(): com.tencent.kuikly.core.views.ScrollerView<*, *> = content().getSubviews()[1] as com.tencent.kuikly.core.views.ScrollerView<*, *>
                fun headerWidths(): List<Float> = (content().getSubviews()[0] as DivView).getSubviews().map { it.flexNode.layoutFrame.width }
                fun dataRow(): DivView = body().realContainerView().getSubviews()[0] as DivView
                assertEquals(120f, table.flexNode.layoutFrame.height)
                assertEquals(120f, assertNotNull(execution.registry.getView(10)).flexNode.layoutFrame.y)
                assertEquals(80f, body().flexNode.layoutFrame.height)
                assertEquals(listOf(100f, 100f, 100f), headerWidths())
                assertEquals(headerWidths(), dataRow().getSubviews().map { it.flexNode.layoutFrame.width })
                fun alignments(view: DivView): List<Any?> = view.getSubviews().map { (it as DivView).getSubviews().single().getViewAttr().getProp("textAlign") }
                assertEquals(listOf("left", "right", "center"), alignments(content().getSubviews()[0] as DivView))
                assertEquals(listOf("left", "right", "center"), alignments(dataRow()))
                val sameRow = dataRow()
                execution.update(9, mapOf("width" to 180))
                execution.layout()
                assertEquals(240f, content().flexNode.layoutFrame.width)
                assertEquals(listOf(80f, 80f, 80f), headerWidths())
                assertTrue(dataRow() === sameRow)
                execution.update(9, mapOf("width" to 450))
                execution.layout()
                assertEquals(listOf(150f, 150f, 150f), headerWidths())
                execution.update(1, mapOf("columns" to listOf(mapOf("title" to "Name", "width" to 60), mapOf("title" to "Count", "width" to 100, "type" to "number", "align" to "start")), "width" to 240))
                execution.layout()
                assertEquals(listOf(100f, 140f), headerWidths())
                assertEquals(240f, content().flexNode.layoutFrame.width)
                assertEquals(listOf("left", "left"), alignments(dataRow()))
                execution.update(1, mapOf("columns" to listOf(mapOf("title" to "Name", "width" to 80), mapOf("title" to "Count", "type" to "number"))))
                execution.layout()
                assertEquals(listOf(100f, 140f), headerWidths())
                execution.update(1, mapOf("rows" to List(20) { listOf("Row $it", "$it") }))
                execution.layout()
                assertEquals(320f, table.flexNode.layoutFrame.height)
                assertEquals(280f, body().flexNode.layoutFrame.height)
                execution.update(1, mapOf("rows" to listOf(listOf("Short", "1"))))
                execution.layout()
                assertEquals(80f, table.flexNode.layoutFrame.height)
                execution.update(1, mapOf("height" to 220))
                execution.layout()
                assertEquals(220f, table.flexNode.layoutFrame.height)
                execution.update(1, mapOf("rows" to listOf(listOf("Still fixed", "1"))))
                execution.layout()
                assertEquals(220f, table.flexNode.layoutFrame.height)
                execution.update(1, mapOf("height" to null, "options" to mapOf("showHeader" to false, "maxHeight" to 100, "rowHeight" to 32)))
                execution.layout()
                assertEquals(32f, table.flexNode.layoutFrame.height)
                execution.update(1, mapOf("rows" to emptyList<Any?>()))
                execution.layout()
                assertEquals(32f, table.flexNode.layoutFrame.height)
                execution.update(1, mapOf("rows" to List(10) { listOf("A", "1") }, "options" to mapOf("fixedHeader" to false, "rowHeight" to 32, "headerHeight" to 40, "maxHeight" to 160, "minColumnWidth" to 140)))
                execution.layout()
                assertEquals(160f, table.flexNode.layoutFrame.height)
                val scrollingContent = content().getSubviews().single() as com.tencent.kuikly.core.views.ScrollerView<*, *>
                assertEquals(160f, scrollingContent.flexNode.layoutFrame.height)
                val scrollingHeader = scrollingContent.realContainerView().getSubviews()[0] as DivView
                assertEquals(listOf(90f, 150f), scrollingHeader.getSubviews().map { it.flexNode.layoutFrame.width })
                execution.remove(1, parent = 9)
                execution.remove(10, parent = 9)
                execution.remove(9)
            }
        }
    }

    @Test
    fun builtinTableThemeOptionsAndFixedHeightKeepHeaderBodyAligned() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, _ ->
                val surface = com.tencent.kuikly.a2ui.theme.A2UIThemeResolver()
                execution.create(1, "A2UIBuiltinTable", props = mapOf("width" to 200,
                    "columns" to listOf(mapOf("title" to "Name"), mapOf("title" to "Count", "type" to "number")),
                    "rows" to listOf(listOf("A", "1"), listOf("B", "2")), "__theme" to surface))
                val table = execution.registry.getView(1) as com.tencent.kuikly.a2ui.extensions.table.A2UITableView
                fun content(): DivView = (table.getSubviews().single() as com.tencent.kuikly.core.views.ScrollerView<*, *>).realContainerView().getSubviews().single() as DivView
                fun header(): DivView = content().getSubviews()[0] as DivView
                fun body(): com.tencent.kuikly.core.views.ScrollerView<*, *> = content().getSubviews()[1] as com.tencent.kuikly.core.views.ScrollerView<*, *>
                fun firstRow(): DivView = body().realContainerView().getSubviews()[0] as DivView
                fun firstText(row: DivView): com.tencent.kuikly.core.views.TextView = (row.getSubviews()[0] as DivView).getSubviews().single() as com.tencent.kuikly.core.views.TextView
                fun assertGeometry(height: Float, headerHeight: Float, rowHeight: Float, width: Float) {
                    assertEquals(height, table.flexNode.layoutFrame.height)
                    assertEquals(height, content().flexNode.layoutFrame.height)
                    assertEquals(headerHeight, header().flexNode.layoutFrame.height)
                    assertEquals(0f, header().flexNode.layoutFrame.y)
                    assertEquals(headerHeight, body().flexNode.layoutFrame.y)
                    assertEquals((height - headerHeight).coerceAtLeast(0f), body().flexNode.layoutFrame.height)
                    assertEquals(rowHeight, firstRow().flexNode.layoutFrame.height)
                    assertEquals(listOf(width, width), header().getSubviews().map { it.flexNode.layoutFrame.width })
                    assertEquals(header().getSubviews().map { it.flexNode.layoutFrame.width }, firstRow().getSubviews().map { it.flexNode.layoutFrame.width })
                }
                execution.layout()
                assertGeometry(120f, 40f, 40f, 100f)
                assertEquals(14f, firstText(firstRow()).getViewAttr().getProp("fontSize"))
                assertEquals(20f, firstText(firstRow()).getViewAttr().getProp("lineHeight"))
                assertEquals(12f, firstText(header()).getViewAttr().getProp("fontSize"))
                val horizontal = table.getSubviews().single()
                val reusedRow = firstRow()
                val reusedText = firstText(reusedRow)
                surface.patch("""{"shape":{"table_row_height":52,"table_header_height":60,"table_cell_padding":10,"table_min_column_width":110,"table_max_height":180},"typography":{"table_cell":{"size":17,"line_height":22},"table_header":{"size":13,"line_height":19}}}""")
                execution.update(1, mapOf("__theme" to surface))
                execution.layout()
                assertGeometry(164f, 60f, 52f, 110f)
                assertTrue(horizontal === table.getSubviews().single())
                assertTrue(reusedRow === firstRow())
                assertTrue(reusedText === firstText(firstRow()))
                assertEquals(17f, reusedText.getViewAttr().getProp("fontSize"))
                assertEquals(22f, reusedText.getViewAttr().getProp("lineHeight"))
                assertEquals(13f, firstText(header()).getViewAttr().getProp("fontSize"))
                execution.update(1, mapOf("options" to mapOf("rowHeight" to 32, "headerHeight" to 36,
                    "cellPadding" to 4, "minColumnWidth" to 80, "maxHeight" to 100)))
                execution.layout()
                assertGeometry(100f, 36f, 32f, 100f)
                assertTrue(reusedRow === firstRow())
                execution.update(1, mapOf("rows" to List(10) { listOf("Row $it", "$it") }))
                execution.layout()
                assertGeometry(100f, 36f, 32f, 100f)
                assertEquals(320f, body().realContainerView().flexNode.layoutFrame.height)
                surface.patch("""{"shape":{"table_row_height":60,"table_header_height":64},"typography":{"table_cell":{"size":19}}}""")
                execution.update(1, mapOf("__theme" to surface, "fontSize" to 23, "lineHeight" to 28))
                execution.layout()
                assertGeometry(100f, 36f, 32f, 100f)
                assertEquals(23f, firstText(firstRow()).getViewAttr().getProp("fontSize"))
                assertEquals(28f, firstText(firstRow()).getViewAttr().getProp("lineHeight"))
                execution.update(1, mapOf("options" to null, "fontSize" to null, "lineHeight" to null))
                execution.layout()
                assertGeometry(180f, 64f, 60f, 110f)
                assertEquals(19f, firstText(firstRow()).getViewAttr().getProp("fontSize"))
                execution.update(1, mapOf("height" to 240))
                execution.layout()
                assertGeometry(240f, 64f, 60f, 110f)
                execution.update(1, mapOf("rows" to listOf(listOf("Short", "1"))))
                execution.layout()
                assertGeometry(240f, 64f, 60f, 110f)
                execution.update(1, mapOf("height" to null))
                execution.layout()
                assertGeometry(124f, 64f, 60f, 110f)
                execution.update(1, mapOf("rows" to emptyList<Any?>()))
                execution.layout()
                assertEquals(124f, table.flexNode.layoutFrame.height)
                val empty = body().realContainerView().getSubviews().single() as com.tencent.kuikly.core.views.TextView
                assertEquals("暂无数据", empty.getViewAttr().getProp("text"))
                assertEquals(19f, empty.getViewAttr().getProp("fontSize"))
                execution.remove(1)
            }
        }
    }

    @Test
    fun builtinTableSharesColumnWidthsKeepsViewportAndReusesRows() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, recorder ->
                val columns = listOf(mapOf("title" to "Name", "width" to 400),
                    mapOf("title" to "Amount", "width" to 200, "align" to "end"))
                val rows = (0..29).map { listOf("Row $it", "$it") }
                execution.create(1, com.tencent.kuikly.a2ui.extensions.table.A2UITableExtension.VIEW_NAME,
                    props = mapOf("width" to 320, "height" to 220, "columns" to columns, "rows" to rows))
                val table = execution.registry.getView(1) as com.tencent.kuikly.a2ui.extensions.table.A2UITableView
                execution.layout()
                val horizontal = table.getSubviews().single() as com.tencent.kuikly.core.views.ScrollerView<*, *>
                val content = horizontal.realContainerView().getSubviews().single() as DivView
                val header = content.getSubviews()[0] as DivView
                val body = content.getSubviews()[1] as com.tencent.kuikly.core.views.ScrollerView<*, *>
                val firstRow = body.realContainerView().getSubviews()[0] as DivView
                assertEquals(320f, horizontal.flexNode.layoutFrame.width)
                assertEquals(220f, horizontal.flexNode.layoutFrame.height)
                assertEquals(600f, content.flexNode.layoutFrame.width)
                assertEquals(40f, header.flexNode.layoutFrame.height)
                assertEquals(180f, body.flexNode.layoutFrame.height)
                assertEquals(1200f, body.realContainerView().flexNode.layoutFrame.height)
                assertEquals(listOf(400f, 200f), header.getSubviews().map { it.flexNode.layoutFrame.width })
                assertEquals(listOf(400f, 200f), firstRow.getSubviews().map { it.flexNode.layoutFrame.width })
                execution.update(1, mapOf("rows" to rows.map { listOf("Updated", it[1]) }))
                assertTrue(horizontal === table.getSubviews().single())
                assertTrue(firstRow === body.realContainerView().getSubviews()[0])
                val text = (firstRow.getSubviews()[0] as DivView).getSubviews()[0] as com.tencent.kuikly.core.views.TextView
                assertEquals("Updated", text.getViewAttr().getProp("text"))
                execution.update(1, mapOf("height" to 260))
                execution.layout()
                assertEquals(220f, body.flexNode.layoutFrame.height)
                horizontal.onFireEvent("scroll", JSONObject().apply { put("offsetX", 180); put("offsetY", 0) })
                body.onFireEvent("scroll", JSONObject().apply { put("offsetX", 0); put("offsetY", 120) })
                val scrollStart = recorder.trace.size
                execution.update(1, mapOf("options" to mapOf("striped" to true)))
                execution.layout()
                val restored = recorder.trace.drop(scrollStart)
                assertTrue(restored.any { it.contains("|contentOffset|180.0 0.0 0") })
                assertTrue(restored.any { it.contains("|contentOffset|0.0 120.0 0") })
                execution.update(1, mapOf("rows" to emptyList<Any?>()))
                execution.layout()
                val emptyContent = (table.getSubviews().single() as com.tencent.kuikly.core.views.ScrollerView<*, *>).realContainerView().getSubviews().single() as DivView
                assertEquals(2, emptyContent.getSubviews().size)
                val emptyBody = emptyContent.getSubviews()[1] as com.tencent.kuikly.core.views.ScrollerView<*, *>
                assertEquals(1, emptyBody.realContainerView().getSubviews().size)
                horizontal.onFireEvent("scroll", JSONObject().apply { put("offsetX", 999); put("offsetY", 0) })
                body.onFireEvent("scroll", JSONObject().apply { put("offsetX", 0); put("offsetY", 999) })
                val rebuildStart = recorder.trace.size
                execution.update(1, mapOf("columns" to columns, "rows" to rows, "options" to mapOf("fixedHeader" to false)))
                execution.layout()
                val unfixedContent = (table.getSubviews().single() as com.tencent.kuikly.core.views.ScrollerView<*, *>).realContainerView().getSubviews().single() as DivView
                assertEquals(1, unfixedContent.getSubviews().size)
                val unfixedBody = unfixedContent.getSubviews().single() as com.tencent.kuikly.core.views.ScrollerView<*, *>
                assertEquals(31, unfixedBody.realContainerView().getSubviews().size)
                assertEquals(260f, unfixedBody.flexNode.layoutFrame.height)
                val unfixedHeader = unfixedBody.realContainerView().getSubviews()[0] as DivView
                val unfixedRow = unfixedBody.realContainerView().getSubviews()[1] as DivView
                assertEquals(40f, unfixedHeader.flexNode.layoutFrame.height)
                assertEquals(40f, unfixedRow.flexNode.layoutFrame.y)
                assertEquals(1240f, unfixedBody.realContainerView().flexNode.layoutFrame.height)
                val afterRebuild = recorder.trace.drop(rebuildStart)
                assertTrue(afterRebuild.any { it.contains("|contentOffset|180.0 0.0 0") })
                assertTrue(afterRebuild.any { it.contains("|contentOffset|0.0 0.0 0") })
                assertTrue(afterRebuild.none { it.contains("|contentOffset|280.0 0.0 0") || it.contains("|contentOffset|0.0 999.0 0") })
                val resizeStart = recorder.trace.size
                execution.update(1, mapOf("width" to 500))
                execution.layout()
                assertTrue(unfixedBody === unfixedContent.getSubviews().single())
                assertEquals(500f, (table.getSubviews().single() as com.tencent.kuikly.core.views.ScrollerView<*, *>).flexNode.layoutFrame.width)
                assertEquals(listOf(400f, 200f), unfixedHeader.getSubviews().map { it.flexNode.layoutFrame.width })
                assertEquals(unfixedHeader.getSubviews().map { it.flexNode.layoutFrame.width }, unfixedRow.getSubviews().map { it.flexNode.layoutFrame.width })
                assertTrue(recorder.trace.drop(resizeStart).any { it.contains("|contentOffset|100.0 0.0 0") })
                execution.remove(1)
                assertEquals(null, execution.registry.getView(1))
            }
        }
    }

    @Test
    fun builtinTableStandardActionDoesNotWriteDataAndUnbindsOnRemoval() {
        for (embedded in listOf(false, true)) {
            replay(false, embedded) { execution, _ ->
                val bridge = A2UIDSLBridge(execution.host.hostPagerId, null, execution.host)
                bridge.initialize()
                val adapter = assertNotNull(bridge.protocolAdapter)
                val notifications = mutableListOf<String>()
                val actions = mutableListOf<String>()
                bridge.onDataModelChanged = { _, path -> notifications.add(path) }
                bridge.onAction = { surface, _, json -> assertEquals("s", surface); actions.add(json) }
                fun definition(action: Boolean): String = """{"version":"1.0","updateComponents":{"surfaceId":"s","components":[{"id":"root","component":"Table","columns":[{"title":"Name","width":400}],"rows":{"@path":"/rows"},"styles":{"height":220}${if (action) ",\"action\":{\"event\":{\"name\":\"tableClicked\",\"context\":{\"rows\":{\"@path\":\"/rows\"}}}}" else ""}}]}}"""
                bridge.writeStream("""{"version":"1.0","createSurface":{"surfaceId":"s","catalogId":"kuikly_a2ui_catalog_v1_0.json"}}""")
                bridge.writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"s","path":"/","value":{"rows":[["A"],["B"]]}}}""")
                bridge.writeStream(definition(false))
                bridge.finishStream()
                val table = execution.registry.getView(1) as com.tencent.kuikly.a2ui.extensions.table.A2UITableView
                fun row(index: Int): DivView {
                    val horizontal = table.getSubviews().single() as com.tencent.kuikly.core.views.ScrollerView<*, *>
                    val content = horizontal.realContainerView().getSubviews().single() as DivView
                    val body = content.getSubviews()[1] as com.tencent.kuikly.core.views.ScrollerView<*, *>
                    return body.realContainerView().getSubviews()[index] as DivView
                }
                val before = adapter.getDataModelSnapshot()
                assertEquals(1, table.getViewAttr().getProp("touchEnable"))
                val reusedActionRow = row(0)
                row(0).onFireEvent("click", JSONObject())
                assertTrue(notifications.isEmpty())
                assertTrue(actions.isEmpty())
                bridge.writeStream(definition(true))
                bridge.finishStream()
                assertTrue(reusedActionRow === row(0))
                row(1).onFireEvent("click", JSONObject())
                assertTrue(notifications.isEmpty())
                assertEquals(1, actions.size)
                val event = com.tencent.kuikly.a2ui.parser.SimpleJsonParser.parse(actions.single())?.get("action") as Map<*, *>
                val context = event["context"] as Map<*, *>
                assertEquals(listOf(listOf("A"), listOf("B")), context["rows"])
                assertEquals(null, context["table"])
                assertEquals(before, adapter.getDataModelSnapshot())
                bridge.writeStream(definition(true).replace("tableClicked", "latestTableClicked"))
                bridge.finishStream()
                assertTrue(reusedActionRow === row(0))
                row(0).onFireEvent("click", JSONObject())
                assertEquals(2, actions.size)
                val latestEvent = com.tencent.kuikly.a2ui.parser.SimpleJsonParser.parse(actions.last())?.get("action") as Map<*, *>
                assertEquals("latestTableClicked", latestEvent["name"])
                bridge.writeStream(definition(false))
                bridge.finishStream()
                assertEquals(1, table.getViewAttr().getProp("touchEnable"))
                row(0).onFireEvent("click", JSONObject())
                assertEquals(2, actions.size)
                bridge.writeStream(definition(true))
                bridge.finishStream()
                val stale = row(0)
                val count = actions.size
                bridge.writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"s","path":"/rows","value":[["Updated"]]}}""")
                bridge.finishStream()
                stale.onFireEvent("click", JSONObject())
                assertEquals(count, actions.size)
                val current = row(0)
                current.onFireEvent("click", JSONObject())
                assertEquals(count + 1, actions.size)
                assertTrue(notifications.isEmpty())
                bridge.writeStream("""{"version":"1.0","deleteSurface":{"surfaceId":"s"}}""")
                stale.onFireEvent("click", JSONObject())
                current.onFireEvent("click", JSONObject())
                assertEquals(count + 1, actions.size)
                assertEquals(null, execution.registry.getView(1))
                bridge.destroy()
            }
        }
    }
}
