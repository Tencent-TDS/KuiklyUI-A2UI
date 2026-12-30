package com.tencent.kuikly.a2ui.render.android

import android.content.Context
import com.tencent.kuikly.core.render.android.IKuiklyRenderExport
import com.tencent.kuikly.core.render.android.expand.component.list.KRRecyclerView
import com.tencent.kuikly.core.render.android.export.IKuiklyRenderViewExport
import org.json.JSONObject
import java.util.WeakHashMap

internal class A2UIScrollRenderView private constructor(
    private val recycler: KRRecyclerView,
) : IKuiklyRenderViewExport by recycler {
    override fun setProp(propKey: String, propValue: Any): Boolean {
        val handled = recycler.setProp(propKey, propValue)
        if (propKey == "nestedScroll") {
            val json = JSONObject(propValue.toString())
            modes[recycler] = json.optString("forward", "SELF_FIRST") to json.optString("backward", "SELF_FIRST")
        }
        return handled
    }

    override fun resetProp(propKey: String): Boolean {
        if (propKey == "nestedScroll") modes.remove(recycler)
        return recycler.resetProp(propKey)
    }

    override fun onDestroy() {
        modes.remove(recycler)
        recycler.onDestroy()
    }

    companion object {
        const val VIEW_NAME = "A2UIListScrollView"

        private val modes = WeakHashMap<KRRecyclerView, Pair<String, String>>()

        fun mode(view: KRRecyclerView, delta: Int): String {
            val pair = modes[view] ?: return "SELF_FIRST"
            return if (delta > 0) pair.first else pair.second
        }

        fun create(context: Context): IKuiklyRenderViewExport = A2UIScrollRenderView(KRRecyclerView(context))

        fun install(export: IKuiklyRenderExport) {
            export.renderViewExport(VIEW_NAME, ::create)
        }
    }
}
