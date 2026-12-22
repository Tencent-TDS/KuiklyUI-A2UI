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

package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.dsl.embed.A2UISurface
import com.tencent.kuikly.a2ui.dsl.embed.A2UISurfaceDSLView
import com.tencent.kuikly.a2ui.extensions.A2UIComponentExtension
import com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry
import com.tencent.kuikly.a2ui.extensions.A2UIExtensionView
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.core.annotations.Page
import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.base.ViewBuilder
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.nvi.serialization.json.JSONArray
import com.tencent.kuikly.core.pager.Pager
import com.tencent.kuikly.core.reactive.handler.observable
import com.tencent.kuikly.core.views.DivView
import com.tencent.kuikly.core.views.InputView
import com.tencent.kuikly.core.views.RichText
import com.tencent.kuikly.core.views.Scroller
import com.tencent.kuikly.core.views.TextView
import com.tencent.kuikly.core.views.compose.Button
import com.tencent.kuikly.core.views.layout.Row

@Page("A2UICustomDSL")
class A2UICustomDSLPager : Pager() {
    private var surface: A2UISurfaceDSLView? = null
    private var lastAction by observable("点击提交才发送标准 action；普通输入只更新模型")
    private var modelPreview by observable("等待 sendDataModel 用户编辑回调")
    private var controlStatus by observable("公共 Kotlin 组件，无需平台原生注册")
    private var revision = 0
    private var alternatePath = false
    private var literal = false
    private var actionEnabled = true
    private var deleted = false
    private var registrationSucceeded = false

    override fun willInit() {
        super.willInit()
        registrationSucceeded = A2UICustomDSLDemo.registered
        if (!registrationSucceeded) {
            controlStatus = "MyA2UIDSLView 注册失败，请检查重复 catalog / component / viewName；已停止创建演示表面"
            modelPreview = "组件未注册，不执行任何自定义组件逻辑"
        }
    }

    override fun body(): ViewBuilder {
        val ctx = this
        return {
            attr { backgroundColor(Color.WHITE); flexDirectionColumn(); padding(12f) }
            RichText { attr { text("Kuikly DSL · 自定义组件与双向绑定"); fontSize(19f); marginBottom(8f) } }
            RichText { attr { text(ctx.controlStatus); fontSize(12f); marginBottom(6f) } }
            listOf("模型更新", "切换绑定路径", "字面量 / 恢复", "action 开 / 关", "删除 / 重建表面").chunked(2).forEach { controls ->
                Row {
                    attr { marginBottom(6f) }
                    controls.forEach { title ->
                        Button {
                            attr {
                                height(38f); flex(1f); marginRight(6f); borderRadius(6f); backgroundColor(Color(0xFF4F46E5L))
                                titleAttr { text(title); color(Color.WHITE); fontSize(12f) }
                            }
                            event { click { ctx.control(title) } }
                        }
                    }
                }
            }
            Scroller {
                attr { flex(1f); flexDirectionColumn() }
                RichText { attr { text("Action：${ctx.lastAction}"); fontSize(12f); marginBottom(8f) } }
                RichText { attr { text("sendDataModel 回调：${ctx.modelPreview}"); fontSize(11f); marginBottom(10f) } }
                if (ctx.registrationSucceeded) {
                    A2UISurface {
                        attr { protocolConfig(A2UIProtocolVersion.V1_0, strict = true) }
                        event {
                            action { _, _, json -> ctx.lastAction = json }
                            dataModelChanged { json, key -> ctx.modelPreview = "$key → $json" }
                        }
                        ctx.surface = this
                        A2UICustomDSLDemo.initialMessages(ctx.revision).forEach { writeStream(it) }
                        finishStream()
                    }
                }
            }
        }
    }

    private fun control(title: String) {
        if (!registrationSucceeded) return
        val target = surface ?: return
        if (title == "删除 / 重建表面") {
            deleted = !deleted
            if (deleted) {
                target.writeStream(A2UICustomDSLDemo.deleteMessage())
                controlStatus = "已发送标准 deleteSurface；旧组件 writer 与 action 已失效"
            } else {
                alternatePath = false
                literal = false
                actionEnabled = true
                A2UICustomDSLDemo.initialMessages(revision).forEach { target.writeStream(it) }
                modelPreview = "新表面等待用户编辑回调"
                controlStatus = "已重建表面，注册仍使用进程级单例"
            }
            target.finishStream()
            return
        }
        if (deleted) {
            controlStatus = "请先重建表面"
            return
        }
        when (title) {
            "模型更新" -> {
                revision++
                target.writeStream(A2UICustomDSLDemo.modelMessage(revision))
                controlStatus = "已发送第 $revision 轮 updateDataModel；两组件、标准控件与模板由模型刷新"
            }
            "切换绑定路径" -> {
                alternatePath = !alternatePath
                literal = false
                target.writeStream(A2UICustomDSLDemo.editorMessage(alternatePath, literal, actionEnabled))
                controlStatus = "编辑器绑定 ${if (alternatePath) "/alternate" else "/form"}；镜像与标准控件仍绑定 /form"
            }
            "字面量 / 恢复" -> {
                literal = !literal
                target.writeStream(A2UICustomDSLDemo.editorMessage(alternatePath, literal, actionEnabled))
                controlStatus = if (literal) "编辑器已换成字面量，无反向写入路径；镜像保留模型绑定" else "编辑器已恢复 @path"
            }
            "action 开 / 关" -> {
                actionEnabled = !actionEnabled
                target.writeStream(A2UICustomDSLDemo.editorMessage(alternatePath, literal, actionEnabled))
                controlStatus = "完整 updateComponents definition：action ${if (actionEnabled) "已恢复" else "已省略（renderer 替换语义）"}"
            }
        }
        target.finishStream()
    }
}

internal object A2UICustomDSLDemo {
    const val CATALOG_ID = "demo_dsl_custom_catalog_v1_0.json"
    const val COMPONENT = "MyA2UIDSLView"
    const val SURFACE_ID = "custom-dsl"
    val registered = A2UIExtensionRegistry.register(A2UIComponentExtension(
        catalogId = CATALOG_ID,
        name = COMPONENT,
        viewName = COMPONENT,
        defaultProps = mapOf("mode" to "editor", "title" to "DSL 编辑器", "name" to "", "count" to 0,
            "enabled" to false, "labels" to emptyList<String>(), "payload" to null, "touchEnable" to 0),
        writableProperties = mapOf("name" to "string", "count" to "number", "enabled" to "boolean",
            "labels" to "stringList", "payload" to "json"),
        creator = { MyA2UIDSLView() },
    ))

    fun deleteMessage(): String = """
        {
          "version": "1.0",
          "deleteSurface": {
            "surfaceId": "$SURFACE_ID"
          }
        }
    """.trimIndent()

    fun modelMessage(revision: Int): String = """
        {
          "version": "1.0",
          "updateDataModel": {
            "surfaceId": "$SURFACE_ID",
            "value": {
              "sharedTitle": "共享绝对路径标题 · 第 $revision 轮",
              "form": {
                "name": "Hello DSL · $revision",
                "count": ${3.5 + revision},
                "enabled": true,
                "labels": ["Kotlin"],
                "payload": {
                  "name": "Hello DSL · $revision",
                  "items": [1, false, {"nested": true}]
                }
              },
              "alternate": {
                "name": "另一个模型路径 · $revision",
                "count": ${8 + revision},
                "enabled": false,
                "labels": ["Kotlin"],
                "payload": {
                  "name": "另一个模型路径 · $revision",
                  "items": [1, false, {"nested": true}]
                }
              },
              "rows": [
                {
                  "name": "第一行 · $revision",
                  "count": ${1 + revision},
                  "enabled": true,
                  "labels": ["Kotlin"],
                  "payload": {
                    "name": "第一行 · $revision",
                    "items": [1, false, {"nested": true}]
                  }
                },
                {
                  "name": "第二行 · $revision",
                  "count": ${2 + revision},
                  "enabled": false,
                  "labels": ["Kotlin"],
                  "payload": {
                    "name": "第二行 · $revision",
                    "items": [1, false, {"nested": true}]
                  }
                }
              ]
            }
          }
        }
    """.trimIndent()

    fun editorMessage(alternatePath: Boolean, literal: Boolean, action: Boolean): String {
        val prefix = if (alternatePath) "/alternate" else "/form"
        val actionJson = when {
            !action -> ""
            literal -> """
                ,
                "action": {
                  "event": {
                    "name": "submit_dsl",
                    "context": {
                      "name": "只读字面量",
                      "count": 9,
                      "enabled": false,
                      "labels": ["Kotlin"],
                      "payload": {
                        "name": "只读字面量",
                        "items": [1, false, {"nested": true}]
                      }
                    }
                  }
                }
            """.trimIndent()
            else -> """
                ,
                "action": {
                  "event": {
                    "name": "submit_dsl",
                    "context": {
                      "name": {"@path": "$prefix/name"},
                      "count": {"@path": "$prefix/count"},
                      "enabled": {"@path": "$prefix/enabled"},
                      "labels": {"@path": "$prefix/labels"},
                      "payload": {"@path": "$prefix/payload"}
                    }
                  }
                }
            """.trimIndent()
        }
        return if (literal) """
            {
              "version": "1.0",
              "updateComponents": {
                "surfaceId": "$SURFACE_ID",
                "components": [
                  {
                    "id": "editor",
                    "component": "$COMPONENT",
                    "@catalogId": "$CATALOG_ID",
                    "mode": "editor",
                    "title": "五类型 DSL 编辑器",
                    "name": "只读字面量",
                    "count": 9,
                    "enabled": false,
                    "labels": ["Kotlin"],
                    "payload": {
                      "name": "只读字面量",
                      "items": [1, false, {"nested": true}]
                    },
                    "namePreview": "只读字面量"
                    ${actionJson.prependIndent("                    ").trimStart()}
                  }
                ]
              }
            }
        """.trimIndent() else """
            {
              "version": "1.0",
              "updateComponents": {
                "surfaceId": "$SURFACE_ID",
                "components": [
                  {
                    "id": "editor",
                    "component": "$COMPONENT",
                    "@catalogId": "$CATALOG_ID",
                    "mode": "editor",
                    "title": "五类型 DSL 编辑器",
                    "name": {"@path": "$prefix/name"},
                    "count": {"@path": "$prefix/count"},
                    "enabled": {"@path": "$prefix/enabled"},
                    "labels": {"@path": "$prefix/labels"},
                    "payload": {"@path": "$prefix/payload"},
                    "namePreview": {"@path": "$prefix/name"}
                    ${actionJson.prependIndent("                    ").trimStart()}
                  }
                ]
              }
            }
        """.trimIndent()
    }

    fun initialMessages(revision: Int): List<String> = listOf(
        """
            {
              "version": "1.0",
              "createSurface": {
                "surfaceId": "$SURFACE_ID",
                "catalogId": "$KUIKLY_BASIC_CATALOG_ID",
                "sendDataModel": true
              }
            }
        """.trimIndent(),
        modelMessage(revision),
        """
            {
              "version": "1.0",
              "updateComponents": {
                "surfaceId": "$SURFACE_ID",
                "components": [
                  {
                    "id": "root",
                    "component": "Card",
                    "child": "content"
                  },
                  {
                    "id": "content",
                    "component": "Column",
                    "children": [
                      "help",
                      "editor",
                      "mirror",
                      "nameInput",
                      "enabledInput",
                      "countInput",
                      "labelsInput",
                      "sharedInput",
                      "rows"
                    ]
                  },
                  {
                    "id": "help",
                    "component": "Text",
                    "text": "五类值共享模型：name/string、count/number、enabled/boolean、labels/stringList、payload/JSON。输入只写模型；提交发送 action.event，context 读取最新模型。记录旧 writer 后切换路径、转字面量或模型更新，再重放验证失效。"
                  },
                  {
                    "id": "editor",
                    "component": "$COMPONENT",
                    "@catalogId": "$CATALOG_ID",
                    "mode": "editor",
                    "title": "五类型 DSL 编辑器",
                    "name": {"@path": "/form/name"},
                    "count": {"@path": "/form/count"},
                    "enabled": {"@path": "/form/enabled"},
                    "labels": {"@path": "/form/labels"},
                    "payload": {"@path": "/form/payload"},
                    "namePreview": {"@path": "/form/name"},
                    "action": {
                      "event": {
                        "name": "submit_dsl",
                        "context": {
                          "name": {"@path": "/form/name"},
                          "count": {"@path": "/form/count"},
                          "enabled": {"@path": "/form/enabled"},
                          "labels": {"@path": "/form/labels"},
                          "payload": {"@path": "/form/payload"}
                        }
                      }
                    }
                  },
                  {
                    "id": "mirror",
                    "component": "$COMPONENT",
                    "@catalogId": "$CATALOG_ID",
                    "mode": "mirror",
                    "title": "同源模型 · 只读镜像",
                    "name": {"@path": "/form/name"},
                    "count": {"@path": "/form/count"},
                    "enabled": {"@path": "/form/enabled"},
                    "labels": {"@path": "/form/labels"},
                    "payload": {"@path": "/form/payload"},
                    "namePreview": {"@path": "/form/name"}
                  },
                  {
                    "id": "nameInput",
                    "component": "TextField",
                    "label": "标准 TextField · /form/name",
                    "value": {"@path": "/form/name"}
                  },
                  {
                    "id": "enabledInput",
                    "component": "CheckBox",
                    "label": "标准 CheckBox · /form/enabled",
                    "value": {"@path": "/form/enabled"}
                  },
                  {
                    "id": "countInput",
                    "component": "Slider",
                    "label": "标准 Slider · /form/count",
                    "min": 0,
                    "max": 20,
                    "value": {"@path": "/form/count"}
                  },
                  {
                    "id": "labelsInput",
                    "component": "ChoicePicker",
                    "label": "标准 ChoicePicker · /form/labels",
                    "variant": "multipleSelection",
                    "displayStyle": "chips",
                    "value": {"@path": "/form/labels"},
                    "options": [
                      {"label": "Kotlin", "value": "Kotlin"},
                      {"label": "A2UI", "value": "A2UI"}
                    ]
                  },
                  {
                    "id": "sharedInput",
                    "component": "TextField",
                    "label": "模板共享绝对路径 /sharedTitle",
                    "value": {"@path": "/sharedTitle"}
                  },
                  {
                    "id": "rows",
                    "component": "List",
                    "direction": "vertical",
                    "children": {
                      "componentId": "rowEditor",
                      "path": "/rows"
                    }
                  },
                  {
                    "id": "rowEditor",
                    "component": "$COMPONENT",
                    "@catalogId": "$CATALOG_ID",
                    "mode": "editor",
                    "title": {"@path": "/sharedTitle"},
                    "name": {"@path": "name"},
                    "count": {"@path": "count"},
                    "enabled": {"@path": "enabled"},
                    "labels": {"@path": "labels"},
                    "payload": {"@path": "payload"},
                    "namePreview": {"@path": "name"},
                    "action": {
                      "event": {
                        "name": "submit_dsl",
                        "context": {
                          "name": {"@path": "name"},
                          "count": {"@path": "count"},
                          "enabled": {"@path": "enabled"},
                          "labels": {"@path": "labels"},
                          "payload": {"@path": "payload"}
                        }
                      }
                    }
                  }
                ]
              }
            }
        """.trimIndent(),
    )
}

class MyA2UIDSLView : DivView(), A2UIExtensionView {
    private var values = emptyMap<String, Any?>()
    private var writer: ((String, Any?) -> Unit)? = null
    private var capturedWriter: ((String, Any?) -> Unit)? = null
    private var action: (() -> Unit)? = null
    private var mounted = false
    private var applyingModel = false
    private var renderedMode: String? = null
    private var renderedName: String? = null
    private var titleView: TextView? = null
    private var previewView: TextView? = null
    private var input: InputView? = null
    private var status: TextView? = null
    private val roots = mutableListOf<DeclarativeBaseView<*, *>>()

    override fun didInit() {
        super.didInit()
        mounted = true
        render()
    }

    override fun applyExtensionProps(props: Map<String, Any?>) {
        values = values + props
        if (mounted) render()
    }

    override fun bindPropertyWriter(writer: ((String, Any?) -> Unit)?) { this.writer = writer }
    override fun bindExtensionAction(action: (() -> Unit)?) { this.action = action }

    override fun willRemoveFromParentView() {
        mounted = false
        writer = null
        capturedWriter = null
        action = null
        super.willRemoveFromParentView()
    }

    private fun <T : DeclarativeBaseView<*, *>> attach(parent: ViewContainer<*, *>, child: T, init: T.() -> Unit): T {
        parent.addChild(child, init)
        val container = parent.realContainerView()
        container.insertDomSubView(child, container.getSubviews().lastIndex)
        return child
    }

    private fun caption(text: String, size: Float = 12f): TextView = attach(this, TextView()) {
        attr { text(text); fontSize(size); lines(8); color(Color(0xFF334155L)); marginBottom(6f) }
    }.also { roots.add(it) }

    private fun buttonRow(buttons: List<Pair<String, () -> Unit>>) {
        val row = attach(this, DivView()) { attr { flexDirectionRow(); height(34f); marginBottom(5f) } }
        roots.add(row)
        buttons.forEach { (label, handler) ->
            attach(row, TextView()) {
                attr {
                    text(label); fontSize(11f); color(Color.WHITE); backgroundColor(Color(0xFF4F46E5L));
                    borderRadius(5f); flex(1f); marginRight(5f); textAlignCenter()
                }
                event { click { if (this@MyA2UIDSLView.mounted && this@MyA2UIDSLView.values["mode"] != "mirror") handler() } }
            }
        }
    }

    private fun render() {
        val mode = values["mode"] as? String ?: "editor"
        applyingModel = true
        try {
            if (renderedMode != mode) build(mode)
            titleView?.getViewAttr()?.text(values["title"]?.toString() ?: "DSL 自定义组件")
            val name = values["name"] as? String ?: ""
            input?.getViewAttr()?.editable(writer != null)
            if (name != renderedName) {
                input?.getViewAttr()?.text(name)
                renderedName = name
            }
            previewView?.getViewAttr()?.text("模型预览：" + dslJson(values.filterKeys { it in setOf("name", "namePreview", "count", "enabled", "labels", "payload") }))
        } finally {
            applyingModel = false
        }
    }

    private fun build(mode: String) {
        roots.forEach { removeDomSubView(it); removeChild(it) }
        roots.clear()
        renderedMode = mode
        renderedName = null
        input = null
        status = null
        attr { flexDirectionColumn(); padding(12f); marginBottom(10f); backgroundColor(Color(0xFFEEF2FFL)); borderRadius(8f) }
        titleView = caption(if (mode == "mirror") "只读镜像" else "五类型编辑器", 15f)
        previewView = caption("")
        if (mode == "mirror") return
        val ctx = this
        input = attach(this, InputView()) {
            attr { height(40f); marginBottom(6f); fontSize(14f); color(Color(0xFF111827L)); placeholder("name · String") }
            event { textDidChange { params -> if (!ctx.applyingModel && params.text != ctx.values["name"]) ctx.write("name", params.text) } }
        }.also { roots.add(it) }
        buttonRow(listOf("count −" to { write("count", number() - 1) }, "count +" to { write("count", number() + 1) },
            "enabled 切换" to { write("enabled", values["enabled"] != true) }))
        buttonRow(listOf("Kotlin" to { toggleLabel("Kotlin") }, "A2UI" to { toggleLabel("A2UI") },
            "清空 labels" to { write("labels", emptyList<String>()) }))
        buttonRow(listOf("JSON 对象" to { write("payload", mapOf("name" to values["name"], "items" to listOf(number(), true, mapOf("nested" to false)))) },
            "JSON 数组" to { write("payload", listOf("DSL", number(), false, mapOf("ok" to true))) }, "JSON null" to { write("payload", null) }))
        buttonRow(listOf("记录 writer" to { capturedWriter = writer; status?.getViewAttr()?.text("已记录当前 writer；切换 @path 后再重放") },
            "重放旧 writer" to { capturedWriter?.invoke("count", 99); status?.getViewAttr()?.text("尝试旧 writer 写 count=99；以模型回调为准") },
            "提交 action" to { action?.invoke(); if (action == null) status?.getViewAttr()?.text("当前 definition 无 action") }))
        status = caption("用户事件调用 writer；applyExtensionProps 仅渲染模型，不反向写入。", 10f)
    }

    private fun number() = (values["count"] as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: 0.0
    private fun write(property: String, value: Any?) {
        if (!mounted || applyingModel || values["mode"] == "mirror") return
        val current = writer ?: return
        current(property, value)
    }
    private fun toggleLabel(label: String) {
        val selected = (values["labels"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        write("labels", if (label in selected) selected.filterNot { it == label } else selected + label)
    }
}

private fun dslJson(value: Any?): String = when (value) {
    null -> "null"
    is String -> JSONArray().put(value).toString().let { it.substring(1, it.length - 1) }
    is Boolean, is Number -> value.toString()
    is Map<*, *> -> value.entries.joinToString(",", "{", "}") { dslJson(it.key.toString()) + ":" + dslJson(it.value) }
    is List<*> -> value.joinToString(",", "[", "]") { dslJson(it) }
    else -> dslJson(value.toString())
}
