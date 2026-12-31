package com.tencent.kuikly.a2ui.extensions.chart

import com.tencent.kuikly.a2ui.extensions.A2UIExtensionView
import com.tencent.kuikly.a2ui.dsl.A2UIRenderValues
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.layout.FlexDirection
import com.tencent.kuikly.core.layout.FlexWrap
import com.tencent.kuikly.core.views.CanvasView
import com.tencent.kuikly.core.views.TextView
import com.tencent.kuiklybase.chart.config.ChartThemeOptions
import com.tencent.kuiklybase.chart.config.ScatterChartAttr
import com.tencent.kuikly.core.layout.FlexAlign
import com.tencent.kuikly.core.reactive.collection.ObservableList
import com.tencent.kuikly.core.reactive.handler.observableList
import com.tencent.kuikly.core.views.DivView
import com.tencent.kuiklybase.chart.area.AreaChartView
import com.tencent.kuiklybase.chart.bar.BarChartView
import com.tencent.kuiklybase.chart.config.AreaChartAttr
import com.tencent.kuiklybase.chart.config.BarChartAttr
import com.tencent.kuiklybase.chart.config.LineChartAttr
import com.tencent.kuiklybase.chart.core.cartesian.CartesianChartView
import com.tencent.kuiklybase.chart.line.LineChartView
import com.tencent.kuiklybase.chart.model.ChartSeries
import com.tencent.kuiklybase.chart.model.ChartSlice
import com.tencent.kuiklybase.chart.pie.PieChartView
import com.tencent.kuiklybase.chart.radar.RadarChartView
import com.tencent.kuiklybase.chart.model.RadarSeries
import com.tencent.kuiklybase.chart.scatter.ScatterChartView

internal class A2UIChartView : DivView(), A2UIExtensionView {
    private var series by observableList<ChartSeries>()
    private var slices by observableList<ChartSlice>()
    private var radarSeries by observableList<RadarSeries>()
    private var radarData = A2UIRadarData()
    private var chartType = "line"
    private var title = ""
    private var options = A2UIChartOptions()
    private var visualProps = emptyMap<String, Any?>()
    private var rawChartData: Any? = null
    private var rawOptions: Any? = null
    private var themeRevision: Long? = null
    private var suppressPaintAnimation = false
    private var mounted = false
    private var chart: DeclarativeBaseView<*, *>? = null
    private val legendContainers = mutableSetOf<ViewContainer<*, *>>()
    private var action: (() -> Unit)? = null

    override fun didInit() {
        super.didInit()
        mounted = true
        rebuildChart()
    }

    override fun applyExtensionProps(props: Map<String, Any?>) {
        visualProps = visualProps + props
        val resolver = A2UIRenderValues.theme(visualProps)
        getViewAttr().height(A2UIRenderValues.toFloat(visualProps["height"] ?: resolver.shape("chart_height")))
        if ("chartData" in props) rawChartData = props["chartData"]
        if ("options" in props) rawOptions = props["options"]
        val nextType = (props["type"] as? String)?.takeIf { it in A2UIChartData.types } ?: chartType
        val nextOptions = A2UIChartOptions.from(rawOptions, resolver)
        val rebuild = nextType != chartType || nextOptions.copy(ringWidth = options.ringWidth) != options
        val nextSeries = if (nextType !in setOf("pie", "doughnut", "radar")) A2UIChartData.series(rawChartData, resolver) else emptyList()
        val nextSlices = if (nextType == "pie" || nextType == "doughnut") A2UIChartData.slices(rawChartData, resolver) else emptyList()
        val nextRadar = if (nextType == "radar") A2UIChartData.radar(rawChartData, resolver) else A2UIRadarData()
        val valuesChanged = nextType != chartType ||
            nextSeries.map { it.name to it.points.map { point -> Triple(point.label, point.x, point.y) } } != series.map { it.name to it.points.map { point -> Triple(point.label, point.x, point.y) } } ||
            nextSlices.map { it.label to it.value } != slices.map { it.label to it.value } ||
            nextRadar.dimensions != radarData.dimensions || nextRadar.series.map { it.name to it.values } != radarData.series.map { it.name to it.values }
        val nextRevision = (props["__themeRevision"] as? Number)?.toLong() ?: resolver.revision
        if (valuesChanged) suppressPaintAnimation = false
        else if (mounted && themeRevision != nextRevision) suppressPaintAnimation = true
        themeRevision = nextRevision
        val hasData = hasRenderableData(nextType, nextSeries, nextSlices, nextRadar)
        if (mounted && (rebuild || nextOptions.animation.isActive && !hasData)) removeChart()
        chartType = nextType
        options = nextOptions
        if ("title" in props) title = props["title"] as? String ?: ""
        chart?.let(::configureChart)
        if (nextRadar != radarData) {
            val dataChanged = nextRadar.dimensions != radarData.dimensions || nextRadar.series.map { it.name to it.values } != radarData.series.map { it.name to it.values }
            radarData = nextRadar
            (chart as? RadarChartView)?.let {
                if (dataChanged) it.selection = null
                if (it.getViewAttr().dimensions.toList() != nextRadar.dimensions) {
                    it.getViewAttr().dimensions = ObservableList(nextRadar.dimensions.toMutableList())
                }
            }
            if (radarSeries.toList() != nextRadar.series) radarSeries = ObservableList(nextRadar.series.toMutableList())
        }
        if (series.toList() != nextSeries) series = ObservableList(nextSeries.toMutableList())
        if (slices.toList() != nextSlices) slices = ObservableList(nextSlices.toMutableList())
        if (mounted && chart == null) rebuildChart() else updateTitle()
    }

    override fun bindExtensionAction(action: (() -> Unit)?) {
        this.action = action
    }

    private fun updateTitle() {
        val current = chart ?: return
        configureChart(current)
        refreshChart(current)
    }

    private fun applyTheme(target: ChartThemeOptions) {
        val resolver = A2UIRenderValues.theme(visualProps)
        val explicit = rawOptions as? Map<*, *> ?: emptyMap<Any?, Any?>()
        fun color(key: String, token: String): Long = A2UIChartData.color(explicit[key] ?: visualProps[key] ?: token, resolver) ?: 0L
        target.primaryColor = color("primaryColor", "brand_primary")
        target.axisColor = color("axisColor", "divider_soft")
        target.gridColor = color("gridColor", "divider_default")
        target.textColor = color("textColor", "chart_label")
        target.backgroundColor = color("backgroundColor", "transparent")
        target.fontSize = A2UIRenderValues.toFloat(explicit["fontSize"] ?: visualProps["fontSize"] ?: resolver.shape("chart_font_size"))
        target.lineWidth = A2UIRenderValues.toFloat(explicit["lineWidth"] ?: resolver.shape("chart_line_width"))
    }

    private fun configureChart(current: DeclarativeBaseView<*, *>) {
        val resolver = A2UIRenderValues.theme(visualProps)
        when (current) {
            is CartesianChartView<*> -> current.getViewAttr().let {
                it.title = title
                it.legend.show = options.showLegend; it.legend.interactive = true
                it.grid.show = options.showGrid
                it.xAxis.show = options.showXAxis
                it.yAxis.show = options.showYAxis
                options.animation.applyTo(it.animation, chartType)
                if (suppressPaintAnimation) it.animation.animateDataChange = false
                applyTheme(it.theme)
                when (it) {
                    is LineChartAttr -> { it.smooth = options.smooth; it.showPoints = options.showPoints ?: true; it.pointRadius = resolver.shape("chart_point_radius") }
                    is AreaChartAttr -> { it.smooth = options.smooth; it.showPoints = options.showPoints ?: false; it.pointRadius = resolver.shape("chart_point_radius") }
                    is BarChartAttr -> { it.stacked = options.stacked; it.horizontal = options.horizontal }
                    is ScatterChartAttr -> it.pointRadius = resolver.shape("chart_scatter_point_radius")
                }
            }
            is PieChartView -> current.getViewAttr().let {
                it.title = title; it.legend.show = options.showLegend; it.legend.interactive = true
                options.animation.applyTo(it.animation, chartType)
                if (suppressPaintAnimation) it.animation.animateDataChange = false
                it.ringWidth = if (chartType == "doughnut") options.ringWidth else 0f
                it.centerText = options.centerText
                applyTheme(it.theme)
            }
            is RadarChartView -> current.getViewAttr().let {
                it.title = title; it.legend.show = options.showLegend; it.legend.interactive = true
                options.animation.applyTo(it.animation, chartType)
                if (suppressPaintAnimation) it.animation.animateDataChange = false
                applyTheme(it.theme)
            }
        }
    }

    private fun refreshChart(view: DeclarativeBaseView<*, *>, inLegend: Boolean = false) {
        val resolver = A2UIRenderValues.theme(visualProps)
        val props = visualProps
        if (view is TextView) {
            val isTitle = !inLegend && title.isNotEmpty() && view.getViewAttr().getProp("text") == title
            if (isTitle || inLegend) {
                val role = if (isTitle) "chart_title" else "chart_legend"
                val style = resolver.typography(role)
                val explicit = rawOptions as? Map<*, *>
                // KuiklyChart's interactive legend chips stay light even when the plot is dark.
                val ink = if (isTitle) props["titleColor"] ?: style["color"] else {
                    val token = resolver.value("typography.$role.color")
                    explicit?.get("textColor") ?: props["textColor"] ?: resolver.value("colors.$token.light")
                }
                view.attr {
                    fontSize(A2UIRenderValues.toFloat(if (isTitle) props["titleFontSize"] ?: style["fontSize"]
                        else explicit?.get("fontSize") ?: props["fontSize"] ?: style["fontSize"]))
                    lineHeight(A2UIRenderValues.toFloat(props["lineHeight"] ?: style["lineHeight"]))
                    fontFamily((props["fontFamily"] ?: style["fontFamily"])?.toString() ?: "")
                    "fontWeight" with A2UIRenderValues.fontWeight(props[if (isTitle) "titleFontWeight" else "fontWeight"] ?: style["fontWeight"])
                    color(A2UIRenderValues.themedColor(ink, props))
                    letterSpacing(A2UIRenderValues.toFloat(props["letterSpacing"] ?: style["letterSpacing"]))
                    if (isTitle) { marginBottom(resolver.shape("chart_title_gap")); marginLeft(resolver.shape("chart_padding")) }
                }
            }
        }
        if (view is ViewContainer<*, *>) {
            if (view.flexNode.flexDirection == FlexDirection.ROW && view.flexNode.flexWrap == FlexWrap.WRAP) legendContainers.add(view)
            if (view in legendContainers) {
                val legendPadding = A2UIRenderValues.toFloat(props["legendPadding"] ?: (rawOptions as? Map<*, *>)?.get("legendPadding") ?: resolver.shape("chart_legend_padding"))
                view.attr { padding(legendPadding) }
            }
            view.getSubviews().forEach { child ->
                if (view === chart) child.attr { backgroundColor(A2UIRenderValues.themedColor(props["backgroundColor"] ?: "transparent", props)) }
                refreshChart(child, inLegend || view in legendContainers)
            }
        }
        if (view is CanvasView) view.setFrameToRenderView(view.flexNode.layoutFrame)
    }

    private fun hasRenderableData(type: String, series: List<ChartSeries>, slices: List<ChartSlice>, radar: A2UIRadarData): Boolean =
        when (type) {
            "pie", "doughnut" -> slices.any { it.value > 0f }
            "radar" -> radar.dimensions.size >= 3 && radar.series.isNotEmpty()
            else -> series.any { it.points.isNotEmpty() }
        }

    private fun removeChart() {
        chart?.let {
            removeDomSubView(it)
            removeChild(it)
        }
        chart = null
        legendContainers.clear()
    }

    private fun rebuildChart() {
        removeChart()
        if (options.animation.isActive && !hasRenderableData(chartType, series, slices, radarData)) return
        val next: DeclarativeBaseView<*, *> = when (chartType) {
            "pie", "doughnut" -> PieChartView { slices }
            "area" -> AreaChartView { series }
            "bar" -> BarChartView { series }
            "scatter" -> ScatterChartView { series }
            "radar" -> RadarChartView { radarSeries }
            else -> LineChartView { series }
        }
        chart = next
        val ctx = this
        addChild(next, {
            next.attr {
                flex(1f)
                alignSelf(FlexAlign.STRETCH)
            }
            ctx.configureChart(next)
            when (next) {
                is CartesianChartView<*> -> {
                    next.attr {
                        this.title = ctx.title
                        legend.show = ctx.options.showLegend
                        legend.interactive = true
                        ctx.options.animation.applyTo(animation, ctx.chartType)
                        grid.show = ctx.options.showGrid
                        xAxis.show = ctx.options.showXAxis
                        yAxis.show = ctx.options.showYAxis
                        when (this) {
                            is LineChartAttr -> {
                                smooth = ctx.options.smooth
                                showPoints = ctx.options.showPoints ?: true
                            }
                            is AreaChartAttr -> {
                                smooth = ctx.options.smooth
                                showPoints = ctx.options.showPoints ?: false
                            }
                            is BarChartAttr -> {
                                stacked = ctx.options.stacked
                                horizontal = ctx.options.horizontal
                            }
                        }
                    }
                    next.event { pointClick { _, _, _ -> ctx.action?.invoke() } }
                }
                is PieChartView -> {
                    next.attr {
                        this.title = ctx.title
                        legend.show = ctx.options.showLegend
                        legend.interactive = true
                        ctx.options.animation.applyTo(animation, ctx.chartType)
                        ringWidth = if (ctx.chartType == "doughnut") ctx.options.ringWidth else 0f
                        centerText = ctx.options.centerText
                    }
                    next.event { sliceClick { _, _ -> ctx.action?.invoke() } }
                }
                is RadarChartView -> {
                    next.attr {
                        this.title = ctx.title
                        legend.show = ctx.options.showLegend
                        legend.interactive = true
                        ctx.options.animation.applyTo(animation, ctx.chartType)
                        dimensions.addAll(ctx.radarData.dimensions)
                    }
                    next.event { radarClick { _, _, _ -> ctx.action?.invoke() } }
                }
            }
        })
        insertDomSubView(next, getSubviews().lastIndex)
        updateTitle()
    }
}
