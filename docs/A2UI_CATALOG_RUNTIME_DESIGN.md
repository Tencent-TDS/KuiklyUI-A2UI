# A2UI 1.0 Catalog 能力映射设计与迁移

## 现行设计：客户端只维护能力映射

2026-12-02 用户明确替代此前 JSON-only 客户端方案。客户端不加载或解析 Catalog 文档，不执行运行时 schema、属性或参数契约校验，不生成或打包 bundled schema。根 `catalogs/` 保留给服务端生成、离线物化和严格测试，不是客户端资源目录。本文后半段保存旧方案与真实验收历史，不作为现行实现要求；已批准 Golden 接受记录保持有效，不以此次架构迁移重置或自动接受基线。

### 身份与能力

客户端内部使用实例级 `capability/A2UICapabilityRegistry`。原生精确注册会自动映射其 catalog ID/成员名，无需逐个 View 重复注册；仅独立能力配置或测试需要时显式调用：

```kotlin
register(catalogId: String, components: Set<String>, functions: Set<String>)
```

该 API 只建立 `catalogId → 组件名/函数名集合`，没有新的 Catalog 契约类，不构造 schema，不读取文件，不生成 Catalog JSON。同一实例的 Adapter、StreamParser、DSLBridge 共享能力注册配置；surface reset 不应销毁宿主能力配置。核心 `getRendererCapabilities()` 无参数、无 `includeInline`；当前握手 metadata 导出 `1.0.supportedCatalogIds`，成员名保存在本地映射中，不携带 Catalog 文档或 `inlineCatalogs`。服务端选择与客户端能力相交的契约，不将未知 ID 自动替换为 basic。

- `catalogId` 是不透明身份，不是文件名或下载地址。
- 组件自身 `@catalogId` → surface 默认 `catalogId` → 失败；函数自身 `catalogId` → surface 默认 `catalogId` → 失败。显式 ID 无效不回退，不搜索任意同名实现。
- 普通函数不继承组件 `@catalogId`。`formatString` 插值沿用外层函数解析身份；`@index` 保持 catalogless 集合作用域语义。
- `createSurface.catalogId` 省略不产生隐式默认；默认 ID 在 surface 生命周期内固定。入站 `callRendererFunction.callFunction.catalogId` 使用显式身份。
- 成员名存在不等于本地实现存在，也不能自动启用 agent 路由。无本地 handler 的远端能力必须显式 `registerCatalogFunction`，执行描述为 `hasLocalImplementation = false`；仅名字集合不能替代本地或远端执行注册，不依赖客户端 schema-only 文档。

### 原生实现绑定

组件使用现有 `registerCatalogRenderView` 精确绑定 `(catalogId, componentName)`、creator 和可选 measurer。函数入口为：

```text
registerCatalogFunctionImplementation(catalogId, name, returnType, invokeMode = sync, handler)
```

两类原生精确注册均只需执行一次，自动建立能力映射，不要求逐 View 重复 `Registry.register`。函数不接受 schema、参数定义或 Catalog 文档；`returnType` 仅是本地 native 返回值解码元数据，不是 1.0 wire 字段，不做参数/返回值 JSON Schema 契约校验，也不用于权限提升。无 handler 的远端能力用 `registerCatalogFunction` 显式注册，`hasLocalImplementation = false`。多个 catalog 可显式复用实现，但同名不能导致跨 catalog 串用；creator/mapper/measurer、handler、桥接请求和缓存键都保持精确身份。

本地调用权限、可信用户激活与异步完成/错误处理属于执行安全策略，不从 Catalog JSON 加载。UI 绑定、check、action 与 agent 发起的 RPC 保持各自发起者边界，wire 字段不能伪造激活。失败 check 不默认通过，action 失败不继续副作用，RPC 响应关联原 `functionCallId`；协议已有消息流解析、动态表达式解析、树构建、循环/深度保护和生命周期清理继续保留。

### 严格契约校验移至服务端与离线测试

服务端生成及离线 harness 负责完整协议消息、Catalog 元 schema、组件属性、函数参数/返回类型、默认值、组合约束和引用闭包的严格合规。动态数据相关约束在生成与离线测试侧覆盖；客户端不保留轻量 KMP schema 求值器，不按 schema 应用默认值或执行父子白名单校验。

- `catalogs/kuikly_a2ui_catalog_v1_0.json`：基础契约与 Kuikly 扩展。
- `catalogs/custom_components_catalog_v1_0.json`：仅 `A2UIWeb`、`MyA2UIView`。
- `catalogs/custom_functions_catalog_v1_0.json`：七个自定义函数的离线契约。

文件结构、独立扩展 leaf、完整联合、空联合 `{"not": {}}`、禁止跨 catalog `$ref` 与离线元 schema 校验保持。服务端按基础默认加组件 `@catalogId`/函数 `catalogId` override 生成；仅函数扩展不能冒充含有 basic 组件或 `formatString` 的完整 catalog。

`python3 scripts/validate_v1_0_catalogs.py --materialize` 只物化根 `catalogs/` 的离线 JSON；`--check --self-test` 检查幂等产品并调用 harness 严格正负测试。不再生成 `commonMain/catalog/A2UIBundledCatalogs.kt`、`A2UIBundledCommonTypes` 或任何平台 `a2ui_catalogs` 资源。

### 迁移与验证边界

| 场景 | 当前要求 |
| --- | --- |
| 新 1.0 宿主 | 注册成员名能力与精确实现，不加载 Catalog JSON |
| 跨 catalog 同名组件/函数 | 精确绑定，不 name-only 回退 |
| components-only/functions-only | 用空集合分别独立注册 |
| 未知属性、非法参数或父子契约 | 服务端与离线严格拒绝；客户端不运行 schema 校验 |
| 未到达的合法子引用 | 保持流式等待；树循环与生命周期保护保留 |
| 本地权限/可信激活失败 | 客户端保持拒绝，不因删除 schema 放开 |
| Catalog 物化 | 根目录 JSON 幂等，无客户端 schema 产物 |
| 官方 0.9 API-built demo | 继续使用已登记的离线隔离 JSON fixture profile，不修改官方 archive |
| Golden | 保留已接受记录；真实行为差异先审查，不自动接受 |

当前决策是项目工程边界，不宣称官方协议要求所有 renderer 禁止 Catalog 文档。实现状态与构建/设备验证以本次实际命令结果为准，历史通过记录不能证明新能力映射版本完成跨端验收。

### 本次实际验证（2026-12-02）

以下为本次能力映射迁移的实际命令结果汇总，不替代设备端到端验证：

| 检查 | 结果 |
| --- | --- |
| Android | render、demo 与 Test、NativePage、KuiklyPage、Agent 四个 App 的 compile 通过 |
| iOS | Kotlin simulator compile、framework link 及 Swift 语法 parse 通过 |
| `validate_v1_0_catalogs.py --check --self-test` | 根目录离线 JSON 检查与 53 个严格正负用例通过 |
| Python 物化/正式迁移单测 | 13 项通过，覆盖只写根 `catalogs/` 和 check 不写盘 |
| harness 相关单测 | 27 项通过 |
| fixture / Golden corpus 一致性 | 436 条 fixture、420 条 Golden corpus 一致；不是快照基线已通过 |
| `sync-rules --check` | 通过，最小正负测试确认 check 不写文件或创建目录 |
| 核心最新单测 | 201 项中 200 项通过（含精确桥接注销新增覆盖），唯一失败为 Golden 基线比较 |

2026-12-02 验收时 Golden 无缺失或删除 ID，仅有 8 条快照漂移：4 条为 checks/login 状态（含正式 TextField 重复覆盖），4 条为正式自定义函数在数据到达前展示 handler 默认值。当时未接受或修改基线，不恢复运行时校验来迎合旧快照。

2026-12-03，用户明确要求“使用当前结果覆盖旧基线”。执行 `A2UI_USE_SOURCE=true node bin/ka2ui.mjs golden --accept` 重新采集并更新全部 420 条参考快照，实际只有上述 8 条发生变化，输入语料和 0.9 兼容锁均未改变。随后 `./gradlew :a2ui:testDebugUnitTest -Pa2ui.useSource=true --console=plain` 的 201 项全部通过（失败、错误、跳过均为 0），其中 Golden 5 项全部通过；`fixtures --check` 的 436 条和 `golden --check` 的 420 条一致性检查通过，临时采集文件已自动删除。

完整基线 diff 还包括表单错误提示隐藏、按钮 `touchEnable` 由 0 变 1，以及 `advanced-form-validator`/`login-form` 的 register/login action 从 null 变为可分派事件；不能只将这些变化描述为初始颜色/透明度变化。此次按用户决定接受当前行为，不表示表单校验语义、Agent 双向 RPC 或设备端问题已修复。历史批准和验收记录继续保留。

设备性能尚未测试。OHOS 能力注册/注销的 CName、NAPI 与 ArkTS 声明已接通；平台验证报告确认 render HAR 构建通过，但 Native HAP 使用旧生成 header/libshared 时因新增 ABI 缺失失败。默认 Gradle 配置未启用 OHOS 目标；专用配置的离线构建另被未缓存的 `2.0.21-KBA-010-gradle76.jar` 阻塞，仍需重建并更新真实 native 产物后复验 HAP，不声明全端通过。

Agent 双向 RPC 尚有已核实的集成缺口：`A2UICardHostView` 为同一 catalog/getGreeting 注册 `hasLocalImplementation=true`、无 typed handler，并安装独立的宿主 JSON RPC handler。当前出站逻辑拒绝 local descriptor；入站 typed 检测又可能把通用 invoker 当作该函数的实际实现，抢先执行而跳过宿主的绑定检查和延迟响应。仅将标志翻为 false 同样会被入站门禁拒绝。因此 Agent 编译通过不等于双向 RPC 可用；需要区分真实 native 实现、宿主 RPC handler 与远端执行能力，并补充同身份双向回归，不得以假 handler 或放宽权限绕过宿主边界。当前 201 项核心测试未覆盖此 Agent 集成场景。

## 历史方案与验收记录（已被现行设计替代）

以下所有三阶段运行时 schema、JSON-only 加载、bundled 文档、schema-only 注册及平台接线描述均属于替代前历史，不得据此恢复客户端契约层。Golden 审阅、用户确认和命令结果原样保留，后续时间点记录不覆盖已明确记录的接受结果。

## 历史范围与规范依据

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

三个阶段的主要代码均已落盘。2026-12-02 用户确认按最新结果统一建立基线后，Golden 验收与 Kotlin 全量单测已通过；这不等于完整 A2UI 1.0 认证，平台接线、设备验证与已记录的能力限制仍需独立处理。

- 注册与校验：新增 `catalog/` 契约模型、实例注册表、resolver、轻量 schema 校验与 bundled 文档；Adapter、Parser、DSLBridge 共用注册实例。1.0 首次版本协商与兼容开关的身份边界已修正。
- 组件：完整候选图在更新前预验证；精确 catalog 原生名称绑定；空父子白名单、增量父节点、root 和延迟引用纳入测试。内联 createSurface 在修改状态前预验证。
- 函数：精确本地 binding 与 schema-only 分离；基础 check 返回 ValidationResult；Action、binding、check、RPC 共享契约与调用权限；原生错误使用内部 `__a2uiFunctionError` 标记，转换为标准错误，不作为函数成功结果。错误 check 不放行。
- 契约文件：扩展组件文件只含两个组件，扩展函数文件只含七个函数；构建生成 `A2UIBundledCatalogs.kt`，其中同时定义 `A2UIBundledCommonTypes`。基础 catalog 默认注册，扩展能力由宿主显式注册。
- 三端：Android/iOS/OHOS 原生层新增实例契约注册、catalog-qualified 原生组件/函数绑定。示例宿主显式注册扩展文档，正式资产副本同步。原生 facade 存在不代表平台桥导出已贯通；iOS/OHOS 嵌入式组件绑定及显式 catalog RPC 仍有已核实缺口，见下文。
- 配套：harness 校验与服务端配置加载、能力交集选择同步更新；不把 Catalog ID 当成文件名白名单或下载地址。

### 验证结果

| 检查 | 实际结果 |
| --- | --- |
| `:a2ui:testDebugUnitTest` | 2026-12-02 按用户确认接受最新基线后实际执行：216 项全部通过，失败/错误/跳过均为 0；Golden 5 项及正式宿主 2 项全部通过 |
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

2026-12-02 已修复官方 `native-grid.json` 的离线上下文：harness `contracts/fixtures/catalogs/v0_9-native-grid.json` 是完整基础能力加 CustomGrid/CustomSlider 的隔离 JSON 测试契约；`scripts/lib/fixture-catalogs.mjs` 仅按已登记的官方 archive 路径选择，消息 ID 必须一致。未知字段、错误类型、非法子引用和未知组件均拒绝；任意 customComponents 元数据不能启用 profile；1.0 上下文不改变。新增五组正负回归通过，官方归档内容不变。

此前把该示例归因为自身缺陷是不正确的：它引用官方 0.9 basic ID，官方宿主实际注册 API-built 扩展 DemoCatalog。本项目仅在测试侧将该契约等价表达为 JSON，不向客户端增加 Builder。

fixture 扫描目前 436 个唯一用例，420 conformant、8 custom-catalog、8 expect-invalid，defect 为 0。标准 `ka2ui golden` 已重建 420 条输入，`golden --check` 通过。正式扩展由“扩展默认包含 basic”改为“基础默认加显式 override”的输入现已同步，`A2UIFormalGoldenHostTest` 两项均通过；解析冒烟、非空、确定性与分块一致性均通过。

剩余唯一 Kotlin 失败为基线比较，并非 native-grid 校验失败：

- **87 条语料缺少基线**：44 条 0.9、43 条 1.0，包含去编号后的示例 ID、scaffold 和 native-grid。缺少基线不等同于对应内容全是新增。
- **37 个旧基线 ID 不在当前语料**：36 个带编号的 0.9 examples，另一个为 1.0 `04_weather-current`；新语料使用不带编号的名称。没有删除锁记录或自动重命名基线。
- **兼容锁独立失败**：36 个原路径均有去编号后的对应文件，其中 33 个与锁记录逐字节相同，`task-card`、`workout-summary`、`stats-card` 三个 SHA-256 不同。缺失报错包含身份迁移和真实内容变化，不能笼统说文件消失，也不能仅去掉编号就当作锁已通过。
- **17 条共有语料快照漂移**：8 条正式自定义组件/函数默认 catalog 变为基础 ID；2 条数字文本输出从数值变为字符串；3 条 Column/Row 模板布局属性变化；1 条 List 模板头像由空 src 变为 URL；2 条 TextField checks 边框颜色变化；1 条 formatDate 在数据到达前首次输出由 `##### ` 变为空。这些仅是首处差异，不能代替完整末态审查或声明全部预期。

`A2UIGoldenTest` 已改为在同一次失败中汇总缺基线、旧 ID 缺失和所有共有快照漂移；精确 ID 集合及逐字比较要求未降低。完整差异保存在标准 Gradle XML/HTML 报告中。本轮没有调用 `golden --accept`，没有修改 `A2UIGoldenBaseline.kt`、兼容锁或官方 archive。

后续应先审阅旧例身份/三份内容变化，明确保留锁身份还是进行受审查的锁迁移；核对新增用例完整快照与 17 条漂移，包括日期后续刷新、checks 失败传播和原生布局。消除真实错误、确认预期变化后再使用标准接受流程。不能以自动接受基线或豁免兼容锁修复验收。

### Golden 审阅清单（2026-12-02 完整快照复核）

本节只列待确认事项，不代表已接受基线。本轮使用现有重放器重新采集全部 420 条实际快照，逐行比较完整结果，并从 Git 读取与兼容锁 SHA 完全匹配的旧输入；没有修改基线或归档。采集用临时测试已清理。

#### A. 用例身份迁移与新覆盖

- 87 个“缺少基线”中，37 个是改名后的旧例，真正新覆盖为 50 个，不能将 87 项全部称为新增。
- 36 个 0.9 examples 去掉编号。33 个输入字节完全相同；35 个重放输出与旧基线完全相同，唯一输出改变是 stats-card。task-card 与 workout-summary 输入说明变化而重放输出不变。
- 另一个改名是 1.0 `04_weather-current` → `weather-current`，完整输出相同。
- 真正新覆盖：8 个 0.9 scaffold（01_card、02_row、03_column、04_list、05_modal、06_choice-picker、07_multiple-choice-picker、08_text-field）；36 个其他 1.0 官方 examples；5 个 1.0 a2ui_v10_tests（01_pr1_core_flow、02_pr3_checks_and_action、03_pr6_rpc_function_calls、04_pr8_multi_catalog、05_pr9_small_fields）；1 个 0.9 native-grid。
- 36 个去编号的 0.9 example 名称：weather-current、location-map、food-recipe、task-card、news-digest、travel-itinerary、movie-card、alert-banner、calendar-agenda、fitness-dashboard、message-thread、grocery-checklist、workout-summary、booking-confirmation、delivery-status、reminder-chip、finance-expense-report、habit-tracker、music-player、study-flashcards、weather-weekly、transaction-receipt、stats-card、event-ticket、quick-actions、vehicle-status、iot-control-panel、stock-watchlist、faq-accordion、countdown-timer、system-status、note-taking、shopping-cart、restaurant-reservation、digital-business-card、contact-qr-code。
- 36 个新增 1.0 examples 为上述名称中除 weather-current 的 35 个，加 native-grid。新增并不证明目标平台布局、事件和远端函数端到端已验证；采集仅确认无解析错误、流结束且非空。
- 建议：保留改名关系，审查后迁移基线/兼容锁身份；不能删除锁条目或以 permissive 路径豁免。新用例先审查结果，再建立参考快照。

#### B. 三份历史归档的内容变化

旧输入均来自 `457082a` 的父提交，校验其 SHA 与锁记录完全一致。

| 用例 | 旧值 → 当前值 | 是否影响重放结果 | 建议 |
| --- | --- | --- | --- |
| task-card | description 中 event context 键名 `assignee` → `task_assignee`；实际消息无变化 | 否，完整快照相同 | 可单独确认说明文字修正，再更新锁 hash |
| workout-summary | description 中 `calories` → `workout_calories`，`intensity` → `workout_intensity`；实际消息无变化 | 否，完整快照相同 | 可单独确认说明文字修正，再更新锁 hash |
| stats-card | description 的 `period` → `stats_period`，updateDataModel 的 `stats.period` → `stats.stats_period`；组件绑定仍读取 `period` | **是，原有 `Period: 30 days` 文本变成空** | **暂不接受；先修正数据键/绑定不一致，不用新基线认可信息丢失** |

#### C. 17 个共有 ID 的完整变化

以下路径均相对正式资产根 `androidAppForKuiklyPage/src/main/assets`；首行 binding 例相对 v1_0 测试资产根。

| # | 用例 | 完整主要变化 | 建议 |
| --- | --- | --- | --- |
| 1 | binding/03_child_list_template/1_column_template | 删除生成行的 alignItems:center 和每个 item_title 的 alignSelf:stretch，父/子关系与文本内容不变 | 暂缓；需确认默认宽度与对齐的目标平台视觉效果 |
| 2 | a2ui_components/column/8_column_template_children | 与 #1 相同的模板布局变化，数据结果不变 | 暂缓；与 #1 一起确认 |
| 3 | a2ui_components/row/10_row_template_children | 模板项 alignItems:center 移除，card_emoji、card_label 的 alignSelf:stretch 移除，内容不变 | 暂缓；需核对图标/文字水平对齐 |
| 4 | a2ui_components/list/9_list_template_children | three scoped Image 首次 src 由空变为真实头像 URL；后续重复空 src 更新消失；副标题宽度属性变化 | 头像值修复可确认；布局部分单独暂缓 |
| 5 | a2ui_components/text/8_text_function_formatDate | data 到来前 `##### ` 改为空；**data 已含 publishedAt 后长/短日期文本仍都为空，没有输出 Dec 15, 2025 / 2025/12/15** | **不能接受；末态日期显示存在实际问题，旧基线也未保证日期成功** |
| 6 | a2ui_components/text/9_text_function_pluralize | 多一个初始空 text 更新；数字 87 → 字符串 `87`，最终 pluralize 文案不变 | 文本边界类型变化可确认；额外更新是消息流差异 |
| 7 | a2ui_components/text/10_text_function_math | 同 #6，数字 256 → 字符串 `256`，最终计算值不变 | 建议确认 |
| 8 | a2ui_components/textfield/6_textfield_email_checks_vs_legacy_regexp | data 尚未到达时由灰边框改红边框，并显示 email/regex 错误；空字符串 data 到来后恢复灰边框、错误隐藏 | 暂缓；需确认“数据未到先显示校验错误”的交互策略，不能仅说 fail-closed 正确 |
| 9 | a2ui_components/textfield/7_textfield_regex_checks_only | 与 #8 同类初始边框变化，后续空字符串判定仍恢复 | 与 #8 一起确认 |
| 10 | a2ui_custom_components/A2UIWeb/1_web_basic | 默认改为 basic、组件显式扩展 ID、native view 精确限定为 GoldenA2UIWeb（不再全局 A2UIWeb）；title 的 alignSelf 调整 | Catalog/绑定隔离可确认；布局另核对 |
| 11 | a2ui_custom_components/MyA2UIView/1_myview_basic | 同 #10，native view 为 GoldenMyA2UIView；提示文字改强调显式覆盖 | Catalog/提示文字可确认；布局另核对 |
| 12 | a2ui_custom_functions/01_string_return/1_custom_greeting | 默认 basic；不再 formatString 跨 catalog；初始空值，最终 Hello, Kuikly! 替代 `Hello, Kuikly! 👋` | 功能正确；需确认 demo 文案简化，绑定恢复已验证 |
| 13 | a2ui_custom_functions/01_string_return/2_custom_format_phone | 显式直接函数；最终 `138-0000-1234` 替代 `格式化手机号: 138-0000-1234` | 功能正确；需确认去前缀的 demo 展示 |
| 14 | a2ui_custom_functions/02_boolean_return/1_custom_is_vip | numeric 文案由 Boolean 改 ValidationResult；直接文本 `true` 替代整句；初始显示 check 错误、data 到来后隐藏 | 返回值正确；文案可确认，初始错误时机另核对 |
| 15 | a2ui_custom_functions/03_number_return/1_custom_calculate_discount | 最终字符串 `139.3` 替代 `折后价: ¥139.30`，initial caption 仍 `折后价: ¥`；不再通过跨 catalog 插值 | **需确认展示取舍，不应将丢失币种/两位小数默认当纯技术变化** |
| 16 | a2ui_custom_functions/04_void_action/1_custom_log_event | 默认 basic、函数显式扩展；无可信激活的 getActionForTag 预览由旧可执行表达式改为 functionCall:null；可信 getDispatchActionForTag 已实测返回完整 ID/args 并执行成功 | 权限行为可确认；未来 snapshot 可区分预览与真实点击，不以 null 判断点击失效 |
| 17 | a2ui_custom_functions/05_args_passing/1_custom_build_summary | 预数据空字符串，最终项目名/状态/数量完整正确；完整差异主要为基础默认 ID 和布局限定 | Catalog/结果可确认，布局另核对 |

#### D. 建议的确认边界

建议先确认：纯身份改名、task/workout 说明修正、Catalog 显式隔离、数字文本类型与头像绑定修复；demo 前缀/货币精度简化应由用户另确认。暂不接受：stats-card 信息丢失、formatDate 末态为空。布局和未到数据时校验错误需进一步核对。不要把“17 条共有漂移”理解为全部变化：stats-card 位于改名组，已另列实际回归。

上述为接受前审阅记录：当时临时采集 420 条结果成功，可信 Action 诊断成功，基线与兼容锁尚未更新。以下记录用户后续确认和最终结果。

### 用户确认最新结果并关闭 Golden 验收（2026-12-02）

用户明确表示用例有修改和新增、已大致检查渲染效果，要求统一按照最新结果建立基线。本次仅接受最新输入和行为，没有修改渲染实现，也没有额外修复上述审阅关注点；基线记录行为，不作为协议正确性或视觉完整性认证。

执行标准命令 `ka2ui golden --accept --refresh-compatibility-lock`：

- 重新实际重放全部 420 条 conformant 语料，精确检查采集 ID 集合、非空结果、流结束及采集期间语料未改变；更新 `A2UIGoldenBaseline.kt`。
- 用户批准的旧例改名与内容变化同步到 `v0_9-compatibility-lock.json`，覆盖 278 条当前 0.9 归档，其中 264 条 conformant 记录实际快照 hash；未减少档案覆盖。
- 新增 `--refresh-compatibility-lock` 只允许与 `--accept` 一起显式使用；普通接受仍按现有锁拒绝旧版身份、内容和快照漂移。采集失败不更新基线，写入失败恢复原基线与锁。
- 使用 `ka2ui fixtures` 更新清单到 436 条唯一 fixture（420 conformant、8 custom-catalog、8 expect-invalid），没有修改任何示例资产。

接受后实际验证：

| 检查 | 结果 |
| --- | --- |
| `ka2ui fixtures --check` | 436 条清单、归档和兼容锁一致，通过 |
| `ka2ui golden --check` | 420 条语料一致，通过 |
| harness Golden/fixture/隔离 Catalog 单测 | 19 项通过；后续漂移仍会被保护规则拒绝 |
| `:a2ui:testDebugUnitTest -Pa2ui.useSource=true` | 216 项全部通过，失败、错误、跳过均为 0 |
| `A2UIGoldenTest` | 5 项全部通过，含完整快照比较、确定性和分块一致性 |
| `A2UIFormalGoldenHostTest` | 2 项全部通过 |
| 采集临时文件 `A2UIGoldenDump.kt` | 标准流程已删除，不留在仓库 |

当前 Golden 与兼容锁没有剩余失败。此前的差异清单作为接受前历史记录保留；平台桥缺口、目标平台端到端验证和函数/布局审阅关注点不因基线通过而自动关闭。

### 官方 0.9 Native Grid 示例的 Catalog 来源

核查本地官方仓库 `a2ui` main 提交 `b4f91c26f`，并在线确认官方 `catalogs/basic/v0_9/examples/native-grid.json`。本地官方原件与 Android archive 拷贝逐字节一致。本结论针对该版本源码，不将当前 main 实现外推为全部历史 0.9 release。

1. 示例顶层 `customComponents: [CustomGrid, CustomSlider]` 是 demo/test 包装元数据，不是线上 A2UI envelope，也不是完整 catalog 定义。消息内默认 ID 为 `https://a2ui.org/specification/v0_9/catalogs/basic/catalog.json`。
2. Angular 的 `typescript/renderers/angular/a2ui_explorer/src/app/demo-catalog.ts` 将 BASIC_COMPONENTS、customSliderComponentDeclaration、customGridComponentDeclaration 合成一个 `AngularCatalog`，沿用该 0.9 basic ID；`demo.component.ts` 注入 DemoCatalog，renderer service 用它构造 MessageProcessor。Lit 的 `demo-catalog.ts` 与 `local-gallery.ts` 采用相同方式。
3. 自定义 entry 不只是原生 creator：CustomSlider 的 API 用 Zod 声明 label/value/min/max 动态属性，CustomGrid 声明 title/description/ChildList，并绑定真实组件实现。MessageProcessor 按消息 ID 选中已注册 DemoCatalog，PayloadValidator 对已知 entry 调用 schema.safeParse。它们不依赖“未知组件自动放行”才能渲染。demo 默认验证仍较宽松，不能据此宣称所有额外字段被严格拒绝。
4. 官方 `specification/scripts/validate.py` 有单独的 fixture 机制：读取顶层 customComponents，扩展当前 basic catalog 的 anyComponent，并允许声明的 custom 类型携带额外属性。该机制不导入 Angular/Lit 真实属性 schema，因此只能证明 fixture 级兼容，不能替代真实 custom 契约校验。
5. 修复前本地 harness 的 0.9 context 固定将 catalog.json 映射到未扩展官方 basic，未注入官方 DemoCatalog 的等价契约，复现得到四个组件成员错误：一个 CustomGrid、三个 CustomSlider。现已仅为已登记 archive 文件加载隔离 JSON profile，不动态采信 doc.customComponents；普通 basic 上下文不变。
6. 直接使用 contracts 内不完整的 pinned schema 根会缺少 0.9 server_to_client.json；harness wrapper 默认使用配置的外部官方源。本轮测试使用完整官方 0.9 schema。复现时应明确来源，不能将缺 schema 与缺组件契约混为一谈。

0.9 协议明确 catalogId 是标识符，不要求存在可下载 JSON 文件；合法来源可以是 API-built catalog、内联定义或预配置 JSON，双方仍须约定同一 ID 对应同一契约。官方 demo 只注册其扩展版 0.9 catalog，不能据此让生产客户端将未扩展 basic 与扩展版以相同 ID 同时注册。建议生产能力使用独立业务 ID；保留官方 archive 时，可在隔离的 fixture profile 中复现其 API-built 同 ID catalog，不能污染全局 basic。

后续修复优先采用明确的 0.9 demo fixture profile：从官方自定义 API 导出或等价维护真实 schema，连同 basic 构造自包含 DemoCatalog，并关联到已知示例来源。若复刻官方 customComponents 宽松验证模式，必须标为 fixture-only，不将不可信 metadata 直接变成客户端运行能力、不关闭正式 1.0 的成员/属性/身份校验。

**已被替代的历史决策**：本工程此前选择 JSON-only 客户端 Catalog 契约，从受审查的 JSON 文件加载、校验并注册，并生成 bundled Kotlin 文档。2026-12-02 用户已明确取消该客户端加载链路、schema 层与 bundled 文档，改为本文开头的能力名集合和精确实现映射；不得将本段旧决策恢复为现行要求。

官方历史 demo 仍通过隔离的离线测试 JSON 契约复现，不向客户端引入 Builder，也不采信任意 customComponents 元数据。现行规范源位于 harness 的 AGENTS.md、templates/rules/_common/00-constitution.md 和 a2ui-protocol.md，通过标准 `sync-rules` 下发，`sync-rules --check` 只读核对模板一致性。

### 历史能力边界（客户端 schema 层已被替代）

- 轻量 KMP validator 不是完整通用 Draft 2020-12 引擎。支持类型、常量、枚举、对象/数组约束、联合与条件、当前官方 common refs、有限格式/正则等；未知 keyword、递归 leaf、未支持的外部引用在加载时拒绝。以 `A2UICatalogSchemaCheck.kt` 为准确支持清单。
- schema-only binding/check 支持异步 Agent 结果关联与刷新；Action 的异步参数表达式当前明确拒绝并报告错误，而不是发出请求后吞掉点击。它不是异步 Action 参数续执行的完整实现。
- Catalog 的原生 `void|async` 没有跨端统一可靠完成回调，严格 1.0 执行拒绝该模式；旧版协议保留原兼容入口。要声明此能力必须补齐完成/错误回调与可信激活生命周期。
- 原生 `getRendererCapabilities` 的宿主 metadata 接入和协商应以 commonMain 已校验注册实例为准；Native 侧存储 JSON 本身不等于完整 schema 验证。
- Catalog 之外的全部 envelope、渲染输出 schema、可访问性及传输端到端认证不属于本轮已完成认证范围。iOS/OHOS 完整构建、线程和设备行为还需要目标平台验证。

### 2026-12-02 历史延迟报告与替代前源码复核

本节记录替代前某一时间点的源码与保存 XML，不代表当前能力映射版本，也不覆盖上文用户确认后 216 项通过的 Golden 接受记录。延迟消息中的接口建议不合并成现行协议；下面的旧 Catalog 平台缺口需在新能力接口下重新验证。

- 当时 `a2ui/build/test-results/testDebugUnitTest` 保存 28 个测试类、216 项测试，失败 2 项、错误 0 项；两项为当时的正式扩展 Golden 与语料基线检查。该次复核没有重新运行构建，原生代理的阶段证据与后续接受验证分开记录。
- 已确认 `A2UINativeMethod.kt` 定义注册 18/19、注销 20/21；`A2UIBridgeManager.kt` 四个 handlers 已存在，旧报告中“缺常量/handlers”已经过时。
- 已确认 `A2UIProtocolAdapter.kt` 实际使用 `values.evaluateRpcFunction`；RPC 顶层 void、参数与返回值校验已接入，旧报告中“仍需改 RPC 求值入口”已经过时。
- **iOS 平台桥缺失**：`a2ui/src/iosMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UICoreEntry.kt` 未提供 `A2UICatalogRegistryBridge` 的 `registerCatalogViewJson`/`unregisterCatalogViewJson`，也未提供 `A2UIRpcBridge.invokeWithCatalog`。现有普通 `invoke` 没有 catalog 参数。Swift 新 facade 和 selector 声明本身不能补齐 KMP 导出；缺新 selector 时显式 catalog 调用会失败，不会安全地自动降级。
- **OHOS 平台导出缺失**：已检查的 core/demo `ohosArm64Main` Entry、`A2UIRpcExports.kt` 及 KuiklyPage/NativePage/BothPages 的 `napi_init.cpp` 未提供新的 catalog-view 注册/注销和 `a2uiInvokeAgentFunctionWithCatalog` 导出。旧 RPC shim 仍为不带 catalog 的接口。ArkTS 查找新导出的调用侧已存在，缺导出时返回 false/null，不能据此声明嵌入式组件绑定或显式 catalog RPC 端到端完成。
- 因此三阶段应定性为“主要契约、运行时与原生层代码已实施，完整跨平台接线及 Golden 验收未完成”。后续必须补齐上述平台桥并执行真实链接/运行验证，再关闭完整验收；不能仅以 Android 编译或原生 HAR/Pods 构建成功替代。
