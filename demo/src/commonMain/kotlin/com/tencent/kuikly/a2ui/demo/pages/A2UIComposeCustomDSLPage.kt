package com.tencent.kuikly.a2ui.demo.pages

import androidx.compose.runtime.*
import com.tencent.kuikly.a2ui.compose.A2UIComposeController
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.*
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.setContent
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import com.tencent.kuikly.core.annotations.Page

@Page("A2UIComposeCustomDSL")
class A2UIComposeCustomDSLPager : A2UIComposeReplicaPage() {
    private lateinit var surface: A2UIComposeController
    private var lastAction by mutableStateOf("点击提交才发送标准 action；普通输入只更新模型")
    private var modelPreview by mutableStateOf("等待 sendDataModel 用户编辑回调")
    private var controlStatus by mutableStateOf("公共 Kotlin 组件，无需平台原生注册")
    private var revision = 0
    private var alternatePath = false
    private var literal = false
    private var actionEnabled = true
    private var deleted = false
    private var applyingModel = true

    override fun reportError(message: String) { controlStatus = message; super.reportError(message) }

    override fun willInit() {
        super.willInit()
        surface = controller(A2UICustomDSLDemo.initialMessages(revision), action = { _, json -> lastAction = json })
        val observer = surface.runtime.onSnapshotChanged
        var previous = surface.runtime.snapshot()?.dataModel
        surface.runtime.onSnapshotChanged = { snapshot ->
            observer?.invoke(snapshot)
            if (!applyingModel && snapshot?.sendDataModel == true && snapshot.dataModel != previous) {
                modelPreview = composeReplicaJson(snapshot.dataModel)
            }
            previous = snapshot?.dataModel
        }
        applyingModel = false
        setContent {
            Column(Modifier.fillMaxSize().background(Color.White).padding(12.dp)) {
                Text("Compose DSL · 自定义组件与双向绑定", fontSize = 19.sp, color = Color.Black)
                Spacer(Modifier.height(8.dp))
                Text(controlStatus, fontSize = 12.sp, color = Color.Black)
                Spacer(Modifier.height(6.dp))
                listOf("模型更新", "切换绑定路径", "字面量 / 恢复", "action 开 / 关", "删除 / 重建表面").chunked(2).forEach { controls ->
                    Row(Modifier.fillMaxWidth()) {
                        controls.forEach { title -> ComposeReplicaButton(title, Modifier.weight(1f).padding(end = 6.dp), height = 38, fontSize = 12,
                            color = Color(0xFF4F46E5)) { control(title) } }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    item { Text("Action：$lastAction", fontSize = 12.sp, color = Color.Black); Spacer(Modifier.height(8.dp)) }
                    item { Text("sendDataModel 回调：$modelPreview", fontSize = 11.sp, color = Color.Black); Spacer(Modifier.height(10.dp)) }
                    item { Surface(surface, Modifier.fillMaxWidth()) }
                }
            }
        }
    }

    private fun control(title: String) {
        applyingModel = true
        try {
            if (title == "删除 / 重建表面") {
                deleted = !deleted
                if (deleted) {
                    feed(surface, listOf(A2UICustomDSLDemo.deleteMessage()))
                    controlStatus = "已发送标准 deleteSurface；旧组件 writer 与 action 已失效"
                } else {
                    alternatePath = false; literal = false; actionEnabled = true
                    feed(surface, A2UICustomDSLDemo.initialMessages(revision))
                    modelPreview = "新表面等待用户编辑回调"
                    controlStatus = "已重建表面，注册仍使用进程级单例"
                }
                return
            }
            if (deleted) { controlStatus = "请先重建表面"; return }
            when (title) {
                "模型更新" -> {
                    feed(surface, listOf(A2UICustomDSLDemo.modelMessage(++revision)))
                    controlStatus = "已发送第 $revision 轮 updateDataModel；两组件、标准控件与模板由模型刷新"
                }
                "切换绑定路径" -> {
                    alternatePath = !alternatePath; literal = false
                    feed(surface, listOf(A2UICustomDSLDemo.editorMessage(alternatePath, literal, actionEnabled)))
                    controlStatus = "编辑器绑定 ${if (alternatePath) "/alternate" else "/form"}；镜像与标准控件仍绑定 /form"
                }
                "字面量 / 恢复" -> {
                    literal = !literal
                    feed(surface, listOf(A2UICustomDSLDemo.editorMessage(alternatePath, literal, actionEnabled)))
                    controlStatus = if (literal) "编辑器已换成字面量，无反向写入路径；镜像保留模型绑定" else "编辑器已恢复 @path"
                }
                "action 开 / 关" -> {
                    actionEnabled = !actionEnabled
                    feed(surface, listOf(A2UICustomDSLDemo.editorMessage(alternatePath, literal, actionEnabled)))
                    controlStatus = "完整 updateComponents definition：action ${if (actionEnabled) "已恢复" else "已省略（renderer 替换语义）"}"
                }
            }
        } finally { applyingModel = false }
    }
}
