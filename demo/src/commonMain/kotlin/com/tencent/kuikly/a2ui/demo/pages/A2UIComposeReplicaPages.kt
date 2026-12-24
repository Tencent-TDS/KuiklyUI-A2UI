package com.tencent.kuikly.a2ui.demo.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.tencent.kuikly.a2ui.compose.A2UIComposeController
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.Spacer
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.setContent
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.flow.collect

@Page("A2UIComposeSurfaceDemo")
class A2UIComposeSurfaceDemoPager : A2UIComposeReplicaPage() {
    private var cards by mutableStateOf(listOf<A2UIComposeController>())
    private var lastAction by mutableStateOf("(none)")
    private var lastError by mutableStateOf("")
    private var scrollRequest by mutableStateOf(0)

    override fun reportError(message: String) {
        lastError = message
        super.reportError(message)
    }

    override fun willInit() {
        super.willInit()
        repeat(A2UIComposeReplicaPayloads.initialCardCount) { appendCard(false) }
        setContent {
            val scroller = rememberLazyListState()
            LaunchedEffect(scrollRequest) {
                if (scrollRequest > 0) {
                    var ticks = 3
                    snapshotFlow {
                        val info = scroller.layoutInfo
                        Triple(info.totalItemsCount, info.visibleItemsInfo.lastOrNull()?.index, info.visibleItemsInfo.lastOrNull()?.size)
                    }.collect { size ->
                        if (ticks > 0 && size.first == cards.size) {
                            ticks--
                            val info = scroller.layoutInfo
                            val bottomOffset = if (size.second == cards.lastIndex) {
                                ((size.third ?: 0) - info.viewportEndOffset + info.viewportStartOffset).coerceAtLeast(0)
                            } else 0
                            scroller.animateScrollToItem(cards.lastIndex, bottomOffset)
                        }
                    }
                }
            }
            Column(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
                Text("Last A2UI action: $lastAction", fontSize = 14.sp, color = Color.Black)
                Spacer(Modifier.height(12.dp))
                if (lastError.isNotEmpty()) {
                    Text("A2UI error: $lastError", fontSize = 12.sp, color = Color(0xFFB3261E))
                    Spacer(Modifier.height(8.dp))
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFFF5F5F5)), state = scroller) {
                    items(cards.size, key = { it }) { index ->
                        Surface(cards[index], Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(6.dp)).background(Color.White),
                            openUrl = { lastAction = "card #${index + 1} openUrl: $it" })
                    }
                }
                Spacer(Modifier.height(12.dp))
                ComposeReplicaButton("+ Add new AI card", height = 44, radius = 8, fontSize = 15, color = Color(0xFF1A73E8)) { appendCard(true) }
            }
        }
    }

    private fun appendCard(scroll: Boolean) {
        val index = cards.size
        val next = controller(A2UIComposeReplicaPayloads.card(index),
            action = { tag, json -> lastAction = formatComposeReplicaAction(index, tag, json) },
            openUrl = { lastAction = "card #${index + 1} openUrl: $it" })
        cards = cards + next
        if (scroll) scrollRequest++
    }
}

@Page("A2UIComposeCaseList")
class A2UIComposeCaseListPager : A2UIComposeReplicaPage() {
    private var lastAction by mutableStateOf("(none)")
    private var lastError by mutableStateOf("")

    override fun reportError(message: String) {
        lastError = message
        super.reportError(message)
    }

    override fun willInit() {
        super.willInit()
        val title = pageData.params.optString("title", "")
        val cases = parseComposeReplicaCases(pageData.params.optString("cases", ""))
        val surfaces = cases.mapIndexed { index, case ->
            controller(case.messages,
                action = { tag, json -> lastAction = "case #${index + 1} tag=$tag action=$json" },
                openUrl = { lastAction = "case #${index + 1} openUrl: $it" },
                error = { message ->
                    lastError = "case #${index + 1} ${case.name}: $message"
                    println("[A2UICaseList] $lastError")
                })
        }
        setContent {
            Column(Modifier.fillMaxSize().background(Color.White).padding(12.dp)) {
                if (title.isNotEmpty()) {
                    Text(title, fontSize = 16.sp, color = Color.Black)
                    Spacer(Modifier.height(4.dp))
                }
                Text("Last A2UI action: $lastAction", fontSize = 12.sp, color = Color(0xFF888888))
                Spacer(Modifier.height(8.dp))
                Text(if (lastError.isEmpty()) "" else "A2UI error: $lastError", fontSize = 12.sp, color = Color(0xFFB3261E))
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color(0xFFF5F5F5)).padding(8.dp)) {
                    items(cases.size, key = { it }) { index ->
                        val case = cases[index]
                        Column(Modifier.fillMaxWidth().padding(top = if (index == 0) 0.dp else 10.dp)) {
                            if (case.name.isNotEmpty()) Text("${index + 1}. ${case.name}", fontSize = 13.sp, color = Color(0xFF333333))
                            if (case.description.isNotEmpty()) {
                                Spacer(Modifier.height(2.dp))
                                Text(case.description, fontSize = 11.sp, color = Color(0xFF888888))
                                Spacer(Modifier.height(4.dp))
                            }
                            Surface(surfaces[index], Modifier.fillMaxWidth().padding(bottom = 4.dp).clip(RoundedCornerShape(6.dp)).background(Color.White),
                                openUrl = { lastAction = "case #${index + 1} openUrl: $it" })
                        }
                    }
                }
            }
        }
    }
}

@Page("A2UIComposeChartDemo")
class A2UIComposeChartDemoPager : A2UIComposeReplicaPage() {
    private var lastAction by mutableStateOf("动画已启用；更新数据重播入场，点击图表触发标准 action")
    private var lastError by mutableStateOf("")
    private lateinit var surface: A2UIComposeController
    private var animationEnabled = true
    private var revision = 0

    override fun reportError(message: String) { lastError = message; super.reportError(message) }

    override fun willInit() {
        super.willInit()
        surface = controller(A2UIComposeReplicaPayloads.chartInitial(), action = { tag, json -> lastAction = "tag=$tag $json" })
        setContent {
            Column(Modifier.fillMaxSize().background(Color.White).padding(12.dp)) {
                Text(lastAction, fontSize = 14.sp, color = Color.Black)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ComposeReplicaButton("动画开关", Modifier.weight(1f)) { toggleAnimation() }
                    ComposeReplicaButton("更新数据", Modifier.weight(1f)) { updateData() }
                    ComposeReplicaButton("清空数据", Modifier.weight(1f)) { clearData() }
                }
                ReplicaError(lastError)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(Modifier.fillMaxSize()) {
                        item { Surface(surface, Modifier.fillMaxWidth()) }
                    }
                }
            }
        }
    }

    private fun toggleAnimation() {
        animationEnabled = !animationEnabled
        feed(surface, listOf(A2UIComposeReplicaPayloads.chartComponents(animationEnabled)))
        lastAction = if (animationEnabled) "动画已启用；开关会重建内部图表" else "动画已关闭"
    }
    private fun updateData() {
        feed(surface, A2UIComposeReplicaPayloads.chartUpdate(++revision))
        lastAction = "数据已更新；更新动画是重播入场，不是旧值插值"
    }
    private fun clearData() {
        feed(surface, A2UIComposeReplicaPayloads.chartClear())
        lastAction = "数据已清空；点更新数据重新填充"
    }
}

@Page("A2UIComposeTableDemo")
class A2UIComposeTableDemoPager : A2UIComposeReplicaPage() {
    private var lastAction by mutableStateOf("横向查看更多列，纵向浏览数据；点击触发通用 action")
    private var lastError by mutableStateOf("")
    private lateinit var surface: A2UIComposeController
    private var revision = 0

    override fun reportError(message: String) { lastError = message; super.reportError(message) }

    override fun willInit() {
        super.willInit()
        surface = controller(A2UIComposeReplicaPayloads.tableInitial(), action = { _, json -> lastAction = json })
        setContent {
            Column(Modifier.fillMaxSize().background(Color.White).padding(12.dp)) {
                Text("内置 Table · 轻量文本表格", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.Black)
                Spacer(Modifier.height(8.dp))
                Text(lastAction, fontSize = 13.sp, color = Color.Black)
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ComposeReplicaButton("更新数据", Modifier.weight(1f)) {
                        feed(surface, listOf(A2UIComposeReplicaPayloads.tableRows(++revision)))
                        lastAction = "已更新第 $revision 轮数据；全部单元格按字符串展示"
                    }
                    ComposeReplicaButton("清空", Modifier.weight(1f)) { feed(surface, listOf(A2UIComposeReplicaPayloads.tableClear())) }
                }
                ReplicaError(lastError)
                Spacer(Modifier.height(12.dp))
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) { item { Surface(surface, Modifier.fillMaxWidth()) } }
            }
        }
    }
}

@Page("A2UIComposeRpcDemo")
class A2UIComposeRpcDemoPager : A2UIComposeReplicaPage() {
    private var statusLine by mutableStateOf("Tap a button below to trigger an RPC.")
    private var eventLog by mutableStateOf(listOf<String>())
    private lateinit var session: A2UIComposeReplicaRpcSession

    private fun log(line: String) { eventLog = (listOf(line) + eventLog).take(200) }
    override fun reportError(message: String) { log("! $message"); super.reportError(message) }

    override fun willInit() {
        super.willInit()
        val surface = controller(A2UIComposeReplicaPayloads.rpcInitial(),
            action = { _, json -> log("surface action: $json") }, openUrl = { log("surface openUrl: $it") },
            configure = { session = A2UIComposeReplicaRpcSession(it, { statusLine = it }, ::log) }, finish = false)
        setContent {
            Column(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
                Text("A2UI v1.0 RPC Demo", fontSize = 18.sp, color = Color.Black)
                Spacer(Modifier.height(4.dp))
                Text("Status: $statusLine", fontSize = 12.sp, color = Color(0xFF666666))
                Spacer(Modifier.height(10.dp))
                Surface(surface, Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color(0xFFF2F6FB)).padding(8.dp),
                    openUrl = { log("surface openUrl: $it") })
                Spacer(Modifier.height(14.dp))
                ComposeReplicaButton("Mock agent → getGreeting(\"Ada\")", color = Color(0xFF1A73E8)) { session.simulateAgentCall() }
                Spacer(Modifier.height(8.dp))
                ComposeReplicaButton("Fetch user from agent (id=42)", color = Color(0xFF34A853)) { session.fetchUser() }
                Spacer(Modifier.height(8.dp))
                ComposeReplicaButton("Clear event log", height = 36, fontSize = 12, color = Color(0xFFBDBDBD)) { eventLog = emptyList() }
                Spacer(Modifier.height(14.dp))
                Text("Event log (newest first)", fontSize = 13.sp, color = Color(0xFF444444))
                Spacer(Modifier.height(2.dp))
                LazyColumn(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color(0xFFFAFAFA)).padding(6.dp)) {
                    items(eventLog.size) { index ->
                        Text(eventLog[index], fontSize = 11.sp, color = Color(0xFF333333))
                        Spacer(Modifier.height(2.dp))
                    }
                }
            }
        }
    }
}

@Page("A2UIComposeWeatherDemo")
class A2UIComposeWeatherDemoPager : A2UIComposeReplicaPage() {
    private var lastError by mutableStateOf("")
    override fun reportError(message: String) { lastError = message; super.reportError(message) }

    override fun willInit() {
        super.willInit()
        val surface = controller(A2UIComposeReplicaPayloads.weather())
        setContent {
            Column(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
                Text("Compose 页面接入 A2UI 示例", color = Color.Black, fontSize = 18.sp)
                Spacer(Modifier.height(4.dp))
                Text("宿主：Kuikly Compose（ComposeContainer + setContent）\n嵌入：A2UIComposeSurface（纯 Compose，无 DSL 桥接）", color = Color(0xFF666666), fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Surface(surface, Modifier.fillMaxWidth().background(Color(0xFFF5F5F5)))
                ReplicaError(lastError)
            }
        }
    }
}

@Composable
private fun ReplicaError(message: String) {
    if (message.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text("A2UI error: $message", fontSize = 12.sp, color = Color(0xFFB3261E))
    }
}
