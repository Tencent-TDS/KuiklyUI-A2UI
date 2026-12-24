package com.tencent.kuikly.a2ui.demo.pages

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.compose.A2UIComposeController
import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.compose.A2UIComposeSurface
import com.tencent.kuikly.a2ui.compose.LocalA2UITheme
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import com.tencent.kuikly.compose.ComposeContainer
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.material3.Button
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.setContent
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import com.tencent.kuikly.core.datetime.DateTime
import com.tencent.kuikly.core.timer.clearTimeout
import com.tencent.kuikly.core.timer.setTimeout

abstract class A2UIComposeDemoPage(private val route: String) : ComposeContainer() {
    private val controllers = mutableListOf<A2UIComposeController>()
    private val timers = mutableSetOf<String>()
    private var destroyed = false
    private var playing by mutableStateOf(false)
    private var step = 0
    private var inputMode by mutableStateOf(0)
    private var selectedExtension: String? = null
    private var logs by mutableStateOf(listOf<String>())
    private var activeImages by mutableStateOf(0)
    private val observedImages by lazy {
        A2UIComposeDemoPlatform.imageLoader()?.let { delegate ->
            com.tencent.kuikly.a2ui.compose.A2UIComposeImageSourceLoader { url ->
                val tag = if (url.startsWith("https://httpbin.org/delay/")) "slow" else "sample"
                activeImages++
                log("image-start=$tag")
                try {
                    delegate.load(url).also { log("image-decoded=$tag") }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    log("image-cancelled=$tag")
                    throw cancelled
                } catch (error: Exception) {
                    log("image-error=$tag ${error.message}")
                    throw error
                } finally { activeImages-- }
            }
        }
    }

    private fun log(message: String) { logs = (logs + message).takeLast(10) }
    private fun post(delay: Int = 0, task: () -> Unit) {
        if (destroyed) return
        var reference = ""
        reference = setTimeout(pagerId, delay) { timers.remove(reference); if (!destroyed) task() }
        timers.add(reference)
    }

    override fun willInit() {
        super.willInit()
        A2UIComposeDemoHost.configureTheme(
            pageData.params.optString("themeTokens", "").ifEmpty { A2UIComposeDemoHost.themeTokens },
            pageData.params.optString("colorMode", "").ifEmpty { A2UIComposeDemoHost.colorMode })
        val builder = A2UIComposeRegistry.Builder().standardComponents().tableComponent().chartComponent()
        A2UIComposeDemoPlatform.registerAudio(builder)
        builder.register(A2UIComposeDemoFixtures.customCatalog, "Panel") { scope ->
            var expanded by remember { mutableStateOf(true) }
            val theme = LocalA2UITheme.current
            Column(scope.modifier.padding(8.dp)) {
                Button(onClick = { expanded = !expanded }) { Text(scope.properties["title"] as? String ?: "Panel") }
                Text("继承主题 revision=${theme.revision}；折叠态由业务 remember 管理")
                if (expanded) scope.Children()
            }
        }
        if (route == "A2UIComposeCustom") builder.override(OFFICIAL_BASIC_CATALOG_ID, "Button") { scope ->
            Button(onClick = { scope.dispatchAction() }, modifier = scope.modifier) { scope.Children() }
        }
        val registry = builder.build()
        val count = when (route) { "A2UIComposeCards" -> SAMPLE_CARD_KIND_COUNT + 1; "A2UIComposeCoexistence" -> 2; else -> 1 }
        repeat(count) { index ->
            val controller = A2UIComposeController(registry, DateTime::currentTimestamp) { post(task = it) }
            A2UIComposeDemoHost.configure(controller)
            controller.runtime.onProtocolError = { log("实例$index error=$it") }
            controller.runtime.emitWireMessage = { log("实例$index wire=$it") }
            A2UIComposeDemoFixtures.installMockRpc(controller.runtime)
            controller.onStreamError = { log("实例$index stream=${it.message}") }
            controllers.add(controller)
            load(controller, index)
        }
        setContent {
            LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text("纯 Compose：${A2UIComposeDemoFixtures.routes[route]}") }
                item { Text("纯Compose适配，无DSL回退；Cards复用20类原样例。控件能力与视觉仍需真机验收。") }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = { advance() }) { Text("单步") }
                        Button(onClick = { playing = !playing; if (playing) autoplay() }) { Text(if (playing) "停止" else "自动") }
                        Button(onClick = { controllers.forEachIndexed { index, controller -> controller.reset(); load(controller, index) } }) { Text("重建") }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = { controllers.first().reset() }) { Text("删除") }
                        Button(onClick = { controllers.first().runtime.setTheme("{\"shape\":{\"card_padding\":24,\"card_corner_radius\":20}}") }) { Text("主题") }
                        Button(onClick = { controllers.first().runtime.clearTheme() }) { Text("清主题") }
                    }
                }
                if (route == "A2UIComposeList") {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = { mutateList("append") }) { Text("追加") }
                            Button(onClick = { mutateList("reverse") }) { Text("重排") }
                            Button(onClick = { mutateList("replace") }) { Text("替换") }
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = { mutateList("long") }) { Text("长文") }
                            Button(onClick = { listDirection(true) }) { Text("横向") }
                            Button(onClick = { listDirection(false) }) { Text("纵向") }
                        }
                    }
                }
                if (route == "A2UIComposeBinding") item {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = { changeInputMode() }) { Text("键盘模式") }
                        Text("输入模式：${inputModes[inputMode]}")
                    }
                }
                if (route == "A2UIComposeCustom") {
                    listOf(listOf("pie", "doughnut", "line", "area"), listOf("bar", "scatter", "radar", "table")).forEach { types ->
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                types.forEach { type -> Button(onClick = { selectExtension(type) }) { Text(type) } }
                            }
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = { selectAudio() }) { Text("音频") }
                            Button(onClick = { selectImage(false) }) { Text("图片") }
                            Button(onClick = { selectImage(true) }) { Text("慢请求") }
                        }
                    }
                }
                if (route == "A2UIComposeProtocol") item {
                    Row {
                        Button(onClick = { controllers.first().applyMessage(A2UIComposeDemoFixtures.envelope("updateDataModel", mapOf("surfaceId" to "wrong", "value" to 7))) }) { Text("非法消息") }
                        Button(onClick = { controllers.first().applyMessage(A2UIComposeDemoFixtures.envelope("callRendererFunction", mapOf(
                            "surfaceId" to "compose-demo", "functionCallId" to "demo-${++step}", "callFunction" to mapOf("@call" to "mock", "catalogId" to OFFICIAL_BASIC_CATALOG_ID, "args" to emptyMap<String, Any?>())))) }) { Text("Mock RPC") }
                    }
                }
                controllers.forEachIndexed { index, controller ->
                    item(key = "surface-$index") {
                        Column {
                            Text("实例 $index")
                            val modifier = Modifier.fillMaxWidth().let { if (route == "A2UIComposeList") it.height(360.dp) else it }
                            androidx.compose.runtime.CompositionLocalProvider(
                                com.tencent.kuikly.a2ui.compose.LocalA2UIComposeImageSourceLoader provides observedImages,
                                com.tencent.kuikly.a2ui.compose.LocalA2UIMarkdownLinkHandler provides { url: String -> log("实例$index link=$url") },
                                com.tencent.kuikly.a2ui.compose.LocalA2UIFontResolver provides { name: String ->
                                    if (name == "demo-monospace") com.tencent.kuikly.compose.ui.text.font.FontFamily.Monospace else null
                                },
                            ) { A2UIComposeSurface(controller, modifier) }
                        }
                    }
                }
                item { Text("图片任务：$activeImages") }
                item { Text("日志：\n${logs.joinToString("\n")}") }
            }
        }
    }

    private fun load(controller: A2UIComposeController, index: Int) {
        if (route == "A2UIComposeCards" && index < SAMPLE_CARD_KIND_COUNT) {
            val (create, update) = sampleCardEnvelopes(index, index)
            val chunks = (create + "\n" + update).chunked(97)
            if (controller.runtime.snapshot() == null) controller.loadInitialMessages(chunks)
            else { chunks.forEach(controller::writeStream); controller.finishStream() }
        } else controller.applyMessage(A2UIComposeDemoFixtures.create(route))
    }

    private fun advance() {
        step++
        controllers.forEachIndexed { index, controller ->
            if (route == "A2UIComposeCards" && index < SAMPLE_CARD_KIND_COUNT) {
                if (controller.runtime.snapshot() != null) controller.applyMessage(A2UIComposeDemoFixtures.originalCardStep(index, index, step).message)
            } else if (route == "A2UIComposeCustom" && selectedExtension != null && selectedExtension != "table") {
                val type = selectedExtension!!
                controller.runtime.updateDataModelValue("/charts/$type", A2UIComposeDemoFixtures.chartData(type, step))
            } else controller.applyMessage(A2UIComposeDemoFixtures.update(route, step))
        }
        val snapshot = controllers.first().runtime.snapshot()
        log("step=$step revision=${snapshot?.revision} changed=${snapshot?.changedNodeIds} nodes=${snapshot?.nodes?.size}")
    }

    private fun selectExtension(type: String) {
        selectedExtension = type
        val payload = A2UIComposeDemoFixtures.create("A2UIComposeCards")["createSurface"] as Map<*, *>
        val target = if (type == "table") "table" else "chart-$type"
        val definition = (payload["components"] as List<*>).filterIsInstance<Map<*, *>>().first { it["id"] == target }
        controllers.first().applyMessage(A2UIComposeDemoFixtures.envelope("updateComponents", mapOf("surfaceId" to "compose-demo", "components" to listOf(
            mapOf("id" to "root", "component" to "Column", "children" to listOf(target), "gap" to 12), definition
        ))))
        log("extension=$type")
    }

    private fun selectAudio() {
        selectedExtension = null
        controllers.first().applyMessage(A2UIComposeDemoFixtures.envelope("updateComponents", mapOf("surfaceId" to "compose-demo", "components" to listOf(
            mapOf("id" to "root", "component" to "Column", "children" to listOf("audio")),
            mapOf("id" to "audio", "component" to "AudioPlayer", "url" to "https://samplelib.com/mp3/sample-15s.mp3")
        ))))
        log("audio=public-15s-sample")
    }

    private fun selectImage(slow: Boolean) {
        selectedExtension = null
        val url = if (slow) "https://httpbin.org/delay/10" else "https://samplelib.com/png/sample-bumblebee-400x300.png"
        controllers.first().applyMessage(A2UIComposeDemoFixtures.envelope("updateComponents", mapOf("surfaceId" to "compose-demo", "components" to listOf(
            mapOf("id" to "root", "component" to "Column", "children" to listOf("deviceImage")),
            mapOf("id" to "deviceImage", "component" to "Image", "url" to url, "description" to "验收图片", "styles" to mapOf("height" to 180, "width" to 240))
        ))))
        log("image-selected=${if (slow) "slow" else "sample"}")
    }

    private val inputModes = listOf("shortText", "longText", "number", "email", "phone", "obscured")

    private fun changeInputMode() {
        inputMode = (inputMode + 1) % inputModes.size
        controllers.first().applyMessage(A2UIComposeDemoFixtures.envelope("updateComponents", mapOf("surfaceId" to "compose-demo", "components" to listOf(
            mapOf("id" to "input", "component" to "TextField", "label" to "名称", "value" to mapOf("@path" to "/name"),
                "placeholder" to "请输入", "variant" to inputModes[inputMode])
        ))))
        log("input-mode=${inputModes[inputMode]}")
    }

    private fun mutateList(operation: String) {
        val controller = controllers.first()
        val items = (controller.runtime.snapshot()?.dataModel?.get("items") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: return
        val next = when (operation) {
            "append" -> items + mapOf("name" to "追加行 ${items.size}")
            "reverse" -> items.reversed()
            "replace" -> (0..19).map { mapOf("name" to "替换行 $it") }
            "long" -> items.mapIndexed { index, item -> if (index == 0) mapOf("name" to (1..6).joinToString("\n") { "动态高度第 $it 行" }) else item }
            else -> return
        }
        controller.runtime.updateDataModelValue("/items", next)
        log("list=$operation count=${next.size}")
    }

    private fun listDirection(horizontal: Boolean) {
        val controller = controllers.first()
        controller.applyMessage(A2UIComposeDemoFixtures.envelope("updateComponents", mapOf("surfaceId" to "compose-demo", "components" to listOf(
            mapOf("id" to "root", "component" to "List", "direction" to if (horizontal) "horizontal" else "vertical",
                "children" to mapOf("componentId" to "row", "path" to "/items")),
            mapOf("id" to "row", "component" to "Card", "child" to "name", "styles" to if (horizontal) mapOf("width" to 200) else emptyMap<String, Any?>())
        ))))
        log("list-axis=${if (horizontal) "horizontal" else "vertical"}")
    }

    private fun autoplay() {
        post(700) { if (playing) { advance(); autoplay() } }
    }

    override fun pageWillDestroy() {
        destroyed = true
        playing = false
        timers.toList().forEach { clearTimeout(it) }
        timers.clear()
        controllers.forEach { it.close() }
        controllers.clear()
        super.pageWillDestroy()
    }
}

@Page("A2UIComposeComponents") class A2UIComposeComponentsPager : A2UIComposeDemoPage("A2UIComposeComponents")
@Page("A2UIComposeCards") class A2UIComposeCardsPager : A2UIComposeDemoPage("A2UIComposeCards")
@Page("A2UIComposeBinding") class A2UIComposeBindingPager : A2UIComposeDemoPage("A2UIComposeBinding")
@Page("A2UIComposeCustom") class A2UIComposeCustomPager : A2UIComposeDemoPage("A2UIComposeCustom")
@Page("A2UIComposeList") class A2UIComposeListPager : A2UIComposeDemoPage("A2UIComposeList")
@Page("A2UIComposeTheme") class A2UIComposeThemePager : A2UIComposeDemoPage("A2UIComposeTheme")
@Page("A2UIComposeProtocol") class A2UIComposeProtocolPager : A2UIComposeDemoPage("A2UIComposeProtocol")
@Page("A2UIComposeCoexistence") class A2UIComposeCoexistencePager : A2UIComposeDemoPage("A2UIComposeCoexistence")
