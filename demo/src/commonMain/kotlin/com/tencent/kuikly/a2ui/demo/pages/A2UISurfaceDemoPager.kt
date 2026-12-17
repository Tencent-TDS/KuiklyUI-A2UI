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

package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.dsl.embed.A2UISurface
import com.tencent.kuikly.a2ui.dsl.embed.A2UISurfaceDSLView
import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.extensions.A2UIComponentExtension
import com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry
import com.tencent.kuikly.a2ui.extensions.A2UIExtensionView
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.nvi.serialization.json.JSONArray
import com.tencent.kuikly.core.views.DivView
import com.tencent.kuikly.core.views.InputView
import com.tencent.kuikly.core.views.TextView
import com.tencent.kuikly.core.views.layout.Row
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.core.annotations.Page
import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.ViewBuilder
import com.tencent.kuikly.core.directives.vforIndex
import com.tencent.kuikly.core.pager.Pager
import com.tencent.kuikly.core.reactive.handler.observable
import com.tencent.kuikly.core.reactive.handler.observableList
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import com.tencent.kuikly.core.views.RichText
import com.tencent.kuikly.core.views.Scroller
import com.tencent.kuikly.core.views.ScrollerView
import com.tencent.kuikly.core.views.compose.Button

/**
 * A2UISurfaceDemoPager — the reference DSL page that hosts A2UI surfaces
 * inside a hand-written Kuikly page.
 *
 * ### Demo scenario
 * A single header (`RichText`) shows the last A2UI action, followed by a
 * vertical [Scroller] filled with A2UI cards. Tapping the button at the
 * bottom appends a **new** [A2UISurface] to the scroller — mirroring the
 * flow where an AI backend streams a fresh card into a conversation:
 *
 *     ┌──────────────────────────────┐
 *     │ Last A2UI action: (...)      │  ← RichText
 *     ├──────────────────────────────┤
 *     │  ┌──────── AI Card #1 ────┐  │
 *     │  │  Card > Column > Text  │  │  ← Scroller
 *     │  └────────────────────────┘  │      each item = one A2UISurface
 *     │  ┌──────── AI Card #2 ────┐  │      (its own instanceId + surfaceId)
 *     │  │  ...                   │  │
 *     │  └────────────────────────┘  │
 *     ├──────────────────────────────┤
 *     │  [ + Add new AI card ]       │  ← Button
 *     └──────────────────────────────┘
 *
 * ### Runtime pipeline
 * 1. `:demo` (this module) is compiled with `core-ksp`, which discovers
 *    the [Page] annotation and registers the string `"A2UISurfaceDemo"` in
 *    the generated `PagerRoute`.
 * 2. `:androidAppForKuiklyPage/A2UISurfaceDSLDemoActivity` creates a `KuiklyBaseView`
 *    and calls `onAttach("", "A2UISurfaceDemo", ...)` — the page loader
 *    resolves the string to this class and instantiates it.
 * 3. Everything inside `body()` runs as a normal Kuikly page. Each
 *    [A2UISurface] child is a plain `A2UISurfaceDSLView` living in the same
 *    Flex tree as its siblings — no inner Pager, no wrapper native view.
 *
 * ### Adding more DSL example pages
 * Just drop another `@Page("XXX") class ... : Pager()` file in this package
 * and add a corresponding entry to `A2UIDemoActivity` in the androidApp.
 */
@Page("A2UISurfaceDemo")
class A2UISurfaceDemoPager : Pager() {

    /**
     * Backing list of *card kinds*. Each element stores which of the 20 A2UI
     * card layouts to mount (see [sampleCardEnvelopes]); the element's
     * *position* in the list is used as the surfaceId suffix
     * (`native-*-\$seq` inside the envelope templates). Using
     * [observableList] lets [vforIndex] incrementally mount a new child when
     * we [MutableList.add] a new kind, without rebuilding the whole
     * scroller.
     *
     * Seeded in [init] with the first [INITIAL_CARD_COUNT] kinds so the
     * page is never empty on first render.
     */
    private val cardKinds by observableList<Int>()

    init {
        // Pre-populate the scroller so the page is not empty on entry.
        // Runs before body() is called, so vforIndex picks all N up in the
        // very first render pass instead of mounting them one-by-one after
        // initial layout.
        repeat(INITIAL_CARD_COUNT) { i -> cardKinds.add(i) }
    }

    companion object {
        /** How many cards are visible on first entry. */
        private const val INITIAL_CARD_COUNT: Int = 3
    }

    /** Last action tapped by the user (rendered above the scroller). */
    private var lastAction: String by observable("(none)")

    /**
     * Reference to the Scroller so the "+" button can programmatically scroll
     * it to the bottom after appending a new card. Set once during the first
     * body() invocation and stable for the lifetime of the pager.
     */
    private var scroller: ScrollerView<*, *>? = null

    /**
     * How many upcoming `contentSizeChanged` events should still trigger an
     * "auto scroll to bottom". Bumped up on every "+" tap and decremented
     * inside `contentSizeChanged`. A single tap arms multiple ticks because
     * A2UI card layout typically stabilizes across a few frames (initial
     * shell → text measured → image loaded etc.); consuming several ticks
     * keeps the viewport pinned to the bottom until the card truly stops
     * growing, without permanently overriding the user's manual scrolls.
     */
    private var pendingScrollToBottomTicks: Int = 0

    override fun body(): ViewBuilder {
        // Capture the Pager so nested DSL lambdas can reach observable state
        // without needing to spell out `this@A2UISurfaceDemoPager` each time.
        val ctx = this
        return {
            attr {
                backgroundColor(Color.WHITE)
                flexDirectionColumn()
                padding(16f)
            }

            // 1. Header — echoes the last A2UI action that fired.
            RichText {
                attr {
                    text("Last A2UI action: ${ctx.lastAction}")
                    fontSize(14f)
                    color(Color.BLACK)
                    marginBottom(12f)
                }
            }

            // 2. Scroller filled with dynamically-appended A2UI cards.
            //    `vforIndex({ ctx.cardKinds })` re-runs its item builder only
            //    for newly-added entries, so each existing surface keeps its
            //    own state / bridge / rendered subtree intact when we append.
            //    The lambda receives (kind, index, total) — we pass `index`
            //    into the sample builders to derive a unique surfaceId, and
            //    `kind` to pick which of the 3 sample trees to mount.
            Scroller {
                attr {
                    flex(1f)
                    flexDirectionColumn()
                    backgroundColor(Color(0xFFF5F5F5.toInt()))
                    borderRadius(8f)
                }
                // Capture the Scroller instance so the button below can drive
                // its content offset. `this@Scroller` inside the init lambda
                // is the actual ScrollerView.
                ctx.scroller = this@Scroller

                event {
                    // Fires whenever the internal contentView's size changes,
                    // i.e. every time an A2UI card finishes a layout frame.
                    // If a button tap recently armed us, animate to the
                    // bottom so the newest card is fully visible.
                    contentSizeChanged { _, contentHeight ->
                        if (ctx.pendingScrollToBottomTicks > 0) {
                            ctx.pendingScrollToBottomTicks -= 1
                            this@Scroller.scrollToBottom(contentHeight, animated = true)
                        }
                    }
                }

                vforIndex({ ctx.cardKinds }) { kind, index, _ ->
                    // One A2UISurface per entry. writeStream() is safe to call
                    // inside this init lambda — the surface view buffers pre-
                    // didInit() writes internally (see A2UISurfaceDSLView).
                    A2UISurface {
                        attr {
                            protocolConfig(A2UIProtocolVersion.V1_0, strict = true)
                            marginBottom(12f)
                            // Give each card a bit of visible bounds while
                            // A2UI-generated content lays itself out.
                            backgroundColor(Color.WHITE)
                            borderRadius(6f)
                        }
                        event {
                            action { _, tag, actionJson ->
                                ctx.lastAction = formatActionForHeader(index, tag, actionJson)
                            }
                            openUrl { url ->
                                ctx.lastAction = "card #${index + 1} openUrl: $url"
                            }
                        }
                        // Feed this surface's two envelopes right away —
                        // A2UISurfaceDSLView will flush them on didInit().
                        val (createEnvelope, updateEnvelope) =
                            sampleCardEnvelopes(index, kind)
                        writeStream(createEnvelope)
                        writeStream(updateEnvelope)
                        finishStream()
                    }
                }
            }

            // 3. "Add a new AI card" button — cycles through the 3 card
            //    kinds in a fixed order (text → list → image+row+column →
            //    text → …) and appends the next one to cardKinds, which
            //    triggers vforIndex to mount a fresh A2UISurface at the
            //    bottom of the scroller. Simulates "AI streams a new card
            //    into the conversation" with predictable, easy-to-demo
            //    ordering.
            Button {
                attr {
                    height(44f)
                    marginTop(12f)
                    backgroundColor(Color(0xFF1A73E8L))
                    borderRadius(8f)
                    titleAttr {
                        text("+ Add new AI card")
                        color(Color.WHITE)
                        fontSize(15f)
                    }
                }
                event {
                    click {
                        // 20 kinds cycled in a fixed order — 0..19, then wrap
                        // back to 0. Using the current list size as the round-
                        // robin index keeps the sequence deterministic and
                        // matches the Native Activity demo one-for-one.
                        val nextKind = ctx.cardKinds.size % SAMPLE_CARD_KIND_COUNT
                        ctx.cardKinds.add(nextKind)
                        // Arm the Scroller so the next few contentSizeChanged
                        // callbacks pin the viewport to the bottom while the
                        // freshly-appended A2UI card is laying itself out.
                        // 3 ticks is empirically enough for text/list/image
                        // card kinds; anything after that we leave to the user.
                        ctx.pendingScrollToBottomTicks = 3
                    }
                }
            }
        }
    }
}

/**
 * Scroll this scroller so its very bottom becomes visible.
 *
 * There is no built-in `scrollToBottom()` on Kuikly's [ScrollerView] — the
 * only offset primitive is [ScrollerView.setContentOffset]. This helper
 * fills that gap for the demo, and importantly clamps the offset to
 * `contentHeight - viewportHeight` before forwarding.
 *
 * ### Why the clamp matters (Android only)
 * `KRRecyclerView` guards its immediate scroll with:
 *
 *     offsetY <= contentView.height - viewportHeight
 *
 * If a caller passes the raw `contentHeight` (i.e. an offset past the end),
 * the scroll is *deferred* to "next layout" via `pendingSetContentOffsetStr`.
 * In our stable-layout scenario that next layout never arrives, so the
 * scroll would silently no-op. Clamping here makes the guard pass and the
 * scroll fires on the current frame.
 *
 * @param contentHeight  Latest known height of the scroller's content view,
 *   typically the value delivered by the `contentSizeChanged` callback.
 * @param animated       Whether to animate the offset change.
 */
private fun ScrollerView<*, *>.scrollToBottom(contentHeight: Float, animated: Boolean) {
    val viewportHeight = flexNode.layoutFrame.height
    val maxOffsetY = (contentHeight - viewportHeight).coerceAtLeast(0f)
    setContentOffset(0f, maxOffsetY, animated)
}

/**
 * Turn an A2UI Action callback delivered by the DSL surface into a compact
 * one-line header string.
 *
 * For the demo-only `action.name == "toast"` convention we surface the
 * `context.title` / `context.message` verbatim (as if they were a native
 * alert dialog). Everything else falls back to the raw JSON so users can
 * still inspect payload shapes for openUrl / custom / etc.
 *
 * In a real Kuikly-page host you would show a proper Kuikly `ModalView`
 * here; this demo intentionally keeps things minimal.
 */
private fun formatActionForHeader(cardIndex: Int, tag: Int, actionJson: String): String {
    val cardLabel = "card #${cardIndex + 1}"
    val event = try {
        val message = JSONObject(actionJson)
        if (message.optString("version") == "1.0") message.optJSONObject("action")
        else message.optJSONObject("event")
    } catch (e: Exception) {
        null
    }
    if (event != null && event.optString("name") == "toast") {
        val context = event.optJSONObject("context")
        val title = context?.optString("title").orEmpty()
        val message = context?.optString("message").orEmpty()
        val body = when {
            title.isNotEmpty() && message.isNotEmpty() -> "$title — $message"
            title.isNotEmpty() -> title
            else -> message
        }
        return "$cardLabel toast: $body"
    }
    return "$cardLabel tag=$tag action=$actionJson"
}

@Page("A2UICustomDSL")
class A2UICustomDSLPager : Pager() {
    private var surface: A2UISurfaceDSLView? = null
    private var lastAction by observable("点击提交才发送标准 action；普通输入只更新模型")
    private var modelPreview by observable("等待 sendDataModel 用户编辑回调")
    private var controlStatus by observable("公共 Kotlin 组件，无需平台原生注册")
    private var revision = 0
    private var alternatePath = false
    private var literal = false
    private var actionEnabled = true
    private var deleted = false
    private var registrationSucceeded = false

    override fun willInit() {
        super.willInit()
        registrationSucceeded = A2UICustomDSLDemo.registered
        if (!registrationSucceeded) {
            controlStatus = "MyA2UIDSLView 注册失败，请检查重复 catalog / component / viewName；已停止创建演示表面"
            modelPreview = "组件未注册，不执行任何自定义组件逻辑"
        }
    }

    override fun body(): ViewBuilder {
        val ctx = this
        return {
            attr { backgroundColor(Color.WHITE); flexDirectionColumn(); padding(12f) }
            RichText { attr { text("Kuikly DSL · 自定义组件与双向绑定"); fontSize(19f); marginBottom(8f) } }
            RichText { attr { text(ctx.controlStatus); fontSize(12f); marginBottom(6f) } }
            listOf("模型更新", "切换绑定路径", "字面量 / 恢复", "action 开 / 关", "删除 / 重建表面").chunked(2).forEach { controls ->
                Row {
                    attr { marginBottom(6f) }
                    controls.forEach { title ->
                        Button {
                            attr {
                                height(38f); flex(1f); marginRight(6f); borderRadius(6f); backgroundColor(Color(0xFF4F46E5L))
                                titleAttr { text(title); color(Color.WHITE); fontSize(12f) }
                            }
                            event { click { ctx.control(title) } }
                        }
                    }
                }
            }
            Scroller {
                attr { flex(1f); flexDirectionColumn() }
                RichText { attr { text("Action：${ctx.lastAction}"); fontSize(12f); marginBottom(8f) } }
                RichText { attr { text("sendDataModel 回调：${ctx.modelPreview}"); fontSize(11f); marginBottom(10f) } }
                if (ctx.registrationSucceeded) {
                    A2UISurface {
                        attr { protocolConfig(A2UIProtocolVersion.V1_0, strict = true) }
                        event {
                            action { _, _, json -> ctx.lastAction = json }
                            dataModelChanged { json, key -> ctx.modelPreview = "$key → $json" }
                        }
                        ctx.surface = this
                        A2UICustomDSLDemo.initialMessages(ctx.revision).forEach { writeStream(it) }
                        finishStream()
                    }
                }
            }
        }
    }

    private fun control(title: String) {
        if (!registrationSucceeded) return
        val target = surface ?: return
        if (title == "删除 / 重建表面") {
            deleted = !deleted
            if (deleted) {
                target.writeStream(A2UICustomDSLDemo.envelope("deleteSurface", mapOf("surfaceId" to A2UICustomDSLDemo.SURFACE_ID)))
                controlStatus = "已发送标准 deleteSurface；旧组件 writer 与 action 已失效"
            } else {
                alternatePath = false
                literal = false
                actionEnabled = true
                A2UICustomDSLDemo.initialMessages(revision).forEach { target.writeStream(it) }
                modelPreview = "新表面等待用户编辑回调"
                controlStatus = "已重建表面，注册仍使用进程级单例"
            }
            target.finishStream()
            return
        }
        if (deleted) {
            controlStatus = "请先重建表面"
            return
        }
        when (title) {
            "模型更新" -> {
                revision++
                target.writeStream(A2UICustomDSLDemo.modelMessage(revision))
                controlStatus = "已发送第 $revision 轮 updateDataModel；两组件、标准控件与模板由模型刷新"
            }
            "切换绑定路径" -> {
                alternatePath = !alternatePath
                literal = false
                target.writeStream(A2UICustomDSLDemo.editorMessage(alternatePath, literal, actionEnabled))
                controlStatus = "编辑器绑定 ${if (alternatePath) "/alternate" else "/form"}；镜像与标准控件仍绑定 /form"
            }
            "字面量 / 恢复" -> {
                literal = !literal
                target.writeStream(A2UICustomDSLDemo.editorMessage(alternatePath, literal, actionEnabled))
                controlStatus = if (literal) "编辑器已换成字面量，无反向写入路径；镜像保留模型绑定" else "编辑器已恢复 @path"
            }
            "action 开 / 关" -> {
                actionEnabled = !actionEnabled
                target.writeStream(A2UICustomDSLDemo.editorMessage(alternatePath, literal, actionEnabled))
                controlStatus = "完整 updateComponents definition：action ${if (actionEnabled) "已恢复" else "已省略（renderer 替换语义）"}"
            }
        }
        target.finishStream()
    }
}

internal object A2UICustomDSLDemo {
    const val CATALOG_ID = "dsl_custom_catalog_v1_0.json"
    const val COMPONENT = "MyA2UIDSLView"
    const val SURFACE_ID = "custom-dsl"
    val registered = A2UIExtensionRegistry.register(A2UIComponentExtension(
        catalogId = CATALOG_ID,
        name = COMPONENT,
        viewName = COMPONENT,
        defaultProps = mapOf("mode" to "editor", "title" to "DSL 编辑器", "name" to "", "count" to 0,
            "enabled" to false, "labels" to emptyList<String>(), "payload" to null, "touchEnable" to 0),
        writableProperties = mapOf("name" to "string", "count" to "number", "enabled" to "boolean",
            "labels" to "stringList", "payload" to "json"),
        creator = { MyA2UIDSLView() },
    ))

    fun envelope(type: String, body: Map<String, Any?>): String = dslJson(mapOf("version" to "1.0", type to body))
    private fun path(value: String) = mapOf("@path" to value)
    private fun form(name: String, count: Number, enabled: Boolean) = mapOf(
        "name" to name, "count" to count, "enabled" to enabled, "labels" to listOf("Kotlin"),
        "payload" to mapOf("name" to name, "items" to listOf(1, false, mapOf("nested" to true))),
    )

    fun modelMessage(revision: Int) = envelope("updateDataModel", mapOf("surfaceId" to SURFACE_ID, "value" to mapOf(
        "sharedTitle" to "共享绝对路径标题 · 第 $revision 轮",
        "form" to form("Hello DSL · $revision", 3.5 + revision, true),
        "alternate" to form("另一个模型路径 · $revision", 8 + revision, false),
        "rows" to listOf(form("第一行 · $revision", 1 + revision, true), form("第二行 · $revision", 2 + revision, false)),
    )))

    private fun definition(id: String, title: Any?, prefix: String, mode: String = "editor", literal: Boolean = false,
        action: Boolean = true): Map<String, Any?> {
        val properties = linkedMapOf<String, Any?>("id" to id, "component" to COMPONENT, "@catalogId" to CATALOG_ID,
            "mode" to mode, "title" to title)
        val values = form("只读字面量", 9, false)
        values.forEach { (property, value) -> properties[property] = if (literal) value else path(if (prefix.isEmpty()) property else "$prefix/$property") }
        properties["namePreview"] = properties["name"]
        if (action) properties["action"] = mapOf("event" to mapOf("name" to "submit_dsl", "context" to
            values.mapValues { (property, value) -> if (literal) value else path(if (prefix.isEmpty()) property else "$prefix/$property") }))
        return properties
    }

    fun editorMessage(alternatePath: Boolean, literal: Boolean, action: Boolean) = envelope("updateComponents", mapOf(
        "surfaceId" to SURFACE_ID, "components" to listOf(definition("editor", "五类型 DSL 编辑器",
            if (alternatePath) "/alternate" else "/form", literal = literal, action = action)),
    ))

    fun initialMessages(revision: Int): List<String> = listOf(
        envelope("createSurface", mapOf("surfaceId" to SURFACE_ID, "catalogId" to KUIKLY_BASIC_CATALOG_ID, "sendDataModel" to true)),
        modelMessage(revision),
        envelope("updateComponents", mapOf("surfaceId" to SURFACE_ID, "components" to listOf(
            mapOf("id" to "root", "component" to "Column", "children" to listOf("help", "editor", "mirror", "nameInput", "enabledInput", "countInput", "labelsInput", "sharedInput", "rows")),
            mapOf("id" to "help", "component" to "Text", "text" to "五类值共享模型：name/string、count/number、enabled/boolean、labels/stringList、payload/JSON。输入只写模型；提交发送 action.event，context 读取最新模型。记录旧 writer 后切换路径、转字面量或模型更新，再重放验证失效。"),
            definition("editor", "五类型 DSL 编辑器", "/form"),
            definition("mirror", "同源模型 · 只读镜像", "/form", "mirror", action = false),
            mapOf("id" to "nameInput", "component" to "TextField", "label" to "标准 TextField · /form/name", "value" to path("/form/name")),
            mapOf("id" to "enabledInput", "component" to "CheckBox", "label" to "标准 CheckBox · /form/enabled", "value" to path("/form/enabled")),
            mapOf("id" to "countInput", "component" to "Slider", "label" to "标准 Slider · /form/count", "min" to 0, "max" to 20, "value" to path("/form/count")),
            mapOf("id" to "labelsInput", "component" to "ChoicePicker", "label" to "标准 ChoicePicker · /form/labels", "variant" to "multipleSelection", "displayStyle" to "chips", "value" to path("/form/labels"),
                "options" to listOf(mapOf("label" to "Kotlin", "value" to "Kotlin"), mapOf("label" to "A2UI", "value" to "A2UI"))),
            mapOf("id" to "sharedInput", "component" to "TextField", "label" to "模板共享绝对路径 /sharedTitle", "value" to path("/sharedTitle")),
            mapOf("id" to "rows", "component" to "List", "direction" to "vertical", "children" to mapOf("componentId" to "rowEditor", "path" to "/rows")),
            definition("rowEditor", path("/sharedTitle"), ""),
        ))),
    )
}

class MyA2UIDSLView : DivView(), A2UIExtensionView {
    private var values = emptyMap<String, Any?>()
    private var writer: ((String, Any?) -> Unit)? = null
    private var capturedWriter: ((String, Any?) -> Unit)? = null
    private var action: (() -> Unit)? = null
    private var mounted = false
    private var applyingModel = false
    private var renderedMode: String? = null
    private var renderedName: String? = null
    private var titleView: TextView? = null
    private var previewView: TextView? = null
    private var input: InputView? = null
    private var status: TextView? = null
    private val roots = mutableListOf<DeclarativeBaseView<*, *>>()

    override fun didInit() {
        super.didInit()
        mounted = true
        render()
    }

    override fun applyExtensionProps(props: Map<String, Any?>) {
        values = values + props
        if (mounted) render()
    }

    override fun bindPropertyWriter(writer: ((String, Any?) -> Unit)?) { this.writer = writer }
    override fun bindExtensionAction(action: (() -> Unit)?) { this.action = action }

    override fun willRemoveFromParentView() {
        mounted = false
        writer = null
        capturedWriter = null
        action = null
        super.willRemoveFromParentView()
    }

    private fun <T : DeclarativeBaseView<*, *>> attach(parent: ViewContainer<*, *>, child: T, init: T.() -> Unit): T {
        parent.addChild(child, init)
        val container = parent.realContainerView()
        container.insertDomSubView(child, container.getSubviews().lastIndex)
        return child
    }

    private fun caption(text: String, size: Float = 12f): TextView = attach(this, TextView()) {
        attr { text(text); fontSize(size); lines(8); color(Color(0xFF334155L)); marginBottom(6f) }
    }.also { roots.add(it) }

    private fun buttonRow(buttons: List<Pair<String, () -> Unit>>) {
        val row = attach(this, DivView()) { attr { flexDirectionRow(); height(34f); marginBottom(5f) } }
        roots.add(row)
        buttons.forEach { (label, handler) ->
            attach(row, TextView()) {
                attr {
                    text(label); fontSize(11f); color(Color.WHITE); backgroundColor(Color(0xFF4F46E5L));
                    borderRadius(5f); flex(1f); marginRight(5f); textAlignCenter()
                }
                event { click { if (this@MyA2UIDSLView.mounted && this@MyA2UIDSLView.values["mode"] != "mirror") handler() } }
            }
        }
    }

    private fun render() {
        val mode = values["mode"] as? String ?: "editor"
        applyingModel = true
        try {
            if (renderedMode != mode) build(mode)
            titleView?.getViewAttr()?.text(values["title"]?.toString() ?: "DSL 自定义组件")
            val name = values["name"] as? String ?: ""
            input?.getViewAttr()?.editable(writer != null)
            if (name != renderedName) {
                input?.getViewAttr()?.text(name)
                renderedName = name
            }
            previewView?.getViewAttr()?.text("模型预览：" + dslJson(values.filterKeys { it in setOf("name", "namePreview", "count", "enabled", "labels", "payload") }))
        } finally {
            applyingModel = false
        }
    }

    private fun build(mode: String) {
        roots.forEach { removeDomSubView(it); removeChild(it) }
        roots.clear()
        renderedMode = mode
        renderedName = null
        input = null
        status = null
        attr { flexDirectionColumn(); padding(12f); marginBottom(10f); backgroundColor(Color(0xFFEEF2FFL)); borderRadius(8f) }
        titleView = caption(if (mode == "mirror") "只读镜像" else "五类型编辑器", 15f)
        previewView = caption("")
        if (mode == "mirror") return
        val ctx = this
        input = attach(this, InputView()) {
            attr { height(40f); marginBottom(6f); fontSize(14f); color(Color(0xFF111827L)); placeholder("name · String") }
            event { textDidChange { params -> if (!ctx.applyingModel && params.text != ctx.values["name"]) ctx.write("name", params.text) } }
        }.also { roots.add(it) }
        buttonRow(listOf("count −" to { write("count", number() - 1) }, "count +" to { write("count", number() + 1) },
            "enabled 切换" to { write("enabled", values["enabled"] != true) }))
        buttonRow(listOf("Kotlin" to { toggleLabel("Kotlin") }, "A2UI" to { toggleLabel("A2UI") },
            "清空 labels" to { write("labels", emptyList<String>()) }))
        buttonRow(listOf("JSON 对象" to { write("payload", mapOf("name" to values["name"], "items" to listOf(number(), true, mapOf("nested" to false)))) },
            "JSON 数组" to { write("payload", listOf("DSL", number(), false, mapOf("ok" to true))) }, "JSON null" to { write("payload", null) }))
        buttonRow(listOf("记录 writer" to { capturedWriter = writer; status?.getViewAttr()?.text("已记录当前 writer；切换 @path 后再重放") },
            "重放旧 writer" to { capturedWriter?.invoke("count", 99); status?.getViewAttr()?.text("尝试旧 writer 写 count=99；以模型回调为准") },
            "提交 action" to { action?.invoke(); if (action == null) status?.getViewAttr()?.text("当前 definition 无 action") }))
        status = caption("用户事件调用 writer；applyExtensionProps 仅渲染模型，不反向写入。", 10f)
    }

    private fun number() = (values["count"] as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: 0.0
    private fun write(property: String, value: Any?) {
        if (!mounted || applyingModel || values["mode"] == "mirror") return
        val current = writer ?: return
        current(property, value)
    }
    private fun toggleLabel(label: String) {
        val selected = (values["labels"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        write("labels", if (label in selected) selected.filterNot { it == label } else selected + label)
    }
}

private fun dslJson(value: Any?): String = when (value) {
    null -> "null"
    is String -> JSONArray().put(value).toString().let { it.substring(1, it.length - 1) }
    is Boolean, is Number -> value.toString()
    is Map<*, *> -> value.entries.joinToString(",", "{", "}") { dslJson(it.key.toString()) + ":" + dslJson(it.value) }
    is List<*> -> value.joinToString(",", "[", "]") { dslJson(it) }
    else -> dslJson(value.toString())
}
