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

import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.views.ISpan
import com.tencent.kuikly.core.views.RichTextView
import com.tencent.kuikly.core.views.Span
import com.tencent.kuikly.a2ui.markdown.MarkdownParser

import com.tencent.kuikly.a2ui.dsl.A2UIRenderValues.toFloat
import com.tencent.kuikly.a2ui.dsl.A2UIRenderValues.toColor

@Suppress("DEPRECATION")
internal class A2UITextRenderer(private val registry: A2UIViewRegistry, private val layout: A2UILayoutEffects, private val callbacks: A2UIEventCallbacks) {
    private data class Correction(val view: RichTextView, val version: Long, val props: Map<String, Any?>)
    private val corrections = mutableMapOf<Int, Correction>()
    private val scheduledCorrections = mutableSetOf<RichTextView>()
    private var inputVersion = 0L

    fun remove(tag: Int) {
        corrections.remove(tag)?.let { scheduledCorrections.remove(it.view) }
    }
    /** Text widths are measured and committed by the parent layout coordinator. */
    private fun resetTextDefaults(view: RichTextView, props: Map<String, Any?>) {
        view.attr {
            if ("numberOfLines" in props && props["numberOfLines"] == null) "numberOfLines" with 0
            if ("lineHeight" in props && props["lineHeight"] == null) lineHeight(0f)
            if ("lineSpacing" in props && props["lineSpacing"] == null) lineSpacing(0f)
            if ("letterSpacing" in props && props["letterSpacing"] == null) letterSpacing(0f)
            if ("firstLineHeadIndent" in props && props["firstLineHeadIndent"] == null) firstLineHeadIndent(0f)
            if ("textAlign" in props && props["textAlign"] == null) textAlignLeft()
            if ("textDecoration" in props && props["textDecoration"] == null) "textDecoration" with "none"
            if ("textShadow" in props && props["textShadow"] == null) textShadow(0f, 0f, 0f, A2UIRenderValues.themedColor("transparent", props))
        }
    }

    fun apply(view: RichTextView, props: Map<String, Any?>) {
        resetTextDefaults(view, props)
        if (supportsA2UIWebHostProperties && "a2uiSvgPath" in props) {
            val path = props["a2uiSvgPath"]?.toString()
            view.attr {
                if (path != null) text("")
                props["color"]?.let { color(A2UIRenderValues.themedColor(it, props)) }
                "a2uiSvgPath" with path.orEmpty()
            }
            if (path != null) return
        }
        val rawText = props["text"]?.toString()

        // Text supports simple Markdown without an opt-in flag.
        // When markers are present we render it as
        // styled spans; otherwise we keep the cheaper single-string path.
        if (rawText != null && MarkdownParser.containsMarkdown(rawText)) {
            applyMarkdownText(view, rawText, props)
            return
        }

        if (rawText != null && view.getViewAttr().getSpans().isNotEmpty()) view.getViewAttr().spans(arrayListOf<ISpan>())

        view.attr {
            rawText?.let { text(it) }
            props["fontSize"]?.let { fontSize(toFloat(it)) }
            props["color"]?.let { color(A2UIRenderValues.themedColor(it, props)) }
            props["fontWeight"]?.let {
                when (it.toString().lowercase()) {
                    "bold", "700" -> fontWeightBold()
                    "medium", "500" -> fontWeightMedium()
                    "semibold", "600" -> fontWeightSemiBold()
                    "light", "300" -> fontWeightLight()
                    "normal", "400" -> fontWeightNormal()
                    "800" -> fontWeightExtraBold()
                    "900" -> fontWeightBlack()
                    else -> fontWeightNormal()
                }
            }
            if (props["fontStyle"]?.toString()?.lowercase() == "italic") fontStyleItalic() else fontStyleNormal()
            props["textAlign"]?.let {
                when (it.toString().lowercase()) {
                    "center" -> textAlignCenter()
                    "left" -> textAlignLeft()
                    "right" -> textAlignRight()
                }
            }
            props["numberOfLines"]?.let { "numberOfLines" with toFloat(it).toInt() }
            props["lineHeight"]?.let { lineHeight(toFloat(it)) }
            props["lineSpacing"]?.let { lineSpacing(toFloat(it)) }
            props["letterSpacing"]?.let { letterSpacing(toFloat(it)) }
            props["textDecoration"]?.let {
                when (it.toString().lowercase()) {
                    "underline" -> textDecorationUnderLine()
                    "line-through", "linethrough" -> textDecorationLineThrough()
                }
            }
            fontFamily((props["fontFamily"] ?: A2UIRenderValues.theme(props).typography("body")["fontFamily"])?.toString() ?: "")
            if ("textShadow" in props && props["textShadow"] == null) textShadow(0f, 0f, 0f, A2UIRenderValues.themedColor("transparent", props))
            if ("textDecoration" in props && props["textDecoration"] == null) "textDecoration" with "none"
            if ("letterSpacing" in props && props["letterSpacing"] == null) letterSpacing(0f)
            if ("fontWeight" in props && props["fontWeight"] == null) fontWeightNormal()
            props["textShadow"]?.let { shadow ->
                if (shadow is Map<*, *>) {
                    val offsetX = toFloat(shadow["offsetX"])
                    val offsetY = toFloat(shadow["offsetY"])
                    val radius = toFloat(shadow["radius"])
                    val color = toColor(shadow["color"])
                    textShadow(offsetX, offsetY, radius, color)
                }
            }
            props["firstLineHeadIndent"]?.let { firstLineHeadIndent(toFloat(it)) }
        }
    }

    /**
     * Render a Markdown string as a set of styled [RichTextView] spans.
     *
     * The Text's base style (variant font size, color, weight) is used as the
     * default for every run; inline emphasis and headings layer on top of it.
     * Heading levels override the base font size so a leading `#` renders as a
     * heading rather than showing the literal marker.
     */
    private fun applyMarkdownText(view: RichTextView, rawText: String, props: Map<String, Any?>) {
        val spans = MarkdownParser.parse(rawText)
        if (spans.isEmpty()) {
            view.attr { text(rawText) }
            return
        }

        val resolver = A2UIRenderValues.theme(props)
        val baseStyle = resolver.typography("body") + props.filterKeys { it in setOf("fontSize", "lineHeight", "fontWeight", "color", "fontFamily", "letterSpacing") }
        val explicitKeys = props["__explicitStyleKeys"] as? Collection<*> ?: emptyList<Any>()

        // Replace any previously-applied spans (e.g. when the text updates on a
        // data-model change) and trigger a relayout in one call.
        view.getViewAttr().spans(arrayListOf<ISpan>())

        for (span in spans) {
            val link = span.link
            view.Span {
                text(span.text)

                val roleStyle = when {
                    span.headingLevel in 1..6 -> resolver.typography("h${span.headingLevel}")
                    span.code -> resolver.typography("code")
                    else -> emptyMap()
                }
                val style = baseStyle + roleStyle + props.filterKeys { it in explicitKeys }
                style["fontSize"]?.let { fontSize(toFloat(it)) }
                style["fontFamily"]?.let { fontFamily(it.toString()) }
                style["letterSpacing"]?.let { letterSpacing(toFloat(it)) }
                color(A2UIRenderValues.themedColor(when {
                    link != null -> props["linkColor"] ?: "text_link"
                    span.code -> props["codeColor"] ?: "markdown_code_text"
                    else -> style["color"] ?: "text_primary"
                }, props))
                when (if (span.bold && span.headingLevel == 0) "bold" else style["fontWeight"]?.toString()?.lowercase()) {
                    "bold", "700" -> fontWeightBold()
                    "semibold", "600" -> fontWeightSemiBold()
                    "medium", "500" -> fontWeightMedium()
                    "light", "300" -> fontWeightLight()
                    "800" -> fontWeightExtraBold()
                    "900" -> fontWeightBlack()
                    else -> fontWeightNormal()
                }
                if (span.italic) fontStyleItalic()

                when {
                    span.strikethrough -> textDecorationLineThrough()
                    link != null -> textDecorationUnderLine()
                }

                if (link != null) {
                    click { callbacks.onMarkdownLinkClick?.invoke(link) }
                }
            }
        }

        view.shadow?.markDirty()

        // Paragraph-level attributes still apply to the whole block.
        view.attr {
            props["textAlign"]?.let {
                when (it.toString().lowercase()) {
                    "center" -> textAlignCenter()
                    "left" -> textAlignLeft()
                    "right" -> textAlignRight()
                }
            }
            props["numberOfLines"]?.let { "numberOfLines" with toFloat(it).toInt() }
            props["lineHeight"]?.let { lineHeight(toFloat(it)) }
            props["lineSpacing"]?.let { lineSpacing(toFloat(it)) }
            props["letterSpacing"]?.let { letterSpacing(toFloat(it)) }
        }
    }

    fun enqueueCorrections(view: DeclarativeBaseView<*, *>, props: Map<String, Any?>) {
        if (view !is RichTextView) return
        val tag = registry.getTag(view) ?: return
        val correction = Correction(view, ++inputVersion, props.toMap())
        corrections[tag] = correction
        layout.updateTextInput(view, correction.props, correction.version)
        if (props["__textAlignPostLayout"] == null && props["__textInRowPostLayout"] == null) return
        if (!scheduledCorrections.add(view)) return
        layout.addTaskWhenLayoutFinish {
            scheduledCorrections.remove(view)
            val current = corrections[tag] ?: return@addTaskWhenLayoutFinish
            if (current.view !== view || registry.getView(tag) !== view) return@addTaskWhenLayoutFinish
            layout.correctText(view, current.props, current.version)
        }
    }
}
