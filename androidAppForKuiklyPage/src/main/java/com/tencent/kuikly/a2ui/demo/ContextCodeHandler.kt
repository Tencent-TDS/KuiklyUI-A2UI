package com.tencent.kuikly.a2ui.demo

import android.util.Size
import android.view.View
import android.view.ViewGroup
import com.tencent.kuikly.core.render.android.KuiklyRenderView
import com.tencent.kuikly.core.render.android.expand.KuiklyRenderViewBaseDelegator
import com.tencent.kuikly.core.render.android.expand.KuiklyRenderViewBaseDelegatorDelegate

/** Demo business host; A2UI installation is independent of this delegator. */
class ContextCodeHandler(
    delegate: KuiklyRenderViewBaseDelegatorDelegate = object : KuiklyRenderViewBaseDelegatorDelegate {
        override fun registerExternalRenderView(kuiklyRenderExport: com.tencent.kuikly.core.render.android.IKuiklyRenderExport) {
            com.tencent.kuikly.a2ui.render.android.A2UIRenderRegistration.register(kuiklyRenderExport)
        }
    }
) {
    val kuiklyRenderViewDelegator = KuiklyRenderViewBaseDelegator(delegate)

    private var opened = false
    private var closed = false
    private var attached = false
    private var containerView: ViewGroup? = null
    private var layoutListener: View.OnLayoutChangeListener? = null
    private var renderView: KuiklyRenderView? = null

    fun openPage(container: ViewGroup, moduleName: String, pageName: String, pageData: Map<String, Any>) {
        check(!closed) { "ContextCodeHandler has been detached" }
        check(!opened) { "Use a new ContextCodeHandler to open another page" }
        opened = true
        containerView = container
        val data = pageData.toMap()
        val attachWhenMeasured = {
            if (!closed && !attached && container.width > 0 && container.height > 0) {
                cancelLayoutListener()
                val existingChildren = (0 until container.childCount).map(container::getChildAt).toSet()
                attached = true
                try {
                    kuiklyRenderViewDelegator.onAttach(
                        container, moduleName, pageName, data, Size(container.width, container.height)
                    )
                    renderView = (0 until container.childCount).map(container::getChildAt)
                        .filterIsInstance<KuiklyRenderView>().firstOrNull { it !in existingChildren }
                } catch (error: Throwable) {
                    onDetach()
                    throw error
                }
            }
        }
        layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> attachWhenMeasured() }
        container.addOnLayoutChangeListener(layoutListener)
        attachWhenMeasured()
    }

    fun onResume() {
        if (!closed) kuiklyRenderViewDelegator.onResume()
    }

    fun onPause() {
        if (!closed) kuiklyRenderViewDelegator.onPause()
    }

    fun onBackPressed(): Boolean = !closed && attached && kuiklyRenderViewDelegator.onBackPressed()

    fun onDetach() {
        if (closed) return
        closed = true
        cancelLayoutListener()
        try {
            if (attached) kuiklyRenderViewDelegator.onDetach()
        } finally {
            renderView?.let { (it.parent as? ViewGroup)?.removeView(it) }
            renderView = null
            containerView = null
            attached = false
        }
    }

    private fun cancelLayoutListener() {
        layoutListener?.let { containerView?.removeOnLayoutChangeListener(it) }
        layoutListener = null
    }
}
