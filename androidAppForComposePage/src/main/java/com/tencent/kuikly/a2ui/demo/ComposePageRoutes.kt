package com.tencent.kuikly.a2ui.demo

object ComposePageRoutes {
    val replicas: Map<String, String> = mapOf(
        "A2UISurfaceDemo" to "A2UIComposeSurfaceDemo",
        "A2UICaseList" to "A2UIComposeCaseList",
        "A2UIChartDemo" to "A2UIComposeChartDemo",
        "A2UITableDemo" to "A2UIComposeTableDemo",
        "A2UIRpcDemo" to "A2UIComposeRpcDemo",
        "A2UICustomDSL" to "A2UIComposeCustomDSL",
    )

    fun resolve(page: String): String = requireNotNull(replicas[page] ?: page.takeIf {
        it in replicas.values || it in ComposePageDemoActivity.COMPOSE_PAGES
    }) { "Unknown Compose page: $page" }
}
