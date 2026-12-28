/*
 * Tencent is pleased to support the open source community by making KuiklyUI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * Licensed under the License of KuiklyUI;
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://github.com/Tencent-TDS/KuiklyUI-A2UI/blob/main/LICENSE
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.demo

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Kuikly Page single-card sample.
 *
 * Opens the `A2UISurfaceDemo` Kuikly Page through KuiklyRenderViewBaseDelegator
 * (`:demo/pages/A2UISurfaceDemoPager`) so users can see the
 * Kuikly-hosted A2UI card scene running against the same base module the
 * dedicated KuiklyPage app uses.
 */
class KuiklyPageCardActivity : AppCompatActivity() {

    companion object {
        private const val PAGE_NAME = "A2UISurfaceDemo"
    }

    private val contextCodeHandler = ContextCodeHandler()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F5F5F5"))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#3F51B5"))
            setPadding(dp(24), dp(48), dp(24), dp(16))
        }
        val headerRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        headerRow.addView(TextView(this).apply {
            text = "←"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(Color.WHITE)
            setPadding(0, 0, dp(12), 0)
            setOnClickListener { finish() }
        })
        headerRow.addView(TextView(this).apply {
            text = "Kuikly 页面接入示例"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        header.addView(headerRow)
        header.addView(TextView(this).apply {
            text = "宿主：Kuikly Page（Delegator + @Page A2UISurfaceDemo）"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(Color.parseColor("#DDDDFF"))
            setPadding(0, dp(4), 0, 0)
        })
        root.addView(header)

        val container = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        root.addView(container)
        contextCodeHandler.openPage(
            container = container,
            moduleName = "",
            pageName = PAGE_NAME,
            pageData = emptyMap<String, Any>()
        )
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        contextCodeHandler.onResume()
    }

    override fun onPause() {
        super.onPause()
        contextCodeHandler.onPause()
    }

    override fun onDestroy() {
        contextCodeHandler.onDetach()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (!contextCodeHandler.onBackPressed()) super.onBackPressed()
    }
}
