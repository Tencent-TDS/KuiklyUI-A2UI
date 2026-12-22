/*
 * Tencent is pleased to support the open source community by making KuiklyUI-A2UI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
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
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * A2UI NativePage Demo main Activity.
 *
 * Every entry below hosts A2UI through the classic *Native View* integration
 * path: an `A2UISurfaceView` embedded directly inside a plain Android
 * Activity's view tree, driven imperatively via `writeStream()` /
 * `finishStream()`.
 *
 * Group 1 — Native 页面接入示例：
 *   卡片场景接入示例 / 自定义函数示例 / 自定义组件示例 / 自定义 Icon 图片
 * Group 2 — 组件展示：v1.0 协议的 18 个语义化组件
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
            setBackgroundColor(Color.parseColor("#455A64"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(56)
            )
        }
        val titleText = TextView(this).apply {
            text = "A2UI · Native Page"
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

        val scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val contentLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(16))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // ===== Group 1: Native 页面接入示例 =====
        contentLayout.addView(createSectionHeader("Native 页面接入示例"))

        contentLayout.addView(createDemoEntry(
            title = "卡片场景接入示例",
            description = "在 Android Activity 里直接嵌入 A2UISurfaceView，通过 writeStream() 追加 A2UI 卡片",
            iconText = "🧬",
            color = "#455A64"
        ) {
            startActivity(Intent(this, NativeCardDemoActivity::class.java))
        })

        contentLayout.addView(createDemoEntry(
            title = "自定义函数示例",
            description = "注册 string/boolean/number/void 返回类型的自定义函数，验证表达式求值、check 条件、action 触发",
            iconText = "⚡",
            color = "#00897B"
        ) {
            startActivity(Intent(this, CustomFunctionDemoActivity::class.java))
        })

        contentLayout.addView(createDemoEntry(
            title = "自定义组件示例",
            description = "注册 A2UIWeb (WebView) 和 MyA2UIView (简单视图) 自定义组件，覆盖 setProp/Shadow 完整链路",
            iconText = "🧩",
            color = "#6200EE"
        ) {
            startActivity(Intent(this, CustomComponentDemoActivity::class.java))
        })

        contentLayout.addView(createDemoEntry(
            title = "自定义 Icon 图片",
            description = "通过 A2UIIconRegistry 注册业务侧 Icon 图片，替换协议内建的 emoji / unicode 字形",
            iconText = "🖼️",
            color = "#D81B60"
        ) {
            startActivity(Intent(this, CustomIconDemoActivity::class.java))
        })

        contentLayout.addView(createDemoEntry(
            title = "RPC 回路 Demo (Native)",
            description = "用 A2UISurfaceView.rpcEnvelopeOutboundHandler + instanceId 跑一遍 callAgentFunction / callRendererFunction 双向回路，验证 PR-6d native-page RPC 通道",
            iconText = "🔁",
            color = "#1A73E8"
        ) {
            startActivity(Intent(this, NativeRpcDemoActivity::class.java))
        })

        // ===== Group 2: 组件展示 =====
        contentLayout.addView(createSectionHeader("组件展示"))

        contentLayout.addView(createDemoEntry(
            title = "组件展示",
            description = "展示 A2UI v1.0 协议语义化组件：Text、Row、Column、Card 等 18 个组件",
            iconText = "🔧",
            color = "#F39C12"
        ) {
            startActivity(Intent(this, ComponentDemoActivity::class.java))
        })

        scrollView.addView(contentLayout)
        rootLayout.addView(scrollView)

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
                        setTextColor(Color.parseColor("#455A64"))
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
                RippleDrawable(ColorStateList.valueOf(Color.parseColor("#22455A64")), capsule, null),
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

    private fun createSectionHeader(title: String): View {
        return TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#555555"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.topMargin = dp(16)
            params.bottomMargin = dp(8)
            layoutParams = params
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
            val bg = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(12).toFloat()
            }
            background = bg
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
            val iconBg = GradientDrawable().apply {
                setColor(Color.parseColor(color))
                cornerRadius = dp(24).toFloat()
                alpha = 40
            }
            background = iconBg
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
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val descView = TextView(this).apply {
            text = description
            setTextColor(Color.parseColor("#888888"))
            textSize = 13f
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.topMargin = dp(4)
            layoutParams = params
        }
        textLayout.addView(titleView)
        textLayout.addView(descView)
        card.addView(textLayout)

        val arrow = TextView(this).apply {
            text = "›"
            setTextColor(Color.parseColor("#CCCCCC"))
            textSize = 24f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        card.addView(arrow)

        return card
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}
