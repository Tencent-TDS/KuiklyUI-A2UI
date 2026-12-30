package com.tencent.kuikly.a2ui.demo.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.tencent.kuikly.a2ui.compose.A2UIComposeController
import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.compose.A2UIComposeSurface
import com.tencent.kuikly.a2ui.compose.LocalA2UIComposeImageSourceLoader
import com.tencent.kuikly.a2ui.compose.LocalA2UIMarkdownLinkHandler
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor
import com.tencent.kuikly.a2ui.function.A2UIFunctionInvokeMode
import com.tencent.kuikly.a2ui.function.A2UIFunctionReturnType
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.a2ui.rpc.A2UIRpcError
import com.tencent.kuikly.a2ui.rpc.A2UIRpcRequest
import com.tencent.kuikly.a2ui.theme.A2UITheme
import com.tencent.kuikly.compose.ComposeContainer
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import com.tencent.kuikly.core.datetime.DateTime
import com.tencent.kuikly.core.nvi.serialization.json.JSONArray
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import com.tencent.kuikly.core.timer.clearTimeout
import com.tencent.kuikly.core.timer.setTimeout

/** Original demo protocol data, deliberately independent of the simplified Compose fixtures. */
object A2UIComposeReplicaPayloads {
    const val initialCardCount = 3
    const val cardKindCount = SAMPLE_CARD_KIND_COUNT
    const val rpcSurfaceId = "rpc-demo-surface"
    const val rpcCatalogId = "demo_custom_catalog_v1_0.json"
    val chartTypes = listOf("pie", "doughnut", "line", "area", "bar", "scatter", "radar")

    fun cardKind(index: Int): Int = index % cardKindCount
    fun card(index: Int): List<String> = sampleCardEnvelopes(index, cardKind(index)).let { listOf(it.first, it.second) }

    fun chartInitial(animationEnabled: Boolean = true): List<String> = listOf(
        """{"version":"1.0","createSurface":{"surfaceId":"charts","catalogId":"kuikly_a2ui_catalog_v1_0.json"}}""",
        """{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/","value":{"slices":[{"label":"产品 A","value":30},{"label":"产品 B","value":20},{"label":"产品 C","value":15}],"series":[{"name":"销量","points":[{"x":0,"y":10},{"x":1,"y":25},{"x":2,"y":18},{"x":3,"y":32}]}]}}}""",
        """{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/radar","value":{"dimensions":[{"label":"性能","maxValue":100},{"label":"易用性","maxValue":100},{"label":"稳定性","maxValue":100},{"label":"扩展性","maxValue":100},{"label":"兼容性","maxValue":100}],"series":[{"name":"方案 A","values":[85,70,90,80,75]},{"name":"方案 B","values":[75,90,80,70,85]}]}}}""",
        chartComponents(animationEnabled),
    )

    fun chartComponents(animationEnabled: Boolean): String {
        val children = chartTypes.joinToString(",") { "\"$it\"" }
        val charts = chartTypes.joinToString(",") { type ->
            val path = when (type) { "pie", "doughnut" -> "/slices"; "radar" -> "/radar"; else -> "/series" }
            """{"id":"$type","component":"Chart","type":"$type","title":"$type","chartData":{"@path":"$path"},"styles":{"height":260,"marginBottom":16},"options":{"animation":{"enabled":$animationEnabled,"mode":"auto","durationMs":800,"easing":"easeOut","animateDataChange":true}},"action":{"event":{"name":"chartSelected","context":{"chartType":"$type"}}}}"""
        }
        return """
            {"version":"1.0","updateComponents":{"surfaceId":"charts","components":[
              {"id":"root","component":"Card","child":"chart-column"},
              {"id":"chart-column","component":"Column","align":"stretch","children":[$children]},
              $charts
            ]}}
        """.trimIndent()
    }

    fun chartUpdate(revision: Int): List<String> {
        val value = 10 + revision % 5 * 5
        return listOf(
            """{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/slices","value":[{"label":"产品 A","value":$value},{"label":"产品 B","value":30},{"label":"产品 C","value":20}]}}""",
            """{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/series","value":[{"name":"销量","points":[{"x":0,"y":$value},{"x":1,"y":25},{"x":2,"y":18},{"x":3,"y":32}]}]}}""",
            """{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/radar/series","value":[{"name":"方案 A","values":[$value,70,90,80,75]},{"name":"方案 B","values":[75,90,80,70,85]}]}}""",
        )
    }

    fun chartClear(): List<String> = listOf("/slices", "/series").map { path ->
        """{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"$path","value":null}}"""
    } + """{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/radar/series","value":[]}}"""

    fun tableInitial(revision: Int = 0): List<String> = listOf(
        """{"version":"1.0","createSurface":{"surfaceId":"tables","catalogId":"kuikly_a2ui_catalog_v1_0.json"}}""",
        tableRows(revision), tableComponents(),
    )

    fun tableRows(revision: Int): String {
        val rows = (1..24).joinToString(",") { index ->
            """["产品 $index","${index + revision}","${index % 3 != 0}","第 $revision 轮数据 · 列宽按父宽自适应"]"""
        }
        return """{"version":"1.0","updateDataModel":{"surfaceId":"tables","path":"/rows","value":[$rows]}}"""
    }

    fun tableClear(): String = """{"version":"1.0","updateDataModel":{"surfaceId":"tables","path":"/rows","value":[]}}"""

    fun tableComponents(): String = """
        {"version":"1.0","updateComponents":{"surfaceId":"tables","components":[
          {"id":"root","component":"Column","align":"stretch","children":["shortHint","short","narrowHint","narrow","remainderHint","remainder","longHint","orders"]},
          {"id":"shortHint","component":"Text","text":"短表：省略宽度、对齐和行高，2行内容总高132","styles":{"fontSize":14,"marginBottom":8}},
          {"id":"short","component":"Table","columns":[{"title":"名称"},{"title":"数量","type":"number"},{"title":"启用","type":"boolean"}],"rows":[["苹果","12","true"],["香蕉","0","false"]],"styles":{"marginBottom":16}},
          {"id":"narrowHint","component":"Text","text":"窄表：容器宽180，3列各至少80，横向滚动；仅1行总高88","styles":{"fontSize":14,"marginBottom":8}},
          {"id":"narrow","component":"Table","columns":[{"title":"名称"},{"title":"数量","type":"number"},{"title":"启用","type":"boolean"}],"rows":[["苹果","12","true"]],"styles":{"width":180,"marginBottom":16}},
          {"id":"remainderHint","component":"Text","text":"余量均分：容器宽240，指定60/100后实际列宽100/140","styles":{"fontSize":14,"marginBottom":8}},
          {"id":"remainder","component":"Table","columns":[{"title":"项目","width":60},{"title":"数量","width":100,"type":"number"}],"rows":[["苹果","12"]],"styles":{"width":240,"marginBottom":16}},
          {"id":"longHint","component":"Text","text":"长表：24行内容，默认限高320，表体滚动；清空后自动收缩","styles":{"fontSize":14,"marginBottom":8}},
          {"id":"orders","component":"Table","columns":[{"title":"名称"},{"title":"数量","type":"number"},{"title":"启用","type":"boolean"},{"title":"备注"}],"rows":{"@path":"/rows"},"options":{"striped":true},"action":{"event":{"name":"tableClicked","context":{"demo":"adaptiveTable"}}}}
        ]}}
    """.trimIndent()

    fun weather(): List<String> {
        val surfaceId = "compose_weather_surface"
        val createSurface = """
            {
              "version": "1.0",
              "createSurface": {
                "surfaceId": "$surfaceId",
                "catalogId": "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"
              }
            }
        """.trimIndent()
        val updateComponents = """
            {
              "version": "1.0",
              "updateComponents": {
                "surfaceId": "$surfaceId",
                "components": [
                  { "id": "root", "component": "Card", "child": "outer" },
                  {
                    "id": "outer", "component": "Column",
                    "children": ["title", "hero", "detail"]
                  },
                  {
                    "id": "title", "component": "Text",
                    "text": "#### 深圳 · 今日天气"
                  },
                  {
                    "id": "hero", "component": "Row",
                    "align": "center", "children": ["temp", "cond"]
                  },
                  {
                    "id": "temp", "component": "Text",
                    "text": "#### 27°C"
                  },
                  {
                    "id": "cond", "component": "Text",
                    "text": "多云转晴", "variant": "body"
                  },
                  {
                    "id": "detail", "component": "Column",
                    "children": ["hum", "wind", "aqi"]
                  },
                  { "id": "hum", "component": "Text", "text": "湿度 68%", "variant": "caption" },
                  { "id": "wind", "component": "Text", "text": "东南风 3 级", "variant": "caption" },
                  { "id": "aqi", "component": "Text", "text": "空气 良 (58)", "variant": "caption" }
                ]
              }
            }
        """.trimIndent()
        return listOf(createSurface, updateComponents)
    }

    fun rpcInitial(): List<String> = listOf(
        """{"version":"1.0","createSurface":{"surfaceId":"rpc-demo-surface","catalogId":"https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"}}""",
        """{"version":"1.0","updateComponents":{"surfaceId":"rpc-demo-surface","components":[{"id":"root","component":"Column","children":["hint"]},{"id":"hint","component":"Text","text":"Tap a button below to trigger an RPC."}]}}""",
    )

    fun rpcCall(requestId: String): String = JSONObject().apply {
        put("version", "1.0")
        put("callRendererFunction", JSONObject().apply {
            put("surfaceId", rpcSurfaceId)
            put("functionCallId", requestId)
            put("callFunction", JSONObject().apply {
                put("@call", "getGreeting"); put("catalogId", rpcCatalogId)
                put("args", JSONObject().apply { put("name", "Ada") })
            })
        })
    }.toString()

    fun rpcReply(requestId: String): String = JSONObject().apply {
        put("version", "1.0")
        put("agentFunctionResponse", JSONObject().apply {
            put("functionCallId", requestId)
            put("value", JSONObject().apply { put("id", 42); put("name", "Alice"); put("role", "admin") })
        })
    }.toString()
}

data class A2UIComposeReplicaCase(val name: String, val description: String, val messages: List<String>)

fun parseComposeReplicaCases(casesJson: String): List<A2UIComposeReplicaCase> {
    if (casesJson.isEmpty()) return emptyList()
    val array = try { JSONArray(casesJson) } catch (_: Exception) { return emptyList() }
    return (0 until array.length()).mapNotNull { index ->
        val obj = array.optJSONObject(index) ?: return@mapNotNull null
        val messages = obj.optJSONArray("messages")?.let { messages ->
            if (messages.length() == 0 || (0 until messages.length()).any { messages.optJSONObject(it)?.optString("version") != "1.0" }) {
                println("[A2UI] case skipped: explicit version 1.0 required on every message")
                emptyList()
            } else (0 until messages.length()).map { messages.optJSONObject(it)!!.toString() }
        } ?: obj.optJSONObject("messages")?.takeIf { it.optString("version") == "1.0" }?.let { listOf(it.toString()) }.orEmpty()
        if (messages.isEmpty()) null else A2UIComposeReplicaCase(obj.optString("name", ""), obj.optString("description", ""), messages)
    }
}

fun formatComposeReplicaAction(cardIndex: Int, tag: Int, actionJson: String): String {
    val cardLabel = "card #${cardIndex + 1}"
    val event = try {
        val message = JSONObject(actionJson)
        if (message.optString("version") == "1.0") message.optJSONObject("action") else message.optJSONObject("event")
    } catch (_: Exception) { null }
    if (event != null && event.optString("name") == "toast") {
        val context = event.optJSONObject("context")
        val title = context?.optString("title").orEmpty()
        val message = context?.optString("message").orEmpty()
        val body = when { title.isNotEmpty() && message.isNotEmpty() -> "$title — $message"; title.isNotEmpty() -> title; else -> message }
        return "$cardLabel toast: $body"
    }
    return "$cardLabel tag=$tag action=$actionJson"
}

/** Controllers belong to the page, not lazy items; all delayed work re-enters its Kuikly context. */
abstract class A2UIComposeReplicaPage : ComposeContainer() {
    private val ownedControllers = mutableListOf<A2UIComposeController>()
    private val timers = mutableSetOf<String>()
    private var destroyed = false
    private lateinit var registry: A2UIComposeRegistry
    protected open fun reportError(message: String) { println("[A2UIComposeReplica] $message") }

    override fun willInit() {
        super.willInit()
        try {
            A2UIComposeDemoHost.configureTheme(
                pageData.params.optString("themeTokens", "").ifEmpty { A2UIComposeDemoHost.themeTokens },
                pageData.params.optString("colorMode", "").ifEmpty { A2UIComposeDemoHost.colorMode })
        } catch (error: Exception) { reportError(error.message ?: "Invalid theme") }
        val builder = A2UIComposeRegistry.Builder().standardComponents().tableComponent().chartComponent()
        A2UIComposeDemoPlatform.registerAudio(builder)
        installComposeReplicaComponents(builder)
        registry = builder.build()
    }

    protected fun dispatch(task: () -> Unit) { post(0, task) }
    protected fun post(delay: Int, task: () -> Unit) {
        if (destroyed) return
        var reference = ""
        reference = setTimeout(pagerId, delay) { timers.remove(reference); if (!destroyed) task() }
        timers.add(reference)
    }

    protected fun controller(
        messages: List<String>,
        action: (Int, String) -> Unit = { _, _ -> },
        openUrl: (String) -> Unit = {},
        error: (String) -> Unit = ::reportError,
        configure: (A2UIComposeController) -> Unit = {},
        finish: Boolean = true,
    ): A2UIComposeController {
        val controller = A2UIComposeController(registry, DateTime::currentTimestamp, ::dispatch)
        ownedControllers.add(controller)
        controller.runtime.strictV10 = true
        controller.runtime.setExpectedProtocolVersion(A2UIProtocolVersion.V1_0)
        controller.runtime.onProtocolError = { error(it["message"]?.toString() ?: it.toString()) }
        controller.onStreamError = { error(it.message) }
        controller.onResourceError = { error(it.message ?: "Resource error") }
        controller.onRenderDiagnosticsChanged = { _, messages -> if (messages.isNotEmpty()) error(messages.joinToString("; ")) }
        controller.runtime.emitWireMessage = { json ->
            val envelope = try { JSONObject(json) } catch (_: Exception) { null }
            val event = envelope?.optJSONObject("action")
            if (event != null) {
                val sourceId = event.optString("sourceComponentId")
                val definitions = controller.runtime.snapshot()?.definitions?.keys?.toList().orEmpty()
                action(definitions.indexOf(sourceId) + 1, json)
            }
        }
        A2UIComposeDemoHost.configure(controller)
        val hostFunctionInvoker = controller.runtime.customFunctionInvoker
        controller.runtime.customFunctionInvoker = { name, argsJson, spec ->
            if (name == "openUrl") {
                val args = JSONObject(argsJson)
                openUrl(args.optString("url"))
                Unit
            } else if (hostFunctionInvoker != null) {
                hostFunctionInvoker(name, argsJson, spec)
            } else {
                error("No pure Compose function implementation for '$name'")
                null
            }
        }
        configure(controller)
        controller.loadInitialMessages(messages, finish)
        return controller
    }

    protected fun feed(controller: A2UIComposeController, messages: List<String>, finish: Boolean = true) {
        messages.forEach(controller::writeStream)
        if (finish) controller.finishStream()
    }

    @Composable
    protected fun Surface(controller: A2UIComposeController, modifier: Modifier = Modifier, openUrl: (String) -> Unit = {}) {
        CompositionLocalProvider(
            LocalA2UIComposeImageSourceLoader provides A2UIComposeDemoPlatform.imageLoader(),
            LocalA2UIMarkdownLinkHandler provides openUrl,
        ) { A2UIComposeSurface(controller, modifier) }
    }

    override fun pageWillDestroy() {
        destroyed = true
        timers.toList().forEach { clearTimeout(it) }
        timers.clear()
        ownedControllers.forEach(A2UIComposeController::close)
        ownedControllers.clear()
        super.pageWillDestroy()
    }
}

internal class A2UIComposeReplicaRpcSession(
    private val controller: A2UIComposeController,
    private val status: (String) -> Unit,
    private val log: (String) -> Unit,
) {
    private var mockReqCounter = 0

    init {
        controller.runtime.catalogs.registerFunction(A2UICustomFunctionDescriptor("getGreeting", A2UIFunctionReturnType.STRING,
            A2UIFunctionInvokeMode.SYNC, A2UIComposeReplicaPayloads.rpcCatalogId, allowedCallers = "rendererOrAgent"))
        controller.runtime.catalogs.registerFunction(A2UICustomFunctionDescriptor("fetchUser", A2UIFunctionReturnType.OBJECT,
            A2UIFunctionInvokeMode.SYNC, A2UIComposeReplicaPayloads.rpcCatalogId, hasLocalImplementation = false))
        controller.runtime.preferHostRpcHandler = true
        controller.runtime.onIncomingAgentCall = ::onInbound
    }

    private fun onInbound(request: A2UIRpcRequest) {
        val requestJson = JSONObject().apply {
            put("surfaceId", request.surfaceId); put("requestId", request.requestId); put("name", request.name)
            put("args", JSONObject().apply { request.args.forEach { (key, value) -> put(key, value) } })
            request.timeoutMs?.let { put("timeoutMs", it) }
            request.catalogId?.let { put("catalogId", it) }
        }.toString()
        log("← agent callRendererFunction: $requestJson")
        when (request.name) {
            "getGreeting" -> {
                val recipient = request.args["name"]?.toString().orEmpty()
                status("Inbound getGreeting(name=\"$recipient\") → ok")
                log("→ host responding ok for requestId=${request.requestId}")
                controller.runtime.respondToAgent(request.surfaceId, request.requestId, "Hello, $recipient!")
            }
            else -> {
                log("→ host failing (UNKNOWN_FUNCTION) requestId=${request.requestId}")
                controller.runtime.failAgentRequest(request.surfaceId, request.requestId,
                    A2UIRpcError("UNKNOWN_FUNCTION", "renderer does not know function '${request.name}'"))
            }
        }
    }

    fun simulateAgentCall() {
        val envelope = A2UIComposeReplicaPayloads.rpcCall("req-${++mockReqCounter}")
        status("Mock agent -> callRendererFunction getGreeting")
        log("agent → $envelope")
        controller.writeStream(envelope)
    }

    fun fetchUser() {
        val args = "{\"id\":42}"
        status("Host -> invokeAgentFunction fetchUser")
        val requestId = controller.runtime.invokeAgentFunction("fetchUser", mapOf("id" to 42),
            catalogId = A2UIComposeReplicaPayloads.rpcCatalogId, timeoutMs = 5_000L) { response ->
            val result = (response.result as? Map<*, *>)?.let { values -> JSONObject().apply { values.forEach { (key, value) -> put(key.toString(), value) } } }
            val responseError = response.error
            val payload = JSONObject().apply {
                put("surfaceId", response.surfaceId); put("requestId", response.requestId)
                if (response.isSuccess) put("result", result ?: response.result)
                else put("error", JSONObject().apply { put("code", responseError!!.code); responseError.message?.let { put("message", it) } })
            }
            log("← onComplete: $payload")
            status(when {
                result != null -> "fetchUser result: $result"
                responseError != null -> "fetchUser error: ${responseError.code}"
                else -> "fetchUser: (empty response)"
            })
        }
        log("→ host invokeAgentFunction reqId=$requestId args=$args")
        val response = A2UIComposeReplicaPayloads.rpcReply(requestId)
        log("mock-agent → $response")
        controller.writeStream(response)
    }
}

@Composable
internal fun ComposeReplicaButton(
    title: String,
    modifier: Modifier = Modifier,
    height: Int = 40,
    radius: Int = 6,
    fontSize: Int = 14,
    color: Color = Color(0xFF5470C6),
    onClick: () -> Unit,
) {
    Box(modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(radius.dp)).background(color).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(title, color = Color.White, fontSize = fontSize.sp)
    }
}
