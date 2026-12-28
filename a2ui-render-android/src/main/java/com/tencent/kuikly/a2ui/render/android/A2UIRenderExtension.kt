package com.tencent.kuikly.a2ui.render.android

import com.tencent.kuikly.core.render.android.IKuiklyRenderExtension
import com.tencent.kuikly.core.render.android.KuiklyRenderViewFactory
import com.tencent.kuikly.core.render.android.export.IKuiklyRenderModuleExport

/** Process-global factories; Kuikly page-local registrations always take precedence. */
internal object A2UIRenderExtension : IKuiklyRenderExtension {
    override val id: String = "com.tencent.kuikly.a2ui"

    private val nestedScrollHostFactory = KuiklyRenderViewFactory({ A2UINestedScrollHostView(it) })
    private val scrollFactory = KuiklyRenderViewFactory({ A2UIScrollRenderView.create(it) })
    private val bridgeModuleFactory: () -> IKuiklyRenderModuleExport = { A2UIBridgeModule() }

    override fun renderViewFactory(viewName: String): KuiklyRenderViewFactory? = when (viewName) {
        A2UINestedScrollHostView.VIEW_NAME -> nestedScrollHostFactory
        A2UIScrollRenderView.VIEW_NAME -> scrollFactory
        else -> if (A2UIAndroidCustomViewRegistry.isRegistered(viewName)) {
            KuiklyRenderViewFactory({ A2UIAndroidCustomViewRegistry.createRegisteredView(viewName, it) })
        } else {
            null
        }
    }

    override fun moduleFactory(moduleName: String): (() -> IKuiklyRenderModuleExport)? =
        bridgeModuleFactory.takeIf { moduleName == A2UIBridgeModule.MODULE_NAME }
}
