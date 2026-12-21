package com.tencent.kuikly.a2ui.views

import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.views.DivView

internal actual fun createA2UIModalView(): DeclarativeBaseView<*, *> = object : DivView() {
    override fun viewName(): String = "KRModalView"

    override fun willInit() {
        super.willInit()
        attr {
            absolutePosition(0f, 0f, 0f, 0f)
            width(getPager().pageData.activityWidth)
            height(getPager().pageData.activityHeight)
        }
    }
}
