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
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.Spinner
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatSpinner

/**
 * A2UI Test main Activity — the "kitchen-sink" test harness.
 *
 * Groups exposed here (kept out of the user-facing KuiklyPage/NativePage/Both apps
 * on purpose — those apps only ship polished integration examples):
 *  1. 示例展示 / 协议回归测试
 *  2. 函数测试 / 数据绑定测试
 *  3. A2UI 1.0 流式渲染测试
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

        // Title bar
        val titleBar = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#6200EE"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(56)
            )
        }
        val titleText = TextView(this).apply {
            text = "A2UI Test"
            setTextColor(Color.WHITE)
            textSize = 18f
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

        // Scrollable content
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

        contentLayout.addView(createSectionHeader("A2UI 1.0 测试"))

        contentLayout.addView(createDemoEntry(
            title = "今日日程",
            description = "内联 UI 与数据模型，展示 3 项日程及模板相对路径绑定",
            iconText = "Agenda",
            color = "#00B894"
        ) {
            startActivity(Intent(this, A2UIComponentTestActivity::class.java).apply {
                putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, "v1_0/a2ui_agenda")
                putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, "")
                putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME, "今日日程")
                putExtra(A2UIComponentTestActivity.EXTRA_TITLE_SUFFIX, "展示")
            })
        })
        contentLayout.addView(createDemoEntry(
            title = "重庆三日游",
            description = "旅行封面、三日行程标签、横向景点卡片与高德地图导航",
            iconText = "Travel",
            color = "#0984E3"
        ) {
            startActivity(Intent(this, A2UIComponentTestActivity::class.java).apply {
                putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, "v1_0/a2ui_examples")
                putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, "")
                putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME, "重庆三日游")
                putExtra(A2UIComponentTestActivity.EXTRA_SAMPLE_FILE, "travel-plan.json")
                putExtra(A2UIComponentTestActivity.EXTRA_TITLE_SUFFIX, "卡片展示")
            })
        })
        contentLayout.addView(createDemoEntry(
            title = "示例展示",
            description = "a2ui_examples：天气、表单、列表等 A2UI 1.0 示例",
            iconText = "Demo",
            color = "#0984E3"
        ) {
            startActivity(Intent(this, A2UIComponentTestActivity::class.java).apply {
                putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, "v1_0/a2ui_examples")
                putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, "")
                putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME, "A2UI 1.0")
                putExtra(A2UIComponentTestActivity.EXTRA_TITLE_SUFFIX, "示例展示")
            })
        })
        contentLayout.addView(createDemoEntry(
            title = "协议回归测试",
            description = "a2ui_v10_tests：Mixin、内联数据模型、RPC、多 Catalog 等协议测试",
            iconText = "1.0",
            color = "#6C5CE7"
        ) {
            startActivity(Intent(this, A2UIComponentTestActivity::class.java).apply {
                putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, "v1_0/a2ui_v10_tests")
                putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, "")
                putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME, "A2UI 1.0")
                putExtra(A2UIComponentTestActivity.EXTRA_TITLE_SUFFIX, "协议回归测试")
            })
        })
        contentLayout.addView(createDemoEntry(
            title = "函数测试",
            description = "A2UI 1.0 内建函数的 14 个分类入口",
            iconText = "fn",
            color = "#00B894"
        ) {
            startActivity(Intent(this, FunctionDemoActivity::class.java))
        })
        contentLayout.addView(createDemoEntry(
            title = "数据绑定测试",
            description = "A2UI 1.0 路径、模板、双向绑定等 12 项能力",
            iconText = "Data",
            color = "#0984E3"
        ) {
            startActivity(Intent(this, DataBindingDemoActivity::class.java))
        })
        contentLayout.addView(createDemoEntry(
            title = "流式渲染测试",
            description = "A2UI 1.0 分段、合并和组件合并后数据流式渲染",
            iconText = "流",
            color = "#FF6F3C"
        ) {
            startActivity(Intent(this, StreamingRenderDemoActivity::class.java))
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
                        setTextColor(Color.parseColor("#6200EE"))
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
                RippleDrawable(ColorStateList.valueOf(Color.parseColor("#226200EE")), capsule, null),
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

        // Icon circle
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

        // Text content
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

        // Arrow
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
