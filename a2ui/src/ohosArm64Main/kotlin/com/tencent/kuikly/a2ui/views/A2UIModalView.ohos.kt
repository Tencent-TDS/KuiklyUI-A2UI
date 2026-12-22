package com.tencent.kuikly.a2ui.views

import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.views.ModalView

internal actual fun createA2UIModalView(): DeclarativeBaseView<*, *> = ModalView().apply { inWindow = true }
