package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.tencent.kuikly.a2ui.components.chart.A2UIChartCoordinate
import com.tencent.kuikly.a2ui.components.chart.A2UIChartGeometry
import com.tencent.kuikly.a2ui.components.chart.A2UIChartPath
import com.tencent.kuikly.a2ui.components.chart.A2UIChartScene
import com.tencent.kuikly.a2ui.components.chart.A2UIChartModel as A2UIChartData
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRenderOptions as A2UIChartOptions
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRadarData as A2UIRadarData
import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.Easing
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.graphics.drawscope.DrawScope
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.graphics.drawscope.clipRect
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.layout.onSizeChanged
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.IntSize
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

internal class ChartAnimationHistory(private var hasRenderedData: Boolean = false) {
    fun advance(hasData: Boolean, animation: com.tencent.kuikly.a2ui.components.chart.A2UIChartRenderAnimationOptions): Boolean {
        val animate = hasData && animation.isActive && (!hasRenderedData || animation.animateDataChange)
        hasRenderedData = hasData
        return animate
    }
}

internal fun chartHitAtPixels(scene: A2UIChartScene, x: Float, y: Float, density: Float): com.tencent.kuikly.a2ui.components.chart.A2UIChartHit? =
    if (!density.isFinite() || density <= 0f) null else scene.hitTest(x / density, y / density)

/** Pure Kuikly Compose Canvas renderer; the shared scene also supplies the exact hit regions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ComposeChart(scope: A2UIComposeComponentScope) {
    val props = scope.properties
    val theme = scope.theme
    val type = (props["type"] as? String)?.takeIf { it in A2UIChartData.types } ?: "line"
    val options = A2UIChartOptions.from(props["options"], theme)
    val explicit = props["options"] as? Map<*, *> ?: emptyMap<Any?, Any?>()
    val series = if (type !in setOf("pie", "doughnut", "radar")) A2UIChartData.series(props["chartData"], theme) else emptyList()
    val slices = if (type in setOf("pie", "doughnut")) A2UIChartData.slices(props["chartData"], theme) else emptyList()
    val radar = if (type == "radar") A2UIChartData.radar(props["chartData"], theme) else A2UIRadarData()
    val hasData = when (type) {
        "pie", "doughnut" -> slices.any { it.value > 0f }
        "radar" -> radar.dimensions.size >= 3 && radar.series.isNotEmpty()
        else -> series.any { it.points.isNotEmpty() }
    }
    val animationKey = listOf(type, series.map { it.name to it.points.map { point -> Triple(point.label, point.x, point.y) } },
        slices.map { it.label to it.value }, radar.dimensions, radar.series.map { it.name to it.values })
    val progress = remember(scope.node.handle) { Animatable(if (options.animation.isActive && hasData) 0f else 1f) }
    val history = remember(scope.node.handle) { ChartAnimationHistory() }
    LaunchedEffect(animationKey, options.animation) {
        val animate = history.advance(hasData, options.animation)
        progress.snapTo(if (animate) 0f else 1f)
        if (animate) progress.animateTo(1f, tween(durationMillis = options.animation.durationMs, easing = Easing { options.animation.easing.apply(it) }))
    }
    fun themeColor(key: String, token: String): Color = Color(A2UIChartData.color(explicit[key] ?: props[key] ?: token, theme) ?: 0L)
    val textColor = themeColor("textColor", "chart_label")
    val fontSize = (number(explicit["fontSize"] ?: props["fontSize"]) ?: theme.shape("chart_font_size")).coerceAtLeast(1f)
    val lineWidth = (number(explicit["lineWidth"]) ?: theme.shape("chart_line_width")).coerceAtLeast(0f)
    val chartHeight = (number(props["height"]) ?: theme.shape("chart_height")).coerceAtLeast(0f)
    val title = props["title"] as? String ?: ""
    val density = LocalDensity.current.density
    var viewport by remember(scope.node.handle) { mutableStateOf(IntSize.Zero) }
    val scene = A2UIChartGeometry.build(type, viewport.width / density, viewport.height / density, options, series, slices, radar,
        padding = theme.shape("chart_padding"), pointRadius = theme.shape("chart_point_radius"),
        scatterRadius = theme.shape("chart_scatter_point_radius"), progress = progress.value)
    val latestScene by rememberUpdatedState(scene)
    val latestScope by rememberUpdatedState(scope)
    val touchEnabled = scope.node.action != null && scope.interactionEnabled(scope.node.validation.valid)
    val legend = when (type) {
        "pie", "doughnut" -> slices.map { it.label to it.color }
        "radar" -> radar.series.map { it.name to it.color }
        else -> series.map { it.name to it.color }
    }
    Column(scope.modifier.fillMaxWidth().height(chartHeight.dp).background(themeColor("backgroundColor", "transparent")).clipToBounds()) {
        if (title.isNotEmpty()) {
            val style = theme.typography("chart_title")
            Text(title, modifier = Modifier.padding(start = theme.shape("chart_padding").dp, bottom = theme.shape("chart_title_gap").dp),
                color = color(props["titleColor"] as? String ?: style["color"]?.toString() ?: "text_primary", theme),
                fontSize = (number(props["titleFontSize"] ?: style["fontSize"]) ?: 16f).sp,
                fontWeight = FontWeight((number(props["titleFontWeight"] ?: style["fontWeight"])?.toInt()
                    ?: (props["titleFontWeight"] ?: style["fontWeight"])?.toString()?.toIntOrNull() ?: 600).coerceIn(1, 1000)), maxLines = 1)
        }
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            Canvas(Modifier.fillMaxSize().onSizeChanged { viewport = it }.pointerInput(scope.node.handle, touchEnabled, density) {
                if (touchEnabled) detectTapGestures(onTap = { offset ->
                    if (chartHitAtPixels(latestScene, offset.x, offset.y, density) != null) latestScope.dispatchAction()
                })
            }) {
                drawChart(scene, type, options.smooth, lineWidth, density, themeColor("axisColor", "divider_soft"), themeColor("gridColor", "divider_default"))
            }
            scene.ticks.forEach { tick ->
                val radarLabel = type == "radar"
                val width = if (tick.xAxis) 64f else 42f
                val left = if (tick.xAxis) tick.position.x - width / 2f else tick.position.x - width - 2f
                val top = if (radarLabel || !tick.xAxis) tick.position.y - 9f else tick.position.y + 2f
                Text(tick.text, Modifier.offset(left.coerceIn(0f, (viewport.width / density - width).coerceAtLeast(0f)).dp, top.coerceAtLeast(0f).dp).width(width.dp),
                    color = textColor, fontSize = fontSize.sp, maxLines = 1,
                    textAlign = if (tick.xAxis) com.tencent.kuikly.compose.ui.text.style.TextAlign.Center else com.tencent.kuikly.compose.ui.text.style.TextAlign.End)
            }
            if (!hasData) Text(props["emptyText"] as? String ?: "暂无数据", Modifier.align(Alignment.Center), color = textColor, fontSize = fontSize.sp)
            if (hasData && type in setOf("pie", "doughnut") && options.centerText.isNotEmpty()) {
                Text(options.centerText, Modifier.align(Alignment.Center), color = textColor, fontSize = fontSize.sp, maxLines = 1)
            }
        }
        if (options.showLegend && legend.isNotEmpty()) {
            val legendPadding = (number(props["legendPadding"] ?: explicit["legendPadding"]) ?: theme.shape("chart_legend_padding")).coerceAtLeast(0f)
            val style = theme.typography("chart_legend")
            val legendColor = Color(A2UIChartData.color(explicit["textColor"] ?: props["textColor"] ?: style["color"], theme) ?: 0L)
            val legendSize = (number(explicit["fontSize"] ?: props["fontSize"] ?: style["fontSize"]) ?: fontSize).coerceAtLeast(1f)
            val legendWeight = (props["fontWeight"] ?: style["fontWeight"])?.toString()?.toIntOrNull() ?: 400
            FlowRow(Modifier.fillMaxWidth().padding(legendPadding.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                legend.forEach { (label, seriesColor) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(8.dp).background(Color(seriesColor)))
                        Text(label, color = legendColor, fontSize = legendSize.sp, fontWeight = FontWeight(legendWeight.coerceIn(1, 1000)), maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawChart(scene: A2UIChartScene, type: String, smooth: Boolean, lineWidth: Float, density: Float, axisColor: Color, gridColor: Color) {
    if (!scene.hasData) return
    fun A2UIChartCoordinate.offset() = Offset(x * density, y * density)
    fun drawSegments(points: List<A2UIChartCoordinate>, color: Color, width: Float) {
        points.zipWithNext().forEach { (from, to) -> drawLine(color, from.offset(), to.offset(), strokeWidth = width * density) }
    }
    scene.grid.forEach { drawSegments(it, gridColor, 1f) }
    scene.axes.forEach { drawSegments(it, axisColor, 1f) }
    clipRect(scene.plot.left * density, scene.plot.top * density, scene.plot.right * density, scene.plot.bottom * density) {
        scene.paths.forEach { item ->
            val stroke = chartPath(item, smooth && type in setOf("line", "area"), density, false)
            if (item.fill) drawPath(chartPath(item, smooth && type == "area", density, true), Color(item.color), alpha = if (type == "radar") 0.15f else 0.25f)
            if (lineWidth > 0f) drawPath(stroke, Color(item.color), style = Stroke(lineWidth * density))
        }
        scene.bars.forEach { bar ->
            if (bar.rect.width > 0f && bar.rect.height > 0f) drawRect(Color(bar.color), Offset(bar.rect.left * density, bar.rect.top * density), Size(bar.rect.width * density, bar.rect.height * density))
        }
        scene.sectors.forEach { sector ->
            if (sector.innerRadius > 0f) {
                val strokeWidth = sector.radius - sector.innerRadius
                val radius = sector.innerRadius + strokeWidth / 2f
                drawArc(Color(sector.color), sector.startAngle, sector.sweepAngle, false,
                    Offset((sector.center.x - radius) * density, (sector.center.y - radius) * density), Size(radius * 2f * density, radius * 2f * density), style = Stroke(strokeWidth * density))
            } else drawArc(Color(sector.color), sector.startAngle, sector.sweepAngle, true,
                Offset((sector.center.x - sector.radius) * density, (sector.center.y - sector.radius) * density), Size(sector.radius * 2f * density, sector.radius * 2f * density))
        }
        scene.markers.filter { it.visible && it.radius > 0f }.forEach { marker -> drawCircle(Color(marker.color), marker.radius * density, marker.position.offset()) }
    }
}

private fun chartPath(item: A2UIChartPath, smooth: Boolean, density: Float, fill: Boolean): Path = Path().apply {
    val first = item.points.firstOrNull() ?: return@apply
    moveTo(first.x * density, first.y * density)
    item.points.zipWithNext().forEach { (from, to) ->
        if (smooth) {
            val midpoint = ((from.x.toDouble() + to.x.toDouble()) / 2.0).toFloat()
            cubicTo(midpoint * density, from.y * density, midpoint * density, to.y * density, to.x * density, to.y * density)
        } else lineTo(to.x * density, to.y * density)
    }
    val baseline = item.baseline
    if (fill && baseline != null) {
        lineTo(item.points.last().x * density, baseline * density)
        lineTo(first.x * density, baseline * density)
        close()
    } else if (item.closed) close()
}
