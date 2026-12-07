package com.tencent.kuikly.a2ui.extensions.table

import com.tencent.kuikly.a2ui.extensions.A2UIExtensionInteraction
import com.tencent.kuikly.a2ui.extensions.A2UIExtensionInteractionView
import com.tencent.kuikly.a2ui.extensions.A2UIExtensionView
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

internal class A2UITableView : DivView(), A2UIExtensionView, A2UIExtensionInteractionView, IPagerLayoutEventObserver {
    private var columns = emptyList<A2UITableColumn>()
    private var rows = emptyList<A2UITableRow>()
    private var rawRows: Any? = null
    private var rowKey = "id"
    private var selected = emptyList<String>()
    private var options = A2UITableOptions()
    private var interaction: ((A2UIExtensionInteraction) -> Unit)? = null
    private var mounted = false
    private var horizontal: ScrollerView<ScrollerAttr, ScrollerEvent>? = null
    private var body: ScrollerView<ScrollerAttr, ScrollerEvent>? = null
    private var content: DivView? = null
    private val rowViews = mutableListOf<RowView>()
    private var viewportHeight = 320f
    private var viewportWidth = 0f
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
        if (frame.height.isFinite()) viewportHeight = frame.height.coerceAtLeast(0f)
        if (frame.width.isFinite()) viewportWidth = frame.width.coerceAtLeast(0f)
        updateViewport()
    }

    override fun onPagerWillCalculateLayoutFinish() = Unit

    override fun onPagerCalculateLayoutFinish() {
        val frame = horizontal?.flexNode?.layoutFrame ?: return
        if (frame.height.isFinite()) viewportHeight = frame.height.coerceAtLeast(0f)
        if (frame.width.isFinite()) viewportWidth = frame.width.coerceAtLeast(0f)
        updateViewport()
    }

    override fun onPagerDidLayout() {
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
        interaction = null
        getPager().removePagerLayoutEventObserver(this)
        super.willRemoveFromParentView()
    }

    override fun applyExtensionProps(props: Map<String, Any?>) {
        val nextColumns = if ("columns" in props) A2UITableData.columns(props["columns"]) else columns
        val nextOptions = if ("options" in props) A2UITableOptions.from(props["options"]) else options
        val nextKey = if ("rowKey" in props) (props["rowKey"] as? String)?.takeIf(String::isNotEmpty) ?: "id" else rowKey
        if ("rows" in props) rawRows = props["rows"]
        val nextRows = A2UITableData.rows(rawRows, nextColumns, nextKey, nextOptions.emptyCellText)
        val structural = nextColumns != columns || nextOptions != options || nextRows.map { it.key } != rows.map { it.key } || nextRows.size != rows.size
        columns = nextColumns
        options = nextOptions
        rowKey = nextKey
        rows = nextRows
        if ("selectedRowKeys" in props) selected = A2UITableData.selected(props["selectedRowKeys"])
        val validKeys = rows.mapNotNull { it.key }.toSet()
        selected = selected.filter { it in validKeys }
        if (options.selectionMode == "single") selected = selected.take(1)
        if (mounted) {
            if (structural) rebuild() else updateRows()
        }
    }

    override fun bindExtensionAction(action: (() -> Unit)?) = Unit
    override fun bindExtensionInteraction(handler: ((A2UIExtensionInteraction) -> Unit)?) { interaction = handler }

    internal fun selectRow(key: String) {
        if (!mounted || rows.none { it.key == key }) return
        selected = when (options.selectionMode) {
            "single" -> if (key in selected) emptyList() else listOf(key)
            "multiple" -> if (key in selected) selected - key else selected + key
            else -> selected
        }
        updateRows()
        val updates = if (options.selectionMode == "none") emptyMap() else mapOf("selectedRowKeys" to selected.toList())
        interaction?.invoke(A2UIExtensionInteraction(mapOf("rowKey" to key, "selectedRowKeys" to selected.toList()), updates))
    }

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
                attr { text(ctx.options.emptyText); width(ctx.tableWidth()); height(ctx.options.rowHeight); fontSize(14f); textAlignCenter() }
            }
        } else {
            rows.forEach { row ->
                val rowView = attach(body!!, DivView()) {
                    attr { flexDirectionRow(); width(ctx.tableWidth()); height(ctx.options.rowHeight) }
                    if (row.key != null) event { click { if (ctx.generation == currentGeneration) ctx.selectRow(row.key) } }
                }
                val cells = columns.mapIndexed { cellIndex, column ->
                    addCell(rowView, column, options.rowHeight, row.cells[cellIndex])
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
        columns.forEach { column ->
            addCell(next, column, options.headerHeight, column.title).getViewAttr().fontWeightSemiBold()
        }
    }

    private fun addCell(parent: DivView, column: A2UITableColumn, cellHeight: Float, value: String): TextView {
        val ctx = this
        val cell = attach(parent, DivView()) {
            attr {
                width(column.width); height(cellHeight)
                padding(ctx.options.cellPadding.coerceAtMost((cellHeight - 16f).coerceAtLeast(0f) / 2f))
                justifyContentCenter()
                if (ctx.options.bordered) border(Border(0.5f, BorderStyle.SOLID, Color(0xFFE5E7EBL)))
                touchEnable(false)
            }
        }
        return attach(cell, TextView()) {
            attr {
                text(value); lines(1); fontSize(14f); color(Color(0xFF262626L)); touchEnable(false); alignSelf(FlexAlign.STRETCH)
                when (column.align) { "center" -> textAlignCenter(); "end" -> textAlignRight(); else -> textAlignLeft() }
            }
        }
    }

    private fun updateRows() {
        rowViews.forEachIndexed { index, holder ->
            val row = rows.getOrNull(index) ?: return@forEachIndexed
            val background = when {
                row.key != null && row.key in selected -> options.selectedColor
                options.striped && index % 2 == 1 -> options.stripeColor
                else -> 0xFFFFFFFFL
            }
            holder.view.getViewAttr().backgroundColor(Color(background))
            holder.cells.forEachIndexed { cellIndex, cell -> cell.getViewAttr().text(row.cells[cellIndex]) }
        }
    }

    private fun tableWidth(): Float = columns.sumOf { it.width.toDouble() }.toFloat().coerceAtLeast(viewportWidth)
    private fun bodyHeight(): Float = (viewportHeight - if (options.showHeader && options.fixedHeader) options.headerHeight else 0f).coerceAtLeast(0f)
    private fun updateViewport() {
        content?.getViewAttr()?.height(viewportHeight)
        content?.getViewAttr()?.width(tableWidth())
        body?.getViewAttr()?.height(bodyHeight())
        body?.getViewAttr()?.width(tableWidth())
        header?.getViewAttr()?.width(tableWidth())
        emptyView?.getViewAttr()?.width(tableWidth())
        rowViews.forEach { it.view.getViewAttr().width(tableWidth()) }
    }
}
