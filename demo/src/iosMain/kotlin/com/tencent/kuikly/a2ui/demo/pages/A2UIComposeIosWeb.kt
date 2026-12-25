package com.tencent.kuikly.a2ui.demo.pages

import androidx.compose.runtime.Composable
import com.tencent.kuikly.a2ui.compose.A2UIComposeComponentScope
import com.tencent.kuikly.compose.extension.MakeKuiklyComposeNode
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.base.Attr
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.base.event.Event

private class ComposeWebAttr : Attr() {
    fun source(value: String) { "source" with value }
}

private class ComposeWebNode : DeclarativeBaseView<ComposeWebAttr, Event>() {
    override fun createAttr() = ComposeWebAttr()
    override fun createEvent() = Event()
    override fun viewName() = "A2UIComposeWebNative"
}

@Composable
internal fun ComposeIosWeb(scope: A2UIComposeComponentScope) {
    val source = scope.properties["source"] as? String ?: ""
    val height = (scope.properties["height"] as? Number)?.toFloat() ?: 240f
    MakeKuiklyComposeNode(factory = { ComposeWebNode() }, modifier = scope.modifier.fillMaxWidth().height(height.dp),
        viewInit = { getViewAttr().source(source) }, viewUpdate = { it.getViewAttr().source(source) })
}
