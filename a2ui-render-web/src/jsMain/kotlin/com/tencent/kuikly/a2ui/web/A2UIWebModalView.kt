package com.tencent.kuikly.a2ui.web

import com.tencent.kuikly.core.render.web.expand.components.KRView
import com.tencent.kuikly.core.render.web.export.IKuiklyRenderViewExport
import org.w3c.dom.HTMLElement

internal class A2UIWebModalView(
    private val root: HTMLElement,
    private val removed: (A2UIWebModalView) -> Unit,
    private val backing: IKuiklyRenderViewExport = KRView(),
) : IKuiklyRenderViewExport by backing {
    private var destroyed = false

    init {
        val element = backing.ele as HTMLElement
        element.setAttribute("role", "dialog")
        element.setAttribute("aria-modal", "true")
        element.setAttribute("data-a2ui-modal", "")
        element.style.setProperty("position", "fixed", "important")
        element.style.setProperty("top", "0", "important")
        element.style.setProperty("left", "0", "important")
        element.style.setProperty("width", "100vw", "important")
        element.style.setProperty("height", "100vh", "important")
        element.style.setProperty("z-index", "10000", "important")
        root.style.setProperty("overflow", "visible", "important")
        root.style.setProperty("z-index", "10000")
    }

    override fun onDestroy() {
        if (destroyed) return
        destroyed = true
        backing.onDestroy()
        removed(this)
    }
}
