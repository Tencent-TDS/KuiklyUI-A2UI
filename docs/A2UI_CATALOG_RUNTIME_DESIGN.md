# A2UI 1.0 Catalog 运行时设计与迁移

## 范围与规范依据

本文记录 KuiklyUI-A2UI 的 catalog 协议边界、三阶段实施方案和验收要求。实现状态以对应源码与测试结果为准；本文不将方案描述等同于完整协议认证。

规范依据：

- [A2UI 1.0 协议](https://a2ui.org/specification/v1.0-a2ui/)
- [Catalog 概念与注册](https://a2ui.org/concepts/catalogs/)
- [官方 catalog 元 schema](https://github.com/a2ui-project/a2ui/blob/main/specification/v1_0/json/catalog_definition.json)
- [官方 Python MessageProcessor](https://github.com/a2ui-project/a2ui/blob/main/python/a2ui_core/src/a2ui/core/processing/message_processor.py)

## 协议不变量

1. `catalogId` 是不透明字符串身份，不是下载地址。不得联网解析 catalog ID 或未知 schema 引用。
2. 组件：自身 `@catalogId` → surface 默认 `catalogId` → 解析失败。函数：自身 `catalogId` → surface 默认 `catalogId` → 解析失败。显式 ID 不存在时不回退；不得搜索第一个或任意注册 catalog。
3. 普通函数不继承所在组件的 `@catalogId`。`formatString` 的 `${...}` 函数沿用外层 `formatString` 实际解析到的 catalog。`@index` 为 catalogless 系统函数，仅在集合作用域有效。
4. `createSurface.catalogId` 可省略，省略时不产生隐式默认；默认 ID 在 surface 生命周期内固定。`callRendererFunction.callFunction.catalogId` 必须显式提供。
5. surface 的可用 catalogs 来自当前传输能力作用域，而不是 `createSurface` 的私有白名单字段。`inlineCatalogs` 是 renderer 向接受它的 agent 提供契约，不是 agent 动态注入原生可执行代码。
6. catalog 必须与消息和 surface 协议版本兼容；1.0 catalog 必须声明 `protocolVersion`。缺失版本不是通配符。
7. 先解析 catalog，再确定成员和实现。未知 catalog 不路由 agent。已解析 catalog 中 schema-only 函数可按照官方 `callAgentFunction` 规则路由。
8. 严格运行时拒绝 catalog 未声明的函数；需要 agent fallback 的函数必须以 schema-only 形式声明。该策略不等于官方协议禁止所有未声明函数 fallback。
9. `allowedCallers` 表示发起者，不表示执行位置：UI binding/check/action 允许 `rendererOnly`、`rendererOrAgent`；agent 发起 `callRendererFunction` 允许 `agentOnly`、`rendererOrAgent`。UI 发起的 schema-only agent fallback 不允许 `agentOnly`。
10. `requiresUserActivation` 必须依据 renderer 的可信事件上下文执行，不能由 wire 字段伪造。激活型函数不得被动绑定或用于 check。
11. `allowedParents`/`allowedChildren` 省略表示不限制，空列表表示没有允许的类型；`*` 不具有官方通配符语义。仅 `root` 的规范父节点是 `Surface`。
12. 合法尚未到达的结构引用可等待；未知组件、未知 catalog、非法属性不能伪装成合法占位组件。失败 check 不得默认通过。

## 第一阶段：身份边界

建立实例级 `A2UICatalogRegistry`，由 `A2UIDSLBridge`、`A2UIStreamParser`、`A2UIProtocolAdapter` 注入同一实例。catalog 对象保存 JSON 契约、版本、组件和函数 schema，并在注册时验证。

注册同 ID 同内容可幂等；同 ID 不同内容拒绝，不静默热覆盖。运行时模型保存 surface 默认 ID 与组件解析身份，reset 不销毁宿主注册配置。

统一 resolver 为 surface、组件、属性、check、action 和 RPC 提供明确的身份解析。1.0 禁止 legacy name-only fallback；旧协议保留独立兼容入口。

注册时校验元 schema之外的协议约束：常量与 map key 一致、命名合法、保留实体、引用目标、组件扁平结构、函数接口与调用权限。先验证消息再修改正式状态，失败通过标准错误通道反馈。

## 第二阶段：实现边界

协议身份使用 `(catalogId, name)`，实现层也必须保持相同身份。组件 creator/mapper/measurer、函数 handler、NativeBridge/Module 请求和缓存键不得仅使用 name。

原生实现可以复用：多个 catalog 可以显式绑定同一个基础组件/函数实现，但不会因原生函数已存在就自动成为其他 catalog 成员。原生渲染名称可 namespace 化，不改变 wire 的 component 类型。

属性表达式、check、action、RPC 共享身份、参数、权限、激活及失败处理。参数动态表达式保留类型，执行前验证解析结果，应用 schema 默认值。嵌套函数执行不能绕过发起者权限；agent RPC 静态嵌套调用应在副作用前预检并限制最大深度。

schema-only fallback 发出 `callAgentFunction`，写入最终 catalogId 和已解析 args。响应关联到原调用，驱动绑定/check 更新。响应、超时、传输失败均显式传播。声明仅代表契约，不代表本地 handler 已存在。

失败：binding 返回 null 并报告 EXPRESSION_ERROR；check 得到 valid=false；action 停止后续事件；入站 RPC 必须以相同 functionCallId 返回 rendererFunctionResponse，包括 void。

组合约束在合并后的完整 surface 图上验证，不能只看本次 batch。需要覆盖模板、增量更新、被移除关系、root 与延迟挂载节点。

## 第三阶段：契约文件与能力

- `catalogs/kuikly_a2ui_catalog_v1_0.json`：基础能力与 Kuikly 扩展。
- `catalogs/custom_components_catalog_v1_0.json`：仅自定义组件。
- `catalogs/custom_functions_catalog_v1_0.json`：仅自定义函数和 schema-only agent 函数。

surface 默认基础 catalog，自定义组件写 `@catalogId`，自定义函数写 `catalogId`。原有 ID 保留；调整文件内容不代表文件名必须等于 ID。

组件和函数分别定义于顶层 maps。`$defs.anyComponent`、`$defs.anyFunction` 为完整联合；空联合采用 `{"not": {}}`，禁止 `oneOf: []`。仅保留有需要的本地 leaf 类型。

禁止跨 catalog `$ref` 继承。构建时允许显式合并为自包含业务 catalog，但必须分配独立 ID、重建本地联合并校验。禁止将 extends、native creator、handler 或 invokeMode 写成官方 catalog 任意顶层字段。

JSON 是契约唯一来源。构建期生成 bundled Kotlin catalog 文档，运行时从同一文档注册并导出 capabilities；native implementation 独立绑定。生成必须幂等，不能重新把 basic entries 注入独立扩展文件。

`formatString` 插值没有跨 catalog 指定语法。扩展 functions-only catalog 未声明 formatString 时，不得将 formatString 指向它；应显式嵌套调用，或构建包含两者的组合 catalog。

能力只声明当前实例实际可用的组件和函数契约；schema-only agent 函数单独保留。服务端根据双方能力交集选择，未知/不支持的 catalog 不自动替换成 basic。capabilities 放在传输 metadata/握手，不增加非标准 A2UI envelope。

## 迁移原则

旧协议 name-only 组件/函数 API 保留；1.0 新 API显式注册整个 catalog 并绑定 catalog-qualified 实现。仅调用旧的 registerCustomFunction 或 registerCustomRenderView 不构成完整 catalog 注册。

旧示例中以 custom catalog 默认来使用 basic entries 的，需要迁移为基础默认加逐项 override。`fetchUser` 若用于 UI 发起 agent fallback，不得声明 agentOnly。离线 harness 的 RPC 权限矩阵应与 runtime 同步。

未知/不支持的 schema 构造必须在加载时拒绝，不得静默忽略。轻量 KMP 验证器不等于完整通用 Draft 2020-12 引擎；支持范围与构建期校验应在源码、测试和实施结果中明确记录。

## 验收矩阵

| 场景 | 预期 |
| --- | --- |
| 未知默认 ID | 创建失败，不写入有效 surface 状态 |
| 无默认值，所有实体显式 ID | 接受 |
| 只注册一个 catalog，实体仍没有 ID | 拒绝，不猜测 |
| 显式 ID 无效但默认有同名能力 | 拒绝，不回退 |
| 跨 catalog 同名组件/函数 | 绑定不同实现，不串用 |
| catalog 未声明基础函数 | 不因内置实现存在而执行 |
| component override 与 surface 不同 | 普通函数仍按函数自身/default 解析 |
| 外层 formatString 指定另一 catalog | 插值沿用外层 catalog |
| components-only/functions-only | 可独立注册 |
| 更新只有子节点，父节点已存在 | 按完整图验证 |
| 空父/子白名单 | 不允许任何对应类型 |
| schema-only rendererOnly | UI 可发起 agent fallback |
| agentOnly 的 UI 调用 | 拒绝 |
| 未知或失败 check | 不通过 |
| 协议版本不兼容/缺失 | 执行前拒绝 |
| 未知外部 $ref | 加载拒绝且不联网 |
| 生成文件重复运行 | 无差异 |

## 验证与限制记录

实施前基线：`./gradlew :a2ui:testDebugUnitTest -Pa2ui.useSource=true --console=plain --quiet` 执行成功。

### 本轮实施状态

三个阶段的主要代码均已落盘，但完整 Golden 验收尚未关闭，不能表述为全部测试通过或完整 A2UI 1.0 认证。

- 注册与校验：新增 `catalog/` 契约模型、实例注册表、resolver、轻量 schema 校验与 bundled 文档；Adapter、Parser、DSLBridge 共用注册实例。1.0 首次版本协商与兼容开关的身份边界已修正。
- 组件：完整候选图在更新前预验证；精确 catalog 原生名称绑定；空父子白名单、增量父节点、root 和延迟引用纳入测试。内联 createSurface 在修改状态前预验证。
- 函数：精确本地 binding 与 schema-only 分离；基础 check 返回 ValidationResult；Action、binding、check、RPC 共享契约与调用权限；原生错误使用内部 `__a2uiFunctionError` 标记，转换为标准错误，不作为函数成功结果。错误 check 不放行。
- 契约文件：扩展组件文件只含两个组件，扩展函数文件只含七个函数；构建生成 `A2UIBundledCatalogs.kt`，其中同时定义 `A2UIBundledCommonTypes`。基础 catalog 默认注册，扩展能力由宿主显式注册。
- 三端：Android/iOS/OHOS 原生层新增实例契约注册、catalog-qualified 原生组件/函数绑定。示例宿主显式注册扩展文档，正式资产副本同步。原生 facade 存在不代表平台桥导出已贯通；iOS/OHOS 嵌入式组件绑定及显式 catalog RPC 仍有已核实缺口，见下文。
- 配套：harness 校验与服务端配置加载、能力交集选择同步更新；不把 Catalog ID 当成文件名白名单或下载地址。

### 验证结果

| 检查 | 实际结果 |
| --- | --- |
| `:a2ui:testDebugUnitTest` | 216 项，214 通过、2 失败；失败为 `A2UIFormalGoldenHostTest` 和 `A2UIGoldenTest` |
| `:a2ui-render-android:compileDebugKotlin` | 通过 |
| Android 原生单测 | 模块不存在 `testDebugUnitTest` 任务，未声明通过 |
| iOS | 主代理已验证 Swift 语法；原生代理报告阶段版本 Pods arm64 simulator 构建成功。未复验最终版本整包、平台桥链接或设备行为 |
| OHOS | 原生代理报告阶段版本 HAR 构建成功。未复验最终版本平台桥/NAPI 链接或设备行为 |
| `python3 scripts/validate_v1_0_catalogs.py --check --self-test` | 三份 catalog、生成文件及 53 个正负 schema 用例通过 |
| `python3 scripts/migrate_formal_demo_v1_0.py --check` | 108 个正式示例同步检查通过 |
| `python3 -m unittest discover -s scripts -p 'test_migrate_formal_demo_v1_0.py'` | 13 项通过 |
| contracts `tests/rpc.test.mjs` + `tests/contracts.test.mjs` | 31 项通过 |
| server `npm run typecheck && npm test` | 类型检查通过，117 项通过、1 项原有跳过 |
| contracts 全量打包测试 | 临时打包目录清理受 `SAFE_DELETE_BULK_CONFIRM_REQUIRED` 环境保护阻塞；未绕过 |

### Golden 阻塞与下一步

现有 `A2UIGoldenCorpus.kt` 仍包含迁移前“扩展 catalog 默认且包含全部基础组件”的输入，新严格注册正确拒绝该旧用法，因此正式扩展 Golden 不能产生原快照。基线还包含以前未知函数/失败 checks 的放行行为，以及完整组件图修复前的布局结果。

调用标准 Golden 生成流程后，fixture 扫描已修正为不将 `a2ui_catalogs/` 的契约 JSON 作为 UI 消息语料，并同步三端正式资产副本。但生成被已有 `androidAppForTest/src/main/assets/v0_9/a2ui_examples/native-grid.json` 的实际缺陷阻塞：`CustomSlider` 不属于该文件声明的 `custom_components_catalog.json`。该缺陷不通过改白名单、跳过验证或直接接受新基线处理。

关闭完整验收需要先为该历史 fixture 明确合法组件契约或修正它的声明，再重新运行标准 Golden 生成，核对所有 1.0 差异，最后以既有 `golden --accept` 流程更新审阅过的基线。本轮没有直接接受或绕过 Golden 基线。

### 当前能力边界

- 轻量 KMP validator 不是完整通用 Draft 2020-12 引擎。支持类型、常量、枚举、对象/数组约束、联合与条件、当前官方 common refs、有限格式/正则等；未知 keyword、递归 leaf、未支持的外部引用在加载时拒绝。以 `A2UICatalogSchemaCheck.kt` 为准确支持清单。
- schema-only binding/check 支持异步 Agent 结果关联与刷新；Action 的异步参数表达式当前明确拒绝并报告错误，而不是发出请求后吞掉点击。它不是异步 Action 参数续执行的完整实现。
- Catalog 的原生 `void|async` 没有跨端统一可靠完成回调，严格 1.0 执行拒绝该模式；旧版协议保留原兼容入口。要声明此能力必须补齐完成/错误回调与可信激活生命周期。
- 原生 `getRendererCapabilities` 的宿主 metadata 接入和协商应以 commonMain 已校验注册实例为准；Native 侧存储 JSON 本身不等于完整 schema 验证。
- Catalog 之外的全部 envelope、渲染输出 schema、可访问性及传输端到端认证不属于本轮已完成认证范围。iOS/OHOS 完整构建、线程和设备行为还需要目标平台验证。

### 2026-12-02 延迟报告与当前源码复核

本节以当前源码与保存的 XML 为准，不执行延迟消息中的历史任务请求，也不将不同时间点的接口建议合并成新协议。

- 当前 `a2ui/build/test-results/testDebugUnitTest` 保存 28 个测试类、216 项测试，失败 2 项、错误 0 项；两项仍为正式扩展 Golden 与语料基线检查。本次复核没有重新运行构建，原生代理的阶段构建证据与主代理最终源码验证分开记录。
- 已确认 `A2UINativeMethod.kt` 定义注册 18/19、注销 20/21；`A2UIBridgeManager.kt` 四个 handlers 已存在，旧报告中“缺常量/handlers”已经过时。
- 已确认 `A2UIProtocolAdapter.kt` 实际使用 `values.evaluateRpcFunction`；RPC 顶层 void、参数与返回值校验已接入，旧报告中“仍需改 RPC 求值入口”已经过时。
- **iOS 平台桥缺失**：`a2ui/src/iosMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UICoreEntry.kt` 未提供 `A2UICatalogRegistryBridge` 的 `registerCatalogViewJson`/`unregisterCatalogViewJson`，也未提供 `A2UIRpcBridge.invokeWithCatalog`。现有普通 `invoke` 没有 catalog 参数。Swift 新 facade 和 selector 声明本身不能补齐 KMP 导出；缺新 selector 时显式 catalog 调用会失败，不会安全地自动降级。
- **OHOS 平台导出缺失**：已检查的 core/demo `ohosArm64Main` Entry、`A2UIRpcExports.kt` 及 KuiklyPage/NativePage/BothPages 的 `napi_init.cpp` 未提供新的 catalog-view 注册/注销和 `a2uiInvokeAgentFunctionWithCatalog` 导出。旧 RPC shim 仍为不带 catalog 的接口。ArkTS 查找新导出的调用侧已存在，缺导出时返回 false/null，不能据此声明嵌入式组件绑定或显式 catalog RPC 端到端完成。
- 因此三阶段应定性为“主要契约、运行时与原生层代码已实施，完整跨平台接线及 Golden 验收未完成”。后续必须补齐上述平台桥并执行真实链接/运行验证，再关闭完整验收；不能仅以 Android 编译或原生 HAR/Pods 构建成功替代。
