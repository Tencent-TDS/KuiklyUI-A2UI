# A2UI 自定义组件使用指南

> KuiklyUI-A2UI 仅支持 A2UI 1.0。所有消息使用 `"version": "1.0"`；自定义组件必须在对应 catalog 下精确注册，不因未知组件名或 `KR*` 前缀自动启用。不接受 Kuikly 原生组件/属性直通或 renderer IR JSON；共享 DSL 自定义组件是精确注册的实现，不是新的 JSON 协议。

## Compose Page 分流

纯 Kuikly Compose 页面使用独立 `a2ui-compose`，见 [Compose Page 接入指南](A2UI_INTEGRATION_COMPOSE_PAGE.md)。`A2UIComposeRegistry.Builder.register(catalogId, component, writableProperties)` 注册 Composable；标准组件替换用 `override()`，Table/Chart 显式 `tableComponent()` / `chartComponent()`。子树用 scope 的 Children/ChildAt/Slot，可写属性通过 `scope.writeProperty()`；不返回旧 DeclarativeBaseView，也不安装旧平台 creator。以下原生注册与共享 DSL Extension 示例仍适用于原有后端，协议身份和生命周期规则共用。

## 当前 1.0 接入：能力注册与精确实现

客户端只维护 `catalogId → 组件名/函数名集合` 与精确实现，不加载或解析 Catalog JSON，不运行 schema/属性/参数契约校验，也不打包 bundled schema。根 `catalogs/` 仅供服务端生成与离线严格测试；自定义属性必须在该侧满足契约，不是无限制 wire 字段。此设计替代旧 JSON-only 客户端加载方案。

| 实现路线 | 注册入口 | 适用场景 |
| --- | --- | --- |
| 共享 Kuikly DSL 组件 | Kotlin `A2UIExtensionRegistry.register(A2UIComponentExtension(...))` | 用 `commonMain` 的 Kuikly 组件组合业务 UI；不增加 Compose 或平台业务 RenderView 依赖 |
| 平台原生自定义组件 | 各平台 `registerCatalogRenderView` | WebView、地图等需要平台业务 View 的能力；保留本文全部原生注册和 NativePage 示例 |

1. 在创建 surface 和加载消息流前安装所选精确实现。共享 DSL 路线在 Kuikly 线程注册；原生路线精确绑定 `(catalogId, componentName)` 的 creator 和可选 measurer。两者都不传 schema，不读取 Catalog 文件，同一身份只能选择一种实现。
2. 仅在独立能力配置或测试需要时，显式使用实例的 `capability/A2UICapabilityRegistry.register(catalogId = "demo_custom_catalog_v1_0.json", components = setOf("A2UIWeb", "MyA2UIView"), functions = emptySet())`；这里只示范组件能力，空函数集合不表示合并目录没有函数，名字集合也不替代真实 creator 或函数执行注册。
3. surface 默认使用 basic catalog，自定义组件逐项写 `@catalogId: "demo_custom_catalog_v1_0.json"`。合并 Demo 目录只有两个自定义组件与七个自定义函数，不是含有 `Text`/`Column` 的基础目录。
4. 核心 `getRendererCapabilities()` 无参数、无 `includeInline`，当前握手导出 `1.0.supportedCatalogIds`，成员名保存在本地能力映射，不发送文档。没有精确注册的组件不能因“未知名称”自动成为可用自定义能力；不同 catalog 同名组件不串用，显式无效 ID 不回退。

原生组件尺寸仍走 `A2UIBridgeModule.calculateCustomViewSize` 与可信原生 resize 通道；共享 DSL 组件使用自身 Kuikly 子树与 Flex 布局。消息流解析、树构建/循环保护、流式引用等待、挂载/删除与生命周期清理保持，删除 schema 校验不意味着删除运行安全保护。

## 共享 Kuikly DSL Extension 接入

此处扩展的是 A2UI 自定义组件的共享实现，不是把宿主 `A2UISurface { }` 再包装成新协议组件。业务 KMP 模块依赖当前 A2UI SDK 与 Kuikly Core；纯 Kuikly DSL 实现无需新增 Kuikly Compose、Compose 编译插件或三端业务 View 注册。已有宿主的 renderer、页面注册及线程初始化要求仍须满足。

### 注册与实例约定

1. 在业务 catalog 中声明组件与属性；可绑定属性引用官方 `Dynamic*`，消息通过组件 `@catalogId` 精确选中该目录。需要动作的组件必须在自己的 schema 中显式声明 `action` 并引用 `common_types.json#/$defs/Action`；`action` 不是 `ComponentCommon` 的通用字段，不能假设所有组件都支持。业务目录不得冒充官方 basic 或 SDK Kuikly catalog。
2. 用 `A2UIComponentExtension` 声明 `catalogId`、`name`、`viewName`、`defaultProps`、可选 `writableProperties` 和 `creator`，再调用 `A2UIExtensionRegistry.register`。这是 SDK 实现描述，不是下发 JSON 或运行时 schema。
3. `register` 返回 `Boolean`。身份、名称或类型提示非法及冲突时记录错误并返回 `false`，保留先注册者，不调用失败注册的 creator。业务检查返回值，失败时记录/展示错误并停止依赖该能力的演示，不用 `check/require` 将注册失败转为 crash。`catalogId/name` 不得同时存在 DSL 与原生实现；`viewName` 不得占用标准语义名称、`Chart` / `Table` 语义名、标准 native 别名、内置 Chart/Table 的 viewName 或已注册原生名称。原生晚注册与 DSL 冲突同样拒绝；原生自身既有的幂等声明规则不改变。
4. 每次 `creator` 必须返回全新的 `DeclarativeBaseView<*, *>`，且实现 `A2UIExtensionView`；不能复用已挂载实例或只返回普通 Kuikly View。SDK 负责内部 lookup/create，业务不调用这些 internal 方法。
5. 创建时先投影并应用属性，再执行组件 `didInit`；业务可在初始化子树时读取已收到的值。后续 `applyExtensionProps(props: Map<String, Any?>)` 只更新展示，保留对象、数组、布尔和数字的真实类型，不用 `toString()` 模拟 JSON，也不把程序更新回写为用户输入。
6. 注册限 Kuikly 线程、surface 创建前一次；`unregister(catalogId, name)` 只在使用该能力的 surface 全部销毁后调用。本次不支持运行时热替换注册。

### 用户输入、动作与解绑

- `writableProperties` 声明实际接受输入的属性及 `string`、`number`、`boolean`、`stringList`、`json` 类型提示，默认空表没有模型写回能力。它是自定义组件与 SDK 实现的约定，不是官方 catalog 或 A2UI 消息中的标准字段。
- `bindPropertyWriter(writer)` 接收 SDK 当前可用的属性 writer；用户交互开始或异步回调建立时捕获它，再以属性名和真实 Kotlin 值提交。模型路径只来自当前合法 `{"@path":"…"}`，组件不能自己选择写入路径。字面量和 `@call` 没有可写目标。
- `writer == null` 表示当前没有有效写入通道，应清除本地保存的 writer。换路径、转字面量或函数、物化实例移除、surface 销毁后，旧 writer 使用既有 SDK token/实例校验防止晚到写回；不能在旧异步回调完成时改读新 writer 冒充当前输入。这不是编辑会话协议，也不要求 Agent 下发 token。
- `bindExtensionAction(action)` 接收当前动作分派闭包，用户点击时调用；`null` 时清除旧动作。声明仍是标准 `action.event` 或 `action.functionCall`，由既有链路处理实时 context、完整出站 action、函数权限和可信用户激活，不自行拼造动作报文。`functionCall` 不等于必定本地执行：有本地实现时走本地调用；无本地实现且对应远端能力已显式安装时可走标准 `callAgentFunction`，不能只凭未知函数名自动远端执行。当前有效定义移除 action 或实例销毁时解绑旧闭包。
- 被动输入即时更新本地模型并刷新依赖，不自动请求 Agent。需要上行时触发标准 action；`sendDataModel` 随真实出站消息同步模型，不生成上行 `updateDataModel`。

### 标准规范与 SDK 生命周期边界

依据官方 [1.0 正文](https://github.com/a2ui-project/a2ui/blob/main/specification/v1_0/docs/a2ui_protocol.md)、[common types](https://github.com/a2ui-project/a2ui/blob/main/specification/v1_0/json/common_types.json) 和 [Agent→Renderer schema](https://github.com/a2ui-project/a2ui/blob/main/specification/v1_0/json/agent_to_renderer.json)，仅复用既有 `@path`、`action`、`updateComponents` 与 `deleteSurface`。DataBinding 仅含 `@path`；Action 为 `event` / `functionCall` 二选一。不得新增 `twoWay`、`bindingPath`、解绑消息、`deleteComponent` 或编辑会话 wire 字段。

`deleteSurface` 删除 surface 及全部关联组件和数据；未知或已删除 ID 为 no-op，不报错，ID 可在后续 `createSurface` 重用。SDK 同时释放其物化实例、动作和绑定。

官方上述正文与 schema 未明确规定同 ID 组件更新是属性合并还是整体替换，也未明确规定省略属性/action 即清空、或更新列表中省略组件即删除。从 `children` 移除引用、SDK 移除物化实例与删除存储定义需区分；旧动作/writer 的撤销是 SDK 对当前有效状态的生命周期保障，不是新增标准删除语义。内部 token、writer 和 `writableProperties` 不进入 A2UI 消息。

### Kuikly DSL / Kuikly Compose / 标准 Compose 方案取舍

纯 Kuikly DSL 是本次实现路线。自定义组件实现与宿主页面不同：Compose 页面能嵌入 A2UI surface，不等于可以直接注册 Composable 自定义组件。本次不增加两种 Compose 实现、依赖或公共注册 API。完整依赖、流程和复杂度比较保存在 [DSL 自定义组件方案比较](A2UI_DSL_CUSTOM_COMPONENT_OPTIONS.md)。

| 维度 | Kuikly DSL（本次） | Kuikly Compose（未来可选） | 标准 Compose（未来评估） |
| --- | --- | --- | --- |
| 组件宿主 | 全新 `DeclarativeBaseView` + `A2UIExtensionView` | 需要 Kuikly Compose 的公开组件级宿主；现有 Pager 容器不足 | 需要目标平台的 Compose UI 宿主和 Kuikly 适配层 |
| 依赖 | A2UI SDK、Kuikly Core；宿主页面按需使用 annotations/KSP | 另需 Kuikly Compose、runtime 和匹配的 Compose 编译插件 | 另需目标平台 Compose UI/runtime、编译插件和平台桥接 |
| 属性 | 真实 Kotlin Map，先属性后 `didInit`，程序更新只渲染 | 未来将属性接入 state，管理重组与 disposal | 未来处理跨运行时状态与平台 UI 调度 |
| 布局 | 现有 Kuikly 子树/Flex | 需公开测量、布局、挂载接口并验证与 Kuikly 树一致 | 需协调 Compose 测量与 Kuikly intrinsic size/resize |
| 输入/动作 | 已有 SDK writer 和标准 action | 未来仍复用同一绑定/动作契约 | 未来仍复用同一绑定/动作契约，平台事件桥更复杂 |
| 生命周期 | 挂载、更新、移除、surface 删除与旧闭包清理 | 另需 composition 创建/重组/销毁和旧闭包失效 | 另需平台宿主、composition、线程和资源销毁 |
| 复杂度与状态 | 较低；本次实现，验收以实际报告为准 | 中高；本次未实现，依赖公开组件级宿主 | 高；本次未实现，不宣称三端统一可用 |

现有 [`ComposeSampleWithA2UIPager`](../demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/ComposeSampleWithA2UIPager.kt) 使用 `ComposeContainer`（Pager）、`setContent` 和 `MakeKuiklyComposeNode`，从 Compose 使用 Kuikly `A2UISurfaceDSLView`；这是反方向互操作，不能直接充当 A2UI 自定义组件 creator。未来若取得 Kuikly Compose 公开组件级宿主，应将依赖隔离在可选 `a2ui-compose` 模块，不令基础 SDK 强依赖 Compose，也不依靠未经确认的内部接口拼装另一套布局或绑定协议。

标准 Compose 方案还需逐平台确认宿主、线程调度、测量/resize、composition 销毁和事件桥；只有 Composable 函数或页面演示不证明跨端自定义组件能力。原生路线仍适合 WebView/地图等平台能力，不必为此引入 Compose。

根 [`build.2.1.21.gradle.kts`](../build.2.1.21.gradle.kts) 当前声明 Kotlin `2.1.21`、Kotlin Compose compiler plugin `2.1.21`、JetBrains Compose plugin `1.7.3`；[`demo/build.2.1.21.gradle.kts`](../demo/build.2.1.21.gradle.kts) 因既有 Compose 页面示例依赖 Kuikly Compose。这些是当前配置，不是纯 DSL 新增依赖要求或全部平台兼容、性能、端到端验证结论。

### MyA2UIDSLView 共享绑定实验室

三端 KuiklyPage demo 菜单中的“Kuikly DSL 自定义组件与双向绑定”打开 `@Page("A2UICustomDSL")`。参考源码为 [`A2UICustomDSLPager.kt`](../demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/A2UICustomDSLPager.kt) 中的 `A2UICustomDSLPager`、单例 `A2UICustomDSLDemo` 和 `MyA2UIDSLView : DivView(), A2UIExtensionView`。本页与既有 MyA2UIView 原生示例并存，不替换 NativePage 入口。

精确身份为 `catalogId = "demo_dsl_custom_catalog_v1_0.json"`、`name = viewName = "MyA2UIDSLView"`；surface 默认使用 `kuikly_a2ui_catalog_v1_0.json`，自定义节点带自己的 `@catalogId`。离线契约见 [`demo_dsl_custom_catalog_v1_0.json`](../catalogs/demo_dsl_custom_catalog_v1_0.json)，该 leaf catalog 明确声明五类型动态属性、只读展示属性及 `action`，不包含 basic 组件和函数；catalog 与示例消息已由主代理通过严格官方 schema 验证，不等于三端设备端到端验收。注册描述只提供客户端能力映射，不能替代服务端业务 catalog 或离线 schema 验证。注册 API 与组件接口定义见 [`A2UIComponentExtension.kt`](../a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/extensions/A2UIComponentExtension.kt)；实际页面示例负责检查注册返回值，组件实现展示 `DivView` 的属性、writer 和动作接口，不在本文重复长代码。

| 输入属性 | SDK 类型提示 | 页面交互 |
| --- | --- | --- |
| `name` | `string` | 文本输入，与标准 TextField 同源 |
| `count` | `number` | 数字步进，与标准 Slider 同源 |
| `enabled` | `boolean` | 切换，与标准 CheckBox 同源 |
| `labels` | `stringList` | Kotlin / A2UI 标签切换或清空，与标准 ChoicePicker 同源 |
| `payload` | `json` | JSON 对象、数组和 null；null 删除绑定值 |

`title`、`namePreview`、`mode` 为展示/模式属性，不在五个 `writableProperties` 中。`applyExtensionProps` 保存并渲染模型值；用户事件经 writer 提交，不直接篡改本地属性缓存。`mode = "mirror"` 只读。提交按钮调用 SDK action 闭包，声明为 `action.event.name = "submit_dsl"`，context 读取五个当前模型路径；普通输入只写模型，不自动触发 action。消息内没有 writer 或 token。

建议按以下顺序实验；这些是验收步骤，不代表三端交互已经通过：

1. 修改五类值，观察同源只读 mirror、标准 TextField / CheckBox / Slider / ChoicePicker 联动；输入 JSON null，检查绑定值删除与所有读者刷新。
2. 点击提交，检查完整标准 action 的 context 使用最新五值；不点击时应只有本地模型变化。
3. 点击“模型更新”，验证共享组件、mirror、标准控件与模板均从模型刷新，程序更新不被当成用户输入回写。
4. 两行模板分别使用相对 `name/count/enabled/labels/payload`；`title` 绑定绝对 `/sharedTitle`。修改共享 TextField，观察两行标题同步，单行输入不串写另一行。
5. 在组件内记录旧 writer，点击“切换绑定路径”在 `/form` 与 `/alternate` 间切换，再重放旧 writer 的 `count = 99`，检查旧写回无效。mirror 与标准控件始终绑定 `/form`。
6. 点击“字面量 / 恢复”，检查字面量不反写、恢复 `@path` 后可写；点击“action 开 / 关”，检查当前动作解绑/恢复。此案例发送完整 component definition，省略 action 采用当前 renderer 的定义替换行为，不将其称为官方标准清除规则。
7. 点击“删除 / 重建表面”，发送标准 `deleteSurface` 并以同 ID 重建，检查旧实例 writer/action 无效。注册保留为单例，不在仍有 surface 使用时注销。
8. 模板区域保留标准纵向 `List`，不是 `Column`。分别从列表区域与页面其他区域起手，验证内外层到顶、到底、反向拖动和惯性滚动；外层到顶后仍应能滚动内层内容。

A2UI List 默认 `scrollWithParent = true`、双方向 `SELF_FIRST`，`nestedScroll` 使用类型化接口输出 JSON。Android 同向嵌套时，如果内层内容不超出视口，SDK 在布局后暂停其滚动拦截，避免无滚动范围的 List 只回弹却吞掉父级手势；内容变长后自动恢复独立滚动。独立 List、不同方向的嵌套、iOS 以及显式禁用的滚动不被该逻辑覆盖；`scrollWithParent = false` 保留内层自身处理。真实 List、模板绑定、布局尺寸和回弹配置均保留，不引入进程级滚动开关。这些是 SDK 渲染行为，不是新增 A2UI 1.0 字段。Android 嵌入表面还使用局部 `A2UINestedScrollHostView`，处理 Card 内真实溢出的 List：内层正常独立滚动，到边界后把剩余距离交给同向父级，避免第三方回弹分支先吞掉手势。宿主按 `SELF_FIRST` / `PARENT_FIRST` / `SELF_ONLY` 配置消费实际位移，边界接管后保留松手惯性；由业务原 `registerExternalRenderView(export)` 回调调用 `A2UIRenderRegistration.register(export)` 注册专属名称工厂，不覆盖标准组件工厂，也不修改第三方库或进程级滚动开关。原生 surface 和其他平台宿主保持原实现。双层均到边界时仍由原列表处理新手势的回弹，不能据此宣称所有回弹组合保持完全相同。Android 设备测试从 Card 内真正溢出的 List 区域起手，覆盖慢拖和惯性到底后反向交接外层、内层回顶及外层返回顶部；内容增减与平台边界另由单元测试覆盖。不据此宣称所有嵌套滚动组合均已验收。

Android 的 A2UI List 使用专属渲染名 `A2UIListScrollView`。KuiklyPage 只为该名称安装滚动属性包装器，不再覆盖标准 `KRListView` / `KRScrollView` 工厂；宿主 delegate 预先注册的标准滚动实现保持原样，外层普通 Kuikly Scroller 仍可参与联动。独立原生 Surface 也注册该专属名称，但直接创建原有 `KRRecyclerView`，不安装嵌入宿主或改变原生滚动策略。iOS/OHOS 仍输出原渲染名，A2UI JSON 的 `List` 定义不变。`A2UIListScrollView` 与 `A2UINestedScrollHost` 属于 SDK 保留名，业务 DSL 和原生自定义组件注册会拒绝占用；业务 delegate 不应自行注册这些名称。注册隔离不等于任意多层嵌套已验收，仍须分别验证多指、异轴、三层及惯性交接场景。

Android 在 `Application.onCreate()` 调用 `A2UIAndroidNativeMethodHandler.install(this)` 安装 native method handler；工厂注册另在业务原 `registerExternalRenderView(export)` 回调调用 `A2UIRenderRegistration.register(export)`，走 Kuikly 原 `renderViewExport/moduleExport`。自定义注册应早于该回调与组件创建，名称全局唯一、工厂稳定由业务保证，不支持同名热替换。页面保留 `contextCodeHandler.openPage(...)` → `KuiklyRenderViewBaseDelegator.onAttach(...)`，不更换或包装业务 delegator/delegate。`KuiklyBaseView` 是可选封装，不是 A2UI 必须，也不新增它的 `onBackPressed()`。demo [`ContextCodeHandler.kt`](../androidAppForKuiklyPage/src/main/java/com/tencent/kuikly/a2ui/demo/ContextCodeHandler.kt) 是参考业务封装，Android JVM contextCode 使用 `""`；等待有效 `Size`、detach 取消等待、单实例一次 `openPage()`，下游可保留自己的加载与换页逻辑。Activity 转发原生命周期，返回 `true` 消费、`false` 继续宿主逻辑，见 [Kuikly Page 生命周期示例](A2UI_INTEGRATION_KUIKLY_PAGE.md#3-activity-中加载-kuikly-页面)。不要求新增 Kuikly 全局扩展 API；纯 Compose 不依赖此 renderer。

平台入口仍为 Android `A2UISurfaceDSLDemoActivity`（`a2uiPageName = "A2UICustomDSL"`）、iOS `A2UISurfaceDSLDemoViewController(pageName: "A2UICustomDSL")`、OHOS `KuiklyPageCardDemoPage`（`params.pageName = "A2UICustomDSL"`）。iOS 在 AppDelegate 可调用 `A2UIIOSRuntime.install()` 保持 native 类引用；在原 `fetchContextCode` callback 中显式调用 `A2UIIOSRuntime.prepare(frameworkName:completion:)`，完成后再回传原 framework / contextCode，不预热页面。View / Module 优先按 Objective-C 导出类名原创建；闭包自定义组件由固定 `A2UICustomRenderView` 适配。OHOS `install()` 只配置 runtime，业务原 delegate 在原 map 上调用 `registerViews/registerModules`，原 `loadNative` 成功后显式 `onNativeLoadReady()` 同步协议缓存，保留原 manager、标准 callback 与 cleanup，不包装或替换。工厂与 A2UI 协议名单/catalog/RPC/页面路由注册分离，不能以懒创建 Module 替代创建前初始化。OHOS 通用 native API / KSP provider 的实际缺口仍需解决；业务 Native/KSP ABI 必须匹配并重新生成、链接唯一 `libshared.so`，不新增 `libA2UI.so` 或复制 KMP singleton，不以这些入口声称缺口已验证。纯 Compose 不引入旧 renderer 或调用该安装入口；编译和设备验收以实际报告为准。

## JSON 消息示例

```json
{
  "version": "1.0",
  "createSurface": {
    "surfaceId": "custom-component-demo",
    "catalogId": "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json",
    "components": [
      { "id": "root", "component": "Column", "children": ["title", "web", "simple"] },
      { "id": "title", "component": "Text", "text": "Custom components" },
      {
        "id": "web",
        "component": "A2UIWeb",
        "@catalogId": "demo_custom_catalog_v1_0.json",
        "source": "https://example.com/"
      },
      {
        "id": "simple",
        "component": "MyA2UIView",
        "@catalogId": "demo_custom_catalog_v1_0.json",
        "text": "Hello from MyA2UIView"
      }
    ]
  }
}
```

`createSurface` 隐式创建不可修改的 Surface 容器，child 固定为 root；业务树不得下发 `component: "Surface"`。上例中 Column/Text 使用 surface 默认 basic 目录，自定义组件使用自己的覆盖，不混淆目录身份。

现有 [`demo_custom_catalog_v1_0.json`](../catalogs/demo_custom_catalog_v1_0.json) 合并声明两个组件 `A2UIWeb`、`MyA2UIView` 与七个函数 `getGreeting`、`formatPhone`、`isVip`、`calculateDiscount`、`logEvent`、`buildSummary`、`fetchUser`，不包含 basic 组件或函数。`source` / `text` 引用官方 `DynamicString`，允许字面字符串、`{"@path":"…"}` 或 `@call`。动态展示不自动授予用户写回权限；输入属性还需要原生精确注册的 `writableProperties`。不要继续下发旧顶层 `textColor`、任意 `width/height` 或未声明业务属性；固定卡片的可选 styles 与主题 token 按该目录的现行定义处理，AI 生成消息须省略 styles。

组件通用字段使用 `@accessibility` / `@metadata` / `@catalogId`。accessibility 只含 `label`、`description`、`live`、`hidden`，metadata 扩展放在 `extensions` 中；只有 catalog 声明为 Checkable 的组件支持 `@checks`，规则必须有 `condition`。详见 [1.0 报文指南](A2UI_V10_MIGRATION.md)。

## 原生实现与属性传递

业务实现需要：

- creator 创建平台原生 RenderView；
- RenderView 的属性处理方法接收已投影的属性并更新原生 UI；
- 可选 measurer 返回 intrinsic size，供 Kuikly FlexBox 计算；
- 若内容异步改变尺寸，通过可信 native resize 通道通知二次布局。

契约合法性由服务端生成与离线验证保证，不在客户端动态加载 schema。WebView 的地址、安全配置与业务访问权限仍由宿主独立检查，不因组件已注册而信任服务端任意 URL。

## MyA2UIView 原生绑定实验室

在正式 demo 的“自定义组件 → MyA2UIView”中打开以下案例：

- `1_my_view.json`：原有文本展示，`mode` 默认 `display`，保留 200 逻辑像素的默认测量。
- `2_typed_binding.json`：原生编辑面板、只读模型镜像、共享路径的基础 TextField / CheckBox。文本与开关即时提交，数字和 JSON 通过应用按钮提交；标签支持多选和空数组。修改基础组件也会更新原生面板。
- `3_scoped_binding.json`：两个模板实例使用相对属性路径，标题使用共享绝对路径；函数结果和标准 Button checks 随本行数据更新，点击提交才产生显式 action。

| 属性 | 官方动态类型 | 原生交互 |
| --- | --- | --- |
| `text` | DynamicString | 文本输入 |
| `count` | DynamicNumber | 有限数字输入与步进 |
| `enabled` | DynamicBoolean | 开关；不是禁用属性 |
| `labels` | DynamicStringList | Kotlin / Native / A2UI 多选 |
| `payload` | DynamicValue | JSON 编辑器，支持对象、数组、字符串、数字、布尔；null 删除绑定条目 |
| `title` / `textPreview` | DynamicString | 只读标题与同源预览，展示路径或函数求值 |

`mode` 为 `display` / `editor` / `mirror`。Catalog 已声明可选 `height`，编辑面板和镜像分别使用 560 / 300 逻辑像素，内容在原生滚动区内展示。只读镜像不发送用户修改；字面量和函数结果没有可写模型路径。

五个可交互属性由精确原生注册的 `writableProperties` 授权。客户端内部 `__a2uiBindingPagerId`、`__a2uiBindingNativeRef`、`__a2uiBindingTokens`、`__a2uiPropertyValueTypes` 只用于宿主身份、真实原生引用、绑定代次和属性传输类型，不能出现在 A2UI 协议消息里。类型标记按增量合并，原生缓存原始属性值并在类型改变时重新解码，确保 JSON 字符串 `"true"` 与布尔 `true` 即使共用同一原生字符串也不混淆。

两个新案例使用标准 `sendDataModel: true`。这允许宿主维护当前模型快照，不意味着每次原生输入都自动发送网络请求。

验证：新 Catalog 和两个消息案例通过官方 1.0 schema；68 项绑定/资源专项通过；Android 真机已验证五类型原生输入、跨组件镜像、JSON 类型切换、非法 JSON 不提交、null 删除和模型反向更新。两份 Android demo 与 iOS KuiklyPage demo 构建通过。补充核对已移除 iOS 对当前 SDK 不存在的 hrv_viewTag getter 的依赖，改用 Kotlin 同源注入的 pagerId/nativeRef；身份、示例和原生回放专项 33 项通过，并再次完成 iOS App 构建，但尚未完成 iOS 用户交互端到端验收。HarmonyOS KuiklyPage 面板已实现，最终构建剩余 25 项旧 renderer/宿主依赖与类型错误，新增 MyA2UIView 注册和面板区域未报独立错误，尚未完成端到端验证；runtime-only NativePage/Test 宿主尚未接通该属性回调。

## 平台精确注册

### Android

下列示例假定业务已实现 `A2UIWebView` 并符合当前 Kuikly RenderView 接口：

```kotlin
import android.util.SizeF
import com.tencent.kuikly.a2ui.render.android.A2UIAndroidCustomViewRegistry
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView

A2UISurfaceView.registerCatalogRenderView(
    catalogId = "demo_custom_catalog_v1_0.json",
    componentType = "A2UIWeb",
    creator = { context -> A2UIWebView(context) },
    measurer = A2UIAndroidCustomViewRegistry.A2UICustomViewMeasurer { cw, _ ->
        SizeF(cw, 240f)
    }
)
```

KuiklyPage 的业务原 `registerExternalRenderView(export)` 还需调用 `A2UIRenderRegistration.register(export)`；上述 catalog 注册不能替代原 View / Module export。creator 注册早于该 callback，名称全局唯一、工厂稳定由业务保证。注销使用 `unregisterCatalogRenderView(catalogId, componentType)`，需先结束使用该名称的实例。measurer 输入输出为逻辑 dp，不能再次乘 `displayMetrics.density`；native render handler 自行进行 dp→px 转换。

### iOS

`A2UIIOSRuntime.install()` 仅保持 native 类引用，不安装全局工厂。KuiklyPage 在原 `fetchContextCode` callback 中调用 `A2UIIOSRuntime.prepare(frameworkName:completion:)`，完成后回传原 framework / contextCode，确保创建前同步 native 注册缓存；standalone Surface 沿自身初始化链同步。优先以匹配的 Objective-C 导出类名通过 Kuikly 原通道创建 View / Module；确需下面的闭包构造时由 SDK 固定 `A2UICustomRenderView` 适配组件承接测量、Shadow、属性、事件和复用，不包装业务宿主。纯 Compose 不引入此 renderer 或安装它；版本与产物能力以实际验证为准。

下列示例假定业务已实现符合当前 Kuikly RenderView 接口的 `A2UIWebView`：

```swift
A2UISurfaceView.registerCatalogRenderView(
    catalogId: "demo_custom_catalog_v1_0.json",
    componentType: "A2UIWeb",
    creator: { A2UIWebView() },
    measurer: { constraintWidth, _ in
        A2UISurfaceView.A2UICustomViewSize(width: constraintWidth, height: 240)
    }
)
```

注销使用 `unregisterCatalogRenderView(catalogId:componentType:)`。measurer 输入输出为逻辑 pt，在 Kuikly Context Queue 执行，不直接访问 UIKit，不执行网络或文件 I/O。

**名称全局唯一、工厂稳定由调用方保证**：Objective-C 导出类名必须与原渲染名称匹配且唯一；闭包注册的业务名称和 creator 在相关 View / Shadow 创建和存活期间保持不变，不支持同名热替换。固定适配组件遵循 Kuikly 原协议，转发属性、原生方法/事件及复用清理；内在测量由既有 `A2UIBridgeModule.calculateCustomViewSize` 处理，不依赖新增 SDK 全局工厂或跨 tag 工厂来源缓存。

结束使用该能力的全部 View / Shadow 生命周期后才可注销。协议名单与 catalog 元数据同步不是工厂热替换机制；其他仍使用同名能力的 surface 也须遵守稳定契约。

### HarmonyOS

下列示例假定业务已实现 `A2UIWebRenderView`：

```typescript
import { registerA2UICatalogRenderView, A2UICustomViewSize } from '@kuikly-a2ui-open/render';
import { KuiklyRenderBaseView } from '@kuikly-open/render';

registerA2UICatalogRenderView(
  'demo_custom_catalog_v1_0.json',
  'A2UIWeb',
  (): KuiklyRenderBaseView => new A2UIWebRenderView(),
  (cw, _ch): A2UICustomViewSize => ({ width: cw, height: 240 })
);
```

上述精确 catalog 注册更新协议能力缓存，不能替代工厂注册。业务原 delegate 在原 View / Module map 上分别调用 `A2UIOhosRuntime.registerViews(views)` / `registerModules(modules)`；原 NativeManager 的 `loadNative` 成功后显式 `A2UIOhosRuntime.onNativeLoadReady()`，失败不得继续创建 A2UI 组件。注册早于 map 导出，名称全局唯一、工厂稳定由业务保证；不包装 manager/delegate，也不处理同名替换或 ArkTS/C++ 同步恢复。输入输出为逻辑 vp，不自行乘 density/scale。intrinsic size 设计走标准 Module 通道，但 OHOS 通用协议实现仍有缺口；不能以此示例声称当前已接通，也不另造跨 `.so` C++ Shadow 注册绕过缺口。

## 尺寸与生命周期

三端自定义组件在 KMP 层通过 `A2UIBridgeModule.calculateCustomViewSize` 同步求内在尺寸，不需要为 A2UI 自定义组件另建 Kuikly Shadow。measurer 必须快速返回，内容异步就绪前可给占位尺寸，之后用 `A2UIBridgeManager.notifyCustomViewResize` 或当前平台 `notifyA2UICustomViewSizeChanged` 通知重排。

尺寸优先级沿用实现：明确 DSL 宽高约束高于可信 native resize，其次是 measurer，未提供有效尺寸则使用父约束 fallback（通常父 cross-axis 宽与零高）。这不意味着 wire 可以绕过当前 catalog 任意增加 width/height。

空白或零尺寸时依次排查：

1. 注册是否早于 `writeStream`，catalog ID 与组件名是否精确一致；
2. creator 与 RenderView 属性处理是否正确，业务 URL/内容是否有效；
3. measurer 是否注册并返回有效逻辑尺寸，是否错误地重复乘 density/scale；
4. 父容器约束与 FlexBox 布局是否成立，是否被显式 DSL 零尺寸覆盖；
5. 异步内容尺寸变化是否通过 native resize 通道通知；
6. surface 删除/重建后是否仍误用旧 nativeRef 或回调。

全局原生实现与 surface 实例能力配置是不同生命周期；注销精确实现需避免影响仍使用该能力的其他页面。不同 catalog 可使用相同业务组件名，但不能因此互相串用。

## 服务端 Catalog 与验证边界

离线契约参考 [`catalogs/demo_custom_catalog_v1_0.json`](../catalogs/demo_custom_catalog_v1_0.json)。它是完整物化的 A2UI 1.0 Demo 自定义目录，声明 `protocolVersion: "1.0"`，保留叶子 `$defs`；`$defs.anyComponent` 和 `$defs.anyFunction` 分别以本地 `oneOf` 完整覆盖两个组件与七个函数，不再有空联合。它不使用 `extends`，不跨 catalog `$ref`，也不合入 Basic Catalog。业务扩展须在目录中声明属性、组合约束和精确 ID，再与客户端实现保持一致；服务端与 Web 的默认授权不因此扩大。

`python3 scripts/validate_v1_0_catalogs.py --check --self-test` 用于严格校验现有离线材料，不生成 Kotlin Catalog 或平台 `a2ui_catalogs` 资源。Catalog 合规不证明真机视觉、测量、点击和异步 resize 已验收，平台能力以源码和实际验证为准。

## 参考源码与接入

- [Android A2UISurfaceView](../a2ui-render-android/src/main/java/com/tencent/kuikly/a2ui/render/android/A2UISurfaceView.kt)
- [iOS A2UISurfaceView](../a2ui-render-ios/Sources/A2UISurfaceView.swift)
- [HarmonyOS 自定义组件 Demo](../ohosAppForNativePage/entry/src/main/ets/pages/CustomComponentDemoPage.ets)
- [Native 页面接入](A2UI_INTEGRATION_NATIVE_PAGE.md) / [Kuikly 页面接入](A2UI_INTEGRATION_KUIKLY_PAGE.md)
- [Catalog 能力映射设计](A2UI_CATALOG_RUNTIME_DESIGN.md)

旧版协议、旧 `extends` catalog、未知组件自动识别和 name-only 注册示例已从本文移除；历史示例不构成额外协议版本支持承诺。
