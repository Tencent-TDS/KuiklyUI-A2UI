package com.tencent.kuikly.a2ui.render.android

import com.tencent.kuikly.core.render.android.IKuiklyRenderExport

/** Register from the host's existing custom View/Module export callback. */
object A2UIRenderRegistration {
    @JvmStatic
    fun register(export: IKuiklyRenderExport) {
        export.renderViewExport(A2UINestedScrollHostView.VIEW_NAME, { A2UINestedScrollHostView(it) })
        export.renderViewExport(A2UIScrollRenderView.VIEW_NAME, { A2UIScrollRenderView.create(it) })
        export.moduleExport(A2UIBridgeModule.MODULE_NAME) { A2UIBridgeModule() }
        for ((name, _) in A2UIAndroidCustomViewRegistry.snapshot()) {
            export.renderViewExport(name, { A2UIAndroidCustomViewRegistry.createRegisteredView(name, it) })
        }
    }
}
