# A2UI 1.0 自定义组件属性双向绑定方案

## Compose Page 分流

纯 Kuikly Compose 使用独立 `a2ui-compose`，见 [Compose Page 接入指南](A2UI_INTEGRATION_COMPOSE_PAGE.md)。自定义组件通过 `A2UIComposeRegistry.Builder.register(..., writableProperties = ...)` 注册 Composable，用户输入用 `scope.writeProperty(property, value)` 写回；类型为 `string`、`number`、`boolean`、`stringList`、`json`。写回复用精确 `@path`、模板作用域、类型、token 和活实例校验；解绑、换代或删除后的旧 writer 拒写。下文 native 通知和旧 DSL `bindPropertyWriter` 不作为 Compose API。`writableProperties` 与 token 仍为 SDK 信息，不增加 wire 字段，也不自动建立网络传输。

## 目标与规范依据

在 KuiklyUI-A2UI 中实现自定义输入组件的通用属性双向绑定。只支持 A2UI 1.0；不增加核心协议字段，不保留旧版绑定字段、点号/方括号 flatten 路径或静默降级。

权威依据：

- https://github.com/a2ui-project/a2ui/blob/main/specification/v1_0/docs/a2ui_protocol.md ：Common types、Catalog Schema Rules and Conventions、Path resolution & scope、Two-way binding & input components、Renderer to agent updates。
- https://github.com/a2ui-project/a2ui/blob/main/specification/v1_0/json/common_types.json ：DataBinding、DynamicString、DynamicNumber、DynamicBoolean、DynamicStringList、DynamicValue。
- https://github.com/a2ui-project/a2ui/blob/main/specification/v1_0/json/renderer_to_agent.json
- https://github.com/a2ui-project/a2ui/blob/main/specification/v1_0/json/renderer_data_model.json
- https://github.com/a2ui-project/a2ui/blob/main/specification/v1_0/json/agent_to_renderer.json ：`updateComponents`、`deleteSurface`。

实施时以官方 1.0 正文和 JSON Schema 为准；官方链接指向 main，不能用旧版文档补充或覆盖其语义。

## 协议边界

1. 可绑定的属性在自定义 catalog 中引用相应的 `common_types.json#/$defs/Dynamic*` 类型。复杂 JSON 属性按契约引用 `DynamicValue` 或 catalog 叶子类型。
2. 数据路径表达式只能是 `{"@path":"…"}`；DataBinding 不允许额外属性。不能新增 `twoWay`、`bindingPath`、`setter` 等字段。
3. `@path` 提供写回目标；字面量和 `@call` 不提供反向赋值地址。动态属性不自动等于可交互属性。
4. 用户输入立即更新 renderer 本地数据模型；路径不存在时创建。其他依赖组件随之刷新。
5. 绝对路径从根模型解析，模板相对路径从当前实例作用域解析。读、写、订阅必须使用同一套标准路径逻辑，支持 RFC 6901 的 `~1`、`~0`，不将普通点号或 `[N]` 当作层级语法。路径归一化遵循官方 1.0 正文。
6. 被动输入不自动发送网络消息。显式 action 在本地写回后求值 context；sendDataModel 在实际出站消息的传输元数据中附带最新完整模型，不生成上行 updateDataModel。
7. Catalog 只用于服务端生成和离线契约校验。客户端不加载 catalog 文档、不恢复运行时 schema 校验。可交互属性名称及类型提示属于原生或共享 DSL 实现的 SDK 注册信息；`writableProperties` 本身不是官方 catalog 或 A2UI wire 字段。
8. 仅复用已有 `@path`、`action`、`updateComponents`、`deleteSurface`；不增加解绑消息、`deleteComponent` 或编辑会话协议。官方上述正文与 schema 未明确规定同 ID 组件替换/合并、省略属性/action 即清除，或更新列表省略组件即删除，不能从这些空白推导新增语义。
9. `deleteSurface` 清理 surface 及其关联组件和数据；未知或已删除 ID 为 no-op，不报错，删除后 ID 可复用。SDK 释放实例、绑定、动作及防晚到回写的状态是实现保障，token/writer 不是标准字段。

## 历史实施背景

以下记录原生通用绑定落地前的缺口，不代表当前实现仍然缺失；现行原生与共享 DSL 接入见本文实施记录及自定义组件指南。

- 基础输入组件有专用路径标记和专用回调；没有通用自定义属性写回接口。
- 自定义顶层属性已能使用通用求值和普通依赖刷新，但当前示例 catalog 的 source/text 为静态 string。
- 原生属性转发使用 toString，Map/List 不是标准 JSON；null 过滤导致旧属性无法明确清除。
- 模板属性的 scoped 求值与普通依赖登记、输入绑定登记未统一。
- 基础组件的跳过自身回环策略无法处理自定义组件多个相互依赖属性。
- 绑定替换、转字面量、实例移除和 surface 销毁需要显式解绑；晚到原生回调必须失效。

## 实施设计

### 1. 属性实现注册

扩展精确 `(catalogId, componentType)` 注册，允许附带 `writableProperties` 类型提示表。默认空表表示没有可写属性。类型提示限定为 string、number、boolean、stringList、json，用于桥接值的类型保真，不作为 catalog schema。

模型路径由下发的 DataBinding 决定，原生代码不能自行选择写入路径。展示属性即使动态，也不自动获得写回权限。

### 2. 绑定状态

每个 surface 管理按渲染实例、属性登记的绑定表。原始定义保留 @path，实例保存模板作用域，绑定表记录实例身份、规范化目标路径、类型提示和绑定 token。仅对已注册可交互属性且表达式为合法 DataBinding 的属性登记。

绑定规划与属性规划一起提交。绑定换路径、作用域变化、转字面量/函数、实例删除、surface 销毁时撤销旧记录。重建后使用新 token，避免 nativeRef/tag 重用导致旧事件写入新实例。

### 3. 原生属性与变化通道

原生视图接收求值后的属性，以及客户端内部 `__a2uiBindingTokens` 属性，其 JSON 内容为属性名到 token 的映射。该字段仅用于 renderer 到原生视图的内部通信，绝不进入 A2UI 消息。

新增 Native→Kotlin 内部方法 CUSTOM_PROPERTY_CHANGED（22）：

- arg0：pagerId。
- arg1：标准 JSON 对象，包含 nativeRef、property、value、token。
- 原生用户回调必须携带其收到的属性 token。

同时提供公共入口 notifyCustomPropertyChanged(pagerId, nativeRef, property, valueJson, token)。Android/iOS/OHOS 都在 Kuikly Context Thread 路由；OHOS 通过 NAPI relay 实现线程切换。原生 setProp 不得自动当作用户输入上报。

字符串通道可以保留，但复杂值必须使用标准 JSON。字符串、数值、布尔和字符串数组不进行含糊的字符串猜测。非法非 JSON 值、类型不匹配及过期 token 不修改模型。

### 3.1 共享 Kuikly DSL 变化通道

共享组件通过 `A2UIExtensionRegistry.register(A2UIComponentExtension(...))` 精确安装，creator 每次返回全新的 `DeclarativeBaseView<*, *>` 并实现 `A2UIExtensionView`。注册只在 Kuikly 线程、surface 创建前一次；错误或冲突记录日志并返回 `false`，保留先注册者，不调用失败注册的 creator。一个 `(catalogId, name)` 不能同时具有 DSL 与原生实现；标准语义名、`Chart` / `Table` 语义名、标准 native 别名、内置 Chart/Table viewName 和已有原生 viewName 均不能被占用。注销限相关 surface 全部销毁后，不支持运行时热替换注册。

SDK 先调用 `applyExtensionProps` 再进入组件 `didInit`；之后属性更新只渲染，不回写。对象、数组、布尔和数字直接传递真实 Kotlin 值，纯 DSL 不需要新增 Native→Kotlin 方法或 Compose/平台业务 View 依赖。

`bindPropertyWriter(writer)` 注入当前属性写入闭包，业务在用户交互开始或异步回调建立时捕获它，提交属性名与真实值。`null` 表示清除保存的 writer；路径只由合法 `@path` 与 SDK 绑定表决定。换路径、转字面量/函数、移除物化实例或销毁 surface 时，旧 writer 通过既有 token/实例状态校验失效，不能在晚到旧回调里改用最新 writer。这是复用 SDK 防护，不是新的标准 token 或编辑会话协议。

`bindExtensionAction(action)` 同理保存或清空当前动作闭包；仅由用户手势触发，复用标准 `action.event` / `action.functionCall` 分派。当前有效定义移除 action 或实例销毁时解绑；context 在实际触发时求值，函数执行继续受可信激活与精确权限约束。`functionCall` 有本地实现时本地执行，无本地实现且显式安装远端能力时可通过标准 `callAgentFunction` 路由；不是所有 functionCall 都必定本地，也不为未知名称自动授权远端执行。完整接入见 [自定义组件指南](A2UI_CUSTOM_COMPONENT_GUIDE.md)。

### 4. 模型写回与刷新

通用写回入口验证实例仍挂载、token 有效、属性允许交互，再从绑定表获取目标路径并写入本地模型。复用模型变化、响应式刷新、校验和布局机制，补齐模板 scope 及 ChildList 协调。

回环抑制粒度为来源实例和来源属性，不跳过整个组件；同源 value 可避免重复设置，但 label、checks 和其他依赖属性仍更新。同值写入不产生冗余提交。

### 5. 生命周期

组件更新用新绑定集合替换旧集合。组件/模板实例移除时释放绑定和路径、函数、checks 依赖。surface 销毁时清空全部状态。原生实例注册解除后回调无效；绑定 token 校验同时防止路径更换后的旧输入。

### 6. 动态契约与示例

将现有 MyA2UIView.text、A2UIWeb.source 改为标准 DynamicString；只有实际输入实现显式注册的属性可写，Web source 的动态展示不自动意味着浏览器导航应写回模型。

## 修改范围

- adapter：A2UIDataPath、绑定状态、A2UIProjectionPlan、A2UIProjectionProperties、A2UIComponentProjection、A2UIProjectionTemplates、A2UIInteractionController、A2UIReactiveEngine。
- dsl/views/bridge：自定义注册、属性转发、视图代理、A2UIDSLBridge、A2UIBridgeManager、内部方法编号。
- a2ui-render-android / a2ui-render-ios / a2ui-render-ohos：注册与用户属性变化 API。
- demo/src/ohosArm64Main：NAPI 注册与 Context Thread relay。
- catalogs：动态属性契约。
- commonTest / androidUnitTest：模型、作用域、生命周期和原生属性转发用例。不得手改生成的 golden 基线。

## 验收标准

- 字符串、布尔、数字、字符串数组和 JSON 对象往返保持类型；复杂值为合法 JSON。
- 合法 @path 写回；额外字段、旧 path 字段、字面量和 @call 不获得业务路径写回能力。
- 不存在的路径被创建；同路径多组件及多属性同步刷新。
- 普通与嵌套模板相对/绝对路径正确；列表重排、删除后的旧回调无效。
- 点号键、~1、~0 正确；没有 flatten 优先或旧版路径降级。
- 绑定换路径、转字面量、移除和销毁后完整解绑。
- 程序更新不形成用户回环；来源组件其他动态属性及 checks 正常刷新。
- action context 读取最新模型；被动修改不自动联网，sendDataModel 随真实出站消息同步。

## 实施记录

### 业务原生组件接入

1. 在 catalog 中将输入属性声明为相应 Dynamic*；消息只使用合法 @path。展示属性可以动态但不注册 writableProperties。
2. 在精确原生注册中传入 writableProperties。例如文本输入组件的 text 类型为 string，数字属性为 number。默认空表没有模型写回权限。
3. 处理 __a2uiBindingTokens 的 setProp，保存完整属性名 → token 映射，空对象必须清空旧 token。
4. 在用户交互开始或回调建立时获取对应 token，并随该次用户变化上报。异步旧回调必须携带当时的 token，不能在回调完成时无条件读取最新 token 伪装为当前输入。
5. 程序 setProp 只更新原生 UI，不触发用户变化。字符串值作为 JSON 字符串传输；布尔、数字、列表、对象按其真实 JSON 类型传输，不把所有值包装为字符串。
6. 模型路径只由 Kotlin 绑定表解析；原生调用只传 pagerId、nativeRef、属性名、值及 token。nativeRef 不是 A2UI 消息 tag。

| 平台 | 注册 | token 读取 | 用户变更上报 |
| --- | --- | --- | --- |
| Android | A2UISurfaceView.registerCatalogRenderView(..., writableProperties = mapOf("text" to "string")) | A2UIAndroidCustomViewRegistry.bindingToken(tokensJson, "text") | A2UIAndroidCustomViewRegistry.notifyCustomPropertyChanged(pagerId, nativeRef, "text", typedValue, token) |
| iOS | A2UISurfaceView.registerCatalogRenderView(..., writableProperties: ["text": "string"]) | A2UICustomPropertyBinding.bindingToken(tokensJson: ..., property: "text") | A2UICustomPropertyBinding.notify(pagerId:nativeRef:property:valueJson:token:) |
| HarmonyOS | registerA2UICatalogRenderView(..., { text: 'string' }) | getA2UICustomPropertyBindingToken(tokensJson, 'text') | notifyA2UICustomPropertyChanged(renderView, 'text', valueJson, token) |

Android helper 编码带类型的 JSON；iOS/OHOS helper 接受标准 JSON 文本，Kotlin 严格解码后在 Kuikly Context Thread/Queue 写回。HarmonyOS 必须同时包含 ArkTS helper、NAPI callback/export/type 声明、Kotlin root relay 和同次构建的 header/共享库；任何一层缺失都不代表回调已打通。

本轮已补齐 `ohosAppForKuiklyPage`、`ohosAppForBothPages` 各自 `entry/src/main/cpp/napi_init.cpp` 中的 `A2UINotifyCustomPropertyChanged` 与 NAPI 导出，并同步 `types/kuikly_entry/index.d.ts`。入口恰好接受五参数；拒绝缺失/额外参数、非字符串参数、空字符串、内嵌 NUL，以及非有限/小数/非正数/超出 Int32 的 nativeRef。JSON 文本原样转发，由 Kotlin 校验并根据绑定表写回，不增加协议字段或第二套路径解释。

这两种宿主消费 `:demo` 的 root 符号表。必须重新 link `:demo:linkSharedDebugSharedOhosArm64`（Release 对应 `linkSharedReleaseSharedOhosArm64`），将生成的 `libshared_api.h` 与 `libshared.so` 成对部署，再编译入口库；旧 header 缺新成员不能编译，新旧 ABI 不得混用。没有手工修改生成 header 或伪造共享库导出。

`ohosAppForNativePage`、`ohosAppForTest` 消费 runtime-only `:a2ui` 产物，不包含 demo root relay，当前未补齐这两个宿主的属性回调。后续需要独立的核心平台导出及正确线程调度，不能复制 demo 的 root 调用冒充支持。因此目前不能宣称所有 HarmonyOS 宿主已支持完整属性回传。

### 验证记录

- Android render 模块 `:a2ui-render-android:compileDebugKotlin` 通过。
- 共享 Kotlin iOS Simulator 目标 `:a2ui:compileKotlinIosSimulatorArm64` 通过；`linkDebugFrameworkIosSimulatorArm64`（实际任务 linkPodDebugFrameworkIosSimulatorArm64）也通过。已补齐 Swift 动态解析的 A2UICustomPropertyBridge ObjC 导出单例。
- iOS renderer 已执行 `OpenKuiklyA2UIIOSRender` simulator scheme 完整 Xcode build 并返回 exit 0；已核验生成的 swiftmodule 与 Swift compatibility header 含 `A2UICustomPropertyBinding` 的两个新增 ObjC API。共享 framework 也已链接并核对 Kotlin selector，但尚未运行模拟器/设备上的用户交互回传测试，不能声称端到端验收通过。
- HarmonyOS renderer HAR 复验仍有 21 个错误，包含未解析 `@kuikly-open/render` 引起的 Kuikly 类型缺失及既有相关 ArkTS 错误。
- 已使用现有 Gradle 8.0 / JDK 17 执行 `-c settings.2.0.ohos.gradle.kts :demo:linkSharedDebugSharedOhosArm64` 并成功链接；生成的 `libshared_api.h` 已核对包含正确五参数 `kotlin.root.a2uiNotifyCustomPropertyChanged`。实际产物由成对复制部署到 KuiklyPage / BothPages 两宿主，未手改生成文件或修改 Gradle wrapper。
- 两宿主分别执行 `hvigorw --mode module -p product=default -p module=entry@default -p buildMode=debug assembleHap --no-daemon`。新增 C++ 入口的 `BuildNativeWithCmake` / `BuildNativeWithNinja` 均实际通过，日志确认原生编译和链接完成。随后整体 HAP 构建在 ArkTS 阶段失败（KuiklyPage 25 错，BothPages 22 错），包含未解析 `@kuikly-open/render`、关联 UI/类型及现有业务页面错误。因此 NAPI 原生编译已验收，但 HAP 和运行时用户回传仍未验收，不能声称 HarmonyOS 端到端通过。
- 功能专项共 47 项全部通过，包括严格 JSON Pointer、通用绑定、复杂 JSON/空值保真、模板作用域、校验刷新、重排/删除/重挂载 token 失效、原生引用路由和同步回环抑制。
- 全量 `:a2ui:testDebugUnitTest` 共 349 项，348 项通过，唯一失败为 `A2UIGoldenTest.corpus_matchesBaseline`：51 条既有 1.0 快照漂移，无基线缺失。差异包含刷新顺序、额外响应式更新、数值到展示文本的投影及组件重建 tag；必须逐项核对规范与渲染行为后处理，不把所有差异先验认定为正确。
- 生成的 1.0 golden 基线未修改，也未执行接受已有基线漂移的操作。本轮是通用属性绑定的第一阶段落地，不是全量验收通过。
- 构建日志放在 `a2ui/build/verification-binding/`；Gradle 单测报告位于 `a2ui/build/reports/tests/testDebugUnitTest/`。

### 已知范围与后续门槛

本次不改动整体数据模型根容器架构。当前 renderer 的根数据模型仍使用 JSON object；根路径写入非对象值会明确拒绝，而不是展开或静默忽略。这是现有实现范围，不是 A2UI 1.0 限制（官方 updateDataModel.value 允许任意 JSON）。在扩展非对象根模型之前，不能宣称整个 renderer 已完整覆盖协议所有数据模型形态。

业务组件需按照上表接入用户变化 helper，不能期待仅把 catalog 属性改为 Dynamic* 就自动获得平台输入事件。默认空 writableProperties 不授予模型写回权限；这不是旧版兼容开关。
