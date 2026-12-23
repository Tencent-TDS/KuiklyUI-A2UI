package com.tencent.kuikly.a2ui.demo

import android.os.Bundle
import android.util.Size
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import com.tencent.kuikly.a2ui.render.android.A2UIKuiklyBaseViewSupport
import com.tencent.kuikly.core.render.android.expand.KuiklyBaseView

class ComposePageCardActivity : AppCompatActivity() {
    private var renderView: KuiklyBaseView? = null
    private var destroyed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = FrameLayout(this)
        setContentView(container)
        container.post {
            if (!destroyed) {
                val view = KuiklyBaseView(this, A2UIKuiklyBaseViewSupport.wrap())
                renderView = view
                container.addView(view, FrameLayout.LayoutParams(-1, -1))
                view.onAttach(contextCode = "", pageName = "A2UIComposeCoexistence", pageData = emptyMap<String, Any>(),
                    size = Size(container.width, container.height), assetsPath = null)
            }
        }
    }

    override fun onResume() { super.onResume(); renderView?.onResume() }
    override fun onPause() { super.onPause(); renderView?.onPause() }
    override fun onDestroy() {
        destroyed = true
        renderView?.onDetach()
        renderView = null
        super.onDestroy()
    }
}
