## A2UI on Kuikly：原理 / 实现架构 / 关键流程 / 逻辑细节

> 版本：本项目仅支持 [A2UI 1.0 官方规范](https://a2ui.org/) + Kuikly `styles` 扩展。每条 envelope 必须携带 `version: "1.0"`，不支持其他版本与混合版本消息流；下文基于本仓库 `a2ui/` 模块整理。
> 作用范围：本文详述 `a2ui/` 的旧 DSL/native Adapter、Applier 和平台 renderer。项目另有独立 `a2ui-compose/`，由 controller/registry/surface 在 Kuikly Composition 内渲染；共享协议会话，不复用旧 Flex 子树。现行平台接入见 [Compose Page 指南](A2UI_INTEGRATION_COMPOSE_PAGE.md)，总体模块清单见 [根 README](../README.md)。

---

### 1. 背景与定位

#### 1.1 A2UI 协议是什么

A2UI（Agent to UI）是 Google 主导的"AI 生成 UI"协议，专门为 LLM/Agent **流式生成可更新原生 UI** 设计。其核心理念：

1. **结构与数据分离**：UI 描述（`components`）与数据（`dataModel`）独立下发，组件通过 JSON Pointer 路径绑定数据。
2. **流式 / 增量渲染**：服务端以 JSONL 流方式持续下发消息，客户端边解析边构造 / 增量更新 UI。
3. **Catalog 可换**：协议封套（envelope）与组件目录（catalog）解耦。

A2UI 1.0 的现行协议要点：
- Agent→Renderer：`createSurface` / `updateComponents` / `updateDataModel` / `deleteSurface` / `callRendererFunction` / `agentFunctionResponse`
- 组件使用 `"component": "Text"` 这种平坦 discriminator
- 数据绑定为 `{"@path": "/xxx"}`，函数调用为 `{"@call": "...", "args": {...}}`，`@call` 必须是字符串
- basic catalog 声明 14 个内置函数；模板下标用 `{"@call":"@index"}` 系统函数
- `ChildList` 模板保持 `children: { path, componentId }`
- 组件按契约使用 `@accessibility` / `@checks`；校验规则以 `condition` 执行函数或路径

协议规范详情见 [a2ui.org](https://a2ui.org/)。

#### 1.2 Kuikly A2UI 的扩展：`styles` 字段

Kuikly A2UI 采用的 1.0 协议 catalog 位于 [`catalogs/kuikly_a2ui_catalog_v1_0.json`](../catalogs/kuikly_a2ui_catalog_v1_0.json)。它物化官方 basic catalog，追加**可选**的 `styles` 属性包及 SDK 内置组件：

- 官方基础组件使用受支持的 1.0 basic catalog ID；
- `styles`、Chart、Table 等扩展使用 `catalogId: "kuikly_a2ui_catalog_v1_0.json"`。这些 JSON 仅供服务端生成与离线校验，客户端不加载或解析 schema。

`styles` 分三类：

| Schema 片段 | 适用组件 | 覆盖字段 |
|-------------|---------|---------|
| `KuiklyCommonStyles` | `Image`、`Icon`、`Video`、`AudioPlayer`、`Divider`、`Button`、`TextField`、`CheckBox`、`ChoicePicker`、`Slider`、`DateTimeInput`、`Chart`、`Table` | 26 个公共字段：尺寸/Margin/背景/边框/透明度/阴影/变换/定位 |
| `KuiklyTextStyles` | 仅 `Text` | 全部公共字段 + 保留的 13 个文本专属字段，共 39 个 |
| `KuiklyContainerStyles` | 仅 `Row`、`Column`、`Card`、`List`、`Tabs`、`Modal` | 全部公共字段 + 5 个内边距字段，共 31 个 |

文本和容器定义通过 `allOf` 中的 `$ref` 包括开放的公共定义，`styles` 保持扁平对象；直接使用公共样式的组件及两类组合定义在最终对象层使用 `unevaluatedProperties: false` 闭合。`flex`、`flexGrow`、`flexShrink`、`flexBasis`、`alignSelf` 及独立的 `borderWidth` / `borderColor` / `borderStyle` 不再属于任何公开样式；内边距仅属于上述六类容器。迁移规则见[样式规范](A2UI_CATALOG_STYLES_SPEC.md)。

> 与 A2UI 协议层字段（`id` / `action` / `@accessibility`）语义重叠的字段被有意排除在 `styles` 之外，避免歧义。

`styles` 的展开由 `A2UIComponentMapper.expandStyles(...)` 完成，把合法 styles 键映射为 Kuikly 原生 prop 后并回主 props map；字段类型以当前扩展 catalog 为准，不保证每个字段都接受动态对象。完整字段清单见 [README §协议扩展](../README.md#协议扩展styles-字段)。

#### 1.3 两类组件

一个 A2UI Surface 里可以同时使用两类组件：

| 组件体系 | 用途 | 例子 | 走哪条适配路径 |
|---|---|---|---|
| **A2UI 协议标准组件（含 `styles` 扩展）** | AI 生成、跨平台标准协议 | `Text` / `Image` / `Button` / `Card` / `Column` / `Row` / `Tabs` / … | [`A2UIComponentMapper`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIComponentMapper.kt) |
| **业务自定义组件（Custom View）** | WebView / 地图 / 图表等平台特有能力 | `A2UIWeb` / `A2UIChart` / `A2UIMap` | [`A2UICustomViewRegistry`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/A2UICustomViewRegistry.kt) + [`A2UICustomComponentView`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/views/A2UICustomComponentView.kt) |

> **协议边界**：只接受显式 `version: "1.0"` 的 A2UI envelope。标准组件与 Kuikly 扩展按精确 `(catalogId, component)` 身份解析；不支持直接下发 Kuikly `KR*` 组件名、原生属性包或 renderer IR JSON。内部 `KR*` 渲染名称和 Kuikly Core 保持不变。业务扩展使用共享 DSL 的 `A2UIExtensionRegistry` 或平台 `registerCatalogRenderView` 精确注册，详见 [自定义组件指南](./A2UI_CUSTOM_COMPONENT_GUIDE.md)。

#### 1.4 KuiklyUI 提供了什么

[KuiklyUI](https://github.com/Tencent-TDS/KuiklyUI) 是腾讯开源的 KMP 跨端 UI 框架，特点：
- Kotlin DSL 描述声明式 UI（`attr {}` / `event {}` / `addChild()`）
- 内置 FlexBox 布局引擎（`FlexNode`）
- 平台原生渲染层（Android `KRView` / iOS C++ / HarmonyOS C++）
- `Pager` 生命周期、`PagerManager` 实例管理、`NativeBridge` 标准桥接

KuiklyUI-A2UI 工程的目标：**把 A2UI 1.0 JSON 流"翻译"成 Kuikly DSL 组件树操作**，从而在 Android / iOS / HarmonyOS 上获得统一的原生渲染能力。

#### 1.5 三种页面接入模式

Kuikly A2UI 目前支持三种接入方式：

| 接入模式 | 宿主形态 | 关键 API | 详细文档 |
|---------|---------|---------|---------|
| **Native 页面接入** | 原生 `Activity` / `UIViewController` / ArkTS `@Entry` | `A2UISurfaceView`（平台 View） | [A2UI_INTEGRATION_NATIVE_PAGE.md](./A2UI_INTEGRATION_NATIVE_PAGE.md) |
| **Kuikly 页面接入** | Kuikly `Pager`（`@Page` + DSL）| `A2UISurface { }`（DSL 组件） | [A2UI_INTEGRATION_KUIKLY_PAGE.md](./A2UI_INTEGRATION_KUIKLY_PAGE.md) |
| **同一 App 同时接入两种页面** | 混合原生页 + Kuikly 页 | 上述两者共存 | [A2UI_INTEGRATION_BOTH_PAGES.md](./A2UI_INTEGRATION_BOTH_PAGES.md) |

Kuikly 页接入模式下，`A2UISurface { }` DSL 组件会构造一个 `A2UISurfaceDSLView`，直接把 A2UI 子树嵌入宿主 Pager 的 Flex 布局树中，宿主 Pager 与 A2UI 共享同一颗 FlexNode，不再新建独立 Pager。核心实现位于 [`dsl/embed/A2UISurface.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/embed/A2UISurfaceDSLView.kt) 与 [`dsl/embed/A2UISurfaceDSLView.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/embed/A2UISurfaceDSLView.kt)。

---

### 2. 实现总览

KuiklyUI-A2UI 工程在仓库中的物理布局：

```
a2ui/
├── a2ui/                    # KMP 跨平台核心（纯 Kotlin）
│   └── src/commonMain/kotlin/com/tencent/kuikly/a2ui/
│       ├── parser/          # JSON 流式解析（A2UIStreamParser + SimpleJsonParser）
│       ├── protocol/        # 内部消息模型（A2UIMessage / A2UIMessageType）
│       ├── adapter/         # 1.0 协议适配（含 styles 展开、Icon 注册表）
│       ├── dsl/             # Kuikly DSL 桥接（Pager / Applier / Bridge）
│       │   ├── A2UIPager.kt / A2UIApplier.kt / A2UIDSLBridge.kt
│       │   ├── A2UICustomViewRegistry.kt          # 业务自定义组件注册表
│       │   └── embed/
│       │       ├── A2UISurface.kt                 # DSL 组件（嵌入 Kuikly Pager）
│       │       └── A2UISurfaceDSLView.kt          # DSL 组件的运行时 View
│       ├── bridge/          # Native↔Kotlin 桥接定义
│       ├── function/        # 自定义函数（A2UICustomFunctionRegistry）
│       ├── views/           # A2UI 专用 VirtualView（DateTimeInputView / A2UICustomComponentView）
│       └── markdown/        # 内建 Markdown Parser
├── a2ui-render-android/     # Android 平台壳（A2UISurfaceView.kt）
├── a2ui-render-ios/         # iOS 平台壳（A2UISurfaceView.swift + A2UIRenderHelper.mm）
├── a2ui-render-ohos/        # HarmonyOS 平台壳（A2UISurfaceView.ets + A2UIOhosRuntime）
├── catalogs/                # 协议 catalog
├── demo/                    # 业务 KMP 示例模块（@Page 页面样例）
├── androidAppForNativePage / iosAppForNativePage / ohosAppForNativePage      # Native 页接入示例
├── androidAppForKuiklyPage / iosAppForKuiklyPage / ohosAppForKuiklyPage      # Kuikly 页接入示例
├── androidAppForBothPages  / iosAppForBothPages  / ohosAppForBothPages       # 双接入示例
└── androidAppForTest       / iosAppForTest       / ohosAppForTest            # 协议 & 功能测试 App
```

#### 2.1 整体数据流

```mermaid
flowchart LR
    Server["Agent / LLM<br/>(JSON Stream)"]
    subgraph HostPage["Host Page"]
      SurfaceView["A2UISurfaceView<br/>(原生页接入)"]
      SurfaceDSL["A2UISurface { }<br/>(Kuikly 页嵌入)"]
    end
    subgraph Kotlin["A2UI Core (KMP)"]
      Entry["A2UICoreEntry"]
      BM["A2UIBridgeManager"]
      Bridge["A2UIDSLBridge"]
      Parser["A2UIStreamParser"]
      Adapter["A2UIProtocolAdapter<br/>(含 styles 展开)"]
      Applier["A2UIApplier"]
      Pager["A2UIPager 或<br/>宿主 Pager"]
    end
    subgraph KuiklyCore["Kuikly Core"]
      Tree["DSL Component Tree<br/>FlexNode / Shadow"]
      NB["NativeBridge"]
    end
    Native["Native Render Layer<br/>KuiklyRenderLayerHandler"]

    Server -->|writeStream| SurfaceView
    Server -->|writeStream| SurfaceDSL
    SurfaceView -->|callKotlinMethod| Entry --> BM --> Bridge
    SurfaceDSL -->|直接调用| Bridge
    Bridge --> Parser --> Adapter --> Bridge
    Bridge --> Applier --> Pager --> Tree
    Tree --> NB -->|toNative| Native
    Native -->|VIEW_CLICK / VIEW_EVENT| Entry
```

#### 2.2 架构核心特征

| 设计点 | 决策 | 落点 |
|---|---|---|
| 协议 → 组件 | 经 `A2UIProtocolAdapter` 把 1.0 平坦协议（含 `styles` 扩展）转换成内部 `A2UIMessage` 序列 | [`A2UIProtocolAdapter.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIProtocolAdapter.kt) |
| `styles` 展开 | 通过 `A2UIComponentMapper.expandStyles(...)` 把可选 `styles` 键映射为 Kuikly 原生 prop | [`A2UIComponentMapper.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIComponentMapper.kt) |
| 组件 → 视图 | `A2UIApplier` 把消息直接翻译为 Kuikly DSL `addChild` / `attr {}` / `removeChild` | [`A2UIApplier.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/A2UIApplier.kt) |
| 布局 | 完全复用 Kuikly FlexNode 引擎，A2UI 不做手动布局 | `A2UIPager` 走内容驱动 |
| 文本测量 | 复用 RichTextView 内置 Shadow，无需手动 MeasureFunction | Kuikly Core `RichTextView` / `A2UITextRenderer` |
| 双向绑定 | TextField / CheckBox / Slider / ChoicePicker / DateTimeInput 走 `__xxxBindingPath` | `Applier.onXxxValueChanged` 回调链 |
| 容器自适应高度 | WRAP_CONTENT：root FlexNode 算完高度后回报给 Native | `pageViewHeight = 10000` 哨兵 + `onContentHeightChanged` |
| Kuikly 页嵌入 | 用 `A2UISurface { }` DSL 组件把 A2UI 子树挂到宿主 Pager 的 Flex 树 | [`embed/A2UISurface.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/embed/A2UISurfaceDSLView.kt) / [`A2UISurfaceDSLView.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/embed/A2UISurfaceDSLView.kt) |
| 三大对外扩展 | 自定义函数 / 自定义组件 / 自定义 Icon 图片均为一等对外能力 | `A2UICustomFunctionRegistry` / `A2UICustomViewRegistry` / `A2UIIconRegistry` |

---

### 3. 演进里程碑

按主题归类的实现主线（不再枚举全部逐条提交）：

| 阶段 | 主要工作 |
|---|---|
| ① 框架初始化 | KuiklyUI-A2UI 工程基础骨架、Message 内部模型、流式解析器 |
| ② 切换到 Kuikly DSL 路径 | 从旧的"消息→FlexNode→KRRender"重构为 `A2UIDSLBridge → A2UIApplier → Kuikly DSL Tree` |
| ③ 三端平台壳 | Android `A2UISurfaceView.kt`、iOS `A2UISurfaceView.swift` + `A2UIRenderHelper.mm`、HarmonyOS `A2UISurfaceView.ets` |
| ④ 1.0 协议适配主线 | 实现 1.0 basic catalog；36 个官方示例接入；ChildList 模板；14 个内置函数 |
| ⑤ 组件与交互完备 | Tabs / ChoicePicker / DateTimeInput / Slider / CheckBox / TextField / Checks 校验 / Action 机制 |
| ⑥ 双向绑定与数据同步 | `A2UIValue` 类型安全值、`sendDataModel` 双向同步、模板 scope 相对路径、依赖追踪 |
| ⑦ Kuikly `styles` 扩展 | catalog 定义 Common / Text / Container 三类样式；`A2UIComponentMapper.expandStyles(...)` 按组件过滤后展开 |
| ⑧ Kuikly 页嵌入 | `A2UISurface { }` DSL 组件 + `A2UISurfaceDSLView`，与宿主 Pager 共享同一颗 Flex 树 |
| ⑨ HarmonyOS 平台壳 | `a2ui-render-ohos` + `A2UIOhosRuntime` 应用级安装 + SDK generic provider；每个应用只链接一份业务 `libshared.so` |
| ⑩ 三大对外扩展 | `A2UICustomFunctionRegistry` / `A2UICustomViewRegistry` / `A2UIIconRegistry` 一等 API |
| ⑪ Action 协议收敛 | 移除自定义 `showAlert`；`action.functionCall` 仅保留 `openUrl` + 用户 VOID 自定义函数（非保留名 warn） |
| ⑫ 12 个示例 App | `androidAppFor* / iosAppFor* / ohosAppFor*` × 4 种接入形态，Test App 覆盖 36 个 1.0 官方示例 |

---

### 4. 协议规范要点速查（1.0 + Kuikly `styles`）

下面是与实现强相关的协议要点（完整内容见 [a2ui.org](https://a2ui.org/)；Kuikly 扩展见 [`catalogs/kuikly_a2ui_catalog_v1_0.json`](../catalogs/kuikly_a2ui_catalog_v1_0.json)）：

#### 4.1 Agent→Renderer 消息

所有 envelope 携带 `version: "1.0"`，且只有一个消息字段。

| 消息 | 字段 | 语义 |
|---|---|---|
| `createSurface` | `surfaceId`、`catalogId?`、`sendDataModel?`、`dataModel?`、`components?`、`metadata?` | 创建表面；隐式 Surface 固定 child 为 root；先应用初始数据再求值组件，不含 theme |
| `updateComponents` | `surfaceId`、`components: [...]` | 平坦组件列表 + adjacency-list 树关系（`children`/`child`）；此前须创建 surface |
| `updateDataModel` | `surfaceId`、`path?`、`value` | value 必填；path 缺省或 `/` 指整个模型，显式 null 删除键值 |
| `deleteSurface` | `surfaceId` | 销毁已创建的 surface |
| `callRendererFunction` | `functionCallId`、`callFunction`、`surfaceId?` | callFunction 内字符串 @call 与显式 catalogId；不携带 timeoutMs |
| `agentFunctionResponse` | `functionCallId`、`value` 或 `error` | 恰好一个结果分支；error 只含 code/message，不含响应 surfaceId |

#### 4.2 数据模型（Dynamic*）

任何属性都可以是：
- 字面量（string / number / bool / list）
- `{"@path": "/abs/path"}` JSON Pointer 绝对路径
- `{"@path": "relative/path"}` 相对路径（仅 ChildList 模板内有效）
- `{"@call": "fnName", "args": {...}}` 函数调用

输入组件（TextField/CheckBox/Slider/ChoicePicker/DateTimeInput）建立**双向绑定**：用户操作即时改 dataModel，所有依赖该路径的组件自动重渲。

#### 4.3 ChildList 模板

```json
{ "id": "list", "children": { "path": "/items", "componentId": "row-tpl" } }
```
对每个 `/items[i]` 实例化模板树，模板内的相对路径基于该子项 scope 解析。

#### 4.4 函数

basic catalog 内置 14 个函数：`required` / `regex` / `length` / `numeric` / `email` / `formatString` / `formatNumber` / `formatCurrency` / `formatDate` / `pluralize` / `openUrl` / `and` / `or` / `not`。

#### 4.5 Checks

```json
"@checks": [{ "condition": { "@call": "required", "args": {"value": {"@path": "/email"}} }, "message": "Email is required" }]
```
- 输入组件失败：渲染错误文本、红边框
- Button 失败：自动 disabled

#### 4.6 Action

```json
{"action": { "event": { "name": "submit", "context": {} } }}
{"action": { "functionCall": { "@call": "openUrl", "args": {"url": "https://example.com/"} } }}
```

- `action.event`：点击回传 `{"version":"1.0","action":{...}}`，宿主通过 `onAction(...)` 读取 `message.action`；其中包含 name、surfaceId、sourceComponentId、timestamp、已解析 context 和可选 userMessage。整数 tag 不等于组件 ID。
- `action.functionCall`：使用当前 catalog 声明且已精确注册的函数，执行受本地权限与可信激活约束（详见 [自定义函数指南](./A2UI_CUSTOM_FUNCTION_GUIDE.md)）。不能通过未知名称或 wire 元数据绕过本地策略。
- 早期版本曾内建 `showAlert` 便利函数，现已移除；如需 alert / toast，请通过 `action.event` 由业务侧决定 UI。

#### 4.7 Kuikly `styles` 扩展

每个 A2UI 标准组件及内置 `Chart`、`Table` 都可以在 1.0 语义字段之外，追加一个可选、扁平的 `styles` 对象。`Text` 使用 `KuiklyTextStyles`；`Row`、`Column`、`Card`、`List`、`Tabs`、`Modal` 使用 `KuiklyContainerStyles`，仅这六类接受内边距；其余组件使用 `KuiklyCommonStyles`：

```json
{
  "id": "card", "component": "Card", "child": "title",
  "styles": {
    "padding": 16,
    "borderRadius": 12,
    "boxShadow": { "offsetX": 0, "offsetY": 4, "radius": 12, "color": "text_tertiary" }
  }
}
```

`styles` 的允许值以当前 Kuikly 1.0 catalog 为准，不是所有字段都支持动态对象。固定卡片颜色使用 styles 内的 snake_case token，不下发字面颜色或协议主题配置；AI 生成消息须省略 styles。展开由 `A2UIComponentMapper.expandStyles(...)` 完成，主题消费见 [主题指南](../theme/a2ui-theme.md)。

---

### 5. 实现架构详解

下文按照"模块 → 文件 → 关键逻辑"的方式展开。

#### 5.1 协议层：Message 内部模型

[`A2UIMessageType.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/protocol/A2UIMessageType.kt) 定义内部消息枚举：`CREATE_SURFACE / CREATE_COMPONENT / UPDATE_COMPONENT / REMOVE_COMPONENT / UPDATE_DATA / BATCH_UPDATE / SET_LAYOUT / STREAM_END / ACTION / EVENT / ...`

[`A2UIMessage.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/protocol/A2UIMessage.kt) 是统一数据载体（`type` / `surfaceId` / `tag` / `viewName` / `parentTag` / `index` / `props` / `data` / `messages` / `config`）。

> **关键设计**：`A2UIProtocolAdapter` 把 1.0 外部协议（字符串 id + 嵌套结构）转换为这套内部格式（**整型 tag + 显式 parentTag/index**），后续 `Applier` 完全只面向内部格式工作。这使得 Applier 可以与协议版本解耦。

#### 5.2 解析层：流式 JSON 增量解析

[`A2UIStreamParser.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/parser/A2UIStreamParser.kt) 实现：

- 字符级状态机：跟踪 `braceDepth`、`inString`、`escaped`、`messageStartIndex`，支持 chunk 分片喂入
- 大括号深度归零时切出一个完整 JSON 对象，调用 `SimpleJsonParser.parse(...)` 解析为 `Map<String, Any?>`
- **单版本入口**：每条完整 envelope 必须携带 `version: "1.0"` 并符合对应消息结构，经 `A2UIProtocolAdapter.convertMessage()` 转内部格式；不因缺少版本或消息字段而回退到 legacy 格式
- `feed(chunk)` 增量喂数据；`finish()` 触发 `onStreamEnd` 但**不重置** `protocolAdapter`（保留 surface 生命周期内的 `tagToAction / idToTag`），仅 `reset()` 全量重置

> 这种"父级解析器 + 协议适配器"分工使 wire 解码与内部树操作解耦，但不构成其他版本的兼容入口。

#### 5.3 适配层：A2UIProtocolAdapter（核心）

[`A2UIProtocolAdapter.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIProtocolAdapter.kt)（148KB / 3628 行，单类）是整个 a2ui 模块中**最复杂也最重要**的一块。它维护下列状态：

| 状态 Map | 用途 |
|---|---|
| `idToTag` | 协议 string id → 内部 int tag |
| `tagToComponentName` | tag → 1.0 组件类型（用于 buttonVariant 等回查） |
| `idToChildren` | id → 当前子节点 id 列表（增量 diff 用） |
| `idToOriginalDef` | id → 原始组件 JSON 定义（dataModel 更新时重新评估属性） |
| `tagToAction` | tag → action JSON 字符串（点击时透传给 host） |
| `dataKeyToFuncDependents` / `dataKeyToPathDependents` / `dataKeyToChecksDependents` | 数据 key → 依赖该 key 的组件 id（精准重渲依据） |
| `checksRegistry` / `idToCheckErrorTag` / `idToCheckWrapperTag` | 校验规则 + 错误文案 view tag + 错误包裹 Column tag |
| `choicePickerChipTags` / `choicePickerChipValues` | ChoicePicker 展开后的 chip tag 与 value（重渲选中态用） |
| `tabsDefinitions` / `tabsSelectedIndex` / `tabsHeaderTags` / `tabsContentWrapperTags` | Tabs 展开为 Row(headers)+多个 contentWrapper 的 metadata |
| `childListBindings` | 模板绑定：parentId → `(dataPath, templateId, generatedInstanceIds)` |
| `instanceScopePath` | 模板实例 id → 该实例对应的 scope 路径（如 `/events/0`） |
| `dataModel` | 客户端数据模型副本，绝对路径访问 |
| `primaryColor` / `sendDataModel` | 主题色与同步开关（来自 `createSurface`） |

下面分模块阐述其逻辑。

##### 5.3.1 `handleCreateSurface`

读取 `surfaceId` / `theme.primaryColor` / `sendDataModel`，记 `currentSurfaceId`，发出 `CREATE_SURFACE` 内部消息。`primaryColor` 后续用于 `Button variant=primary` 的背景色和 ChoicePicker 选中态颜色。

##### 5.3.2 `handleUpdateComponents`（增量树构造）

完整流程是 5 趟扫描：

1. **Pass 1：分配 tag** —— 遍历 components，新 id 分配自增 tag、记入 `newIds`
2. **Pass 2：建父子关系** —— 同时处理三种引用：
   - `children: ["a","b","c"]` 静态数组
   - `children: { path, componentId }` ChildList 模板（注册 `childListBindings`，**不进 childToParent**，而是注册 `__childlist__$id` 依赖标记到 `dataKeyToPathDependents`）
   - `child: "x"` 单子（Card / Button）
   - `tabs: [...]` Tabs 子结构（写入 `tabsDefinitions`）
   - 同步缓存 `componentVariantCache[id] = variant`
3. **Pass 3：拓扑排序** —— 用经典 DFS 保证父先于子：
   ```kotlin
   fun visit(id: String) {
       if (id in visited || id !in idToComp) return
       visited.add(id)
       childToParent[id]?.let { if (it in idToComp) visit(it) }
       sortedIds.add(id)
   }
   ```
4. **Pass 4：屏蔽模板树** —— 对每个 `childListBindings`，把 templateId 及其后代 id 全部加入 `templateIds`，避免它们作为普通组件创建（仅在数据到来时实例化）
5. **Pass 5：按拓扑顺序生成消息**——这是真正的核心：
   - 普通组件：先解析精确 catalog 身份，再由 `computeProperties` / `computeScopedProperties` 执行 1.0 语义映射与 `styles` 展开 → 一条内部 `CREATE_COMPONENT`；该内部消息不是可直接下发的 JSON 协议
   - **TextField with checks**：自动扩展为 `Column(wrapper) → [TextField, Text(error)]`，error 文本初始隐藏（`height=0, opacity=0`），分配额外两个 tag
   - **ChoicePicker**：扩展为 `Row → chip[…]`，每个 chip 是 `KRView + KRRichTextView`，chip 上注入 `__choicePickerParentId` / `__choiceOptionValue` / `__choicePickerVariant`，点击事件由 `A2UIApplier` 注册一次
   - **Tabs**：扩展为 `Column → [HeaderRow → headers..., ContentWrapper0, ContentWrapper1, ...]`；非选中 wrapper `height=0`，选中 wrapper `flex=1`；headers 注入 `__tabsParentId` / `__tabIndex`
   - **已存在组件**：发 `UPDATE_COMPONENT` + 老 children 中已删除的发 `REMOVE_COMPONENT`

##### 5.3.3 `handleUpdateDataModel`（数据驱动重渲）

```
upsert dataModel
 → expandChildListBindings()      // 重新展开模板列表
 → for compId in 受影响组件:
       根据 originalDef 重新 buildProps + 发 UPDATE_COMPONENT
       特殊处理：ChoicePicker 重渲所有 chip 的选中态、Checks 重新评估
```

`expandChildListBindings` 的算法：
1. 拿到 `dataPath` 上的 List 数据
2. 删除上一轮 `generatedInstanceIds` 对应的所有 view（`REMOVE_COMPONENT`）
3. 对每个 array item：以 `instanceId = "${templateId}__${index}"` 命名，递归调用 `instantiateTemplate` / `instantiateNestedChild` 创建模板树副本
4. 模板树内构造 props 时调用 `buildPropsWithScope`，**相对路径通过 `resolveRelativePath(itemData)` 解析**，绝对路径仍走 `resolveNestedDataPath(dataModel)`

##### 5.3.4 `buildProps` 与"语义默认值"

不同于"哑直通"，buildProps 为每种 1.0 组件**注入实现指南要求的默认布局/样式**（详见 [basic_catalog_implementation_guide.md](https://a2ui.org/)）：

| 组件 | 默认值（节选） |
|---|---|
| `Row` | `flexDirection=row`、`alignSelf=stretch` |
| `Column` | `flexDirection=column`、`alignSelf=stretch`；不再给 Row 内无权重 Column 注入 `flex=1`，显式 `styles` 最后覆盖默认属性（见 [测量布局方案](A2UI_MEASUREMENT_LAYOUT_PLAN.md)） |
| `Card` | `borderRadius=12`、`borderWidth=1 #E0E0E0`、`padding=16`、`margin=8`（root 时 margin=0） |
| `Divider` | 1dp 线 + 8dp 上下 margin |
| `Button` | `padding=10/16` + 三 variant：primary 用 `primaryColor`、borderless 透明、default 灰底 |
| `Image` | 7 种 variant（icon/avatar/smallFeature/mediumFeature/largeFeature/header/default）：根据是否在 Row 内决定 fixed-size 或 stretch |
| `Icon` | 24dp 宽 + fontSize=20，Row/Button 内 margin=0 + marginRight=4 |
| `Text` | margin=8；如父是 primary Button，强制 `color=#FFFFFF` 且 margin=0 |
| `TextField` | 44dp 高、1dp solid #CCCCCC 边框；从 `value.path` 抽取 `__textFieldBindingPath` |
| `CheckBox` | 24x24 固定（CheckBoxView.didInit 要求） |
| `Slider` | `alignSelf=stretch`、height=40；抽取 `__sliderBindingPath` 与 `min/max` |
| `ChoicePicker` | `flexDirection=row, flexWrap=wrap`；`__choicePickerOptions/Variant/DisplayStyle/BindingPath` |
| `DateTimeInput` | `alignSelf=stretch`、margin=8；透传 `enableDate/enableTime/label` |
| `Tabs` | `flexDirection=column, alignSelf=stretch` |

然后遍历 `compMap` 的剩余字段，调用 `A2UIComponentMapper.mapProp(componentType, key, value)` 做语义映射（详见 5.3.5），最后处理 `action` / `checks` / `weight`。

##### 5.3.5 A2UIComponentMapper：1.0 语义到 Kuikly 的转换

[`A2UIComponentMapper.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIComponentMapper.kt) 集中了**协议层名词到 Kuikly 渲染层名词的映射表**：

```
Text       → KRRichTextView
Image      → KRImageView
Icon       → KRRichTextView (用 emoji/unicode 渲染)
Row/Column → KRView (flexDirection 不同)
List       → KRScrollView
Card       → KRView
Button     → KRView
TextField  → KRTextFieldView
CheckBox   → KRCheckBoxView
Slider     → KRSliderView
ChoicePicker → KRView (展开为 chip)
Tabs       → KRView (展开为 header+wrapper)
Modal      → KRView (placeholder)
DateTimeInput → KRDateTimeInputView (a2ui 自有 VirtualView)
Video / AudioPlayer → KRView (placeholder)
```

属性翻译（节选）：

| 1.0 属性 | Kuikly 属性 | 备注 |
|---|---|---|
| `text` (Text) | `text` | 经 `resolveTextValue()` 包装为 `A2UIValue.{Literal,PathBinding,FunctionCall}` |
| `variant` (Text) | 展开成 `fontSize`+`fontWeight`+`color` | h1=40 / h2=32 / ... / caption=13#666 / body=16#1A1A1A |
| `url` (Image) | `src` | |
| `fit` (Image) | `resizeMode` | contain/cover/stretch/center |
| `name` (Icon) | `text` | 60+ 个 emoji 映射；data binding 时延迟到 `resolveIconNameToChar` |
| `justify` (Row/Column) | `justifyContent` | start→flex-start, spaceBetween→space-between, ... |
| `align` (Row/Column) | `alignItems` | start→flex-start, end→flex-end, stretch |
| `label`/`value` (TextField) | `placeholder`/`text` | |
| `variant` (TextField) | obscured→keyboardTypePassword / email / number | |
| `value` (CheckBox) | `checked` | 抽 `__checkBoxBindingPath` |
| `value`/`min`/`max` (Slider) | 直接传 + 在 Applier 里 `[min,max]→[0,1]` 归一化 | |

上述 `KR*` 名称仅用于内部渲染映射，不接受在 A2UI JSON 中直接写原生组件名或照原样透传 Kuikly 属性。入站组件必须属于已解析的精确 catalog 身份；业务扩展通过共享 DSL `A2UIExtensionRegistry` 或平台 `registerCatalogRenderView` 注册，不能因名称带 `KR` 前缀而跳过注册或获得实现。详见 [自定义组件指南](./A2UI_CUSTOM_COMPONENT_GUIDE.md)。

##### 5.3.6 `styles` 扩展的展开：`A2UIComponentMapper.expandStyles`

在 `buildProps` 处理完 1.0 语义字段后，会读取组件 JSON 中可选的 `styles` map 交给 `A2UIComponentMapper.expandStyles(componentName, styles)`：

- DSL/native 按组件的 Common / Text / Container 字段集合先过滤；未知、已删除或不属于组件的字段忽略，不对其执行值求解、函数调用或绑定订阅。Catalog 校验严格拒绝这些字段；Compose 默认标准 registry Entry（含 opt-in Audio/Table/Chart）在表达式求值前拒绝，自定义 catalog 与显式 override 保留宿主合同和 validate。不能把 DSL 的忽略行为当成有效契约。
- **合法字段才求值**：对允许动态值的字段，在过滤后按普通或模板 scope 统一评估路径/函数绑定，再交给原生属性解析；字段类型仍以当前 Catalog 为准，不保证任意字段都接受动态对象。
- `border` 统一使用严格字符串 `width style color_token` 或必填 `width`、`style`、`color` 的对象，两端共享解析规则并保留 `solid` / `dotted` / `dashed` 线型。独立 `borderWidth` / `borderColor` / `borderStyle` 不再合并或接受；迁移时需显式补齐值，`borderRadius` 保持独立。
- `Text` 接受公共字段与 13 个文本字段；`Row`、`Column`、`Card`、`List`、`Tabs`、`Modal` 接受公共字段与 5 个 padding 字段；其余组件只接受公共字段。内部 Kuikly flex/alignSelf 和 Button 主题 padding 保持，不作为公开 JSON 样式能力。

展开完成后的 `(key, value)` 列表直接 `putAll` 到主 props map 上，与协议层字段（`text` / `align` / `justify` / …）共用同一份 `attr {}` 通道，实现"协议 + 表现层"透明混合。

##### 5.3.7 类型安全的 Dynamic 值：A2UIValue

[`A2UIValue.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIValue.kt) 定义 sealed class：

```kotlin
sealed class A2UIValue {
    data class Literal(val value: Any) : A2UIValue()
    data class PathBinding(val path: String, val isAbsolute: Boolean) : A2UIValue()
    data class FunctionCall(val definition: Map<*, *>) : A2UIValue()
}
```

设计动机：早期实现用 `String` 表示 path（"以 / 开头判定为路径"），但当 LLM 生成 `"/images/logo.png"` 这种字面 URL 时会被误判为路径。引入 sealed class 后，整个值传递链路保留语义，避免 `startsWith("/")` heuristic。

`resolveValue` 在主路径走根 dataModel；`resolveValueWithScope` 在 ChildList 模板内根据 `isAbsolute` 决定查根还是查 itemData。

##### 5.3.8 函数评估器（formatString / formatDate / formatNumber / formatCurrency / pluralize）

`evaluateFunctionCall` 是分发器，按 `call` 名调用：

- **`formatDate(value, format)`**：自实现 ISO 8601 解析 → 按 pattern 输出（pattern 支持 `yyyy/yy/MM/MMM/dd/d/HH/h/mm/E`），KMP 自实现，跨平台一致
- **`formatNumber(value, decimals?, useGrouping?)`**：手写 `addThousandsSeparator`
- **`formatCurrency(value, currency, decimals?)`**：包 `formatNumber` + 货币符号
- **`pluralize(count, one, other, zero?, ...)`**：CLDR 简化版
- **`formatString(value)`**：最复杂——递归扫描 `${...}` 表达式，区分"路径"`${/foo/bar}`、"内联函数调用"`${formatDate(value:..., format:...)}`、嵌套函数 `${upper(${now()})}`，逐层解析

依赖追踪：每次评估时把"参数中的 path"通过 `extractDataPaths` 抽出，注册到 `dataKeyToFuncDependents`；后续 `updateDataModel` 即可定向重渲依赖该 key 的组件。

##### 5.3.9 Checks 与 disabled

`registerChecks(id, checks)` 把每条 check 的 path 注册到 `dataKeyToChecksDependents`；`evaluateChecksForComponent(id)` 对每条 check 执行（`required`/`regex`/`length`/`numeric`/`email`/`and`/`or`/`not` 等），返回首个失败的 message 或 null。在 buildProps 阶段：
- TextField/CheckBox：写入 `__checkError`（用于 wrapper 内的 error Text）+ 红色 border
- Button：失败则 `__disabled=true` → Applier 设 `opacity=0.4` + `touchEnable=false`

#### 5.4 DSL 桥接层

##### 5.4.1 A2UIPager

[`A2UIPager.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/A2UIPager.kt) 继承 Kuikly `Pager`：

- `tagToView` / `nativeRefToProtocolTag` 双向映射，使得 Native 上报的 `nativeRef` 能反查回 A2UI 协议 tag（`getProtocolTagByNativeRef`），是点击事件分发的关键
- `body()` 返回一个空 attr 的 Column 容器
- `setSurfaceWidth(w)` / `setSurfaceSize(w, h)`：宽度走 `attr.width`，高度若 ≥10000 或 ≤0 则把 `flexNode.styleHeight = NaN`，让 FlexBox 引擎按内容自动算
- `performLayoutAndReportHeight()`：调 `onLayoutView()` 触发布局 → 读 `flexNode.layoutFrame.height` → 通过 `onContentHeightChanged` 回报 Native

##### 5.4.2 A2UIApplier

[`A2UIApplier.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/A2UIApplier.kt) 是**消息→DSL 树**的执行者：

- `createDSLView(viewName)` 工厂：把 `KRView/KRRichTextView/KRImageView/KRTextFieldView/KRSliderView/KRCheckBoxView/KRDateTimeInputView` 映射到 `DivView/RichTextView/ImageView/InputView/SliderView/CheckBoxView/DateTimeInputView`
- `createComponent(tag, viewName, parentTag, index, props)` 三段式：
  1. **设置 `BridgeManager.currentPageId = pager.pagerId`**（attr{} 内 ReactiveObserver 必需）
  2. 按 viewName 选择策略：
     - `SliderView`：先用临时宽度 `pager.surfaceWidth * 0.8f` 让 didInit 通过 → addChild 后把 styleWidth 重设为 NaN 让 alignSelf=stretch 生效 → 在 `pagerUpdateLayoutFinish` 后用真实宽度刷新（保证 panGesture 进度计算正确）
     - `CheckBoxView` / `DateTimeInputView`：props 必须在 init lambda 中传入（didInit 依赖）
     - 其他 view：先 addChild 空 init → 再 applyProps（让 isRenderView 检查通过）→ 最后 `insertDomSubView`
- `applyCommonProps`：完整覆盖 width/height/min/max/flex/margin/padding/borderRadius/opacity/overflow/border/boxShadow/positionType/top/left/bottom/right/alignSelf/touchEnable/`__disabled`
- `ViewContainer` 额外：padding 系列、flexDirection、justifyContent、alignItems、alignContent、flexWrap
- `applyTextProps` / `applyImageProps` / `applyTextFieldProps` / `applySliderProps` / `applyCheckBoxProps` / `applyDateTimeInputProps`：每种类型独立处理，包括各自的双向绑定路径注册（`__sliderBindingPath` / `__checkBoxBindingPath` / `__textFieldBindingPath` / `__dateTimeBindingPath`），事件订阅只注册一次（用 `xxxBindingPaths` Map 判重）
- ChoicePicker chip 与 Tabs header 的点击事件在 `applyProps` 末尾按 `__choicePickerParentId` / `__tabsParentId` 标记延迟注册（用 `choiceChipRegistered` / `tabHeaderRegistered` Set 判重）

##### 5.4.3 A2UIDSLBridge

[`A2UIDSLBridge.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/A2UIDSLBridge.kt) 是连接 Parser、Adapter、Applier、Pager 的"指挥中枢"：

- `initialize(width)`：
  1. `BridgeManager.init` / `CrossPlatFeature.isIgnoreRenderViewForFlatLayer = true`（A2UI 必须关闭"扁平层"优化，因为容器要被识别为 RenderView）
  2. 注册 NativeBridge / `PagerManager.registerPageRouter("a2ui_dsl_$instanceId")` / `PagerManager.createPager(...)`
  3. 设置 `BridgeManager.currentPageId = instanceId`（**一定要在 createPager 之前**，否则 body() 中 attr{} 找不到 ReactiveObserver）
  4. 创建 `A2UIApplier` 并配齐 5 个回调：`onSliderValueChanged`、`onCheckBoxValueChanged`、`onTextFieldValueChanged`、`onShowDateTimePicker`、`onChoicePickerValueChanged`、`onTabSelected`
  5. 创建 `A2UIStreamParser` 并把 `protocolAdapter` 暴露给外部
- `writeStream(chunk)` / `finishStream()`：转发给 parser；parser 通过 listener 回调 → Bridge.handleMessage → Applier
- `handleMessage` 是消息分发器：对应到 Applier 的 `createComponent` / `updateComponent` / `removeComponent` / `performLayout`，并把 `BATCH_UPDATE` 递归展开
- 双向绑定回调链路（以 Slider 为例）：
  ```
  用户拖动 → SliderView.progressDidChanged
   → Applier.onSliderValueChanged(tag, dataKey, denormalized)
   → Bridge: protocolAdapter.updateDataModelValue(dataKey, value)
              → 返回受影响组件的 UPDATE_COMPONENT 消息列表
              → 跳过 source tag（避免反馈环），其他全部 handleMessage
              → applier.performLayout()
              → 若 sendDataModel：onDataModelChanged(snapshot, key)
  ```

#### 5.5 桥接定义

[`A2UIBridgeManager.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UIBridgeManager.kt) 是 KMP 公共层入口，按 `instanceId` 维护 `nativeBridgeMap` / `dslBridgeMap` / `surfaceSizeMap`。Native→Kotlin 通过 `callKotlinMethod(methodId, ...)` 进入这里分发到：

`INIT` / `WRITE_STREAM` / `FINISH_STREAM` / `DESTROY` / `SET_SURFACE_SIZE` / `VIEW_CLICK` / `VIEW_EVENT` / `LAYOUT_VIEW` / `PICKER_RESULT` / `REGISTER_CUSTOM_FUNCTION` / `UNREGISTER_CUSTOM_FUNCTION` / `REGISTER_CUSTOM_VIEW` / `UNREGISTER_CUSTOM_VIEW` / `REGISTER_ICON` / `UNREGISTER_ICON`（详见 [`A2UIKotlinMethod`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UINativeMethod.kt)）。

其中三对 `REGISTER_* / UNREGISTER_*` 服务于三大对外扩展：**自定义函数**、**自定义组件**、**自定义 Icon 图片**——注册状态在 `A2UICustomFunctionRegistry` / `A2UICustomViewRegistry` / `A2UIIconRegistry` 中全局保存，跨所有 A2UI 实例可见。

##### `tryHandleFunctionCall` 与 Action 保留名策略

`A2UIBridgeManager.tryHandleFunctionCall(instanceId, actionJson)` 是 Action 派发前的**函数调用拦截器**：

1. 解析 `actionJson.functionCall.call` 函数名与 `args`；
2. 若命中已注册的**自定义函数**（`A2UICustomFunctionRegistry`）：走 `EXECUTE_FUNCTION_CALL`（methodId=106），根据 spec 的 sync/async + returnType 决定同步/异步；
3. 若函数名是 A2UI 1.0 唯一保留内建 `openUrl`：走 `OPEN_URL`（methodId=105），交给宿主实际打开；
4. 若既不是自定义函数、也不是 `openUrl`：打印 warn 日志（"neither a registered custom function nor a reserved A2UI 1.0 built-in"）并静默丢弃，防止 JSON 里错误的 function 名称把宿主拖入未定义行为；
5. 返回值：是否已处理，被处理的 Action 不再进入常规 `ACTION_CALLBACK` 通道。

##### 三端通用的 Module 通道

`A2UIBridgeManager.dispatchToA2UIBridgeModule(...)` 是**三端共用的旁路**——通过 `KuiklyCore.callModuleMethod("A2UIBridgeModule", ...)` 走各平台的 Kuikly Module 系统通知宿主：

- 硬门：`if (!isModuleBasedPlatform) return null`（Android / OHOS / iOS 均返回 `true` 并走 Module 通道；JVM 返回 `false`，零成本短路）；
- iOS 二次保险：在硬门之后再做一次 `isA2UIBridgeModuleAvailable()`——基于 `objc_lookUpClass("A2UIBridgeModule")` 预检。只有类真正链接进进程时才继续调用，彻底回避 Kuikly iOS 侧 `KuiklyRenderLayerHandler` 在找不到 Module 时触发的 `NSAssert(NO, "创建Module失败 …")`（该 ObjC `NSException` 跨 K/N 边界不可被 Kotlin `try/catch` 捕获，会直接 abort 进程）；
- 平台落点：
  - Android：`A2UIBridgeModule.kt`，在 `Application.onCreate()` 调用一次公开的 `A2UIAndroidNativeMethodHandler.install(this)` 后，内部 `A2UIRenderExtension` 自动注册到 SDK 的 `KuiklyRenderExtensionRegistry`，为 `A2UIBridgeModule` 和 A2UI 专属组件提供全局 factory 兜底。页面本地 factory 优先，标准组件与业务 delegate 不被覆盖；**业务原图 1 不需要改成图 2**，保留 `contextCodeHandler.openPage(container, moduleName, pageName, pageData)` → `KuiklyRenderViewBaseDelegator.onAttach(...)`，不更换业务 delegator、不包装 delegate。`KuiklyBaseView` 只是可选便捷封装，不是 A2UI 必须，也不新增它的 `onBackPressed()` 方法。两份 demo `ContextCodeHandler` 是示例业务封装，下游可复用自己的；Android JVM 的 moduleName 实际传 contextCode `""`，业务保留原加载方式。demo handler 等待正宽高、传有效 `Size`，`onDetach()` 时取消布局等待；单实例只允许一次 `openPage()`，换页使用新实例，业务原 handler 换页逻辑不要求照抄；Activity 转发 `onResume()` / `onPause()` / `onDetach()`，返回 `true` 消费、`false` 继续原宿主；源码与生命周期片段见 [Kuikly Page Android 接入](A2UI_INTEGRATION_KUIKLY_PAGE.md#3-activity-中加载-kuikly-页面)。install 和 SDK 全局 fallback 与 delegator 独立，仍必须保留。此 Android 实现要求含新 registry/factory API 的 SDK 和配套 A2UI renderer；发布版本尚未确认，当前以包含该 API 的 SDK 源码为准。纯 Compose 不依赖该 renderer，也不因 Compose Surface 安装它；
  - OHOS：Ability `onCreate` 完成 adapters 后、自定义注册前调用一次无参数 `A2UIOhosRuntime.install()`，把 library 内部 `A2UIBridgeModule` 和稳定专属名称的上层 factory 安装到 SDK 全局扩展。普通业务 NativeManager / delegate 不变，不 wrap、回放或页面 bind；native 优先、ArkTS 页面本地 factory 优先于全局 fallback，factory 读取实时注册表保证后续变化可见；SDK 在 native load-ready 同步缓存并自动生命周期清理内部路由；
  - iOS：AppDelegate 配置 Kuikly adapters 后、自定义注册前调用一次无参数 `A2UIIOSRuntime.install()`，将 `A2UIBridgeModule` 的 Module factory 注册到 SDK 全局扩展；页面本地 factory / 原 delegate 优先，不替换业务宿主。安装只做 native 注册，不初始化 KMP 或预热 Page；SDK 在 Context 启动前同步 native 缓存，并独立完成页面注册。业务保留 `fetchContextCode`、原 `KuiklyRenderViewControllerBaseDelegator` 和生命周期，不再调用页面级 prepare。
- 覆盖的方法：`showDateTimePicker` / `executeFunctionCall` / `invokeCustomFunction`（三端对称的 payload 格式）、以及 iOS/OHOS 侧为跨平台 API 对齐而提供的 no-op `contentHeightChanged` / `actionCallback` / `debugLog`；
- 防御：包裹 `try/catch(Throwable)`，宿主尚未注册 `A2UIBridgeModule` 或 payload 格式异常时打印一条日志、不影响主流程；
- iOS picker 结果回传：由于 Module 的同步返回值不足以承载异步选择结果，iOS 侧另有一条 `A2UIPickerResultBridge`（KMP → Swift 的 ObjC 单例 bridge），`A2UIBridgeModuleHelper.showPickerWithConfigJson:` 弹完 picker 后通过它调 `A2UIBridgeManager.callKotlinMethod(PICKER_RESULT, …)` 把结果回写到 KMP。Android/OHOS 用各自 Native-side 等价回调。

##### methodId 常量表（节选）

[`A2UINativeMethod.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UINativeMethod.kt) 完整定义如下：

| 分类 | ID | 常量 | 作用 |
|---|---|---|---|
| Core 渲染 | 1–17 | `CREATE_VIEW` / `REMOVE_VIEW` / `INSERT_SUB_VIEW` / `SET_PROP` / `SET_FRAME` / `CALL_VIEW_METHOD` / `CALL_MODULE_METHOD` / `CREATE_SHADOW` / `REMOVE_SHADOW` / `SET_SHADOW_PROP` / `SET_SHADOW_FOR_VIEW` / `CALL_SHADOW_METHOD` / `SYNC_FLUSH_UI` / `CALL_TDF_MODULE_METHOD` / … | 与 Kuikly Core 标准 NativeMethod 对齐 |
| A2UI 自有 | 100 | `MEASURE_SHADOW_SIZE` | 同步测量 Shadow 大小 |
| A2UI 自有 | 101 | `ACTION_CALLBACK` | Action 派发到宿主 |
| A2UI 自有 | 102 | `CONTENT_HEIGHT_CHANGED` | 内容自适应高度回报 |
| A2UI 自有 | 103 | `SHOW_DATE_TIME_PICKER` | 弹原生日期/时间选择器 |
| A2UI 自有 | 104 | `DATA_MODEL_CHANGED` | `sendDataModel` 双向同步 |
| A2UI 自有 | 105 | `OPEN_URL` | 请求宿主打开 URL |
| A2UI 自有 | 106 | `EXECUTE_FUNCTION_CALL` | 客户端 functionCall 执行 |
| A2UI 自有 | 107 | `INVOKE_CUSTOM_FUNCTION` | 调用宿主注册的自定义函数（sync/async × void/string/boolean/number/array） |

对应的 Native→Kotlin 方向常量位于同文件的 [`A2UIKotlinMethod`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UINativeMethod.kt) 对象中。

##### 三端 `A2UICoreEntry`

- [`androidMain/…/A2UICoreEntry.kt`](../a2ui/src/androidMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UICoreEntry.kt) / [`iosMain/…/A2UICoreEntry.kt`](../a2ui/src/iosMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UICoreEntry.kt)（含 iOS 侧 `A2UICustomFunctionRegistryBridge` / `A2UICustomViewRegistryBridge` / `A2UIIconRegistryBridge` 三个 `@ObjCName` 类，给 Swift 调用）
- 每实例一个 entry：把 Native delegate 包装为 `NativeBridge.NativeBridgeDelegate` 注册到 `BridgeManager`，把 Kotlin 方法转给 `A2UIBridgeManager.callKotlinMethod`。
- iOS 侧额外说明：`:demo` 模块的 iosMain 另持有同 `@ObjCName` 名的薄壳一份（[`demo/src/iosMain/.../A2UIDemoCoreEntry.kt`](../demo/src/iosMain/kotlin/com/tencent/kuikly/a2ui/demo/bridge/A2UIDemoCoreEntry.kt)），全部转调到 `:a2ui` 的 commonMain 单例。目的是让 `A2UIDemo.framework`（`pod 'a2ui_demo'`）在不 `export(project(":a2ui"))` 的情况下，仍能向 Swift 暴露这些入口类；对齐 Kuikly `:demo` 自家持有 `KuiklyCoreEntry` 的做法。两份薄壳永远不会被同一个 app 同时链接（`pod 'a2ui'` 与 `pod 'a2ui_demo'` 二选一）。

#### 5.6 平台壳（Native 页接入通道）

三端平台壳都提供同一个语义的 `A2UISurfaceView` 组件，作为原生 View 嵌入到 `Activity` / `UIViewController` / ArkTS `@Entry` 的最外层。

##### 5.6.1 Android

[`a2ui-render-android/…/A2UISurfaceView.kt`](../a2ui-render-android/src/main/java/com/tencent/kuikly/a2ui/render/android/A2UISurfaceView.kt) 是 Android `FrameLayout`（实现 `IKuiklyRenderView`），承担：

- 持有 `KuiklyRenderLayerHandler`：处理来自 Kotlin 的 `CREATE_VIEW / SET_PROP / SET_FRAME / CREATE_SHADOW / ...`
- `init(configJson)`：注册 `KRView/KRRichTextView/KRImageView/KRTextFieldView/KRSliderView/KRCheckBoxView/KRScrollView/KRRecyclerView/KRModalView/KRBlurView/KRPAGView/...` 等组件 + 创建 `A2UICoreEntry`
- `writeStream(chunk)` / `finishStream()`：在 view 已有宽度的前提下，调度到 `KuiklyRenderCoreContextScheduler` Context 线程，先 `SET_SURFACE_SIZE` 再 `WRITE_STREAM`；尚未测量时缓存到 `pendingStreamChunks`，`onSizeChanged` 时再发
- `createNativeBridgeDelegate()`：实现 Kotlin→Native 派发：
  - View 操作（`CREATE_VIEW / REMOVE_VIEW / INSERT_SUB_VIEW / SET_PROP / SET_FRAME / CALL_VIEW_METHOD`）：`postToMainThread` 收集到 `pendingUITasks`，等 `FLUSH_UI_TASKS` 时 `LAYOUT_VIEW` + `flushUITasks()` 一次性提交主线程
  - Shadow 操作：直接在 Context 线程同步执行
  - `SET_PROP` 中事件型 prop（如 `pan` / `progressDidChanged`）：构造 `KuiklyRenderCallback` lambda，回调时把 `(tag, eventName, eventData)` 转为 `VIEW_EVENT` 异步派发回 Kotlin
  - `SET_PROP` 中 `touchEnable=1`：给 view 注册 `OnClickListener`，点击时发 `VIEW_CLICK` 给 Kotlin
  - `SET_FRAME` 在 root tag 时：用 `density` 算出 `contentHeightPx` → 触发 `requestLayout()` 让 FrameLayout 自适应
  - `CONTENT_HEIGHT_CHANGED`：同上，更新 `contentHeightPx` + `requestLayout`
  - `SHOW_DATE_TIME_PICKER`：弹 Android 原生 `DatePickerDialog` + `TimePickerDialog`，结果回 `PICKER_RESULT`
  - `ACTION_CALLBACK`：通知外部 `A2UISurfaceViewListener.onAction(...)`
  - `DATA_MODEL_CHANGED`：通知外部 `onDataModelChanged(json, key)`
  - `OPEN_URL` / `EXECUTE_FUNCTION_CALL` / `INVOKE_CUSTOM_FUNCTION`：分别派发到 Listener 或 host 注册的 custom function 实现体。

##### 5.6.2 iOS

[`a2ui-render-ios/Sources/A2UISurfaceView.swift`](../a2ui-render-ios/Sources/A2UISurfaceView.swift) + [`A2UIRenderHelper.mm`](../a2ui-render-ios/Sources/A2UIRenderHelper.mm) + [`A2UIIOSRuntime.swift`](../a2ui-render-ios/Sources/A2UIIOSRuntime.swift) 协同：Surface 保留原 `initSurface` / `writeStream` / `destroy` 链，Helper 承接 K/N 调度，Runtime 仅安装 A2UI native factory 与缓存、在 Context 启动前同步注册。`A2UISurfaceView.frameworkName` 只用于 standalone Surface 解析核心入口；Kuikly 页仍由原 `fetchContextCode` 返回业务 framework。两条路径共用一份业务 Kotlin framework，不额外链接重复核心。纯 Compose 不引入此 renderer 或安装入口；新 API / SDK 未发布时使用匹配源码或已验证产物，不推测新版本号。

##### 5.6.3 HarmonyOS

[`a2ui-render-ohos/src/main/ets/A2UISurfaceView.ets`](../a2ui-render-ohos/src/main/ets/A2UISurfaceView.ets) + `A2UIOhosRuntime`：Ability `onCreate` 完成 adapters 后、自定义注册前调用一次无参数 `A2UIOhosRuntime.install()`，幂等安装 library 内部 native factory 与缓存，不加载或预热业务 Page。Native Surface 内部 manager 由 library 处理；DSL 页面保留普通业务 NativeManager 的 `loadNative` → `Napi.initKuikly()`、原 delegate、标准 callback 和业务 cleanup，不 wrap、回放或页面 bind。

SDK 在 native load-ready 同步缓存、自动生命周期清理内部路由；native 优先、ArkTS 页面本地 factory 优先于全局 fallback，稳定专属名称的上层 factory 读取实时注册表保证后续变化可见。generic native API 与扩展 bootstrap 由 library / KSP generic provider 自动注册，应用不手写 17 类 A2UI 专属 NAPI exports、TSFN 或 `RootA2UI*`。宿主 `napi_init.cpp` 只保留通用 `libshared_symbols()->kotlin.root.initKuikly()` 与原模块注册/CMake exports。

须匹配升级 Kuikly SDK / `core-ksp`，重新生成 provider 和 `libshared_api.h` 并重新链接唯一业务 `libshared.so`，不新增独立 `libA2UI.so` 或复制 KMP singleton。新 API / SDK 未发布时使用匹配源码或已验证产物，不推测新版号；纯 Compose 不引入旧 renderer 或安装入口，旧 Compose 嵌入 DSL 保留原页面。

Build 方面，鸿蒙侧提供两份 Option-A 构建脚本（在项目根目录执行）：

- `a2ui/2.0_a2ui_ohos_build.sh` —— Debug
- `a2ui/2.0_a2ui_ohos_build_release.sh` —— Release

均按 4 个 `ohosAppFor*` 模块的实际依赖，分别输出到 `:a2ui` / `:demo` 两份 `libshared.so`。

#### 5.7 Kuikly 页嵌入通道（`A2UISurface { }`）

除了平台 `A2UISurfaceView`（用于原生页），Kuikly 页面（`@Page` + DSL）通过 [`A2UISurface { }`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/embed/A2UISurfaceDSLView.kt) DSL 组件把 A2UI 子树直接嵌入宿主 Pager 的 Flex 布局树中，不再新建独立 Pager，也不需要平台壳。

- 底层实现是 [`A2UISurfaceDSLView`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/embed/A2UISurfaceDSLView.kt)（一个 Kuikly `ComposeView`）：
  - 内部持有独立的 `A2UIProtocolAdapter` / `A2UIStreamParser` / `A2UIApplier`；
  - 但共享宿主 Pager 的 `BridgeManager.currentPageId`，因此宿主 Pager 里的 ReactiveObserver 生效；
  - 通过 `A2UIBridgeManagerAccessor.tryHandleFunctionCall(...)` 复用与平台壳完全相同的 Action / functionCall 处理路径；
  - 双向绑定、`sendDataModel` 事件通过 DSL 组件的 `event { … }` 回调向宿主 Pager 冒泡。
- 对外 API 语义与平台壳一致：`writeStream` / `finishStream` / `destroy` / `initSurface` 等。
- 复用 Kuikly `body()` 生命周期，Pager 销毁时子树自动清理。

---

### 6. 关键流程时序

#### 6.1 端到端首次渲染

```mermaid
sequenceDiagram
    autonumber
    participant Host as Host App
    participant SV as A2UISurfaceView
    participant Entry as A2UICoreEntry
    participant BM as BridgeManager
    participant Bridge as A2UIDSLBridge
    participant Parser as StreamParser
    participant Adapter as ProtocolAdapter
    participant Applier as A2UIApplier
    participant Pager as A2UIPager
    participant KCore as Kuikly Core
    participant Native as Render Layer

    Host->>SV: init(configJson)
    SV->>Entry: callKotlinMethod(INIT, instanceId, ...)
    Entry->>BM: callKotlinMethod(INIT, ...)
    BM->>Bridge: new A2UIDSLBridge(); initialize(width)
    Bridge->>Pager: PagerManager.createPager(...)
    Pager->>KCore: body() → Column root

    Host->>SV: writeStream(jsonChunk)
    SV->>Entry: scheduleTask{WRITE_STREAM}
    Entry->>BM: callKotlinMethod(WRITE_STREAM, chunk)
    BM->>Bridge: writeStream(chunk)
    Bridge->>Parser: feed(chunk)
    loop 每个完整 JSON 对象
        Parser->>Adapter: convertMessage(rawMap)
        Adapter-->>Parser: List<A2UIMessage>
        Parser-->>Bridge: onMessageParsed(msg)
        Bridge->>Applier: createComponent / updateComponent / ...
        Applier->>Pager: addChild / attr{} / removeChild
        Pager->>KCore: FlexNode insert + observable trigger
    end

    Host->>SV: finishStream()
    SV->>Entry: scheduleTask{FINISH_STREAM}
    Entry->>BM: callKotlinMethod(FINISH_STREAM)
    BM->>Bridge: finishStream()
    Bridge->>Parser: finish() → onStreamEnd
    Parser->>Bridge: onStreamEnd
    Bridge->>Applier: performLayout()
    Applier->>Pager: performLayoutAndReportHeight
    Pager->>KCore: onLayoutView (FlexBox 计算)
    KCore->>Native: NativeBridge.toNative(SET_FRAME / SET_PROP / ...)
    Native->>Native: pendingUITasks 排队
    KCore->>Native: SYNC_FLUSH_UI
    Native->>Native: flushUITasks() in main thread
    Pager->>Bridge: onContentHeightChanged(h)
    Bridge->>BM: nativeBridge.toNative(CONTENT_HEIGHT_CHANGED)
    BM->>SV: requestLayout() → 自适应高度
```

#### 6.2 用户交互（Slider 双向绑定）

```mermaid
sequenceDiagram
    autonumber
    participant U as User
    participant Native as A2UISurfaceView
    participant SV as SliderView
    participant Applier as A2UIApplier
    participant Bridge as A2UIDSLBridge
    participant Adapter as ProtocolAdapter
    participant Pager as A2UIPager

    U->>Native: pan 手势
    Native->>Bridge: VIEW_EVENT("pan", ...)
    Bridge->>SV: onViewEvent(nativeRef, eventName, dataJson)
    SV->>SV: handlePanGesture → currentProgress 改变
    SV->>SV: progressDidChanged 触发
    SV->>Applier: onSliderValueChanged(tag, dataKey, denormValue)
    Applier->>Bridge: callback
    Bridge->>Adapter: updateDataModelValue(key, value)
    Adapter->>Adapter: dataModel[key]=value
    loop 每个依赖该 key 的组件
        Adapter->>Adapter: 重新 buildProps
        Adapter-->>Bridge: UPDATE_COMPONENT 消息
        Bridge->>Applier: updateComponent (跳过 source tag)
        Applier->>Pager: attr{} 重新设值
    end
    Bridge->>Applier: performLayout()
    Pager->>Native: onContentHeightChanged
    alt sendDataModel == true
        Bridge->>Native: DATA_MODEL_CHANGED(jsonSnapshot, changedKey)
        Native->>Native: A2UISurfaceViewListener.onDataModelChanged
    end
```

#### 6.3 Action 派发（Button 点击）

```mermaid
sequenceDiagram
    User->>Native: 点击 Button
    Native->>Native: onClickListener (注册于 SET_PROP touchEnable=1)
    Native->>Bridge: VIEW_CLICK(instanceId, nativeRef)
    Bridge->>BM: handleViewClick
    BM->>Pager: getProtocolTagByNativeRef(nativeRef)
    Pager-->>BM: protocolTag
    BM->>Adapter: getActionForTag(protocolTag)
    Adapter-->>BM: actionJson
    BM->>Native: ACTION_CALLBACK(tag, json, surfaceId)
    Native->>Host: A2UISurfaceViewListener.onAction(...)
    Host->>Host: 解析 action.event.name + context → 业务处理
```

---

### 7. 重点实现细节与坑点

#### 7.1 内容驱动高度

A2UI 1.0 协议要求 surface 高度由内容决定（WRAP_CONTENT），而 Kuikly Pager 默认用固定高度。解法：
- `pageViewHeight = 10000.0` 作为哨兵值
- `setSurfaceWidth` 时 `flexNode.styleHeight = Float.NaN`
- 布局完后从 `flexNode.layoutFrame.height` 读真实高度，`onContentHeightChanged` 回报
- Android 侧 `onMeasure` 检测 height MeasureSpec.AT_MOST/UNSPECIFIED 时用 `contentHeightPx` 覆盖 `setMeasuredDimension`

#### 7.2 SliderView didInit 困境

`SliderView.didInit()` 必须读到 `styleWidth`，但 1.0 协议只给 `alignSelf=stretch`（要让 FlexBox 在父布局后才决定宽度）。Applier 的解：
1. **临时宽度**：`width = pager.surfaceWidth * 0.8f` 让 didInit 通过
2. **重置**：addChild 后 `flexNode.styleWidth = NaN`，alignSelf=stretch 才能在布局期生效
3. **回灌**：注册 `pagerUpdateLayoutFinish` 回调，布局后再 `width(actualWidth)`，让 `handlePanGesture` 进度计算正确

#### 7.3 ChildList 模板的实例 id 与 scope

实例 id 命名规则：`"${templateId}__${index}"`。每个实例都登记 `instanceScopePath = "/dataPath/index"`，模板内的相对路径在 `resolveValueWithScope` 中：
- 绝对（`isAbsolute=true`）走根 dataModel
- 相对走 `resolveRelativePath(itemData)`，支持 `address/city` 这种嵌套相对路径

数据更新时，`expandChildListBindings` 先 REMOVE 上一轮所有实例（`generatedInstanceIds`），再重新生成。

#### 7.4 Tabs 与 ChoicePicker 的"虚拟扩展"

1.0 协议把 Tabs 描述为 `{tabs: [{title, child}, ...]}`，但 Kuikly 没有原生 Tab 组件。Adapter 的解法是**在客户端把它扩展为 Column + HeaderRow + 多个 ContentWrapper**：
- Header 是 `KRView` 包 `KRRichTextView`，有 `__tabsParentId` 标记
- 选中 wrapper `flex=1`，未选中 `height=0`（保留 layout，不渲染）
- 切换：`onTabSelected → adapter.switchTab → 重发 UPDATE_COMPONENT 消息`，更新 header 样式 + wrapper 高度

ChoicePicker 类似展开为 `Row(wrap) → chip[] → text`，每个 chip 标记 `__choicePickerParentId/__choiceOptionValue`。

#### 7.5 类型安全的 nativeRef ↔ protocolTag 映射

Kuikly Native 上报的是 RenderView tag（`nativeRef`），与 A2UI 协议层的 tag 不同（一个组件可能展开为多个 RenderView，比如 ChoicePicker → Row+chips）。`A2UIPager.nativeRefToProtocolTag` 在 `registerView` 时建立反向索引，`getProtocolTagByNativeRef` 是 click 派发时的关键查找。

#### 7.6 线程模型

- **Main Thread**：UI 渲染、view 操作、用户事件触发
- **Context Thread**（`KuiklyRenderCoreContextScheduler`）：所有 Kotlin 逻辑（解析、Adapter、Applier 操作 DSL 树）

每次进入 Kotlin 前都要 `BridgeManager.currentPageId = instanceId`，因为 Kuikly DSL 的 `attr {}` 块通过 `currentPageId` 找 ReactiveObserver。这一点在 Bridge / Pager / Applier / 双向绑定回调里都有显式设置。

#### 7.7 扁平层优化的关闭

`CrossPlatFeature.isIgnoreRenderViewForFlatLayer = true`：Kuikly 默认会"扁平化"无视觉属性的容器节点（不创建 RenderView），但 A2UI 是动态增删组件 + 全部走 nativeRef 派发点击，必须强制每个组件都创建 RenderView。

#### 7.8 增量 vs 全量

`updateComponents` 第二次到来时，对**已存在的 id** 发 `UPDATE_COMPONENT`（不重建 view），并对消失的子节点发 `REMOVE_COMPONENT`。这是 1.0 协议"progressive rendering"语义的实现保证。

---

### 8. 相关 Kuikly 组件支撑

KuiklyUI-A2UI 工程没有重写 Kuikly 组件，而是直接复用：

| Kuikly 组件 | 作用 | 关键改动（如有） |
|---|---|---|
| `Pager` | 根容器、生命周期、PagerManager 注册 | A2UIPager 子类 |
| `DivView` | KRView，所有容器/卡片/按钮的载体 | — |
| `RichTextView` | KRRichTextView，文本+内置 Shadow | — |
| `ImageView` | KRImageView，复用 host 注册的图片 adapter | — |
| `InputView` | KRTextFieldView，文本输入 + textDidChange | — |
| `SliderView` | KRSliderView，progressDidChanged | Applier 处理 didInit width 时序 |
| `CheckBoxView` | KRCheckBoxView，checkedDidChanged | 用 `RichText("☑/☐")` 作 checked/default ViewCreator |
| `ScrollerView` | KRScrollView，列表/滚动容器 | — |
| `FlexNode` | FlexBox 引擎 | 不动；A2UI 通过 attr 喂 width/height/flex/...|
| `ReactiveObserver` | 响应式属性观察 | A2UI 必须确保 currentPageId 设置正确 |
| `BridgeManager` / `PagerManager` | 实例与桥管理 | — |

唯一新增的视图是 [`DateTimeInputView.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/views/DateTimeInputView.kt)（A2UI 自有 `VirtualView`）：本身不渲染节点，仅显示一个带边框的 Text 区域；点击时由 Bridge 通过 `SHOW_DATE_TIME_PICKER` 让 Native 弹原生 `DatePickerDialog/UIDatePicker`，结果通过 `PICKER_RESULT` 回流，再 `setDateTime(iso)` 触发响应式更新。

---

### 9. 两类组件与三大对外扩展

#### 9.1 两类组件

一个 A2UI Surface 里可以**同时**使用两类组件：

| 组件体系 | 命名 | 适配路径 | 属性 | 默认样式 |
|---|---|---|---|---|
| **A2UI 协议标准组件（含 `styles` 扩展）** | `Text` `Image` `Button` `Card` `Column` `Row` `Tabs` … | [`A2UIComponentMapper`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIComponentMapper.kt) | 1.0 协议语义 + 按组件选择 Common / Text / Container 样式 | 内部组件/主题默认值仍可使用 padding、border 等，不扩大公开样式字段 |
| **业务自定义组件** | catalog-qualified 语义名（如 `A2UIWeb` / `MyA2UIView` / `MyA2UIDSLView`） | `A2UIExtensionRegistry` 共享 DSL 实现，或 `registerCatalogRenderView` + [`A2UICustomComponentView`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/views/A2UICustomComponentView.kt) 原生实现 | 共享 DSL 使用自身 Flex 子树；原生实现使用测量/resize 通道 | 由业务侧决定 |

判定逻辑主要发生在 `handleUpdateComponents` 的 Pass 5：先解析组件自身 `@catalogId` 或 surface 默认 `catalogId`，再查找该精确身份的共享 DSL/原生实现；标准组件仅在对应基础 catalog 中执行 1.0 语义映射与 `styles` 展开。

内部 `resolveViewName` 选择渲染名称，属性计划通过 `computeProperties` / `computeScopedProperties` 或已注册扩展的 `computeExtensionProperties` 计算属性。未找到精确实现时不搜索其他 catalog 的同名组件，也不按 `KR*` 前缀创建原生视图。

自定义组件通过精确注册映射到共享 DSL 视图或 `A2UICustomComponentView`，详见 [自定义组件指南](./A2UI_CUSTOM_COMPONENT_GUIDE.md)。这些实现仍消费 A2UI 1.0 envelope，不提供独立的 Kuikly DSL JSON 或 renderer IR JSON 输入入口。

#### 9.2 三大对外扩展

| 扩展 | 注册表（KMP common） | 三端注册 API | 文档 |
|---|---|---|---|
| **自定义函数** | [`A2UICustomFunctionRegistry`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/function/A2UICustomFunction.kt) + 实例能力映射 | `registerCatalogFunctionImplementation` 精确绑定 catalog/name 与 handler；远端能力显式 `registerCatalogFunction` | [自定义函数指南](./A2UI_CUSTOM_FUNCTION_GUIDE.md) |
| **自定义组件** | `A2UIExtensionRegistry` / [`A2UICustomViewRegistry`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/A2UICustomViewRegistry.kt) + 实例能力映射 | 共享 DSL `A2UIExtensionRegistry.register` 或平台 `registerCatalogRenderView` 精确绑定 catalog/name 与 creator/measurer | [自定义组件指南](./A2UI_CUSTOM_COMPONENT_GUIDE.md) |
| **自定义 Icon 图片** | [`A2UIIconRegistry`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIIconRegistry.kt) | 通过 `REGISTER_ICON` methodId 注册 `name → uri`；一旦任意 icon 注册，所有 A2UI `Icon` 都自动切到 `KRImageView` 走 URI 查表 | [自定义 Icon 图片指南](./A2UI_CUSTOM_ICON_GUIDE.md) |

共享 DSL/原生实现可由 KMP 注册表复用，但每个 renderer 实例只解析自身能力映射中的精确 catalog 身份，不能因为存在全局同名 viewName/函数就获得该能力。Icon 维持原有 `name → uri` 注册，不构成新的协议组件。

---

### 10. 业务接入与扩展指引

Kuikly A2UI 支持三种接入模式，具体接入代码请查阅对应文档：

| 接入模式 | 关键 API | 详细文档 |
|---------|---------|---------|
| **Native 页接入** | `A2UISurfaceView`（Android / iOS / HarmonyOS 平台 View） | [A2UI_INTEGRATION_NATIVE_PAGE.md](./A2UI_INTEGRATION_NATIVE_PAGE.md) |
| **Kuikly 页接入** | `A2UISurface { }` DSL 组件 | [A2UI_INTEGRATION_KUIKLY_PAGE.md](./A2UI_INTEGRATION_KUIKLY_PAGE.md) |
| **同一 App 同时接入两种页面** | 上述两者共存 | [A2UI_INTEGRATION_BOTH_PAGES.md](./A2UI_INTEGRATION_BOTH_PAGES.md) |

扩展能力（自定义函数 / 自定义组件 / 自定义 Icon 图片）请查阅对应文档：

| 扩展 | 文档 |
|---|---|
| 自定义函数（可参与属性绑定和 Action） | [A2UI_CUSTOM_FUNCTION_GUIDE.md](./A2UI_CUSTOM_FUNCTION_GUIDE.md) |
| 自定义组件（业务原生 View / WebView / 图表 …） | [A2UI_CUSTOM_COMPONENT_GUIDE.md](./A2UI_CUSTOM_COMPONENT_GUIDE.md) |
| 自定义 Icon 图片（品牌 Icon 替换字符） | [A2UI_CUSTOM_ICON_GUIDE.md](./A2UI_CUSTOM_ICON_GUIDE.md) |

#### 10.1 调试要点（三端通用）

- **Action log**：宿主实现 `onAction(...)` 后打印 `action` JSON（包含 `event.name` / `event.context` 或 `functionCall.call`）
- **数据模型快照**：开启 `createSurface.sendDataModel=true`，宿主 `onDataModelChanged(json, key)` 可对比 server 期望
- **Adapter 内部状态**：`A2UIProtocolAdapter` 暴露的 `getActionTags()` / `getDataModelSnapshot()` / `getRegisteredChecks()` 等 API 便于问题排查
- **HarmonyOS 补丁通道**：如果 HarmonyOS 上 `OPEN_URL` / `EXECUTE_FUNCTION_CALL` 没有反应，请检查 ArkTS 是否注册了 `A2UIBridgeModule`（见 §5.5）

---

### 11. 总结

KuiklyUI-A2UI 工程基于 Kuikly DSL 的实现哲学是 **"协议适配尽可能在 KMP common 层完成，渲染尽可能由 Kuikly Core 接管"**：

- **协议层** [`A2UIProtocolAdapter.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIProtocolAdapter.kt) 承载几乎全部 1.0 复杂语义：拓扑构造、ChildList 模板、JSON Pointer 路径解析、14 个内置函数、Checks 校验、双向绑定依赖追踪、Tabs/ChoicePicker 虚拟扩展、`sendDataModel`。
- **表现层扩展** [`A2UIComponentMapper.expandStyles`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIComponentMapper.kt) 把 Kuikly `styles` 白名单键映射为原生 prop，保持标准 1.0 JSON 完全向后兼容。
- **桥接层** [`A2UIApplier.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/A2UIApplier.kt) 是轻量翻译器，把内部 `A2UIMessage` 翻成 `addChild + attr {}`，不做协议判断。
- **入口三选一**：
  - **Native 页** → `A2UISurfaceView`（平台壳 View）
  - **Kuikly 页** → `A2UISurface { }` DSL 组件（嵌入宿主 Pager 的 Flex 树）
  - **两种共存** → 一个 App 内两条路径共享同一份 KMP 协议适配核心
- **三大对外扩展**：自定义函数 / 自定义组件 / 自定义 Icon 图片均以 KMP 注册表 + methodId 通道方式暴露，无需修改核心代码。
- **平台壳**只承担"原生事件 ↔ KMP 调度"，Android / iOS / HarmonyOS 三端**共享同一份 Kotlin 协议适配代码**，HarmonyOS 侧通过 `dispatchToA2UIBridgeModule` 补丁通道补齐部分 methodId。

现行扩展通过精确 catalog 能力映射与原生实现注册完成，内部消息格式用于隔离协议与渲染；本项目仅支持 A2UI 1.0，不提供其他版本 Adapter 切换入口。

---

### 附录 A：关键文件速查

| 模块 | 关键文件 | 行数 |
|---|---|---|
| 协议 | [A2UIMessage.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/protocol/A2UIMessage.kt) / [A2UIMessageType.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/protocol/A2UIMessageType.kt) | 78 / 64 |
| 解析 | [A2UIStreamParser.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/parser/A2UIStreamParser.kt) / [SimpleJsonParser.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/parser/SimpleJsonParser.kt) | 285 / 184 |
| 适配（核心） | [A2UIProtocolAdapter.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIProtocolAdapter.kt) | 6330 |
| 组件映射 & styles 展开 | [A2UIComponentMapper.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIComponentMapper.kt) | — |
| 类型安全值 | [A2UIValue.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIValue.kt) | 71 |
| Icon 注册表 | [A2UIIconRegistry.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIIconRegistry.kt) | — |
| DSL 桥接 | [A2UIPager.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/A2UIPager.kt) / [A2UIApplier.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/A2UIApplier.kt) / [A2UIDSLBridge.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/A2UIDSLBridge.kt) | 376 / 1855 / 750 |
| Kuikly 页嵌入 | [A2UISurface.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/embed/A2UISurfaceDSLView.kt) / [A2UISurfaceDSLView.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/embed/A2UISurfaceDSLView.kt) | — / 534 |
| 桥接定义 | [A2UIBridgeManager.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UIBridgeManager.kt) / [A2UINativeMethod.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UINativeMethod.kt) / [A2UICoreEntry.kt(android)](../a2ui/src/androidMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UICoreEntry.kt) / [A2UICoreEntry.kt(ios)](../a2ui/src/iosMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UICoreEntry.kt) | 711 / 183 / — / — |
| 三大扩展 Registry | [A2UICustomViewRegistry.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/A2UICustomViewRegistry.kt) / [A2UICustomFunction.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/function/A2UICustomFunction.kt) / [A2UIIconRegistry.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIIconRegistry.kt) | — / — / — |
| 自有视图 | [DateTimeInputView.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/views/DateTimeInputView.kt) / [A2UICustomComponentView.kt](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/views/A2UICustomComponentView.kt) | 292 / — |
| Android 平台壳 | [A2UISurfaceView.kt](../a2ui-render-android/src/main/java/com/tencent/kuikly/a2ui/render/android/A2UISurfaceView.kt) | 1297 |
| iOS 平台壳 | [A2UISurfaceView.swift](../a2ui-render-ios/Sources/A2UISurfaceView.swift) / [A2UIRenderHelper.mm](../a2ui-render-ios/Sources/A2UIRenderHelper.mm) / [A2UIIOSRuntime.swift](../a2ui-render-ios/Sources/A2UIIOSRuntime.swift) | — / — / — |
| HarmonyOS 平台壳 | [A2UISurfaceView.ets](../a2ui-render-ohos/src/main/ets/A2UISurfaceView.ets) / `A2UIOhosRuntime` / SDK generic provider | — / — / — |
| OHOS 构建脚本 | [`a2ui/2.0_a2ui_ohos_build.sh`](../2.0_a2ui_ohos_build.sh)（Debug）/ [`a2ui/2.0_a2ui_ohos_build_release.sh`](../2.0_a2ui_ohos_build_release.sh)（Release） | — |
| 协议 catalog | [kuikly_a2ui_catalog_v1_0.json](../catalogs/kuikly_a2ui_catalog_v1_0.json) | — |
| 文档 | [README.md](../README.md) / [INTRODUCING_A2UI.md](../INTRODUCING_A2UI.md) | 412 / — |

> "—" 表示行数会随迭代变化较大，请以仓库当前版本为准。

### 附录 B：1.0 协议规范参考

Kuikly A2UI 完整遵循 A2UI 1.0 协议规范，扩展部分见本仓库 [`catalogs/kuikly_a2ui_catalog_v1_0.json`](../catalogs/kuikly_a2ui_catalog_v1_0.json)。

- 协议规范官网：<https://a2ui.org/>
- 主要内容：协议主体（`a2ui_protocol.md`）、渲染器实现指南（`renderer_guide.md`）、basic catalog 视觉规范（`basic_catalog_implementation_guide.md`）、v0.8.1→1.0 演进指南（`evolution_guide.md`）、扩展规范（`a2ui_extension_specification.md`）、自定义函数规范（`a2ui_custom_functions.md`）。
- 官方 basic catalog JSON Schema：见 <https://a2ui.org/> 下 `catalogs/basic/catalog.json`、`json/server_to_client.json`、`json/common_types.json`。