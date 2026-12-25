package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.*

internal sealed interface SvgCommand {
    data class Move(val x: Float, val y: Float) : SvgCommand
    data class Line(val x: Float, val y: Float) : SvgCommand
    data class Cubic(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val x: Float, val y: Float) : SvgCommand
    data object Close : SvgCommand
}

/** SVG path data, not XML. Catalog icons use a 24 by 24 viewport and non-zero fill. */
internal object A2UIComposeSvg {
    private val numeric = Regex("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?")
    private const val commands = "MmLlHhVvCcSsQqTtAaZz"

    fun parse(raw: String): List<SvgCommand> {
        require(raw.length <= 65536) { "SVG path exceeds the input limit" }
        val result = ArrayList<SvgCommand>()
        var position = 0
        var x = 0.0; var y = 0.0; var startX = 0.0; var startY = 0.0
        var controlX = 0.0; var controlY = 0.0
        var previous = ' '; var command = ' '
        var allowComma = false
        fun whitespace() { while (position < raw.length && raw[position].isWhitespace()) position++ }
        fun separator() {
            whitespace()
            if (position < raw.length && raw[position] == ',') {
                require(allowComma) { "SVG command cannot begin with a comma" }
                position++; whitespace()
                require(position < raw.length && raw[position] != ',' && !raw[position].isLetter()) { "Invalid SVG separator" }
            }
        }
        fun value(flag: Boolean = false): Double {
            separator()
            allowComma = true
            if (flag) {
                require(position < raw.length && raw[position] in "01") { "SVG arc flags must be 0 or 1" }
                return (raw[position++] - '0').toDouble()
            }
            val match = numeric.find(raw, position)
            require(match != null && match.range.first == position) { "Invalid SVG coordinate at $position" }
            position = match.range.last + 1
            return match.value.toDouble().also { require(it.isFinite() && abs(it) <= 1_000_000) { "SVG coordinate exceeds the finite range" } }
        }
        fun add(item: SvgCommand) {
            require(result.size < 8192) { "SVG path exceeds the segment limit" }
            result.add(item)
        }
        fun cubic(x1: Double, y1: Double, x2: Double, y2: Double, endX: Double, endY: Double) {
            val values = listOf(x1, y1, x2, y2, endX, endY)
            require(values.all { it.isFinite() && abs(it) <= 100_000_000 }) { "SVG curve exceeds the finite range" }
            add(SvgCommand.Cubic(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), endX.toFloat(), endY.toFloat()))
        }
        whitespace()
        if (position == raw.length) return emptyList()
        require(raw[position] in "Mm") { "SVG path must begin with moveto" }
        while (position < raw.length) {
            whitespace()
            if (position == raw.length) break
            if (raw[position].isLetter()) {
                command = raw[position++]
                allowComma = false
                require(command in commands) { "Unsupported SVG command '$command'" }
            } else require(command != ' ' && command.uppercaseChar() != 'Z') { "Expected SVG command" }
            val relative = command.isLowerCase()
            val operation = command.uppercaseChar()
            val originX = if (relative) x else 0.0
            val originY = if (relative) y else 0.0
            when (operation) {
                'Z' -> { add(SvgCommand.Close); x = startX; y = startY }
                'M', 'L', 'T' -> {
                    val endX = originX + value(); val endY = originY + value()
                    when (operation) {
                        'M' -> { add(SvgCommand.Move(endX.toFloat(), endY.toFloat())); startX = endX; startY = endY }
                        'L' -> add(SvgCommand.Line(endX.toFloat(), endY.toFloat()))
                        else -> {
                            val cx = if (previous in "QT") 2 * x - controlX else x
                            val cy = if (previous in "QT") 2 * y - controlY else y
                            cubic(x + (cx - x) * 2 / 3, y + (cy - y) * 2 / 3,
                                endX + (cx - endX) * 2 / 3, endY + (cy - endY) * 2 / 3, endX, endY)
                            controlX = cx; controlY = cy
                        }
                    }
                    x = endX; y = endY
                }
                'H' -> { x = originX + value(); add(SvgCommand.Line(x.toFloat(), y.toFloat())) }
                'V' -> { y = originY + value(); add(SvgCommand.Line(x.toFloat(), y.toFloat())) }
                'C', 'S' -> {
                    val x1 = if (operation == 'C') originX + value() else if (previous in "CS") 2 * x - controlX else x
                    val y1 = if (operation == 'C') originY + value() else if (previous in "CS") 2 * y - controlY else y
                    val x2 = originX + value(); val y2 = originY + value()
                    val endX = originX + value(); val endY = originY + value()
                    cubic(x1, y1, x2, y2, endX, endY)
                    controlX = x2; controlY = y2; x = endX; y = endY
                }
                'Q' -> {
                    val cx = originX + value(); val cy = originY + value()
                    val endX = originX + value(); val endY = originY + value()
                    cubic(x + (cx - x) * 2 / 3, y + (cy - y) * 2 / 3,
                        endX + (cx - endX) * 2 / 3, endY + (cy - endY) * 2 / 3, endX, endY)
                    controlX = cx; controlY = cy; x = endX; y = endY
                }
                'A' -> {
                    val rx = value(); val ry = value(); val angle = value()
                    require(rx >= 0 && ry >= 0) { "SVG arc radii must be non-negative" }
                    val large = value(true) == 1.0; val sweep = value(true) == 1.0
                    val endX = originX + value(); val endY = originY + value()
                    arc(x, y, endX, endY, rx, ry, angle, large, sweep).forEach(::add)
                    x = endX; y = endY
                }
            }
            require(x.isFinite() && y.isFinite() && abs(x) <= 100_000_000 && abs(y) <= 100_000_000) { "SVG path exceeds the finite range" }
            previous = operation
            if (operation == 'M') command = if (relative) 'l' else 'L'
        }
        return result
    }

    private fun arc(x: Double, y: Double, endX: Double, endY: Double, radiusX: Double, radiusY: Double,
        degrees: Double, large: Boolean, sweep: Boolean): List<SvgCommand> {
        if (x == endX && y == endY) return emptyList()
        if (radiusX == 0.0 || radiusY == 0.0) return listOf(SvgCommand.Line(endX.toFloat(), endY.toFloat()))
        val angle = degrees % 360 * PI / 180
        val cosine = cos(angle); val sine = sin(angle)
        val dx = (x - endX) / 2; val dy = (y - endY) / 2
        val localX = cosine * dx + sine * dy; val localY = -sine * dx + cosine * dy
        var rx = radiusX; var ry = radiusY
        val scale = hypot(localX / rx, localY / ry)
        require(scale.isFinite() && scale > 0) { "SVG arc exceeds the numeric precision range" }
        if (scale > 1) { rx *= scale; ry *= scale }
        val nx = localX / rx; val ny = localY / ry
        val norm = hypot(nx, ny)
        val sign = if (large == sweep) -1 else 1
        val root = sqrt((1 - norm * norm).coerceAtLeast(0.0))
        val cx = sign * rx * (ny / norm) * root; val cy = -sign * ry * (nx / norm) * root
        val centerX = cosine * cx - sine * cy + (x + endX) / 2
        val centerY = sine * cx + cosine * cy + (y + endY) / 2
        val first = atan2((localY - cy) / ry, (localX - cx) / rx)
        var delta = atan2((-localY - cy) / ry, (-localX - cx) / rx) - first
        if (sweep && delta < 0) delta += 2 * PI
        if (!sweep && delta > 0) delta -= 2 * PI
        val count = ceil(abs(delta) / (PI / 2)).toInt().coerceIn(1, 4)
        fun point(t: Double) = (centerX + cosine * rx * cos(t) - sine * ry * sin(t)) to
            (centerY + sine * rx * cos(t) + cosine * ry * sin(t))
        fun tangent(t: Double) = (-cosine * rx * sin(t) - sine * ry * cos(t)) to
            (-sine * rx * sin(t) + cosine * ry * cos(t))
        return (0 until count).map { index ->
            val from = first + delta * index / count; val to = first + delta * (index + 1) / count
            val a = 4.0 / 3 * tan((to - from) / 4)
            val p = point(from); val q = if (index == count - 1) endX to endY else point(to)
            val t = tangent(from); val u = tangent(to)
            val values = listOf(p.first + a * t.first, p.second + a * t.second,
                q.first - a * u.first, q.second - a * u.second, q.first, q.second)
            require(values.all { it.isFinite() && abs(it) <= 100_000_000 }) { "SVG arc exceeds the finite range" }
            SvgCommand.Cubic(values[0].toFloat(), values[1].toFloat(), values[2].toFloat(), values[3].toFloat(), values[4].toFloat(), values[5].toFloat())
        }
    }
}

@Composable
internal fun ComposeSvg(scope: A2UIComposeComponentScope, raw: String) {
    val commands = remember(raw) { A2UIComposeSvg.parse(raw) }
    val tint = color(LocalA2UITextDefaults.current["color"] as? String ?: "text_primary", scope.theme)
    Canvas(scope.modifier.size(scope.theme.shape("icon_size").dp)) {
        val scale = min(size.width, size.height) / 24f
        val left = (size.width - 24 * scale) / 2; val top = (size.height - 24 * scale) / 2
        val path = Path()
        commands.forEach { command -> when (command) {
            is SvgCommand.Move -> path.moveTo(left + command.x * scale, top + command.y * scale)
            is SvgCommand.Line -> path.lineTo(left + command.x * scale, top + command.y * scale)
            is SvgCommand.Cubic -> path.cubicTo(left + command.x1 * scale, top + command.y1 * scale,
                left + command.x2 * scale, top + command.y2 * scale, left + command.x * scale, top + command.y * scale)
            SvgCommand.Close -> path.close()
        } }
        drawPath(path, tint)
    }
}
