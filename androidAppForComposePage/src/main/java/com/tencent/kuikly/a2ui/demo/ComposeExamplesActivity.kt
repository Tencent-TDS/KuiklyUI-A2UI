package com.tencent.kuikly.a2ui.demo

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class ComposeExamplesActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F5F5F5"))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#009688"))
            setPadding(dp(24), dp(48), dp(24), dp(16))
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(this).apply {
            text = "←"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(0, 0, dp(12), 0)
            setOnClickListener { finish() }
        })
        titleRow.addView(TextView(this).apply {
            text = "Compose 页面接入示例"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        header.addView(titleRow)
        header.addView(TextView(this).apply {
            text = "Kuikly Compose · A2UIComposeSurface"
            textSize = 11f
            setTextColor(Color.parseColor("#B2DFDB"))
            setPadding(0, dp(4), 0, 0)
        })
        root.addView(header)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(16))
        }
        ComposePageDemoActivity.COMPOSE_PAGES.forEach { (route, title) ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = dp(8).toFloat()
                }
                elevation = dp(1).toFloat()
                setPadding(dp(12), dp(14), dp(12), dp(14))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    startActivity(Intent(this@ComposeExamplesActivity, ComposePageDemoActivity::class.java)
                        .putExtra(ComposePageDemoActivity.PAGE_EXTRA, route))
                }
            }
            card.addView(View(this).apply {
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#009688"))
                    cornerRadius = dp(3).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(dp(4), dp(36)).apply { marginEnd = dp(12) }
            })
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            texts.addView(TextView(this).apply {
                text = title
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#333333"))
            })
            texts.addView(TextView(this).apply {
                text = "宿主 Composition 直接渲染、更新与生命周期验证"
                textSize = 12f
                setTextColor(Color.parseColor("#888888"))
                setPadding(0, dp(3), 0, 0)
            })
            card.addView(texts)
            card.addView(TextView(this).apply {
                text = "›"
                textSize = 18f
                setTextColor(Color.parseColor("#CCCCCC"))
                setPadding(dp(8), 0, 0, 0)
            })
            content.addView(card)
        }
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
