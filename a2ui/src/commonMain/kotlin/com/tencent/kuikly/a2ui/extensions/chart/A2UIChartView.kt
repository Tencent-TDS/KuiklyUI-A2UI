package com.tencent.kuikly.a2ui.extensions.chart

import com.tencent.kuikly.a2ui.extensions.A2UIExtensionView
import com.tencent.kuikly.core.base.DeclarativeBaseView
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
    private var mounted = false
    private var chart: DeclarativeBaseView<*, *>? = null
    private var action: (() -> Unit)? = null

    override fun didInit() {
        super.didInit()
        mounted = true
        rebuildChart()
    }

    override fun applyExtensionProps(props: Map<String, Any?>) {
        val nextType = (props["type"] as? String)?.takeIf { it in A2UIChartData.types } ?: chartType
        val nextOptions = if ("options" in props) A2UIChartOptions.from(props["options"]) else options
        val rebuild = nextType != chartType || nextOptions != options
        val nextSeries = if ("chartData" in props) A2UIChartData.series(props["chartData"]) else series.toList()
        val nextSlices = if ("chartData" in props) A2UIChartData.slices(props["chartData"]) else slices.toList()
        val nextRadar = if ("chartData" in props) A2UIChartData.radar(props["chartData"]) else radarData
        val hasData = hasRenderableData(nextType, nextSeries, nextSlices, nextRadar)
        if (mounted && (rebuild || nextOptions.animation.isActive && !hasData)) removeChart()
        chartType = nextType
        options = nextOptions
        if ("title" in props) title = props["title"] as? String ?: ""
        if (nextRadar != radarData) {
            radarData = nextRadar
            (chart as? RadarChartView)?.let {
                it.selection = null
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
        when (val current = chart) {
            is CartesianChartView<*> -> current.getViewAttr().title = title
            is PieChartView -> current.getViewAttr().title = title
            is RadarChartView -> current.getViewAttr().title = title
        }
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
            when (next) {
                is CartesianChartView<*> -> {
                    next.attr {
                        this.title = ctx.title
                        legend.show = ctx.options.showLegend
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
                        ctx.options.animation.applyTo(animation, ctx.chartType)
                        dimensions.addAll(ctx.radarData.dimensions)
                    }
                    next.event { radarClick { _, _, _ -> ctx.action?.invoke() } }
                }
            }
        })
        insertDomSubView(next, getSubviews().lastIndex)
    }
}
