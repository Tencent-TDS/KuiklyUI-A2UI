# A2UI 自定义组件：Kuikly DSL 与 Compose DSL 方案比较

> 现行纯 Compose renderer 已实现于独立 `a2ui-compose`，接入见 [Compose Page 指南](A2UI_INTEGRATION_COMPOSE_PAGE.md)。本文保留历史 DSL 组件互操作方案比较，不将旧桥接页作为纯 renderer，也不改写历史实施结论。

## 范围与结论

> 本文保留 DSL Extension 的历史实施范围。后续已确认的“纯 Kuikly Compose renderer、DSL 与 native 三入口并存”方案见 [整体方案与实施进度](A2UI_COMPOSE_RENDERER_PLAN.md)。新方案在已有 Compose 页面直接输出子树，不以组件级嵌入宿主为前置条件；下文的 Compose 宿主方案不代表新 renderer 已实现。

本次实现 **Kuikly DSL 自定义组件**：开放已有 Extension 机制，与内置 Chart、Table 共用注册、属性投影、视图创建和事件分派链路。业务组件随 Kotlin/KMP 模块编译交付；A2UI 1.0 消息只选择组件和传入属性，不动态执行 DSL 源码。

**本次不实现 Kuikly Compose 或标准 Compose UI 自定义组件，不引入新的 Compose 依赖。** 现有 Compose 页面嵌入 A2UI 的示例保持不变，不能据此认定反方向的自定义组件宿主已经可用。

| 维度 | Kuikly DSL（已实现） | Kuikly Compose DSL（待设计） | 标准 Compose UI（独立评估） |
| --- | --- | --- | --- |
| 业务 UI | Kuikly View、`attr`、`event`、组合子树 | `@Composable`、State、Kuikly Compose UI | 标准 Jetpack / Compose Multiplatform UI |
| A2UI creator | 直接返回全新 Kuikly View | 返回托管 Composition 的 Kuikly 容器 | 返回平台 Compose 宿主的 Kuikly 适配视图 |
| 当前基础 | 已有 Chart、Table Extension | 已有页面级 Compose；尚缺已确认的公开组件级嵌入宿主 | 各平台宿主与互操作能力需分别确认 |
| SDK 改造复杂度 | 低～中 | 中～高 | 高 |
| 业务接入复杂度 | 低 | 宿主成熟后低～中 | 取决于目标平台与现有组件库 |
| 平台业务 View | 纯 DSL 组件无需另写 | 若复用 Kuikly 渲染可避免逐平台组件实现 | 通常需要逐平台宿主和桥接 |
| 基础 SDK 依赖 | 不增加新运行时 | 应隔离在未来可选模块 | 不应成为所有 A2UI 使用者的强制依赖 |

复杂度为源码和架构层面的判断，不是工期承诺或性能验收结论。

## Kuikly DSL：依赖与流程

### 依赖

- 业务 KMP 模块依赖 A2UI SDK 与兼容的 Kuikly Core。
- 使用 `@Page` 的示例页面继续使用既有 annotations/KSP 页面注册配置；它不是 Extension 组件自身的新运行时依赖。
- 应用仍需已有的 Kuikly 页面宿主与各平台 renderer。无需为纯 DSL 组件另写 Android/iOS/HarmonyOS 业务 RenderView。
- 组件调用平台特有能力时，仍需对应平台实现；开放 Extension 不会自动提供地图、WebView 等能力。
- 无需 Compose compiler、Compose runtime 或 Kuikly Compose。demo 因原有 Compose 页面已有的依赖不代表纯 DSL 业务必须引入它们。

### 接入流程

1. 服务端维护独立业务 catalog，声明组件、动态属性及可选标准 `Action`。客户端不加载此 JSON。
2. 业务 View 实现 `A2UIExtensionView`，接收属性、动作和可选属性 writer。
3. 在 Kuikly 线程、创建 surface 前，通过 `A2UIExtensionRegistry.register(A2UIComponentExtension(...))` 注册一次。
4. 检查注册返回值。冲突时 SDK 输出错误并返回 `false`；业务停止依赖该组件的逻辑，不将失败转换为异常。
5. A2UI 组件通过 `@catalogId` 选中业务实现，SDK 将 creator 返回的 View 挂入现有 Kuikly 树。
6. 属性先于 `didInit` 下发；后续模型变化更新同一实例。属性应用只渲染，不产生用户回写。
7. 用户输入经 writer 写入当前 `@path`，模型提交后刷新自己和其他读者；需要上行时调用标准 action。
8. 使用中的注册不热替换；所有相关 surface 销毁后才可注销。

`writableProperties`、writer 和内部 token 是 SDK 与组件的实现契约，不是新增 A2UI 消息字段。字面量和函数结果没有反向写入目标。

实现和验收方法见 [自定义组件指南](A2UI_CUSTOM_COMPONENT_GUIDE.md)；共享示例见 [`A2UICustomDSLPager` / `MyA2UIDSLView`](../demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/A2UICustomDSLPager.kt)，服务端契约见 [DSL demo catalog](../catalogs/demo_dsl_custom_catalog_v1_0.json)。

## Kuikly Compose DSL：未来方案

### 不可直接复用的现有入口

项目的 [`ComposeSampleWithA2UIPager`](../demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/ComposeSampleWithA2UIPager.kt) 是“Compose 页面 → Kuikly A2UI Surface”。`MakeKuiklyComposeNode` 需要已有 Composition，不负责在任意 A2UI 子 View 内创建 Composition。

现有 `ComposeContainer` 是 Pager 页面级宿主。将它直接当作 A2UI 子组件，或依赖内部 Scene 接口拼装宿主，都不是已确认的公共接入方案。Kuikly Core 的组合组件 `ComposeView` 也不是 `@Composable` 宿主。

### 推荐流程与依赖隔离

1. 先由 Kuikly Compose 提供并验证公开的组件级嵌入宿主，接受 Kuikly 根容器、运行环境与 content。
2. 再设计可选的 `a2ui-compose` 模块，让 Extension creator 创建 `ComposeExtensionHost`。
3. 业务注册 Composable content，桥接模块将 A2UI props 转成 State，复用已有 writer 和标准 action。
4. 由嵌入宿主管理 Composition 创建、重组、挂载、销毁和资源释放，不改变 A2UI wire 协议。
5. 第一版只考虑内部内容自管理的叶子组件；接收 A2UI `children` 的 Compose 容器需另行设计 slot 和子树归属。

未来业务组件模块与桥接模块需要 Kuikly Compose、Compose runtime、匹配的 Kotlin Compose compiler，以及按 UI 能力选择的依赖。基础 `a2ui` 应继续只依赖 Kuikly Core，不让不用 Compose 的业务付出额外依赖成本。

### 主要复杂度

- props 变化要触发重组而不是重建 Composition，保留 `remember` 状态。
- 对接当前 Pager 的线程、帧驱动、生命周期和运行环境。
- 协调 Kuikly Flex 与 Compose constraints、measure/layout、density 和 intrinsic size。
- 管理焦点、输入、手势与可访问性等所需能力。
- 正确 dispose，并防止已移除实例的事件或异步回调进入新绑定。
- 验证列表中的多个 Composition，不为每个组件重复创建页面级资源。

这些能力本次没有实现或完成端到端验证；正式设计前应核对业务实际消费的 Kuikly Compose artifact，不能仅依据本地源码副本推断公共 API。

## 标准 Compose UI：不等于 Kuikly Compose

项目现有 UI 包主要是 `com.tencent.kuikly.compose.ui/foundation/material3`，虽然使用 `androidx.compose.runtime`，也不能直接认为标准 `androidx.compose.ui` 的组件树可挂入 Kuikly renderer。

如果需要复用标准 Compose UI 组件，通常走“A2UI 原生自定义组件 → 平台 Compose 宿主 → Composable”。Android 可评估原生 `ComposeView`，其他平台需分别确认宿主和互操作能力；还需桥接状态、尺寸、线程、事件及 Composition 生命周期。这通常增加平台运行时和原生宿主适配，不满足“完全不做宿主 View”的目标。

## 当前版本配置与实施顺序

默认构建配置使用 Kotlin `2.1.21`、Kotlin Compose compiler plugin `2.1.21`、JetBrains Compose plugin `1.7.3`。Kuikly artifact 由 [`KuiklyDep`](../buildSrc/src/main/java/KuiklyDep.kt) 按 Kuikly 与 Kotlin 版本解析。HarmonyOS 有独立工具链配置，不能据默认版本组合宣称全端兼容。

建议先交付本次 Kuikly DSL Extension；有明确业务收益后再补 Kuikly Compose 公开宿主及可选桥接模块。仅在必须复用标准 Compose UI 组件库时，独立评估逐平台方案。
