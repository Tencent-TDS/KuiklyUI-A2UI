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
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * Theme Test Activity.
 * Displays the A2UI v0.9 protocol theme capabilities defined in `client setTheme`,
 * grouped by category. Selecting a capability opens [A2UIComponentTestActivity]
 * with the corresponding asset directory under
 * `assets/a2ui_theme_tests/<capabilityDir>/`.
 *
 * The 8 capability groups (mirroring the v0.9 protocol theme spec + regression edges):
 *  1. 客户端品牌角色 basic染色                     -> 01_primary_color_basic
 *  2. Agent identity: iconUrl / agentDisplayName -> 02_agent_identity
 *  3. Full theme + additionalProperties extras   -> 03_theme_all_fields
 *  4. Invalid 客户端品牌角色 fallback              -> 04_invalid_color_fallback
 *  5. Default theme (createSurface without theme) -> 05_default_no_theme
 *  6. Extreme colors (black / white 客户端品牌角色) -> 06_extreme_colors
 *  7. Button variant isolation (regression)      -> 07_button_variant_isolation
 *  8. Agent identity edge cases                  -> 08_agent_identity_edge
 */
class ThemeDemoActivity : AppCompatActivity() {

    companion object {
        private const val ROOT_DIR = "v0_9/a2ui_theme_tests"
        private const val TITLE_SUFFIX = "主题"
    }

    /** Single theme capability entry. */
    private data class ThemeEntry(
        val dir: String,
        val name: String,
        val desc: String,
        val color: String
    )

    /** A group of related capability entries. */
    private data class ThemeGroup(val title: String, val entries: List<ThemeEntry>)

    private val groups: List<ThemeGroup> = listOf(
        ThemeGroup("主题色渲染（客户端品牌角色）", listOf(
            ThemeEntry(
                "01_primary_color_basic",
                "客户端品牌角色 品牌角色与组件角色独立",
                "客户端 setTheme 仅覆盖品牌角色；Slider / CheckBox 跟随品牌，Button / Tabs / ChoicePicker 保持独立组件角色",
                "#E91E63"
            )
        )),
        ThemeGroup("身份归因（Identity & Attribution）", listOf(
            ThemeEntry(
                "02_agent_identity",
                "iconUrl + agentDisplayName",
                "身份信息由 Data Model 镜像展示，视觉主题由客户端实例 API 设置",
                "#6C5CE7"
            )
        )),
        ThemeGroup("完整主题（All Fields）", listOf(
            ThemeEntry(
                "03_theme_all_fields",
                "客户端品牌主题 + 身份与非视觉扩展",
                "身份与非视觉扩展保留在 JSON；品牌主题由客户端 setTheme 设置",
                "#F39C12"
            )
        )),
        ThemeGroup("非法 token（Invalid Tokens）", listOf(
            ThemeEntry(
                "04_invalid_color_fallback",
                "客户端非法主题配置应被拒绝",
                "本地主题配置测试连字符 / 数字开头 / 点号 / 大写 / 空格 / 空串拒绝；第七项为已知色值正向对照，JSON 全部有效",
                "#E74C3C"
            )
        )),
        ThemeGroup("默认主题（Default）", listOf(
            ThemeEntry(
                "05_default_no_theme",
                "客户端默认主题（无实例覆盖）",
                "不调用客户端覆盖接口，Button 与 Slider 分别使用默认组件与品牌角色",
                "#00BFFF"
            )
        )),
        ThemeGroup("极端色（Extreme Colors）", listOf(
            ThemeEntry(
                "06_extreme_colors",
                "Slider 品牌角色深浅色可读性",
                "仅观察 Slider 品牌进度与轨道的深浅色对比；按钮保持独立组件 token，深色值不等于纯黑",
                "#000000"
            )
        )),
        ThemeGroup("Button variant 隔离（Regression）", listOf(
            ThemeEntry(
                "07_button_variant_isolation",
                "各 Button variant 不受品牌单主色染色",
                "品牌角色修改不染色任何 Button variant；primary / default / borderless 各自继承独立背景和标题 token",
                "#E91E63"
            )
        )),
        ThemeGroup("Agent 身份边界（Identity Edge）", listOf(
            ThemeEntry(
                "08_agent_identity_edge",
                "超长名称 / emoji / data URI",
                "agentDisplayName 超长中英混排 + emoji，iconUrl 使用 data:image/png;base64,... 内联图片",
                "#009688"
            )
        ))
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildLayout())
    }

    private fun buildLayout(): View {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F5F5F5"))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // Header (magenta bar to distinguish from DataBindingDemo's blue)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#E91E63"))
            setPadding(dp(24), dp(48), dp(24), dp(16))
        }
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val backArrow = TextView(this).apply {
            text = "←"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(Color.WHITE)
            setPadding(0, 0, dp(12), 0)
            setOnClickListener { finish() }
        }
        val headerTitle = TextView(this).apply {
            text = "主题测试"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        headerRow.addView(backArrow)
        headerRow.addView(headerTitle)
        header.addView(headerRow)

        val headerSubtitle = TextView(this).apply {
            text = "客户端主题实例接口：配置、拒绝行为与角色隔离（JSON 不设置主题色）"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#FFE0EC"))
            setPadding(0, dp(4), 0, 0)
        }
        header.addView(headerSubtitle)
        rootLayout.addView(header)

        // Scrollable list
        val scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(16))
        }

        for (group in groups) {
            listContainer.addView(createSectionHeader(group.title, ::dp))
            for (entry in group.entries) {
                listContainer.addView(createThemeCard(entry, ::dp))
            }
        }

        scrollView.addView(listContainer)
        rootLayout.addView(scrollView)
        return rootLayout
    }

    private fun createSectionHeader(title: String, dp: (Int) -> Int): View {
        return TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(Color.parseColor("#555555"))
            typeface = Typeface.DEFAULT_BOLD
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.topMargin = dp(16)
            params.bottomMargin = dp(6)
            layoutParams = params
        }
    }

    private fun createThemeCard(entry: ThemeEntry, dp: (Int) -> Int): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(8).toFloat()
            }
            elevation = dp(1).toFloat()
            setPadding(dp(12), dp(14), dp(12), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { openThemeTest(entry) }
        }
        val indicator = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor(entry.color))
                cornerRadius = dp(3).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(4), dp(40)).apply {
                marginEnd = dp(12)
            }
        }
        card.addView(indicator)
        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val nameText = TextView(this).apply {
            text = entry.name
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(Color.parseColor("#333333"))
            typeface = Typeface.DEFAULT_BOLD
        }
        val descText = TextView(this).apply {
            text = entry.desc
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#888888"))
            setPadding(0, dp(3), 0, 0)
        }
        textColumn.addView(nameText)
        textColumn.addView(descText)
        card.addView(textColumn)
        val arrow = TextView(this).apply {
            text = "›"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(Color.parseColor("#CCCCCC"))
            setPadding(dp(8), 0, 0, 0)
        }
        card.addView(arrow)
        return card
    }

    private fun openThemeTest(entry: ThemeEntry) {
        val available = try {
            assets.list("$ROOT_DIR/${entry.dir}")?.any { it.endsWith(".json") } == true
        } catch (e: Exception) {
            false
        }
        if (!available) {
            Toast.makeText(this, "${entry.name} 暂未提供测试用例", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(this, A2UIComponentTestActivity::class.java).apply {
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, entry.dir)
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME, entry.name)
            putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, ROOT_DIR)
            putExtra(A2UIComponentTestActivity.EXTRA_TITLE_SUFFIX, TITLE_SUFFIX)
        }
        startActivity(intent)
    }
}
