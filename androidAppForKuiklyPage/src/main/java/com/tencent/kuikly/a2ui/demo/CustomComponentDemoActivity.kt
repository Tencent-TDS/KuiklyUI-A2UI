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

package com.tencent.kuikly.a2ui.demo

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.JsonReader
import android.util.JsonToken
import android.util.Log
import android.util.SizeF
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewParent
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.tencent.kuikly.a2ui.render.android.A2UIAndroidCustomViewRegistry
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView
import com.tencent.kuikly.core.render.android.export.IKuiklyRenderViewExport
import org.json.JSONArray
import org.json.JSONObject
import java.io.StringReader

/**
 * Custom Component Demo Activity.
 *
 * Demonstrates the A2UI custom component extension capability:
 *  1. Registers two custom render views globally via [A2UISurfaceView.registerCustomRenderView]
 *  2. Provides navigation to test cases for each custom component
 *
 * The registered custom components are:
 *  - A2UIWeb: A WebView component that supports a "source" property to load URLs
 *  - MyA2UIView: A simple custom view that supports "text" and "textColor" properties
 */
class CustomComponentDemoActivity : AppCompatActivity() {

    private data class ComponentEntry(
        val dir: String,
        val name: String,
        val desc: String,
        val color: String
    )

    private data class ComponentGroup(val title: String, val entries: List<ComponentEntry>)

    private val groups: List<ComponentGroup> = listOf(
        ComponentGroup("WebView 自定义组件", listOf(
            ComponentEntry(
                "01_web_view",
                "A2UIWeb → WebView",
                "自定义 WebView 组件，支持 source 属性加载网页。演示通过 registerCustomRenderView 注册自定义组件。",
                "#E91E63"
            )
        )),
        ComponentGroup("简单自定义组件", listOf(
            ComponentEntry(
                "02_my_view",
                "MyA2UIView → TextView",
                "最简单的自定义组件，支持 text 和 textColor 属性。演示自定义属性处理。",
                "#6200EE"
            )
        ))
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        install()

        setContentView(buildLayout())
    }

    companion object {
        private const val TAG = "CustomComponentDemo"
        private const val ROOT_DIR = "a2ui_custom_components"
        private const val TITLE_SUFFIX = "自定义组件"

        fun install() {
            A2UISurfaceView.registerCatalogRenderView(
                catalogId = "demo_custom_catalog_v1_0.json",
                componentType = "A2UIWeb",
                creator = { context -> A2UIWebView(context) },
                measurer = A2UIAndroidCustomViewRegistry.A2UICustomViewMeasurer { cwDp, _ ->
                    SizeF(cwDp, 240f)
                }
            )
            A2UISurfaceView.registerCatalogRenderView(
                catalogId = "demo_custom_catalog_v1_0.json",
                componentType = "MyA2UIView",
                creator = { context -> MyA2UIView(context) },
                // Legacy display defaults to 200dp; catalog height overrides editor/mirror to 560/300dp.
                measurer = A2UIAndroidCustomViewRegistry.A2UICustomViewMeasurer { cwDp, _ ->
                    SizeF(cwDp, 200f)
                },
                writableProperties = mapOf(
                    "text" to "string", "count" to "number", "enabled" to "boolean",
                    "labels" to "stringList", "payload" to "json"
                )
            )
            Log.i(TAG, "All custom components registered: A2UIWeb, MyA2UIView")
        }
    }

    private fun buildLayout(): View {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F5F5F5"))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // Header (purple bar)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#6200EE"))
            setPadding(dp(24), dp(48), dp(24), dp(16))
        }
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val backArrow = TextView(this).apply {
            text = "←"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(Color.WHITE)
            setPadding(0, 0, dp(12), 0)
            setOnClickListener { finish() }
        }
        val headerTitle = TextView(this).apply {
            text = "自定义组件示例"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        headerRow.addView(backArrow)
        headerRow.addView(headerTitle)
        header.addView(headerRow)

        val headerSubtitle = TextView(this).apply {
            text = "A2UI 自定义组件扩展能力：注册 → 创建 → 属性设置"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#CE93D8"))
            setPadding(0, dp(4), 0, 0)
        }
        header.addView(headerSubtitle)

        // Registration info banner
        val infoBanner = TextView(this).apply {
            text = "✅ 已注册 2 个自定义组件: A2UIWeb (WebView), MyA2UIView (TextView)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(Color.parseColor("#4A148C"))
            setBackgroundColor(Color.parseColor("#EDE7F6"))
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        header.addView(infoBanner)
        rootLayout.addView(header)

        // Scrollable list
        val scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(16))
        }

        for (group in groups) {
            listContainer.addView(createSectionHeader(group.title, ::dp))
            for (entry in group.entries) {
                listContainer.addView(createEntryCard(entry, ::dp))
            }
        }

        scrollView.addView(listContainer)
        rootLayout.addView(scrollView)
        return rootLayout
    }

    private fun createSectionHeader(title: String, dp: (Int) -> Int): View {
        return TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(Color.parseColor("#555555"))
            typeface = Typeface.DEFAULT_BOLD
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.topMargin = dp(16)
            params.bottomMargin = dp(6)
            layoutParams = params
        }
    }

    private fun createEntryCard(entry: ComponentEntry, dp: (Int) -> Int): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(8).toFloat()
            }
            elevation = dp(1).toFloat()
            setPadding(dp(12), dp(14), dp(12), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
            isClickable = true
            isFocusable = true
            setOnClickListener { openTest(entry) }
        }
        val indicator = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor(entry.color))
                cornerRadius = dp(3).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(4), dp(40)).apply { marginEnd = dp(12) }
        }
        card.addView(indicator)
        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val nameText = TextView(this).apply {
            text = entry.name
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(Color.parseColor("#333333"))
            typeface = Typeface.DEFAULT_BOLD
        }
        val descText = TextView(this).apply {
            text = entry.desc
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#888888"))
            setPadding(0, dp(3), 0, 0)
        }
        textColumn.addView(nameText)
        textColumn.addView(descText)
        card.addView(textColumn)
        val arrow = TextView(this).apply {
            text = "›"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(Color.parseColor("#CCCCCC"))
            setPadding(dp(8), 0, 0, 0)
        }
        card.addView(arrow)
        return card
    }

    private fun openTest(entry: ComponentEntry) {
        val available = try {
            assets.list("$ROOT_DIR/${entry.dir}")?.any { it.endsWith(".json") } == true
        } catch (e: Exception) { false }
        if (!available) {
            Toast.makeText(this, "${entry.name} 暂未提供测试用例", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(this, A2UIComponentTestActivity::class.java).apply {
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, entry.dir)
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME, entry.name)
            putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, ROOT_DIR)
            putExtra(A2UIComponentTestActivity.EXTRA_TITLE_SUFFIX, TITLE_SUFFIX)
        }
        startActivity(intent)
    }
}

// ============================================================
// Custom Component Implementations
// ============================================================

/**
 * A2UIWeb: A custom WebView component for A2UI.
 * Supports the "source" property to load a URL.
 *
 * This class implements [IKuiklyRenderViewExport] by extending [FrameLayout]
 * and embedding a [WebView] inside.
 */
class A2UIWebView(context: Context) : FrameLayout(context), IKuiklyRenderViewExport {

    private val webView: WebView = WebView(context).apply {
        webViewClient = WebViewClient()
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        // Prevent the parent Kuikly `Scroller` (or any ancestor ViewGroup) from
        // intercepting vertical drags while the user is interacting with the
        // WebView. Without this, the outer scroller wins the touch fight in
        // `onInterceptTouchEvent` and the WebView never receives ACTION_MOVE,
        // so the embedded page cannot be scrolled inside the card. Passing the
        // request up through every parent (walk via getParent()) is safer than
        // relying on the immediate FrameLayout to forward it, because the
        // Kuikly render tree may inject additional ViewGroups between the
        // WebView and the Scroller.
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN,
                MotionEvent.ACTION_MOVE ->
                    disallowParentInterception(true)
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL ->
                    disallowParentInterception(false)
            }
            // Return false so the WebView's own gesture handling still runs.
            false
        }
    }

    /**
     * Walk up the entire view hierarchy and toggle `disallowIntercept` on
     * every ancestor. The `true` case guarantees no ancestor `ScrollerView`
     * (Kuikly's Android impl of the Kuikly `Scroller`) can intercept the
     * gesture; the `false` case releases control so subsequent gestures
     * outside the WebView are free to scroll the outer list again.
     */
    private fun disallowParentInterception(disallow: Boolean) {
        var p: ViewParent? = parent
        while (p != null) {
            p.requestDisallowInterceptTouchEvent(disallow)
            p = p.parent
        }
    }

    init {
        addView(webView)
    }

    override fun setProp(propKey: String, propValue: Any): Boolean {
        when (propKey) {
            "source" -> {
                val url = propValue.toString()
                if (url.isNotEmpty()) {
                    webView.loadUrl(url)
                }
                return true
            }
        }
        return super.setProp(propKey, propValue)
    }

    override fun resetProp(propKey: String): Boolean {
        when (propKey) {
            "source" -> {
                webView.loadUrl("about:blank")
                return true
            }
        }
        return super.resetProp(propKey)
    }
}

/** Native A2UI 1.0 multi-property editor, read-only mirror and legacy text display. */
class MyA2UIView(context: Context) : FrameLayout(context), IKuiklyRenderViewExport {
    private var applyingModel = false
    private var mode = "display"
    private var owningPagerId = ""
    private var tokensJson = "{}"
    private val propertyTypes = mutableMapOf<String, String>()
    private val rawPropertyValues = mutableMapOf<String, Any>()
    private val values = linkedMapOf<String, Any?>()
    private var countDirty = false
    private var payloadDirty = false
    private var countDraftToken: String? = null
    private var payloadDraftToken: String? = null
    private val textView = TextView(context).apply {
        textSize = 16f
        gravity = Gravity.CENTER
        setTextColor(Color.parseColor("#333333"))
    }
    private val panel = ScrollView(context).apply { isFillViewport = true }
    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(16))
    }
    private val heading = caption("A2UI 1.0", 18f).apply { typeface = Typeface.DEFAULT_BOLD }
    private val preview = caption("", 12f).apply {
        tag = "MyA2UIView.preview"
        contentDescription = "MyA2UIView.preview"
        typeface = Typeface.MONOSPACE
        setTextIsSelectable(true)
        setPadding(dp(10), dp(8), dp(10), dp(8))
        background = rounded("#EEF2FF")
    }
    private val textPreview = caption("", 12f)
    private val editor = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val textInput = input("输入 text").apply { contentDescription = "MyA2UIView.textInput" }
    private val countInput = input("有限数字，留空清除").apply {
        contentDescription = "MyA2UIView.countInput"
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
    }
    private val enabledInput = Switch(context).apply {
        text = "enabled · Boolean"
        setTextColor(Color.parseColor("#334155"))
    }
    private val labelInputs = listOf("Kotlin", "Native", "A2UI").map { label ->
        CheckBox(context).apply {
            text = label
            textSize = 12f
            setTextColor(Color.parseColor("#334155"))
        }
    }
    private val payloadInput = input("对象、数组、字符串、数字、布尔值或 null").apply {
        contentDescription = "MyA2UIView.payloadInput"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        isSingleLine = false
        minLines = 3
        maxLines = 6
        gravity = Gravity.TOP or Gravity.START
        typeface = Typeface.MONOSPACE
    }
    private val feedback = caption("只将用户操作写回模型；模型预览等待同步。", 11f)

    init {
        setBackgroundColor(Color.parseColor("#E8F5E9"))
        addView(textView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        panel.addView(content)
        content.addView(heading)
        content.addView(caption("同源模型 · 多类型双向绑定", 11f))
        content.addView(preview, fullWidth().apply { topMargin = dp(8) })
        content.addView(textPreview, fullWidth().apply { topMargin = dp(6) })
        content.addView(editor)
        editor.addView(caption("text · String", 12f))
        editor.addView(textInput, fullWidth())
        editor.addView(caption("count · Number", 12f))
        editor.addView(countInput, fullWidth())
        val numberActions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("−" to { stepCount(-1.0) }, "+" to { stepCount(1.0) }, "应用数字" to { submitCount() }).forEach { (label, action) ->
            numberActions.addView(button(label, action), LinearLayout.LayoutParams(0, dp(44), 1f))
        }
        editor.addView(numberActions, fullWidth())
        editor.addView(enabledInput, fullWidth())
        editor.addView(caption("labels · StringList（可多选）", 12f))
        val labelsRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        labelInputs.forEach { labelsRow.addView(it, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)) }
        editor.addView(labelsRow, fullWidth())
        editor.addView(caption("payload · JSON（编辑后点击应用）", 12f))
        editor.addView(payloadInput, fullWidth())
        editor.addView(button("应用 JSON") { submitPayload() }, fullWidth())
        editor.addView(feedback, fullWidth())
        watch(textInput) { report("text", it, token("text")) }
        watch(countInput) {
            if (!countDirty) countDraftToken = token("count")
            countDirty = true
            countInput.error = null
        }
        watch(payloadInput) {
            if (!payloadDirty) payloadDraftToken = token("payload")
            payloadDirty = true
            feedback.text = "JSON 草稿未提交；点击“应用 JSON”写回。"
            feedback.setTextColor(Color.parseColor("#64748B"))
        }
        enabledInput.setOnCheckedChangeListener { _, checked ->
            if (!applyingModel && mode == "editor") report("enabled", checked, token("enabled"))
        }
        labelInputs.forEach { check ->
            check.setOnCheckedChangeListener { _, _ ->
                if (!applyingModel && mode == "editor") {
                    val selected = labelInputs.filter { it.isChecked }.map { it.text.toString() }
                    report("labels", selected, token("labels"))
                }
            }
        }
        applyModel { refresh("mode") }
    }

    override fun dispatchDraw(canvas: android.graphics.Canvas) {
        val checkpoint = canvas.save()
        try {
            canvas.clipRect(scrollX, scrollY, scrollX + width, scrollY + height)
            super.dispatchDraw(canvas)
        } finally {
            canvas.restoreToCount(checkpoint)
        }
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (mode != "display") {
            var ancestor = parent
            val disallow = event.actionMasked != android.view.MotionEvent.ACTION_UP && event.actionMasked != android.view.MotionEvent.ACTION_CANCEL
            while (ancestor != null) {
                ancestor.requestDisallowInterceptTouchEvent(disallow)
                ancestor = ancestor.parent
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun fullWidth() = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    private fun rounded(color: String) = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(10).toFloat()
    }
    private fun caption(value: String, size: Float) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(Color.parseColor("#334155"))
        setPadding(0, dp(5), 0, dp(3))
    }
    private fun input(hintText: String) = EditText(context).apply {
        hint = hintText
        textSize = 14f
        setTextColor(Color.parseColor("#0F172A"))
        setHintTextColor(Color.parseColor("#94A3B8"))
        setPadding(dp(10), dp(8), dp(10), dp(8))
        background = rounded("#F1F5F9")
        setSingleLine(true)
    }
    private fun button(label: String, action: () -> Unit) = Button(context).apply {
        text = label
        textSize = 12f
        isAllCaps = false
        minimumWidth = 0
        minWidth = 0
        setPadding(dp(4), 0, dp(4), 0)
        setOnClickListener { if (!applyingModel && mode == "editor") action() }
    }
    private fun watch(input: EditText, changed: (String) -> Unit) {
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!applyingModel && mode == "editor") changed(s?.toString().orEmpty())
            }
        })
    }
    private inline fun applyModel(action: () -> Unit) {
        val previous = applyingModel
        applyingModel = true
        try { action() } finally { applyingModel = previous }
    }
    private fun token(property: String) = A2UIAndroidCustomViewRegistry.bindingToken(tokensJson, property)
    private fun report(property: String, value: Any?, capturedToken: String?): Boolean {
        if (applyingModel || mode != "editor") return false
        if (capturedToken == null) {
            feedback.text = "$property 没有可写 path 绑定，未写回。"
            return false
        }
        val queued = A2UIAndroidCustomViewRegistry.notifyCustomPropertyChanged(owningPagerId, getViewTag(), property, value, capturedToken)
        if (queued && capturedToken == token(property)) {
            values[property] = value
            applyModel { refresh(property) }
            feedback.text = "$property 本地已提交预览（已排队，非模型确认）。"
            feedback.setTextColor(Color.parseColor("#64748B"))
        }
        return queued
    }
    private fun submitCount() {
        val draft = countInput.text.toString().trim()
        val number = if (draft.isEmpty()) null else draft.toDoubleOrNull()?.takeIf { it.isFinite() }
        if (draft.isNotEmpty() && number == null) {
            countInput.error = "请输入有限数字"
            return
        }
        if (report("count", number, if (countDirty) countDraftToken else token("count"))) {
            countDirty = false
            countDraftToken = null
        }
    }
    private fun stepCount(delta: Double) {
        val draft = countInput.text.toString().trim()
        val base = if (draft.isEmpty()) 0.0 else draft.toDoubleOrNull()
        val next = base?.plus(delta)?.takeIf { it.isFinite() }
        if (next == null) {
            countInput.error = "请输入有限数字"
            return
        }
        val capturedToken = if (countDirty) countDraftToken else token("count")
        if (report("count", next, capturedToken)) {
            countDirty = false
            countDraftToken = null
            applyModel { replaceText(countInput, next.toString()) }
        }
    }
    private fun submitPayload() {
        val parsed = runCatching { parseJson(payloadInput.text.toString()) }
        if (parsed.isFailure) {
            feedback.text = "无效 JSON：请检查双引号、逗号、有限数字和尾随内容。"
            feedback.setTextColor(Color.parseColor("#DC2626"))
            return
        }
        if (report("payload", parsed.getOrNull(), if (payloadDirty) payloadDraftToken else token("payload"))) {
            payloadDirty = false
            payloadDraftToken = null
            feedback.text = "JSON 本地已提交预览（已排队，非模型确认）。"
            feedback.setTextColor(Color.parseColor("#15803D"))
        }
    }
    private fun replaceText(input: EditText, value: String) {
        if (input.text.toString() == value) return
        input.setText(value)
        input.setSelection(input.text.length)
    }
    private fun refresh(property: String) {
        textView.text = values["text"]?.toString().orEmpty()
        heading.text = values["title"]?.toString()?.takeIf { it.isNotEmpty() }
            ?: if (mode == "mirror") "实时模型镜像 · 只读" else "多类型绑定编辑器"
        textPreview.text = "textPreview（只读同源）: ${values["textPreview"] ?: "null"}"
        preview.text = listOf("text", "count", "enabled", "labels", "payload").joinToString("\n") { "$it = ${jsonText(values[it])}" }
        if (property == "text") replaceText(textInput, values["text"]?.toString().orEmpty())
        if (property == "count" && !countDirty) replaceText(countInput, values["count"]?.toString().orEmpty())
        if (property == "payload" && !payloadDirty) replaceText(payloadInput, jsonText(values["payload"]))
        if (property == "enabled") enabledInput.isChecked = values["enabled"] == true
        if (property == "labels") labelInputs.forEach { it.isChecked = (values["labels"] as? List<*>)?.contains(it.text.toString()) == true }
        textView.visibility = if (mode == "display") View.VISIBLE else View.GONE
        panel.visibility = if (mode == "display") View.GONE else View.VISIBLE
        editor.visibility = if (mode == "editor") View.VISIBLE else View.GONE
        if (property == "mode") background = rounded(if (mode == "display") "#E8F5E9" else "#FFFFFF")
    }
    private fun decode(property: String, value: Any?): Any? {
        if (value == null || value === JSONObject.NULL || propertyTypes[property] == "null") return null
        if (property == "payload" && propertyTypes[property] == "string") return value.toString()
        return when (property) {
            "count" -> (value as? Number)?.takeIf { it.toDouble().isFinite() }
                ?: value.toString().toDoubleOrNull()?.takeIf { it.isFinite() }
            "enabled" -> if (value is Boolean) value else when (value.toString()) { "true" -> true; "false" -> false; else -> null }
            "labels" -> when (value) {
                is List<*> -> value.filterIsInstance<String>()
                is JSONArray -> (0 until value.length()).mapNotNull { value.opt(it) as? String }
                else -> runCatching { parseJson(value.toString()) as? List<*> }.getOrNull()?.filterIsInstance<String>()
            }
            "payload" -> when (value) {
                is JSONObject, is JSONArray -> parseJson(value.toString())
                is String -> if (value.isEmpty()) null else runCatching { parseJson(value) }.getOrElse { value }
                else -> value
            }
            else -> value.toString()
        }
    }
    private fun jsonText(value: Any?): String = when (value) {
        null -> "null"
        is Map<*, *> -> JSONObject(value).toString(2)
        is List<*> -> JSONArray(value).toString()
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }
    private fun parseJson(source: String): Any? {
        require(source.isNotBlank())
        validateStrings(source)
        return JsonReader(StringReader("[$source]")).use { reader ->
            reader.isLenient = false
            reader.beginArray()
            val value = readJson(reader, 0)
            reader.endArray()
            require(reader.peek() == JsonToken.END_DOCUMENT)
            value
        }
    }
    private fun readJson(reader: JsonReader, depth: Int): Any? {
        require(depth < 64) { "JSON nesting is too deep" }
        return when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> linkedMapOf<String, Any?>().also { result ->
                reader.beginObject()
                while (reader.hasNext()) result[reader.nextName()] = readJson(reader, depth + 1)
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> mutableListOf<Any?>().also { result ->
                reader.beginArray()
                while (reader.hasNext()) result.add(readJson(reader, depth + 1))
                reader.endArray()
            }
            JsonToken.STRING -> reader.nextString()
            JsonToken.BOOLEAN -> reader.nextBoolean()
            JsonToken.NULL -> { reader.nextNull(); null }
            JsonToken.NUMBER -> {
                val number = reader.nextString()
                require(number.matches(Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")))
                number.toLongOrNull() ?: number.toDouble().also { require(it.isFinite()) }
            }
            else -> error("Expected a JSON value")
        }
    }
    private fun validateStrings(source: String) {
        var quoted = false
        var index = 0
        while (index < source.length) {
            val char = source[index++]
            if (char == '"') quoted = !quoted
            else if (quoted && char == '\\') {
                require(index < source.length)
                val escaped = source[index++]
                require(escaped in "\"\\/bfnrtu")
                if (escaped == 'u') {
                    require(index + 4 <= source.length)
                    require(source.substring(index, index + 4).all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' })
                    index += 4
                }
            } else if (quoted) require(char.code >= 0x20)
            else require(char in " \t\r\n{}[],:-+.eE0123456789truefalsn")
        }
        require(!quoted)
    }
    override fun setProp(propKey: String, propValue: Any): Boolean {
        if (propKey == "__a2uiBindingPagerId") {
            owningPagerId = if (propValue === JSONObject.NULL) "" else propValue as? String ?: ""
            return true
        }
        if (propKey == "__a2uiPropertyValueTypes") {
            runCatching { JSONObject(propValue.toString()) }.getOrNull()?.let { patch ->
                patch.keys().forEach { key ->
                    val type = patch.opt(key) as? String ?: return@forEach
                    val changed = propertyTypes[key] != type
                    propertyTypes[key] = type
                    if (changed && rawPropertyValues.containsKey(key) && key in setOf("title", "text", "textPreview", "count", "enabled", "labels", "payload")) {
                        applyModel {
                            values[key] = decode(key, rawPropertyValues[key])
                            refresh(key)
                        }
                    }
                }
            }
            return true
        }
        if (propKey == A2UIAndroidCustomViewRegistry.BINDING_TOKENS_PROP) {
            tokensJson = runCatching { JSONObject(propValue.toString()).toString() }.getOrDefault("{}")
            return true
        }
        rawPropertyValues[propKey] = propValue
        if (propKey == "textColor") {
            val value = propValue.toString().trim()
            val color = value.toLongOrNull()?.toInt() ?: runCatching { Color.parseColor(value) }.getOrNull()
            applyModel { if (color != null) { textView.setTextColor(color); textInput.setTextColor(color) } }
            return true
        }
        if (propKey !in setOf("mode", "title", "text", "textPreview", "count", "enabled", "labels", "payload")) return super.setProp(propKey, propValue)
        applyModel {
            if (propKey == "mode") mode = propValue.toString().takeIf { it == "editor" || it == "mirror" } ?: "display"
            else {
                values[propKey] = decode(propKey, propValue)
                if (values[propKey] == null && propKey == "count") { countDirty = false; countDraftToken = null; countInput.error = null }
                if (values[propKey] == null && propKey == "payload") { payloadDirty = false; payloadDraftToken = null; feedback.text = "JSON 已清除。" }
            }
            refresh(propKey)
        }
        return true
    }
    override fun resetProp(propKey: String): Boolean {
        rawPropertyValues.remove(propKey)
        if (propKey == "__a2uiBindingPagerId") { owningPagerId = ""; return true }
        if (propKey == "__a2uiPropertyValueTypes") { propertyTypes.clear(); rawPropertyValues.clear(); return true }
        if (propKey == A2UIAndroidCustomViewRegistry.BINDING_TOKENS_PROP) {
            tokensJson = "{}"
            clearDrafts()
            return true
        }
        if (propKey == "textColor") {
            applyModel { textView.setTextColor(Color.parseColor("#333333")); textInput.setTextColor(Color.parseColor("#333333")) }
            return true
        }
        if (propKey !in setOf("mode", "title", "text", "textPreview", "count", "enabled", "labels", "payload")) return super.resetProp(propKey)
        tokensJson = runCatching { JSONObject(tokensJson).apply { remove(propKey) }.toString() }.getOrDefault("{}")
        propertyTypes.remove(propKey)
        applyModel {
            values.remove(propKey)
            if (propKey == "mode") { mode = "display"; clearDrafts() }
            if (propKey == "count") { countDirty = false; countDraftToken = null; countInput.error = null }
            if (propKey == "payload") { payloadDirty = false; payloadDraftToken = null; feedback.text = "JSON 已清除。" }
            refresh(propKey)
        }
        return true
    }
    private fun clearDrafts() {
        countDirty = false
        payloadDirty = false
        countDraftToken = null
        payloadDraftToken = null
        applyModel {
            countInput.error = null
            replaceText(countInput, values["count"]?.toString().orEmpty())
            replaceText(payloadInput, jsonText(values["payload"]))
            feedback.text = "草稿已清除。"
        }
    }
    override fun onDestroy() {
        owningPagerId = ""
        tokensJson = "{}"
        propertyTypes.clear()
        rawPropertyValues.clear()
        values.clear()
        clearDrafts()
        super.onDestroy()
    }
}

// ============================================================
// Note:
//   Intrinsic size for A2UI custom components is reported through the
//   `measurer` registered alongside the creator in [CustomComponentDemoActivity.install]
//   above — that path hits [com.tencent.kuikly.a2ui.render.android.A2UIBridgeModule]
//   .calculateCustomViewSize on the Kuikly Context Thread. The old
//   `IKuiklyRenderShadowExport`-based Shadow classes are no longer needed
//   or wired up by A2UI.
// ============================================================
