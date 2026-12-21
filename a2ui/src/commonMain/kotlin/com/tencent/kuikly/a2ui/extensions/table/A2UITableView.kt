package com.tencent.kuikly.a2ui.extensions.table

import com.tencent.kuikly.a2ui.extensions.A2UIExtensionView
import com.tencent.kuikly.a2ui.dsl.A2UIRenderValues
import com.tencent.kuikly.core.base.Border
import com.tencent.kuikly.core.base.BorderStyle
import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.layout.FlexAlign
import com.tencent.kuikly.core.layout.Frame
import com.tencent.kuikly.core.pager.IPagerLayoutEventObserver
import com.tencent.kuikly.core.views.DivView
import com.tencent.kuikly.core.views.ScrollerAttr
import com.tencent.kuikly.core.views.ScrollerEvent
import com.tencent.kuikly.core.views.ScrollerView
import com.tencent.kuikly.core.views.TextView

internal class A2UITableView : DivView(), A2UIExtensionView, IPagerLayoutEventObserver {
    private var columns = emptyList<A2UITableColumn>()
    private var rows = emptyList<List<String>>()
    private var rawRows: Any? = null
    private var options = A2UITableOptions()
    private var visualProps = emptyMap<String, Any?>()
    private var rawOptions: Any? = null
    private val headerCells = mutableListOf<TextView>()
    private var action: (() -> Unit)? = null
    private var mounted = false
    private var horizontal: ScrollerView<ScrollerAttr, ScrollerEvent>? = null
    private var body: ScrollerView<ScrollerAttr, ScrollerEvent>? = null
    private var content: DivView? = null
    private val rowViews = mutableListOf<RowView>()
    private val columnCells = mutableListOf<Pair<Int, DivView>>()
    private var viewportHeight = 88f
    private var viewportWidth = 0f
    private var fixedHeight: Float? = null
    private var columnWidths = emptyList<Float>()
    private var offsetX = 0f
    private var offsetY = 0f
    private var restoreScroll = false
    private var generation = 0
    private var header: DivView? = null
    private var emptyView: TextView? = null

    private data class RowView(val view: DivView, val cells: List<TextView>)

    override fun didInit() {
        super.didInit()
        mounted = true
        getPager().addPagerLayoutEventObserver(this)
        rebuild()
    }

    override fun layoutFrameDidChanged(frame: Frame) {
        super.layoutFrameDidChanged(frame)
        acceptViewport(frame)
        updateViewport()
    }

    override fun onPagerWillCalculateLayoutFinish() = Unit

    override fun onPagerCalculateLayoutFinish() {
        val frame = horizontal?.flexNode?.layoutFrame ?: return
        acceptViewport(frame)
        updateViewport()
    }

    override fun onPagerDidLayout() = restoreScrollOffsets()

    private fun restoreScrollOffsets() {
        if (!restoreScroll || !mounted) return
        restoreScroll = false
        offsetX = offsetX.coerceIn(0f, (tableWidth() - viewportWidth).coerceAtLeast(0f))
        val contentHeight = if (rows.isEmpty() || columns.isEmpty()) options.rowHeight else rows.size * options.rowHeight
        val scrollingHeader = if (options.showHeader && !options.fixedHeader) options.headerHeight else 0f
        offsetY = offsetY.coerceIn(0f, (contentHeight + scrollingHeader - bodyHeight()).coerceAtLeast(0f))
        horizontal?.setContentOffset(offsetX, 0f)
        body?.setContentOffset(0f, offsetY)
    }

    override fun willRemoveFromParentView() {
        mounted = false
        generation++
        action = null
        getPager().removePagerLayoutEventObserver(this)
        super.willRemoveFromParentView()
    }

    override fun applyExtensionProps(props: Map<String, Any?>) {
        visualProps = visualProps + props
        if ("options" in props) rawOptions = props["options"]
        val nextColumns = if ("columns" in props) A2UITableData.columns(props["columns"]) else columns
        val nextOptions = A2UITableOptions.from(rawOptions, A2UIRenderValues.theme(visualProps))
        if ("rows" in props) rawRows = props["rows"]
        val nextRows = A2UITableData.rows(rawRows, nextColumns.size, nextOptions.emptyCellText)
        if (mounted && nextOptions != options) restoreScroll = true
        val structural = nextColumns != columns || nextOptions.showHeader != options.showHeader || nextOptions.fixedHeader != options.fixedHeader || nextRows.size != rows.size
        columns = nextColumns
        options = nextOptions
        rows = nextRows
        if ("height" in props) fixedHeight = (props["height"] as? Number)?.toFloat()?.takeIf { it.isFinite() && it >= 0f }
        val nextHeight = fixedHeight ?: A2UITableData.contentHeight(rows.size, columns.isNotEmpty(), options).coerceAtMost(options.maxHeight)
        if (nextHeight != viewportHeight) restoreScroll = true
        viewportHeight = nextHeight
        getViewAttr().height(viewportHeight)
        columnWidths = A2UITableData.widths(columns, viewportWidth, options.minColumnWidth)
        if (mounted) {
            if (structural) rebuild() else {
                updateRows()
                if (!flexNode.isDirty) restoreScrollOffsets()
            }
        }
    }

    override fun bindExtensionAction(action: (() -> Unit)?) { this.action = action }

    private fun <T : DeclarativeBaseView<*, *>> attach(parent: ViewContainer<*, *>, child: T, init: T.() -> Unit = {}): T {
        parent.addChild(child, init)
        val container = parent.realContainerView()
        container.insertDomSubView(child, container.getSubviews().lastIndex)
        return child
    }

    private fun remove(parent: ViewContainer<*, *>, child: DeclarativeBaseView<*, *>) {
        parent.removeDomSubView(child)
        parent.removeChild(child)
    }

    private fun rebuild() {
        val ctx = this
        val currentGeneration = ++generation
        horizontal?.let { remove(this, it) }
        rowViews.clear()
        columnCells.clear()
        headerCells.clear()
        header = null
        emptyView = null
        horizontal = attach(this, ScrollerView<ScrollerAttr, ScrollerEvent>()) {
            attr { flex(1f); flexDirectionRow() }
            event { scroll { if (ctx.generation == currentGeneration) ctx.offsetX = it.offsetX } }
        }
        content = attach(horizontal!!, DivView()) {
            attr { width(ctx.tableWidth()); height(ctx.viewportHeight) }
        }
        if (options.showHeader && options.fixedHeader) addHeader(content!!)
        body = attach(content!!, ScrollerView<ScrollerAttr, ScrollerEvent>()) {
            attr { width(ctx.tableWidth()); height(ctx.bodyHeight()) }
            event { scroll { if (ctx.generation == currentGeneration) ctx.offsetY = it.offsetY } }
        }
        if (options.showHeader && !options.fixedHeader) addHeader(body!!)
        if (rows.isEmpty() || columns.isEmpty()) {
            emptyView = attach(body!!, TextView()) {
                attr { text(ctx.options.emptyText); width(ctx.tableWidth()); height(ctx.options.rowHeight); textAlignCenter() }
            }
        } else {
            rows.forEach { row ->
                val rowView = attach(body!!, DivView()) {
                    attr { flexDirectionRow(); width(ctx.tableWidth()); height(ctx.options.rowHeight) }
                    event { click { if (ctx.mounted && ctx.generation == currentGeneration) ctx.action?.invoke() } }
                }
                val cells = columns.mapIndexed { cellIndex, column ->
                    addCell(rowView, cellIndex, column, options.rowHeight, row[cellIndex])
                }
                rowViews.add(RowView(rowView, cells))
            }
        }
        restoreScroll = true
        updateViewport()
        updateRows()
    }

    private fun addHeader(parent: ViewContainer<*, *>) {
        val ctx = this
        val next = attach(parent, DivView()) {
            attr { flexDirectionRow(); width(ctx.tableWidth()); height(ctx.options.headerHeight); backgroundColor(Color(ctx.options.headerColor)) }
        }
        header = next
        columns.forEachIndexed { index, column ->
            headerCells.add(addCell(next, index, column, options.headerHeight, column.title))
        }
    }

    private fun addCell(parent: DivView, index: Int, column: A2UITableColumn, cellHeight: Float, value: String): TextView {
        val ctx = this
        val cell = attach(parent, DivView()) {
            attr {
                width(ctx.columnWidths[index]); height(cellHeight)
                padding(ctx.options.cellPadding)
                justifyContentCenter()
                border(Border(if (ctx.options.bordered) A2UIRenderValues.theme(ctx.visualProps).shape("table_border_width") else 0f, BorderStyle.SOLID, A2UIRenderValues.themedColor("table_border", ctx.visualProps)))
                touchEnable(false)
            }
        }
        columnCells.add(index to cell)
        return attach(cell, TextView()) {
            attr {
                text(value); lines(1); touchEnable(false); alignSelf(FlexAlign.STRETCH)
                when (column.resolvedAlign) { "center" -> textAlignCenter(); "end" -> textAlignRight(); else -> textAlignLeft() }
            }
        }
    }

    private fun updateTextStyle(view: TextView, header: Boolean = false) {
        val resolver = A2UIRenderValues.theme(visualProps)
        val style = resolver.typography(if (header) "table_header" else "table_cell")
        val props = visualProps
        view.attr {
            fontSize(A2UIRenderValues.toFloat(props["fontSize"] ?: style["fontSize"]))
            lineHeight(A2UIRenderValues.toFloat(props["lineHeight"] ?: style["lineHeight"]))
            fontFamily((props["fontFamily"] ?: style["fontFamily"])?.toString() ?: "")
            "fontWeight" with A2UIRenderValues.fontWeight(props[if (header) "headerFontWeight" else "fontWeight"] ?: style["fontWeight"])
            letterSpacing(A2UIRenderValues.toFloat(props["letterSpacing"] ?: style["letterSpacing"]))
            color(A2UIRenderValues.themedColor(props[if (header) "headerTextColor" else "color"] ?: style["color"] ?: "text_primary", props))
        }
    }

    private fun updateRows() {
        val resolver = A2UIRenderValues.theme(visualProps)
        val currentOptions = options
        val props = visualProps
        header?.attr { height(currentOptions.headerHeight); backgroundColor(Color(currentOptions.headerColor)) }
        headerCells.forEach { updateTextStyle(it, true) }
        emptyView?.let { it.attr { height(currentOptions.rowHeight); text(currentOptions.emptyText) }; updateTextStyle(it) }
        columnCells.forEach { (_, cell) ->
            val isHeader = header?.getSubviews()?.any { it === cell } == true
            cell.attr {
                height(if (isHeader) currentOptions.headerHeight else currentOptions.rowHeight)
                padding(currentOptions.cellPadding)
                border(Border(if (currentOptions.bordered) resolver.shape("table_border_width") else 0f, BorderStyle.SOLID, A2UIRenderValues.themedColor("table_border", props)))
            }
        }
        rowViews.forEachIndexed { index, holder ->
            val row = rows.getOrNull(index) ?: return@forEachIndexed
            val background = if (options.striped && index % 2 == 1) Color(options.stripeColor) else A2UIRenderValues.themedColor("bg_primary", visualProps)
            holder.view.attr { height(currentOptions.rowHeight); backgroundColor(background) }
            holder.cells.forEachIndexed { cellIndex, cell -> cell.getViewAttr().text(row[cellIndex]); updateTextStyle(cell) }
        }
        updateViewport()
    }

    private fun acceptViewport(frame: Frame) {
        val nextHeight = if (frame.height.isFinite()) frame.height.coerceAtLeast(0f) else viewportHeight
        val nextWidth = if (frame.width.isFinite()) frame.width.coerceAtLeast(0f) else viewportWidth
        if (nextHeight != viewportHeight || nextWidth != viewportWidth) restoreScroll = true
        viewportHeight = nextHeight
        viewportWidth = nextWidth
        val nextWidths = A2UITableData.widths(columns, viewportWidth, options.minColumnWidth)
        if (nextWidths != columnWidths) {
            columnWidths = nextWidths
            restoreScroll = true
        }
    }

    private fun tableWidth(): Float = columnWidths.sum().coerceAtLeast(viewportWidth)
    private fun bodyHeight(): Float = (viewportHeight - if (options.showHeader && options.fixedHeader) options.headerHeight else 0f).coerceAtLeast(0f)
    private fun updateViewport() {
        content?.getViewAttr()?.height(viewportHeight)
        content?.getViewAttr()?.width(tableWidth())
        body?.getViewAttr()?.height(bodyHeight())
        body?.getViewAttr()?.width(tableWidth())
        header?.getViewAttr()?.width(tableWidth())
        emptyView?.getViewAttr()?.width(tableWidth())
        rowViews.forEach { it.view.getViewAttr().width(tableWidth()) }
        columnCells.forEach { (index, cell) -> cell.getViewAttr().width(columnWidths[index]) }
    }
}
