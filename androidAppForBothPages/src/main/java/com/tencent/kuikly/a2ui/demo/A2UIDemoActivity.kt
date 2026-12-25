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

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import androidx.appcompat.widget.AppCompatSpinner
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Both Pages Demo main Activity.
 *
 * Shows both A2UI integration paths side by side in the same App so users
 * can compare them without switching APKs. Each entry loads a minimal
 * single-card example:
 *   1. Kuikly 页面接入示例 → `KuiklyPageCardActivity`
 *   2. Native 页面接入示例 → `NativePageCardActivity`
 */
class A2UIDemoActivity : AppCompatActivity() {

    private lateinit var themeSpinner: AppCompatSpinner
    private lateinit var colorModeSpinner: AppCompatSpinner
    private val demoApplication: A2UIDemoApplication
        get() = application as A2UIDemoApplication
    private val themeListener: (Int) -> Unit = { themeSpinner.setSelection(it) }
    private val colorModeListener: (String) -> Unit = {
        colorModeSpinner.setSelection(if (it == "dark") 1 else 0)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F5F5F5"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val titleBar = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#7B1FA2"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(56)
            )
        }
        val titleText = TextView(this).apply {
            text = "A2UI · Both Pages"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, 0, 0)
            setSingleLine()
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ).apply { marginEnd = dp(208) }
        }
        titleBar.addView(titleText)
        val selectors = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(48),
                Gravity.END or Gravity.CENTER_VERTICAL
            ).apply { marginEnd = dp(12) }
        }
        themeSpinner = createHeaderSpinner(
            demoApplication.themeOptions.map { it.name },
            "选择应用主题", dp(104), demoApplication.selectedThemeIndex
        ) { position ->
            if (position != demoApplication.selectedThemeIndex) {
                demoApplication.selectTheme(position)
            }
        }
        colorModeSpinner = createHeaderSpinner(
            listOf("日间", "夜间"),
            "选择日夜模式", dp(72), if (demoApplication.colorMode == "dark") 1 else 0
        ) { position ->
            val mode = if (position == 1) "dark" else "light"
            if (mode != demoApplication.colorMode) {
                demoApplication.selectColorMode(mode)
            }
        }
        selectors.addView(themeSpinner)
        selectors.addView(colorModeSpinner, LinearLayout.LayoutParams(dp(72), dp(48)).apply {
            marginStart = dp(8)
        })
        titleBar.addView(selectors)
        rootLayout.addView(titleBar)

        val contentLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        contentLayout.addView(createDemoEntry(
            title = "Kuikly 页面接入示例",
            description = "Kuikly Page（KuiklyBaseView + @Page）承载一张 A2UI v1.0 天气卡片",
            iconText = "🧬",
            color = "#3F51B5"
        ) {
startActivity(Intent(this, KuiklyPageCardActivity::class.java))
        })

        contentLayout.addView(createDemoEntry(
            title = "Native 页面接入示例",
            description = "Native Activity + A2UISurfaceView 直接承载一张 A2UI v1.0 天气卡片",
            iconText = "🧱",
            color = "#455A64"
        ) {
startActivity(Intent(this, NativePageCardActivity::class.java))
        })

        contentLayout.addView(createDemoEntry(
            title = "纯 Kuikly Compose 接入示例",
            description = "独立 Compose controller；可与 DSL/native 页面往返对照",
            iconText = "C",
            color = "#00796B"
        ) {
            startActivity(Intent(this, ComposePageCardActivity::class.java))
        })

        rootLayout.addView(contentLayout)
        setContentView(rootLayout)
    }

    override fun onStart() {
        super.onStart()
        demoApplication.addThemeListener(themeListener)
        demoApplication.addColorModeListener(colorModeListener)
    }

    override fun onStop() {
        demoApplication.removeThemeListener(themeListener)
        demoApplication.removeColorModeListener(colorModeListener)
        super.onStop()
    }

    private fun createHeaderSpinner(
        options: List<String>, description: String, width: Int,
        selectedIndex: Int, onSelected: (Int) -> Unit
    ): AppCompatSpinner {
        return AppCompatSpinner(this, Spinner.MODE_DROPDOWN).apply {
            contentDescription = description
            prompt = description
            adapter = object : ArrayAdapter<String>(
                this@A2UIDemoActivity, android.R.layout.simple_spinner_item, options
            ) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    return (super.getView(position, convertView, parent) as TextView).apply {
                        text = "${getItem(position)} ▾"
                        textSize = 13f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.parseColor("#7B1FA2"))
                        gravity = Gravity.CENTER
                        setSingleLine()
                        setPadding(0, 0, 0, 0)
                    }
                }
            }.apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            val capsule = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(10).toFloat()
            }
            background = InsetDrawable(
                RippleDrawable(ColorStateList.valueOf(Color.parseColor("#227B1FA2")), capsule, null),
                0, dp(8), 0, dp(8)
            )
            setPadding(dp(8), 0, dp(8), 0)
            isSaveEnabled = false
            setSelection(selectedIndex)
            layoutParams = LinearLayout.LayoutParams(width, dp(48))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    onSelected(position)
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        }
    }

    private fun createDemoEntry(
        title: String,
        description: String,
        iconText: String,
        color: String,
        onClick: () -> Unit
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(12).toFloat()
            }
            elevation = dp(2).toFloat()
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.bottomMargin = dp(12)
            layoutParams = params
            setOnClickListener { onClick() }
        }

        val iconView = TextView(this).apply {
            text = iconText
            textSize = 28f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor(color))
                cornerRadius = dp(24).toFloat()
                alpha = 40
            }
            val size = dp(48)
            layoutParams = LinearLayout.LayoutParams(size, size)
        }
        card.addView(iconView)

        val textLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleView = TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#333333"))
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
        }
        val descView = TextView(this).apply {
            text = description
            setTextColor(Color.parseColor("#888888"))
            textSize = 13f
        }
        textLayout.addView(titleView)
        textLayout.addView(descView)
        card.addView(textLayout)

        val arrow = TextView(this).apply {
            text = "›"
            setTextColor(Color.parseColor("#CCCCCC"))
            textSize = 24f
        }
        card.addView(arrow)

        return card
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}
