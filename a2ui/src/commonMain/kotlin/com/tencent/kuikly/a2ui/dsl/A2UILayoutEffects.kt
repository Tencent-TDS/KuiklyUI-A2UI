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

import com.tencent.kuikly.a2ui.views.A2UIScrollerView
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.layout.FlexAlign
import com.tencent.kuikly.core.layout.FlexDirection
import com.tencent.kuikly.core.layout.FlexLayoutDirection
import com.tencent.kuikly.core.layout.FlexNode
import com.tencent.kuikly.core.layout.FlexPositionType
import com.tencent.kuikly.core.layout.FlexWrap
import com.tencent.kuikly.core.layout.StyleSpace
import com.tencent.kuikly.core.log.KLog
import com.tencent.kuikly.core.nvi.serialization.json.JSONArray
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import com.tencent.kuikly.core.views.RichTextView
import com.tencent.kuikly.core.views.TextConst
import kotlin.math.abs
import kotlin.math.min

internal data class A2UIDSLFlexItem(
    val basis: Float,
    val min: Float = 0f,
    val max: Float = Float.POSITIVE_INFINITY,
    val grow: Float = 0f,
    val shrink: Float = 1f,
    val margin: Float = 0f,
)

internal fun solveDSLFlex(items: List<A2UIDSLFlexItem>, available: Float?, gap: Float = 0f): List<Float> {
    fun clamp(index: Int, value: Float): Float {
        val item = items[index]
        val lower = item.min.coerceAtLeast(0f)
        return value.coerceIn(lower, item.max.coerceAtLeast(lower))
    }
    val sizes = items.indices.map { clamp(it, items[it].basis.coerceAtLeast(0f)) }.toMutableList()
    if (available == null || !available.isFinite() || items.isEmpty()) return sizes
    val target = available - gap.coerceAtLeast(0f) * (items.size - 1) - items.sumOf { it.margin.toDouble() }.toFloat()
    val growing = target > sizes.sum()
    val active = items.indices.filter { index ->
        val item = items[index]
        if (growing) item.grow > 0f && item.basis <= sizes[index]
        else item.shrink > 0f && item.basis > 0f && item.basis >= sizes[index]
    }.toMutableSet()
    fun remaining(): Float = target - items.indices.sumOf { index ->
        (if (index in active) items[index].basis else sizes[index]).toDouble()
    }.toFloat()
    val initialFree = remaining()
    repeat(items.size + 1) {
        if (active.isEmpty()) return sizes
        var free = remaining()
        val factors = active.sumOf { (if (growing) items[it].grow else items[it].shrink).toDouble() }.toFloat()
        if (factors < 1f && abs(initialFree * factors) < abs(free)) free = initialFree * factors
        val total = active.sumOf { (if (growing) items[it].grow else items[it].shrink * items[it].basis).toDouble() }.toFloat()
        if (total <= 0f || !total.isFinite()) return sizes
        val violations = active.associateWith { index ->
            val item = items[index]
            val factor = if (growing) item.grow else item.shrink * item.basis
            val desired = item.basis + free * factor / total
            sizes[index] = clamp(index, desired)
            sizes[index] - desired
        }
        val violation = violations.values.sum()
        if (abs(violation) < 0.001f) return sizes
        active.removeAll(violations.filterValues { if (violation > 0f) it > 0f else it < 0f }.keys)
    }
    return sizes
}

/** Common Latin/CJK probe breaks, not a complete Unicode line-break implementation. */
internal fun dslMinContentText(text: String): String = buildString {
    fun ideograph(char: Char): Boolean = char.code in 0x2E80..0xA4CF || char.code in 0xAC00..0xD7AF || char.code in 0xF900..0xFAFF
    text.forEachIndexed { index, char ->
        when {
            char == '\u200B' || char.isWhitespace() && char != '\u00A0' && char != '\u202F' -> append('\n')
            char == '\u00AD' -> append("-\n")
            else -> {
                if (ideograph(char) && isNotEmpty() && last() != '\n') append('\n')
                append(char)
                if ((ideograph(char) || char == '-' || char == '/') && index < text.lastIndex) append('\n')
            }
        }
    }
}

internal fun dslShadowJsonValue(value: Any?): Any? = when (value) {
    is JSONObject, is JSONArray -> value
    is Map<*, *> -> JSONObject().apply { value.forEach { (key, entry) -> put(key.toString(), dslShadowJsonValue(entry)) } }
    is Collection<*> -> JSONArray().apply { value.forEach { put(dslShadowJsonValue(it)) } }
    is Array<*> -> JSONArray().apply { value.forEach { put(dslShadowJsonValue(it)) } }
    else -> value
}

internal class A2UILayoutEffects(private val host: A2UIHost) {
    private data class GapMargin(val base: Float, val added: Float)
    private data class Derived(val base: Float, var applied: Float)
    private data class Bound(val limit: Float?, val definite: Boolean)
    private data class TextInput(val props: Map<String, Any?>, val version: Long)
    private val gapMargins = mutableMapOf<DeclarativeBaseView<*, *>, MutableMap<StyleSpace.Type, GapMargin>>()
    private val derived = mutableMapOf<DeclarativeBaseView<*, *>, MutableMap<String, Derived>>()
    private val textInputs = mutableMapOf<RichTextView, TextInput>()
    private val minContentWidths = mutableMapOf<RichTextView, Float>()
    private var nativeMeasurementsDirty = false
    private val textLayoutSignatures = mutableMapOf<RichTextView, List<Any?>>()
    private val externalTextCorrections = mutableMapOf<RichTextView, List<Any?>>()
    private val pendingTextCorrections = mutableSetOf<RichTextView>()
    private var textCorrectionScheduled = false
    private var componentProps: Map<Int, Map<String, Any?>> = emptyMap()
    private val nodeViews = mutableMapOf<FlexNode, DeclarativeBaseView<*, *>>()
    private val viewProperties = mutableMapOf<DeclarativeBaseView<*, *>, Map<String, Any?>>()
    private val boundCache = mutableMapOf<Pair<FlexNode, Boolean>, Bound>()
    private var running = false
    private var allowHostPass = false
    private var inHostPass = false
    private var pending = false
    internal var convergenceLimitReached = false
        private set

    private fun same(first: Float, second: Float): Boolean = first == second || first.isNaN() && second.isNaN()
    private fun finite(value: Float): Float = value.takeIf { it.isFinite() } ?: 0f
    private fun value(raw: Any?): Float? = when (raw) {
        is Number -> raw.toFloat()
        is String -> raw.toFloatOrNull()
        else -> null
    }?.takeIf { it.isFinite() }
    private fun row(node: FlexNode): Boolean = node.flexDirection == FlexDirection.ROW || node.flexDirection == FlexDirection.ROW_REVERSE
    private fun sides(horizontal: Boolean): List<StyleSpace.Type> = if (horizontal) listOf(StyleSpace.Type.LEFT, StyleSpace.Type.RIGHT) else listOf(StyleSpace.Type.TOP, StyleSpace.Type.BOTTOM)
    private fun padding(node: FlexNode, horizontal: Boolean): Float = sides(horizontal).sumOf {
        (finite(node.getPadding(it)) + finite(node.getStyleBorderWithFallback(it, StyleSpace.Type.ALL))).toDouble()
    }.toFloat()
    private fun margin(node: FlexNode, horizontal: Boolean): Float = sides(horizontal).sumOf { finite(node.getMargin(it)).toDouble() }.toFloat()
    private fun props(view: DeclarativeBaseView<*, *>): Map<String, Any?> = viewProperties[view] ?: emptyMap()
    private fun read(node: FlexNode, key: String): Float = when (key) {
        "width" -> node.styleWidth
        "height" -> node.styleHeight
        "maxWidth" -> node.styleMaxWidth
        "maxHeight" -> node.styleMaxHeight
        else -> node.flex
    }
    private fun write(node: FlexNode, key: String, number: Float) {
        boundCache.clear()
        when (key) {
            "width" -> node.styleWidth = number
            "height" -> node.styleHeight = number
            "maxWidth" -> node.styleMaxWidth = number
            "maxHeight" -> node.styleMaxHeight = number
            else -> node.flex = number
        }
    }
    private fun derive(view: DeclarativeBaseView<*, *>, key: String, number: Float): Boolean {
        val node = view.flexNode
        val current = read(node, key)
        val changed = !same(current, number)
        val scroller = if (key == "height") view as? A2UIScrollerView else null
        if (!changed && scroller == null) return false
        // A numerically unchanged List height can still switch from content-driven to allocated.
        derived.getOrPut(view) { mutableMapOf() }.getOrPut(key) { Derived(current, number) }.applied = number
        scroller?.setAllocatedViewportHeight(number)
        if (!changed) return false
        if (view is RichTextView) view.shadow?.markDirty()
        write(node, key, number)
        return true
    }
    private fun restoreDerived(view: DeclarativeBaseView<*, *>) {
        derived.remove(view)?.forEach { (key, recorded) ->
            if (key == "height") (view as? A2UIScrollerView)?.setAllocatedViewportHeight(null)
            if (same(read(view.flexNode, key), recorded.applied)) write(view.flexNode, key, recorded.base)
        }
    }

    private fun restoreOnlyGap(view: DeclarativeBaseView<*, *>) {
        gapMargins.remove(view)?.forEach { (side, margin) ->
            if (same(view.flexNode.getMargin(side), finite(margin.base) + margin.added)) view.flexNode.setMargin(side, margin.base)
        }
    }

    fun restoreGap(view: DeclarativeBaseView<*, *>) {
        restoreOnlyGap(view)
        restoreDerived(view)
        if (view is RichTextView) {
            textInputs.remove(view)
            textLayoutSignatures.remove(view)
            minContentWidths.remove(view)
            externalTextCorrections.remove(view)
            pendingTextCorrections.remove(view)
        }
    }

    fun clearGaps() { boundCache.clear(); gapMargins.keys.toList().forEach(::restoreOnlyGap) }

    private fun addGap(view: DeclarativeBaseView<*, *>, side: StyleSpace.Type, gap: Float) {
        if (gap <= 0f) return
        val base = view.flexNode.getMargin(side)
        gapMargins.getOrPut(view) { mutableMapOf() }[side] = GapMargin(base, gap)
        view.flexNode.setMargin(side, finite(base) + gap)
    }

    private fun applyGaps() {
        clearGaps()
        val containers = componentProps.filterValues { props -> listOf("gap", "rowGap", "columnGap").any { A2UIRenderValues.toFloat(props[it]) > 0f } }
        containers.forEach { (tag, props) ->
            val container = host.registry.getContainer(tag) ?: return@forEach
            val node = container.flexNode
            val row = node.flexDirection == FlexDirection.ROW || node.flexDirection == FlexDirection.ROW_REVERSE
            val reverse = (node.flexDirection == FlexDirection.ROW_REVERSE || node.flexDirection == FlexDirection.COLUMN_REVERSE) xor
                (row && node.flexLayoutDirection == FlexLayoutDirection.RTL)
            val mainSide = if (row) { if (reverse) StyleSpace.Type.RIGHT else StyleSpace.Type.LEFT } else { if (reverse) StyleSpace.Type.BOTTOM else StyleSpace.Type.TOP }
            val crossSide = if (row) StyleSpace.Type.TOP else StyleSpace.Type.LEFT
            val gap = A2UIRenderValues.toFloat(props["gap"]).coerceAtLeast(0f)
            val mainGap = A2UIRenderValues.toFloat(props[if (row) "columnGap" else "rowGap"] ?: gap).coerceAtLeast(0f)
            val crossGap = A2UIRenderValues.toFloat(props[if (row) "rowGap" else "columnGap"] ?: gap).coerceAtLeast(0f)
            val children = container.getSubviews().filter { it.flexNode.positionType != FlexPositionType.ABSOLUTE }
            val sides = if (row) listOf(StyleSpace.Type.LEFT, StyleSpace.Type.RIGHT) else listOf(StyleSpace.Type.TOP, StyleSpace.Type.BOTTOM)
            val available = (if (row) node.layoutFrame.width else node.layoutFrame.height) - padding(node, row)
            val sizes = children.map { child ->
                val frame = child.flexNode.layoutFrame
                (if (row) frame.width else frame.height) + sides.sumOf { child.flexNode.getMargin(it).takeIf { value -> value.isFinite() }?.toDouble() ?: 0.0 }.toFloat()
            }
            val lines = A2UIRenderValues.gapLines(sizes, available, mainGap, node.flexWrap != FlexWrap.NOWRAP)
            children.forEachIndexed { index, child ->
                if (index > 0 && lines[index] == lines[index - 1]) addGap(child, mainSide, mainGap)
                if (lines[index] > 0) addGap(child, crossSide, crossGap)
            }
        }
    }

    private fun viewFor(node: FlexNode): DeclarativeBaseView<*, *>? = nodeViews[node]

    private fun bound(node: FlexNode, horizontal: Boolean, visiting: MutableSet<FlexNode> = mutableSetOf()): Bound =
        boundCache.getOrPut(node to horizontal) { computeBound(node, horizontal, visiting) }

    private fun computeBound(node: FlexNode, horizontal: Boolean, visiting: MutableSet<FlexNode>): Bound {
        if (!visiting.add(node)) return Bound(null, false)
        val own = (if (horizontal) node.styleWidth else node.styleHeight).takeIf { it.isFinite() }
        val ownMax = (if (horizontal) node.styleMaxWidth else node.styleMaxHeight).takeIf { it.isFinite() }
        if (node === host.rootContainer.flexNode) {
            val root = own ?: if (horizontal) host.surfaceWidth.takeIf { it.isFinite() && it >= 0f } else null
            return Bound(root?.let { ownMax?.let { max -> min(it, max) } ?: it }, root != null)
        }
        val parent = node.parent
        val inherited = parent?.let { bound(it, horizontal, visiting) } ?: Bound(null, false)
        val inheritedContent = inherited.limit?.let { (it - padding(parent!!, horizontal) - margin(node, horizontal)).coerceAtLeast(0f) }
        val maximum = listOfNotNull(ownMax, inheritedContent).minOrNull()
        if (own != null) return Bound(maximum?.let { min(own, it) } ?: own, true)
        val crossAxis = parent != null && row(parent) != horizontal
        val align = if (node.alignSelf == FlexAlign.AUTO) parent?.alignItems else node.alignSelf
        val stretch = crossAxis && align == FlexAlign.STRETCH && inherited.definite
        return Bound(maximum, stretch)
    }

    private fun usesNaturalTextWidth(parent: DeclarativeBaseView<*, *>): Boolean =
        props(parent)["__a2uiLinear"] == true && !row(parent.flexNode) && when (parent.flexNode.alignItems) {
            FlexAlign.FLEX_START, FlexAlign.CENTER, FlexAlign.FLEX_END -> true
            else -> false
        }

    private fun constrainNaturalTextWidth(view: RichTextView, parent: DeclarativeBaseView<*, *>): Boolean {
        if (value(props(view)["width"]) != null) return false
        val parentLimit = bound(parent.flexNode, true).limit ?: return false
        val available = (parentLimit - padding(parent.flexNode, true) - margin(view.flexNode, true)).coerceAtLeast(0f)
        val limit = value(props(view)["maxWidth"])?.let { min(it, available) } ?: available
        return derive(view, "maxWidth", limit)
    }

    private fun prepare(views: List<DeclarativeBaseView<*, *>>) {
        views.forEach { view ->
            val parent = view.flexNode.parent?.let(::viewFor)
            if (parent != null && props(parent)["__a2uiLinear"] == true) derive(view, "flex", 0f)
            if (view is RichTextView && props(view)["alignSelf"] == "stretch") {
                // The projected stretch is a measurement default, not a wire-level
                // alignSelf. Let the active Column place the actual text box, and
                // restore stretch when the parent changes alignment or structure.
                val align = if (parent != null && usesNaturalTextWidth(parent) &&
                    view.flexNode.positionType != FlexPositionType.ABSOLUTE) FlexAlign.AUTO else FlexAlign.STRETCH
                if (view.flexNode.alignSelf != align) {
                    view.flexNode.alignSelf = align
                    view.shadow?.markDirty()
                    boundCache.clear()
                }
            }
        }
        views.forEach { view ->
            if (view.flexNode.positionType == FlexPositionType.ABSOLUTE) return@forEach
            val parent = view.flexNode.parent?.let(::viewFor)
            if (view is RichTextView && parent != null && usesNaturalTextWidth(parent)) {
                constrainNaturalTextWidth(view, parent)
                return@forEach
            }
            if (value(props(view)["width"]) != null || value(props(view)["maxWidth"]) != null) return@forEach
            var ancestor = view.flexNode.parent
            var linearAncestor = false
            var depth = 0
            while (ancestor != null && depth++ < 256) {
                val parentView = viewFor(ancestor)
                if (parentView != null && props(parentView)["__a2uiLinear"] == true) { linearAncestor = true; break }
                ancestor = ancestor.parent
            }
            if (!linearAncestor) return@forEach
            val widthBound = bound(view.flexNode, true).limit ?: return@forEach
            val currentMax = view.flexNode.styleMaxWidth
            if (!currentMax.isFinite() || currentMax > widthBound) derive(view, "maxWidth", widthBound)
        }
    }

    private fun minContentWidth(view: RichTextView, natural: Float): Float = minContentWidths.getOrPut(view) {
        val shadow = view.shadow
        if (shadow == null) {
            KLog.e("A2UILayoutEffects", "No native text measurement for tag=${host.registry.getTag(view)}; retaining natural minimum")
            return@getOrPut natural
        }
        val original = view.buildValuesPropValue()
        val originalText = view.getViewAttr().getProp(TextConst.VALUE)?.toString().orEmpty()
        val lines = view.getViewAttr().getProp("numberOfLines") ?: 0
        val tokens = view.getViewAttr().getSpans().map { span ->
            span.spanPropsMap().toMutableMap().apply {
                (this[TextConst.VALUE] as? String)?.let { this[TextConst.VALUE] = dslMinContentText(it) }
            }
        }
        try {
            val probe = dslShadowJsonValue(tokens) as JSONArray
            shadow.setValuesProp(probe.toString())
            if (tokens.isEmpty()) shadow.setProp(TextConst.VALUE, dslMinContentText(originalText))
            shadow.setProp("numberOfLines", 0)
            val measured = shadow.calculateRenderViewSize(100000f, -1f).width
            if (!measured.isFinite() || measured < 0f) {
                KLog.e("A2UILayoutEffects", "Invalid native text minimum for tag=${host.registry.getTag(view)}; retaining natural minimum")
                natural
            } else measured + padding(view.flexNode, true)
        } finally {
            shadow.setValuesProp(original)
            if (tokens.isEmpty()) shadow.setProp(TextConst.VALUE, originalText)
            shadow.setProp("numberOfLines", lines)
            shadow.markDirty()
            view.flexNode.markDirty()
            nativeMeasurementsDirty = true
        }
    }

    private fun minimum(view: DeclarativeBaseView<*, *>, horizontal: Boolean, natural: Float,
        naturalSizes: Map<DeclarativeBaseView<*, *>, Pair<Float, Float>>): Float {
        val properties = props(view)
        value(properties[if (horizontal) "minWidth" else "minHeight"])?.let { return it.coerceAtLeast(padding(view.flexNode, horizontal)) }
        if (properties["overflow"] == "hidden") return padding(view.flexNode, horizontal)
        val content = if (view is ViewContainer<*, *>) {
            val children = view.getSubviews().filter { it.flexNode.positionType != FlexPositionType.ABSOLUTE }
            val sizes = children.map { child ->
                val measured = naturalSizes[child]
                minimum(child, horizontal, if (horizontal) measured?.first ?: child.flexNode.layoutFrame.width else measured?.second ?: child.flexNode.layoutFrame.height, naturalSizes) + margin(child.flexNode, horizontal)
            }
            val gap = value(properties[if (horizontal) "columnGap" else "rowGap"] ?: properties["gap"])?.coerceAtLeast(0f) ?: 0f
            (if (row(view.flexNode) == horizontal && view.flexNode.flexWrap == FlexWrap.NOWRAP)
                sizes.sum() + gap * (sizes.size - 1).coerceAtLeast(0) else sizes.maxOrNull() ?: 0f) + padding(view.flexNode, horizontal)
        } else if (horizontal && view is RichTextView) minContentWidth(view, natural) else natural
        val specified = value(properties[if (horizontal) "width" else "height"])
        val maximum = value(properties[if (horizontal) "maxWidth" else "maxHeight"])
        return listOfNotNull(content, specified, maximum).minOrNull()?.coerceAtLeast(padding(view.flexNode, horizontal)) ?: 0f
    }

    private fun allocateTabPanel(container: ViewContainer<*, *>, children: List<DeclarativeBaseView<*, *>>): Boolean {
        val node = container.flexNode
        if (!node.styleHeight.isFinite() && !node.styleMaxHeight.isFinite()) return false
        val panel = children.firstOrNull {
            val properties = props(it)
            properties["__a2uiTabPanel"] == true && properties["visibility"] == true
        } ?: return false
        // Use the measured header, including theme-dependent height, and the actual
        // outer box. A max-height-only Tabs can still shrink to short content.
        val headerSpace = children.filterNot { props(it)["__a2uiTabPanel"] == true }.sumOf {
            (finite(it.flexNode.layoutFrame.height) + margin(it.flexNode, false)).toDouble()
        }.toFloat()
        val available = (finite(node.layoutFrame.height) - padding(node, false) - headerSpace - margin(panel.flexNode, false))
            .coerceAtLeast(0f)
        if (panel.flexNode.styleHeight.isNaN() && panel.flexNode.layoutFrame.height == available) return false
        return derive(panel, "height", available)
    }

    private fun allocate(container: ViewContainer<*, *>, naturalSizes: Map<DeclarativeBaseView<*, *>, Pair<Float, Float>>): Boolean {
        val properties = props(container)
        val node = container.flexNode
        val children = container.getSubviews().filter { it.flexNode.positionType != FlexPositionType.ABSOLUTE }
        if (properties["__a2uiLinear"] != true) return allocateTabPanel(container, children)
        val horizontal = row(node)
        val mainBound = bound(node, horizontal)
        val crossBound = bound(node, !horizontal)
        val gap = value(properties[if (horizontal) "columnGap" else "rowGap"] ?: properties["gap"])?.coerceAtLeast(0f) ?: 0f
        val items = children.map { child ->
            val childProps = props(child)
            val measured = naturalSizes[child]
            val natural = if (horizontal) measured?.first ?: child.flexNode.layoutFrame.width else measured?.second ?: child.flexNode.layoutFrame.height
            val weight = value(childProps["__a2uiWeight"])?.takeIf { it >= 0f }
            val basis = if (mainBound.definite && weight != null) 0f else finite(natural).coerceAtLeast(0f)
            val lower = minimum(child, horizontal, finite(natural), naturalSizes)
            val upper = value(childProps[if (horizontal) "maxWidth" else "maxHeight"]) ?: Float.POSITIVE_INFINITY
            A2UIDSLFlexItem(basis, lower, upper.coerceAtLeast(lower), if (mainBound.definite) weight ?: 0f else 0f,
                margin = margin(child.flexNode, horizontal))
        }
        val available = mainBound.limit?.let { (it - padding(node, horizontal)).coerceAtLeast(0f) }
        val target = if (mainBound.definite) available else available?.let { limit ->
            min(limit, items.sumOf { (it.basis.coerceIn(it.min, it.max) + it.margin).toDouble() }.toFloat() + gap * (items.size - 1).coerceAtLeast(0))
        }
        val sizes = solveDSLFlex(items, target, gap)
        val naturalTextWidth = usesNaturalTextWidth(container)
        var changed = false
        children.forEachIndexed { index, child ->
            val assigned = sizes[index]
            if (target != null) {
                changed = derive(child, if (horizontal) "width" else "height", assigned) || changed
            }
            if (naturalTextWidth && child is RichTextView) {
                // An ancestor Row may have just assigned this Column a new width.
                // Recompute the wrapping limit from that allocation, not from an
                // earlier cap on the child or from the width of the whole surface.
                changed = constrainNaturalTextWidth(child, container) || changed
            }
            val childProps = props(child)
            val crossKey = if (horizontal) "height" else "width"
            val align = if (child.flexNode.alignSelf == FlexAlign.AUTO) node.alignItems else child.flexNode.alignSelf
            if (crossBound.definite && align == FlexAlign.STRETCH && value(childProps[crossKey]) == null) {
                val crossAvailable = ((crossBound.limit ?: 0f) - padding(node, !horizontal) - margin(child.flexNode, !horizontal)).coerceAtLeast(0f)
                val lower = value(childProps[if (horizontal) "minHeight" else "minWidth"]) ?: 0f
                val upper = value(childProps[if (horizontal) "maxHeight" else "maxWidth"]) ?: Float.POSITIVE_INFINITY
                changed = derive(child, crossKey, crossAvailable.coerceIn(lower, upper.coerceAtLeast(lower))) || changed
            }
        }
        return changed
    }

    fun performLayout(componentProps: Map<Int, Map<String, Any?>>, layout: () -> Unit) {
        if (running) { pending = true; return }
        this.componentProps = componentProps.mapValues { it.value.toMap() }
        val views = componentProps.keys.mapNotNull(host.registry::getView)
        nodeViews.clear()
        viewProperties.clear()
        boundCache.clear()
        nodeViews[host.rootContainer.flexNode] = host.rootContainer
        this.componentProps.forEach { (tag, properties) ->
            host.registry.getView(tag)?.let { view ->
                nodeViews[view.flexNode] = view
                viewProperties[view] = properties
            }
        }
        running = true
        convergenceLimitReached = false
        var measured = false
        try {
            pending = false
            clearGaps()
            derived.keys.toList().forEach(::restoreDerived)
            minContentWidths.clear()
            nativeMeasurementsDirty = false
            prepare(views)
            fun measure() {
                allowHostPass = true
                try { layout() } finally { allowHostPass = false }
            }
            measure()
            val naturalSizes = views.associateWith { view -> view.flexNode.layoutFrame.let { it.width to it.height } }.toMutableMap()
            val containers = views.filterIsInstance<ViewContainer<*, *>>().sortedBy { container ->
                var depth = 0
                var parent = container.flexNode.parent
                while (parent != null && depth < 256) { depth++; parent = parent.parent }
                depth
            }
            repeat(4) { pass ->
                val beforeGap = gapMargins.mapValues { it.value.toMap() }
                clearGaps()
                var changed = false
                containers.forEach { changed = allocate(it, naturalSizes) || changed }
                applyGaps()
                changed = changed || beforeGap != gapMargins || pending || nativeMeasurementsDirty
                pending = false
                nativeMeasurementsDirty = false
                if (!changed) { measured = true; return }
                measure()
                views.filter { derived[it]?.containsKey("height") != true }.forEach { view ->
                    val previous = naturalSizes.getValue(view)
                    naturalSizes[view] = previous.first to view.flexNode.layoutFrame.height
                }
                if (pass == 3) {
                    convergenceLimitReached = true
                    KLog.e("A2UILayoutEffects", "Layout did not converge after 4 correction passes; tags=${containers.mapNotNull(host.registry::getTag)}, surfaceWidth=${host.surfaceWidth}, pending=$pending")
                }
            }
            measured = true
        } finally {
            try {
                if (measured) { host.commitLayout(); recordTextSignatures() }
            } finally { running = false; pending = false }
        }
    }

    private fun textSignature(view: RichTextView): List<Any?> {
        val signature = mutableListOf<Any?>(textInputs[view]?.version)
        var node: FlexNode? = view.flexNode
        repeat(64) {
            val current = node ?: return signature
            signature.add(current)
            signature.add(current.layoutFrame.width)
            signature.add(current.layoutFrame.height)
            signature.add(current.styleWidth)
            signature.add(current.styleHeight)
            signature.add(current.styleMaxWidth)
            sides(true).plus(sides(false)).forEach { side ->
                signature.add(current.getPadding(side))
                signature.add(current.getMargin(side))
            }
            node = current.parent
        }
        return signature
    }

    private fun textConstraintSignature(view: RichTextView): List<Any?> {
        val signature = mutableListOf<Any?>(textInputs[view]?.version, host.surfaceWidth)
        var node = view.flexNode.parent
        repeat(64) {
            val current = node ?: return signature
            signature.add(current)
            signature.add(current.styleWidth)
            signature.add(current.styleHeight)
            signature.add(current.styleMinWidth)
            signature.add(current.styleMinHeight)
            signature.add(current.styleMaxWidth)
            signature.add(current.styleMaxHeight)
            signature.add(current.flexDirection)
            signature.add(current.alignItems)
            sides(true).plus(sides(false)).forEach { side ->
                signature.add(current.getPadding(side))
                signature.add(current.getStyleBorderWithFallback(side, StyleSpace.Type.ALL))
                signature.add(current.getMargin(side))
            }
            node = current.parent
        }
        return signature
    }

    private fun recordTextSignatures() {
        textInputs.keys.filter { host.registry.getTag(it) != null }.forEach { textLayoutSignatures[it] = textSignature(it) }
    }

    fun updateTextInput(view: RichTextView, props: Map<String, Any?>, version: Long) {
        textInputs[view] = TextInput(props.toMap(), version)
    }

    fun correctText(view: RichTextView, props: Map<String, Any?>, version: Long) {
        val input = textInputs[view] ?: return
        if (input.version != version || input.props != props || host.registry.getTag(view) == null) return
        if (running || textLayoutSignatures[view] == textSignature(view) || componentProps.isEmpty()) return
        if (externalTextCorrections[view] == textConstraintSignature(view)) {
            KLog.e("A2UILayoutEffects", "Text correction already attempted for tag=${host.registry.getTag(view)}, version=$version; waiting for changed parent constraints or text input")
            return
        }
        pendingTextCorrections.add(view)
        if (textCorrectionScheduled) return
        textCorrectionScheduled = true
        host.rootContainer.getPager().addNextTickTask {
            textCorrectionScheduled = false
            val requests = pendingTextCorrections.toList()
            pendingTextCorrections.clear()
            var dirty = false
            requests.forEach { candidate ->
                val current = textInputs[candidate]
                val constraints = textConstraintSignature(candidate)
                if (current != null && host.registry.getTag(candidate) != null &&
                    textLayoutSignatures[candidate] != textSignature(candidate) && externalTextCorrections[candidate] != constraints) {
                    externalTextCorrections[candidate] = constraints
                    dirty = true
                }
            }
            if (dirty && !running) performLayout()
        }
    }

    fun addTaskWhenLayoutFinish(task: () -> Unit) = host.addTaskWhenLayoutFinish(task)

    fun performLayout() {
        if (running) {
            if (!allowHostPass || inHostPass) { pending = true; return }
            allowHostPass = false
        } else if (componentProps.isNotEmpty()) {
            performLayout(componentProps) { performHostLayout() }
            return
        }
        performHostLayout()
    }

    private fun performHostLayout() {
        if (inHostPass) { pending = true; return }
        inHostPass = true
        try {
            if (running) host.measureLayout() else host.performLayoutAndReportHeight()
        } finally { inHostPass = false }
    }
}
