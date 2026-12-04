package com.tencent.kuikly.a2ui.extensions

import com.tencent.kuikly.a2ui.extensions.chart.A2UIChartExtension

internal object A2UIBuiltinExtensions {
    val components: List<A2UIComponentExtension> = listOf(A2UIChartExtension.descriptor)
}
