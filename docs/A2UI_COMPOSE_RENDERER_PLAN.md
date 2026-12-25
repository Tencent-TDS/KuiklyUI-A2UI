# A2UI 三入口并存与 Kuikly Compose renderer 实施方案

> 当前平台接入与依赖说明见 [Compose Page 指南](A2UI_INTEGRATION_COMPOSE_PAGE.md)，SDK 模块为 `a2ui-compose`，专用示例为 `androidAppForComposePage` / `iosAppForComposePage`。本文保留分批计划及历史勾选记录，不据现行导航自动关闭未验收项目。当前公开 `styles` 以[三类样式规范](A2UI_CATALOG_STYLES_SPEC.md)为准；旧批次的 flex 系列、alignSelf 和非容器 padding 配置已被迁移规则替代，内部 solver 的 basis/shrink 等算法保留不表示可以下发同名样式字段。严格键校验针对默认标准 registry Entry（含 opt-in Audio/Table/Chart），自定义 catalog 与显式 override 保留宿主合同和 validate。历史测试通过记录也不代替本轮回归。

## 1. 状态与范围

- 方案确认日期：2026-12-23。
- 目标：Kuikly Compose 页面、Kuikly DSL 页面、native 页面并存；共享协议语义，隔离渲染、宿主与 UI 状态。
- 只考虑 Kuikly Compose，不引入标准 Android Compose 接入方案。
- 本文是实施方案与进度记录，未勾选项目不代表已实现或已验收。
- 当前 native 和 DSL 入口共用 Kuikly DSL/Core 后端。Compose 页面已有的 `MakeKuiklyComposeNode + A2UISurfaceDSLView` 示例仍是桥接，不是纯 Compose renderer。

## 2. 架构决策

采用“三种接入方式、一个共享语义运行时、两种 A2UI 渲染后端”。

| 接入入口 | A2UI 后端 | 宿主及所有权 |
| --- | --- | --- |
| Kuikly Compose 页面 | 新增 Compose backend | 使用已有 `ComposeContainer/setContent`，不拥有业务 Pager |
| Kuikly DSL 页面 | 现有 Kuikly backend | 挂载已有 DSL Pager，只清理自己的子树 |
| native 页面 | 现有 Kuikly backend | 平台 `A2UISurfaceView` 及其内部 Pager，由 native 宿主负责释放 |

链路：消息输入与传输 → 共享语义运行时 → 后端投影与渲染 → 宿主展示。

纯 Compose 指 A2UI 直接输出 Kuikly Compose 子树，不表示脱离 Kuikly Core、平台 renderer 或 native 视图。禁止在新后端嵌入 `A2UISurfaceDSLView/A2UIDSLBridge`，禁止调用 `measureContentHeight()` 或消费 Flex frame。禁止逐 A2UI 节点创建 Pager、Scene、Recomposer；lazy layout 正常内部子组合不属于独立 A2UI 宿主。

协议不新增 wire 字段，不动态执行服务端 DSL。标准组件外观替换不改协议组件名；新增业务语义仍需服务端业务 catalog。

### 2.1 组件复用与提交决策（2026-12-23 确认）

- 保持纯 Kuikly Compose 与三入口依赖隔离，采用“一套组件规格/模型/算法，两套渲染适配”。不通过逐组件嵌入现有 DSL View/Flex 子树来交付 Compose renderer。
- 共用标准组件属性、主题、默认值与状态规则；Chart/Table 的数据模型和可抽取算法共用，View 布局与 Composable 布局分别实现。共享规格不包含 KR 字符串或 Compose 类型。
- 每个实施步骤验证后，自动在 `KuiklyUI-A2UI` 仓库本地 git commit，不 push、不跳过 hooks、不自动 amend，不修改 Git 配置。只提交该步骤代码、测试及记录，不纳入 `.codebuddy` 日志或无关工作。
- 当前基线已由用户提交（`d1275b1`），不重新提交或改写历史。存在已记录的 golden 失败时，必须确认无新增漂移并记录，不能更新基线掩盖问题；未实现步骤不标记完成。
- 只有需要产品/兼容决策、权限、凭据或无法自行解决的外部条件时请求确认。尚未发布的新 artifact、未经验证的平台和完整 catalog 能力不得宣称可用。

## 3. 模块与依赖

第一阶段不大规模拆库：

| 模块 | 职责 |
| --- | --- |
| `:a2ui` | 共享语义运行时及窄的公开门面；兼容旧 Adapter、Bridge 与 Kuikly backend |
| `:a2ui-compose`（待新增） | Composable 入口、controller、registry、节点 State、布局和 slot/overlay |
| 现有平台 renderer | native 宿主、平台通道、Kuikly render 适配 |
| `:demo` | 各类业务示例和新 Compose 页面，不作为 SDK 的传递依赖 |
| 无 UI 依赖的 fixture 源码/资源区域 | 同一 payload、操作序列和预期结果供三入口复用 |

依赖方向：`:a2ui-compose → :a2ui + Kuikly Compose`。`:a2ui`、native renderer 和纯 DSL 接入不得反向依赖 Compose 模块，也不增加 Compose compiler/runtime/UI 要求。共享运行时 API 不暴露 `@Composable`、Compose `State`、`Modifier`。

现有 `:a2ui` 的 Core、Chart 和协程依赖暂时保留，不承诺零 Core 依赖。将来确有发布或包体收益再独立拆 runtime artifact。

新增模块沿用现有 `A2uiDep/KuiklyDep`、版本后缀、source/artifact 模式及统一 Maven 渠道、仓库和发布规则，不新增 Compose 专属仓库。分别验证 Android/iOS/JS/Harmony 工具链与实际 artifact，不能由本地源码副本推导全端兼容。

## 4. 共用与隔离

| 能力 | 共用 | 独立 |
| --- | --- | --- |
| 消息流 | 解析、顺序、版本、校验、错误 | 业务 transport 与平台通道 |
| 数据绑定 | 模型、路径、作用域、求值和依赖 | View 更新与 Compose State 更新 |
| 组件图 | 定义合并、引用、模板身份、完整性 | 挂载、辅助节点和布局 |
| catalog | 名称、协议契约和语义检查 | 当前后端实际实现集合 |
| 自定义组件 | props、action、可写类型与路径 | DSL/native creator 与 Composable content |
| action/函数/RPC | 实时值、封包、权限、用户激活与请求生命周期 | 输出通道及平台能力执行 |
| 主题 | token、继承、patch、校验 | View 样式与 Compose 样式映射 |
| 状态 | 协议数据和必要语义状态 | 焦点、滚动、按压、动画和恢复策略 |
| 生命周期 | session 清理和迟到回调拒绝 | Pager/View/Composition 所有权 |
| demo | fixture 和业务结果 | 页面 UI、宿主和渲染断言 |

Chart/Table 等已有 DSL 扩展不能自动成为 Compose 组件。新后端必须实现或明确报告不支持，不静默回退到 DSL Surface。

## 5. 共享语义运行时

### 5.1 渐进式解耦

不能直接消费现有 `A2UIProtocolAdapter` 的 `A2UIMessage`：其中包含 KR viewName、Flex props、tag 和复合 View 展开。

1. 提取纯组件图构建/校验，注入 catalog 解析和实现查询；保留旧 Projection 薄适配层。
2. 提取模板实例身份与作用域，保留 index-based 语义。
3. 复用 Decoder、SurfaceModel、ValueEngine、ReactiveEngine、主题及 RPC；提取 action/writer 中的语义部分。
4. 在 `:a2ui` 内提供窄的 runtime/snapshot API，内部 `internal` 类型不直接跨 Gradle 模块暴露。
5. 旧 Adapter 逐步委托共享运行时，由 Kuikly backend 生成原渲染命令；Compose backend 消费语义节点。

交付目标是一个求值实现、一个模板作用域实现、一个 action/RPC 语义实现、两个 UI 后端，不能长期维护两套协议解释。

### 5.2 语义节点与提交

语义节点包含 surface/lifecycle generation、原 componentId、实例身份与代次、catalog/type、求值后 props、children/命名引用、作用域/index、交互句柄、校验和主题信息。

快照不可继续被后台修改。处理顺序：按协议顺序执行 → 校验/求值 → 生成语义变更 → 一次发布可观察更新，避免 Compose 看到半更新。保持原逐命令错误策略，不宣称整个 envelope 全量回滚。

数据更新、用户回写、异步求值完成、主题变更都走同一串行提交入口。结构/模板依赖与普通属性依赖分开处理，不能只使用普通组件 impact 集合。

## 6. Compose 接入与组件契约

建议 API（尚未实现）：`rememberA2UIComposeController`、`A2UIComposeSurface`、`A2UIComposeRegistry`、页面级 `A2UIComposeOverlayHost`。

- 页面在既有 `setContent` 内直接插入 A2UI Composable，不新建 Pager，不随消息重设整页 content。
- 消息送入 controller，不在 Composable 函数体中重复解析。
- controller 区分 Composable-owned 与 external-owned；列表离屏只解除 UI 挂载，不等同协议删除。
- registry 默认 session/controller 级，活跃期间固定，不按注册顺序隐式覆盖；标准 renderer override 应显式声明。
- 标准 `Text/Button/Image/Card` 可映射业务设计系统；保留标准属性、child、动作、禁用与可访问性契约。
- 自定义组件注册 catalog/name、默认 props、可写声明和 Composable content，不返回 Kuikly View，不创建组件级 Scene。

### 6.1 children/slot

第一版包括叶子、默认 children slot 容器和已声明的命名 slot。runtime 管身份/作用域，业务容器管布局。同一子树只挂一次。RowScope/ColumnScope 等能力通过明确布局契约传递，不能靠无作用域 lambda 自动获得。命名 slot 映射已有引用属性，不擅自扩 wire 协议。

### 6.2 布局与控件

直接映射 Kuikly Compose Row/Column/Box、Modifier、constraints 和滚动布局。页面控制根可用空间，renderer 解释布局语义，容器排列 children。

必须覆盖 Button child 引用、List 静态/模板 children 与视口、TextField 输入模式/label/校验/回写、Tabs 内容及选中态、Modal trigger/content 与 overlay、ChoicePicker 过滤选择、Image/媒体资源取消和平台能力。

普通卡片不默认增加纵向滚动；lazy List 需要有界视口；同方向嵌套滚动明确高度/非滚动策略。不能无限测完整 LazyColumn 来实现 wrap content。

capability 来自当前后端实际实现，不被旧全局 View 注册表增强。正式声明完整 Basic catalog 前必须覆盖其契约；不支持项明确错误，不静默 View fallback。

### 6.3 增量状态

每个语义实例有稳定节点 State：props、children、校验与交互。普通属性变化只更新受影响节点；结构变化更新父节点 children。不能每次根节点读取整个数据模型并重新全树求值。现有 `A2UIMessage.equals()` 不比较 props，不用它作为 Compose 去重状态。

key 使用 surface 生命周期、组件/模板实例身份及 generation。模板保持 index-based，不擅自使用 item.id；重排不承诺状态跟随业务项。

协议值归 runtime；Tabs/Modal 语义状态归实例状态仓库；短期动画归 remember；离屏恢复的滚动/展开态使用明确的 surface 状态仓库。跨父移动、删除重建、离屏恢复分别定义，不承诺 remember 全部保留。输入要维护光标、选区和输入法编辑状态。

### 6.4 交互、Local 与资源

业务获得语义实例句柄，不依赖整数 tag。action 读取最新数据，保留原 sourceComponentId；writer 校验实例代次、token、路径和类型，props 应用不回写。写回与随后 action 顺序明确，旧回调在删除/绑定变化后失效。

继承页面 Local、业务主题和生命周期，不重建宿主环境。显式属性优先于 token/组件默认值；保留全局默认、surface override、light/dark、null 删除 override 的现有语义。

overlay 在宿主 Compose 树内统一管理遮罩、焦点、关闭和层级；验证实际 API，不能默认任意 Popup/Dialog 均满足边界。

## 7. 三入口并存与兼容

- 区分 SDK instanceId、wire surfaceId、host pagerId 和 lifecycle generation；不能仅以 wire surfaceId 做跨宿主全局路由。
- 每个 session 独立拥有图、数据、绑定、RPC、异步结果、theme override 和资源。同 payload 三入口对照使用三个独立实例，不共享一个 mutable runtime。
- Compose registry 不污染旧全局注册表。旧应用级注册兼容，页面销毁不能注销其他页面仍在用的能力。
- 全局主题/color mode 保持应用级；surface override 局部。不要新增全局 current surface 或 renderer 开关。
- 调度由合法宿主入口提供，不把 Dispatchers.Main 等同 Kuikly Context Thread；回调显式携带 session/host，Pager context 用 try/finally 恢复。
- 保留 Android entry/delegate、iOS ObjC selector/framework 名称、Harmony route/event 和 Web mountA2UI 控制契约。
- iOS 维持单一宿主 Kotlin framework 组织方式，避免重复 Kotlin 符号。
- native 内部 Pager 与 DSL 外部 Pager 的所有权保持不变；现有 BridgeManager 不改造成 Compose 强制入口。
- 删除 session 时取消 RPC/异步结果、解绑主题监听、失效 action/writer、清理资源和 UI 状态；销毁一个不影响其余实例。

## 8. 完整 Compose demo

保留旧 Compose 桥接 demo 作对照；新增目录和以下专项页面：

| 建议页面 | 测试内容 |
| --- | --- |
| A2UIComposeComponentsPager | 标准控件、布局、对齐、边框、禁用、校验、可访问性 |
| A2UIComposeCardsPager | 20 类卡片、追加/删除、多卡、图片与高度变化 |
| A2UIComposeBindingPager | 路径/表达式、多读者、输入、选择控件、action |
| A2UIComposeCustomPager | 标准 override、叶子、折叠容器、默认/命名 slot、动画 |
| A2UIComposeListPager | 静态/模板、追加/替换/重排、离屏、横向/嵌套滚动 |
| A2UIComposeThemePager | 默认/override/clear、明暗、Local、Tabs/Modal |
| A2UIComposeProtocolPager | 分块流、finish、错误、函数、RPC、取消、过期结果 |
| A2UIComposeCoexistencePager | 多 session、重建、页面往返、DSL/native 对照 |

每页有加载、单步/自动更新、数据/结构更新、delete/reset/recreate、action/RPC/error 日志、身份/代次和必要重组观察信息。

fixture 一份来源：复用现有 A2UISurfaceDemoSample 20 类卡片及正式 assets/同步机制，抽出 payload、操作序列和预期结果；不复制三份 JSON，不让 native app 依赖 Compose demo。正式样例标记 catalog/平台要求，不支持项不能以未崩溃冒充通过。

## 9. 验收

1. 共享 runtime：图校验、数据/表达式、作用域、身份、action、writer、主题、函数/RPC、顺序与取消，不依赖 UI。
2. Compose：直渲染路径、节点保持、slot、输入/焦点/滚动、overlay、dispose，无 DSL Surface/逐节点 Scene。
3. Kuikly：旧 Applier/golden、布局、扩展 View、DSL/native 宿主生命周期、平台 ABI。
4. 三入口：同 fixture 的数据/求值/action/RPC/error 一致；归一化动态字段，不要求像素相等。
5. 并存：页面切换、交错更新、销毁一个、迟到结果、全局注册/主题/Pager context；扩展现有 BothPages 宿主。
6. 依赖：native-only/DSL-only 不引入 Compose；source/artifact 与平台发布配置验证。
7. 性能：首卡、更新延迟、重组/测量、滚动、动态高度、内存/资源释放，对比同设备同 payload，不预设零闪动或只测一次。

## 10. 分阶段实施清单

### 阶段 1：基线与边界

- [x] 保存旧 DSL/native 关键行为验证结果及现有失败项。
- [x] 建立无 Compose 依赖和三入口兼容边界守卫。
- [x] 固化 fixture 来源、公共入口与宿主所有权，不修改 golden 接受差异。

### 阶段 2：共享语义运行时

- [x] 提取无 renderer 依赖的组件图构建器与纯测试；旧 Projection 保留薄适配。
- [x] 提取模板实例/作用域和后端实现查询；实例代次与模板物化状态由共享 session 管理，tag/复合控件/延迟挂载命令仍属于旧后端。
- [x] 提供窄的 runtime/snapshot API，统一求值/action/writer/主题/RPC，以及逐操作事务、validation 计算与生命周期；完整布局/平台语义不在本项验收范围。
- [x] 旧 Adapter 委托共享 session，DSL/native 关键自动回归通过；保持旧命令顺序、错误策略及宿主数据重入。既有 golden/外部守卫已由第十批分类修复并关闭，真实设备验收仍独立未完成。

### 阶段 3：Compose backend

- [x] 新增可选 :a2ui-compose、source/artifact 配置和依赖入口（Android/iOS targets 与 OHOS 脚本；artifact 尚未发布，OHOS 未构建验收）。
- [x] controller/Composable root、基础布局与控件、节点级 State（首批 11 类；非完整 Basic，UI 真机验收待完成）。
- [x] registry、标准 override、自定义组件、slot、action/writer 闭环（默认 children、ChildAt 和按原 componentId 的 Slot；作用域布局和更多容器契约后续扩展）。

### 阶段 4：完整组件与 demo

- [x] 标准组件支持范围内的 variant、主题/字体、共享 Markdown、无障碍 label/description/live/hidden 与属性预提交校验（第十一批）；不是完整 Basic/扩展样式全部实现。
- [x] 有界顶层 `weight`、协议顶层对齐/分布、尺寸区间、合法负 margin、overflow 裁剪、List 轴/模式隔离、slot 单挂载及 Tabs/Modal 布局域（第十一批）；无界同轴列表自然展开，不创建无限滚动视口。当前公开样式遵循[三类样式规范](A2UI_CATALOG_STYLES_SPEC.md)，不接受 flex 系列、alignSelf 或非容器 padding；内部求解器参数不因此成为公开字段。
- [x] 现有 8 个专项 demo、原 20 类同源卡片真实属性更新/handle/重建断言，以及 Chart 七类几何/空重填/action、Table 四类表头契约和 DateTime 三模式（第十一批）；不新增页面或复制原始语料。
- [x] SVG path 纯解析/Canvas 与事务内校验，以及 Compose Dialog 日历/时间选择；不是 SVG XML 或平台原生 picker，新增自动验证与能力边界见第十二批。
- [ ] 完整 Basic catalog：纯 Compose Video/Audio 全平台后端、native 日期弹层及剩余复杂 layout/style/文本契约和图片底层取消；当前明确不支持或诊断，不用 DSL/native 回退和占位假装实现。
- [ ] 模板/List/输入/Tabs/Modal/Markdown/字体/无障碍及 Chart/Table 的真实设备布局、视觉、焦点/IME、横向/嵌套滚动和网络资源验收；函数/RPC 的真实宿主传输接入仍独立验收。

### 阶段 5：三入口并存验收

- [ ] session/全局状态/上下文/资源隔离及 BothPages 场景。
- [ ] ABI、依赖隔离、旧回归和性能对比。

### 阶段 6：发布与灰度

- [ ] source/artifact、Maven 渠道、平台工具链与产物验证。
- [ ] 接入指南、demo 导航、能力清单和业务逐页迁移。

## 11. 实施记录

### 2026-12-23：首批实施

- 实施前工作树干净。
- 已发现可用 JDK 17，使用仓库 Gradle wrapper 验证旧入口关键回归。
- 修改前 Adapter 架构守卫 8 项通过；Applier 架构守卫 6 项中 3 项已有失败（门面状态/算法、choiceChipRegistered 所有权、属性阶段顺序），不通过修改测试或无关重构掩盖。
- 修改前 `:a2ui:testDebugUnitTest` 指定 CatalogIdentity、Architecture、ApplierReplay 测试构建成功；日志位于 `.codebuddy/a2ui-compose-baseline.log`。
- 新增 `scripts/a2ui-runtime-boundaries.test.mjs`，7 项通过：构建变体无强制 Compose/demo、共享源码无 Compose 类型、native-only 依赖、宿主入口/所有权、DSL 卸载顺序、共享图依赖方向、iOS selector 源码契约。源码守卫不等同完整 ABI 或传递依赖图验收。
- 新增 `runtime/A2UIComponentGraph.kt`：纯组件图构建器通过 catalog resolver 和 implementation predicate 注入策略，旧 Projection 保留同签名/默认参数薄适配，模板复用同一 children 引用解析。图类型仍 internal，公共 runtime API 留待下一步。
- 新增 `A2UIComponentGraphTest`，14 项通过：定义合并/重复 ID、children/模板/Tabs、悬空引用、多父、root/非 root 环、Modal trigger、exact catalog、求值顺序与独立实例。旧 CatalogIdentity/Architecture/ApplierReplay 指定回归通过，Android native renderer 编译成功。
- 原 Adapter 架构守卫 8 项仍通过。IDE 没有新增错误，Structure 未修改的控件展开区域仍有既有警告。
- 全量 `:a2ui:testDebugUnitTest`：469 项，468 通过，1 项 `A2UIGoldenTest.corpus_matchesBaseline` 失败，包含 2 条缺少归档基线和 249 条快照漂移。为排除本轮影响，临时恢复原构图算法执行同一全量测试，golden 错误消息及全部实际快照/语料输出逐字一致；随后已恢复共享构建器调用。未修改 golden、跳过测试或接受新基线。
- 全量问题仍未解决，不能宣称全量 SDK 验收通过。原算法与提取后的报告分别保存于 `.codebuddy/a2ui-compose-golden-original-graph.xml` 和 `.codebuddy/a2ui-compose-golden-after.xml`；回归日志位于 `.codebuddy/a2ui-compose-regression.log`，最终关键验证日志位于 `.codebuddy/a2ui-compose-final-validation.log`。
- 本轮未新增 `:a2ui-compose` 或完整 demo，未修改平台公开入口、依赖配置和宿主生命周期，未执行真机/跨平台并存验收。

### 2026-12-23：第二批实施（模板语义与后端能力）

- 新增 `runtime/A2UITemplateSemantics.kt`：共用 instanceId/originalId、root/child/item scope、最内层索引、inline ChildList、索引级复用条件及有序模板输入采集。
- 新增 `runtime/A2UIDataPointer.kt`，旧 `A2UIDataPath` 委托共享 normalize/resolve/segments；数据树 read/write 仍在旧模型侧。路径转义、点号字面量、原始模板作用域拼接及 index-based 行为保持不变。
- 旧 Templates 的根/嵌套展开、Tabs/Modal 子节点、输入快照和 originalId 委托共享规则，移除重复算法。tag、materialization、pending parent、generation 和展开后的 View 命令未迁入 runtime。
- 新增 `A2UIKuiklyComponentCapabilities` 兼容策略和 `A2UIStandardCatalog` 名称集合。旧 Projection 经 capability 门面检查实现；默认无参/bundled registry 保留 DSL/native 全局注册发现行为。
- 新增公开 `A2UICapabilityRegistry.forRenderer(components)` 与 `hasComponentImplementation`：独立后端使用拷贝后的精确组件快照，不自动借用标准/View 实现或全局组件/函数 catalog。函数实现仍可按显式 catalog 复用，业务通过 register/registerFunction 明确加入函数能力。部分 Basic 只允许局部验证，不发布完整 Basic catalog；完整业务 catalog 仍由业务契约保证，factory 不加载 schema 或实际 Composable。
- 全量验证曾发现旧测试注册的 `test:projection` 全局函数污染独立实例，已修复生产策略并增加直接回归；未通过放宽断言或清空其他测试的全局状态解决。
- 新增 20 项纯规则/能力测试（Template 9、Pointer 3、Capability 8），旧模板测试增加 2 项非对象索引空洞/删除和重排回归，共新增 22 项。上述测试及 Catalog/Extension/Function/Architecture/ApplierReplay 关键回归通过；Android native renderer 编译通过。
- 全量测试 491 项，490 通过，仅剩既有 `A2UIGoldenTest.corpus_matchesBaseline`。错误文本与全部实际快照/语料输出和首批报告逐字一致，未更新 golden；日志 `.codebuddy/a2ui-compose-template-regression.log`。关键测试/Android renderer 日志 `.codebuddy/a2ui-compose-template-final-validation.log`。
- 新增共享模板/Pointer/能力委托守卫，项目边界守卫现为 8 项通过；外部 Adapter 守卫 8 项通过；无新增 IDE 错误，diff 空白检查通过。
- 未增加 Gradle 模块/依赖，未改变平台入口或宿主所有权，未实施完整 runtime 门面、Compose renderer 或 demo。

### 2026-12-23：第三批实施（语义运行时初版闭环）

- 新增公开 `A2UISemanticRuntime`、`A2UISemanticSnapshot`、`A2UISemanticNode` 与不透明 handle。运行时强制 `forRenderer` 能力，直接组合现有 Decoder/SurfaceModel/ValueEngine/ReactiveEngine/RpcAdapter，语义输出不含 View/Compose 类型或 KR/Flex 命令。
- 新增 `A2UISemanticTree`：从共享图输出普通/模板子树，复用 index-based 身份与作用域；缺失模板定义暂不展开；生成 ID 冲突明确拒绝；Tabs/Modal 保留 wire 引用，不提前展开辅助 View。item 和输入深拷贝防止原位数据写入掩盖身份变化。
- 新增语义属性层，递归绑定/表达式、可访问性、checks 求值；action 保持原描述，交互时重新求当前数据和实例作用域。普通节点 props 更新保持 handle，模板 wire 改变按既有索引语义续代；binding 编辑保留身份。
- 支持 create/updateComponents/updateDataModel/delete/reset/close、主题 patch/clear、数据回写、action、函数动作和双向 RPC。数据/snapshot 深拷贝；一次实际发布计算完整 changed/removed 集合；writer 类型/path/token 与跨实例 handle 严格验证，并拒绝同值自回写。
- 提取 `A2UIActionDispatcher` 和泛型 `A2UIPropertyWriterBindings`，旧 InteractionController/CustomPropertyBindings 委托同一封包、token、类型与 JSON 等值规则，保持旧时钟调用时序。Decoder 的业务组件校验增加可注入判定，默认兼容旧注册表，新入口使用独立 capability。
- 异步 agent 结果先经 dispatch 返回宿主上下文，再更新共享求值器；surface 生命周期代次拒绝同名重建后的旧完成回调。主题监听随 close 清理；runtime 不自行创建线程/Scene/Pager，调用方必须提供合法串行调度入口，默认直接执行仅适合已经在同一上下文的调用。
- 新增 23 项 `A2UISemanticRuntimeTest`：真实协议/props/增量、数据/图失败、输入深拷贝、模板/嵌套/索引空洞、实例续代与回写、校验/动作实时值、theme/lifecycle、函数权限/RPC/异步、原子发布、输入变化、多 slot 引用、身份冲突和禁止 legacy capability。新增项目守卫，现为 9 项通过；外部 Adapter 守卫 8 项通过。
- 全量测试 514 项，513 通过，仅剩原 golden 失败；第三批先前最终报告与首批 golden 错误及全部实际快照逐字一致，未修改基线。最终日志 `.codebuddy/a2ui-semantic-runtime-regression.log`。指定 runtime/旧 action/property/template/catalog/architecture/replay 回归、Android native renderer 与 JS 编译通过，日志 `.codebuddy/a2ui-semantic-runtime-final.log`；最终 tiny 隔离前置条件改动通过后续全量 Android 测试。
- 已知边界：当前发布的是 v1.0 初版语义闭环，不宣称 v0.8/v0.9 legacy 实例/布局语义一致；未完整收敛旧 Adapter 的模型事务、properties/validation 与模板物化状态到新门面。失败恢复和函数外部副作用不是全 envelope 回滚，需要继续做逐命令失败策略与数据依赖压力验收。UI 层的 Tabs/Modal 状态、布局/滚动、平台能力、create 内主题字段、可访问性细节和所有 catalog 属性映射尚待后端实现/验收。
- 未新增 `:a2ui-compose`、完整 demo 或改动平台入口/Gradle 依赖，未进行真机并存。新门面是下一步 Compose 接入基础，不代替最终三入口一致性验收。

### 2026-12-23：组件规格基础步骤

- 新增 `A2UIComponentSpecs`，两套适配共享样式白名单、文本 variant/theme 默认值和 enabled 规则；结构化渐变/阴影/transform 保留模型，不在规格层生成 KR 字符串。旧 Mapper 已委托，未改变其后端转换。
- runtime 先构建并校验候选依赖图，再提交 writer/current 状态，避免无效路径清空有效绑定。语义 runtime 与 UI 适配共用 enabled 规则。
- 新增 3 项规格对照测试；规格/runtime/style/action 指定回归与 Android native renderer 编译通过，日志 `.codebuddy/a2ui-compose-specs.log`。
- Chart/Table 模型和算法提取、全量样式映射仍未完成。本步骤只提交共享规格基础，不把整个阶段标记完成。

### 2026-12-23：Compose 可选模块步骤

- 新增 `:a2ui-compose`、`A2uiDep.a2uiCompose` 和默认/显式 2.1.21/OHOS settings 接线。API 依赖共享 A2UI 与 Kuikly Compose，DSL/native 模块不反向依赖。
- 2.1.21 脚本提供 Android/iOS 库目标；OHOS 只提供库目标，不额外生成宿主 libshared，不关闭 compiler compatibility 校验。未新增 Web Compose 支持。
- 继承统一 group/version/Maven 仓库及发布校验。模块配置、POM 生成和旧 Android renderer 编译成功，日志 `.codebuddy/a2ui-compose-module.log`；本步骤尚无 renderer 源码，不能把 NO-SOURCE 编译视为功能验证。artifact 尚未发布，OHOS 工具链未验收。

### 2026-12-23：Compose 直渲染与组件注册步骤

- 新增 `A2UIComposeController`、`A2UIComposeSurface` 和 composition-owned remember 入口。按节点保存 MutableState，Snapshot 原子提交、独立 themeRevision、handle key 与解绑清理；不重新 setContent，不创建 DSL Surface 或逐节点 Scene。调用者负责合法 Kuikly context，外部拥有的 controller 可跨 lazy 离屏保留。
- 新增不可变 registry、显式 standard override、自定义 Composable scope、Children/ChildAt/Slot 和 action/writer；registry 构建后固定，能力按精确集合提供。业务可直接调用现有 Kuikly Compose 组件并挂接 A2UI children，非 DSL creator。
- 首批 Text/Row/Column/Card/Button/Divider/Image/TextField/CheckBox/Slider/List 共 11 类实现，使用共享规格与现有 A2UI theme token。图片使用发布版 Kuikly Compose painter；输入保留编辑态，checks 失败仍可纠错；List 有界时 lazy，无界时非滚动排列。完整 Basic 不发布，未实现组件明确拒绝，无 DSL 回退。
- 新增 controller/registry 5 项测试，Android 单测通过，Android 和 iOS simulator arm64 renderer 编译通过；日志 `.codebuddy/a2ui-compose-renderer-tests.log`。项目守卫 10 项通过，无新增 IDE 错误。
- 已知未完成：Markdown/字体族解析/完整样式及尺寸语义、横向 List/嵌套滚动、Button variant、输入模式、Icon/Video/Audio/ChoicePicker/DateTimeInput/Tabs/Modal、Chart/Table、overlay 状态和所有组件视觉一致性。首批实现只覆盖基础属性，不代表接受的 styles 全部已映射或 Basic 完整可用。
- 未真机运行，不把 controller 单测或 Native 编译当成 UI/交互验收；后续 demo 将提供可操作复现页面，独立后端仍与旧 DSL/native 共存。

### 2026-12-23：Compose 演示入口步骤

- 新增 8 个 `@Page` 路由及共用 `A2UIComposeDemoPage`，保留已有桥接 demo；Android 首页和 Compose Activity 白名单导航已接通。平台 JS 资源/KSP 页面注册和 Android/iOS simulator arm64 demo 编译通过。
- 控制台有单步/自动更新、删除/重建、主题 patch/clear、动作/错误日志和实例指标。自定义页面展示纯 Composable 折叠容器与标准 override；列表有界 lazy 视口；协议页面使用显式 catalog/allowedCallers 的合法 Mock RPC；多实例页两个同名 surface 独立 controller 并存。
- host callback 使用发布版 Core timer 回到 pager context；pageWillDestroy 取消 timer 和关闭自己的 controller。外层业务 LazyColumn 持有 controller，离屏不等同协议删除。
- 新增无 UI fixtures 和 3 项 demo 测试，覆盖全部 8 路由的创建/更新/重建、真实模板 scope、业务 children 与 Mock RPC/错误。日志 `.codebuddy/a2ui-compose-demo-tests.log`；Compose 模块 5 项单测此前已通过。
- 最终共享 SDK 全量测试 517 项，516 通过，仅剩既有 golden；错误与全部实际快照同首批逐字一致，未更新基线。日志 `.codebuddy/a2ui-compose-full-regression.log`。项目守卫 10 项和外部 Adapter 守卫 8 项通过。
- demo 是 8 类初版入口，不是完整阶段 4 验收：当前 Cards 仅 4 个基础示例，尚未接通原 20 类 assets/Chart/Table；图片/完整标准控件矩阵、流 parser/finish、真实网络 RPC、重排/焦点/多方向滚动、overlay、自动 UI 断言、DSL/native 同应用并存和视觉对比仍待实现。未在设备运行。
- 每一步分别本地 commit，未 push；本步骤只提交 demo 接线/fixtures/测试和记录，不修改 native-only 依赖。

### 2026-12-23：表格共享模型与纯 Compose 适配步骤

- 现有 `A2UITableColumn/Data/Options` 已是无 View 的模型与算法，改为公开共享；旧 Table View 不变，Compose 直接使用同一列/行解析、列宽分配、内容高度、对齐、主题与 options 校验，没有复制算法。
- 新增 `tableComponent()` 和纯 Compose Table 适配，保持 Kuikly catalog 身份。表头与表体共用一个横向 LazyRow，体内纵向 LazyColumn；支持固定/滚动表头、条纹、边框、空状态、行点击和 theme。发布版 2.30.0 没有 horizontalScroll 实现，因此采用其真实公开 LazyRow，不借用 DSL Scroller。
- 多卡页加入绑定表格和自动行更新。新增 controller 模型/列宽/增量测试，Compose 6 项单测、demo 3 项测试与 Android/iOS 编译通过，旧 Android renderer 编译通过，日志 `.codebuddy/a2ui-compose-table.log`。项目守卫 10 项通过。
- 非完整表格视觉验收：横向超宽、双向滚动手势、动态列宽/离屏状态、点击与旧实现截图仍需真机验证。Chart 尚未实现。createSurface.theme 明确被现有 decoder 拒绝，继续使用宿主主题 API，不擅自变更协议。

### 2026-12-23：失败恢复一致性步骤

- 核验当前 decoder 实际只接受 v1.0 单命令 envelope，并明确拒绝 createSurface.theme。没有为实现/测试引入 legacy 多命令或 wire theme 新能力。
- runtime 恢复除模型/图外也恢复 current、instances、ReactiveEngine 和 revision；失败 create 使旧生命周期失效并取消异步/RPC。候选依赖校验和 writer 提交规则继续保护有效 token，外部函数副作用仍不宣称可回滚。
- 新增 3 项回归：多 wire 命令被完整拒绝、无效属性路径后旧writer/绑定继续有效、create主题拒绝但宿主主题正常。runtime/旧action/property及Compose6项单测通过，日志 `.codebuddy/a2ui-command-recovery.log`。
- 最终共享 SDK 520 项，519通过，唯一既有 golden 失败与全部实际快照同首批逐字一致；日志 `.codebuddy/a2ui-compose-final-full.log`。项目守卫10项通过，未改golden或协议断言。

### 2026-12-23：阶段 4 组件、流与同源示例增量

- 新增渲染无关 `A2UIEnvelopeStream`，有限缓冲、任意分块、转义和截断报错；controller 的 `finishStream()` 只结束输入段，保留绑定和实例，reset/close 分别清理解析及生命周期。共享流 3 项、controller 流回归通过。
- Row/Column 支持作用域 weight、对齐/分布、gap；List 支持有界横/纵 lazy 与无界非滚动退化；样式增加 margin、zIndex、线性渐变及文本对齐/截断。未声称所有共享 styles 已映射。
- Chart 提取公共中立 DTO、唯一数据/options/animation parser；旧 KuiklyChart 类型适配委托该模型，Compose 不通过 api 暴露 KuiklyChart。新增独立几何场景/命中算法与纯 Canvas，支持 pie/doughnut/line/area/bar/scatter/radar、主题、legend、动画及 action。几何仍是 Compose 适配使用，旧 KuiklyChart 内部布局不被替换，不能宣称两后端像素/曲线一致。共享模型 5 项、几何 22 项通过。
- 标准集增加 Icon、ChoicePicker、DateTimeInput、Tabs、Modal；选择切换和日期归一化/范围校验委托共享规则，旧 interaction/DateTimeInput 同步接线。Modal 使用真实 Compose Dialog，controller 局部激活观察按 handle/作用域/组件 ID 隔离，支持内/外 trigger、无 wire action、unsubscribe/reset/删除和禁用/校验。
- 能力限制：Video/AudioPlayer 无发布版纯 Compose player API，不注册、不回退；Icon.svgPath 无 SVG parser，只显示明确不支持诊断，不视为实现；DateTimeInput 是 ISO 输入/提交，不是原生 picker。完整字体/Markdown/样式/焦点及平台视觉仍待验收。
- Cards 接通原 20 类同源 `sampleCardEnvelopes`，另加入表格及七类 Chart 绑定/增量示例。Compose 共 19 项（含阶段 5 兼容 3 项）、demo 全部 8 项（Compose fixture 5 项）通过；日志 `.codebuddy/a2ui-phase4-components-final.log`。Android/iOS simulator arm64 编译、旧 Android renderer、KuiklyPage/native-only APK 构建通过，平台/宿主日志见 `.codebuddy/a2ui-phase4-platforms.log`、`.codebuddy/a2ui-phase5-host-builds.log`。
- 最终共享 SDK 550 项，549 通过，仅既有 golden 失败，failure message 和 system-out/system-err 同首批报告逐字一致；未改基线，日志 `.codebuddy/a2ui-phase456-full-final.log`。架构守卫 10 项通过。阶段 4 已实现上述增量，不标记完整 UI/媒体矩阵验收通过。

### 2026-12-23：阶段 5 三入口并存自动验证增量

- 新增 `A2UIThreeEntryCompatibilityTest` 3 项通过：Compose controller 与两个独立旧 Adapter（分别代表 DSL/native 后端）同 fixture 数据/动作一致（剔除 timestamp）、同名 surface 修改/删除不串扰、300 次更新保持 State/handle 且删除释放。该测试不运行 DSL/native UI 宿主，不等同三个平台同屏/真机验收。
- Android BothPages 首页保留 DSL/native 两入口，新增 `ComposePageCardActivity`，通过现有 `KuiklyBaseView.onAttach(A2UIComposeCoexistence)` 承载纯 Kuikly Compose；没有添加 Android Compose plugin、重复 renderer 或修改 native-only 依赖。Activity 销毁阻止迟到 attach 并 detach 自己的 renderView，demo 取消自己 timer/controller。
- BothPages APK、最新 renderer/demo iOS simulator arm64 编译通过，日志 `.codebuddy/a2ui-phase5-both.log`；KuiklyPage 和 native-only APK 已通过。native-only `debugRuntimeClasspath` 无 Compose/demo 依赖，日志 `.codebuddy/a2ui-phase5-native-dependencies.log`；配置阶段加载可选项目不等于该 App 依赖它。
- 增加 BothPages 导航/资源与共享 Chart/控件算法守卫，12 项通过，日志 `.codebuddy/a2ui-phase5-boundaries.log`。iOS selector 源码守卫不等同完整二进制 ABI 比对。
- 当前 adb 无设备、emulator 无 AVD、iOS 无 booted simulator；未进行真实页面往返、输入法/焦点/滚动、截图/重组/帧耗时/内存性能对照。既有 golden 与外部 Applier 守卫偏差仍未关闭，不修改基线或测试隐藏失败。阶段 5 自动验证增量可用，完整并存验收保持未完成。

### 2026-12-23：阶段 6 发布配置与接入文档增量

- `publish_common.sh` 的独立模块白名单及 `all` 增加 `a2ui-compose`。保留既有 OHOS 入口中的 Android AAR（settings 和对应构建脚本实际存在），不擅自移除兼容行为。Python 发布脚本回归 18 项通过，含两渠道/两工具链 Compose 单独选择、参数与恢复机制；日志 `.codebuddy/a2ui-phase6-publish-tests.log`。
- `MavenChannelTest` 将 Compose 根及 Android/iOS 模块纳入临时仓库 exact-group 隔离验证，覆盖源码依赖与两渠道坐标，41 项通过。唯一 `MavenConfig.getRepoUrl` 与远程缺凭据失败规则保持，不新增 Chart/Web/本地兜底地址。
- open/2.1.21 的 Compose 根/Android/iOS simulator arm64 POM 生成成功；平台 POM 依赖同渠道 A2UI/Kuikly Compose，对应源码和 artifact 使用同一坐标。三个模块指定根/Android/iOS simulator 本地 publication 已实际发布到 `.codebuddy/maven-phase456`，未写系统 Maven 仓库，未远程发布；日志 `.codebuddy/a2ui-phase6-pom.log`、`.codebuddy/a2ui-phase6-local-all.log`。
- 独立临时 Android 工程从根 artifact 消费，实际编译 `A2UIComposeSurface`、controller、standard/table/chart registry 并生成 AAR，通过。首次缺少 AndroidX 属性按真实错误修正，生产仓库隔离未变；日志 `.codebuddy/a2ui-phase6-artifact-consumer.log`。临时消费源码已清理，验证产物/日志保留。
- 新增 `docs/A2UI_COMPOSE_INTEGRATION.md`：三入口选择、真实 Composition 接入、流与生命周期、主题、自定义/override/slot/writer、支持矩阵、demo、源码/artifact、发布前提及验收边界。iOS 继续单一宿主 Kotlin framework，没有新添重复 framework。
- OHOS/internal 的实际特殊工具链/产物和远程仓库上传、iOS 完整 framework 链接、真机/灰度/业务逐页迁移未完成。IDE 外层工作区仍报告部分 Android/Kotlin test classpath 未导入（同文件 Gradle 编译/测试通过），没有为消除 IDE 诊断修改依赖规则。阶段 6 只关闭上述自动验证与文档增量，不标记正式发布/灰度验收通过。

### 2026-12-24：第一批宿主上下文隔离

- 新增同步 `withA2UIPageContext`，完整 initialize/write/finish/theme/picker/destroy、Applier create/update/remove/layout/destroy、Pager 尺寸/布局、native event→layout→flush、custom 回调与延迟 divider 布局均在所属宿主执行，并 finally 恢复调用者；删除 runtime/bridge/pager 的裸写。线程仍须由宿主 Context Thread 契约保证，作用域不声称并发安全。
- 所有 Applier 用户回调执行时重新进入所属 pager，支持 A 回调同步更新 B 后返回 A、异常恢复和相同 tag 隔离；embedded destroy 不销毁任一宿主 Pager。
- 旧 Adapter converting 改 try/finally 并显式拒绝重入；外部错误回调抛异常后下一合法更新可正常转换。尚未将旧 Adapter 完整委托 semantic runtime，保留后续收敛任务。
- 新增作用域/真实双 Pager/embedded/扩展失败回归；Core 上下文、回放及协议恢复指定集合 68 项通过，Compose 19 项通过（缓存），iOS simulator arm64 编译通过。日志 `.codebuddy/a2ui-followup-isolation-final.log`。此批不关闭 Applier/golden 或设备性能验收。

### 2026-12-24：第二批 Applier 职责收敛与 golden 定向修复

- Applier 属性/parent/扩展 token 与 echo guard 移至内部封闭 `A2UIAppliedState`；子树遍历归 runtime，gap 状态与计算归 layout effects，live 输入属性过滤归 property pipeline。门面无可变集合/类型分发/attr/event 算法，公共 API 和 native-before-logical 删除顺序保持。
- 属性管线实际执行 common→type→text corrections→composite events，保留合并完整事件属性、无重复绑定；token/identity、删除/重绑/禁用/错误和真实 Core 回放继续严格断言。嵌套扩展应用不会提前释放外层 echo guard。
- 修复已有 golden 中确认的真实非主题错误：wrapped TextField/DateTimeInput 的刷新 margin/flex 与创建保持 wrapper 所有权，避免再次写到控件本体；增加模型/主题刷新专测，未改变 golden baseline。
- 指定 Core/上下文/wrapper 集合 68 项、Compose 19 项、demo 8 项及 iOS simulator arm64 编译通过；架构守卫新增门面/token/pipeline 验证共 13 项通过。日志 `.codebuddy/a2ui-followup-applier-validation.log`、`.codebuddy/a2ui-followup-boundaries.log`。
- 全量 SDK 562 项，561 通过，仍唯一 golden 失败：2 新增语料缺基线、249 共有语料漂移（含主题及其它属性/消息顺序），日志 `.codebuddy/a2ui-followup-full.log`。没有 accept/删语料/放松断言。两个缺归档只能经明确审阅新增基线关闭，不能仅生产修复；剩余非主题差异仍需逐类处理。
- 外部 harness 旧守卫还按已移除字段名和 `eventProps` 的旧参数名精确匹配；本批未编辑工作区外 harness、未声称该旧套件全绿。新的项目内守卫及真实 Core 行为覆盖不取消原门面/所有权/阶段约束，外部守卫需要保留语义地同步更新。

### 2026-12-24：第三批输入/文本适配及 iOS 第三入口

- TextField 补 short/longText、number/email/phone/obscured 的真实键盘与密码显示；Text 补通用 serif/sans-serif/monospace、italic/underline/line-through。使用共享规格求值，任意业务字体资源/Markdown/完整样式仍未覆盖。
- iOS BothPages 第三 entry 通过参数化既有 KuiklyPageCardViewController 加载 `A2UIComposeCoexistence`，保留默认 DSL 和 native 两入口，使用同 `A2UIDemo` framework，无新 controller 文件/新框架。Swift frontend parse 通过，不等同宿主链接或设备验证。
- 新增整块/17字符分块同原始JSON语料比较：snapshot 所有公开字段、完整节点字段与 action，只归一实例handle；新增键盘variant映射回归。Compose 21 项、demo 8 项及 renderer/demo iOS simulator arm64 Kotlin 编译通过，日志 `.codebuddy/a2ui-followup-compose.log`；项目架构守卫 14 项通过。
- 本批不声称 UI 自动化、光标/输入法/overlay/滚动恢复或媒体矩阵验收完成；Tabs/List/Modal 离屏状态契约与业务逐页迁移继续保留。

### 2026-12-24：第四批设备验收环境检查（阻塞）

- 最新 BothPages APK 构建通过，日志 `.codebuddy/a2ui-followup-device-build.log`；已获准安装更新到连接的 Android 设备，安装成功，菜单 Activity `am start -W` 返回 ok（冷启动 TotalTime=1139ms）。该值只是系统启动结果，不作为首卡/性能对照。
- 实际 UI hierarchy 显示 SystemUI keyguard，设备仍锁屏，未操作解锁/PIN，也未继续采集其它界面。锁屏截图/层级及设备临时文件已清理。
- 三入口进入/返回/再次进入、主题/输入/滚动/销毁、截图和 gfxinfo/meminfo 同设备对比未完成；需要用户手动解锁测试设备后执行。无 Android AVD、无 booted iOS simulator，iOS 真机/framework/性能仍未验收。

### 2026-12-24：第五批发布内容门禁与平台矩阵增量

- 新增 `publish/verify_compose_artifacts.py`，实际检查指定 publication 的 POM / Gradle metadata：精确 group/module/version、两渠道防串、必需共享 A2UI/Kuikly Compose API、依赖管理/约束、根/平台重定向、Android/native目标、文件存在/大小/声明散列。禁止缺版本、自依赖冒充 API、DSL renderer/demo 反向依赖。不是 stub 参数检查；CI 应上传前必经执行，尚未改外部流水线或执行远程上传。
- 合成双渠道及错误POM/metadata/链接/文件负例 9 项，连同原发布契约共 27 项通过，日志 `.codebuddy/a2ui-followup-publish-tests.log`。buildSrc 全部 48 项通过（含渠道测试）。POM 中过时 v0.9 描述已修正 v1.0。
- 最新 open/2.1.21 根/Android/iOS simulator arm64 publication 已重新发布到工作区 `.codebuddy/maven-phase456`，内容门禁实际检查 3 个全部通过（含大小/散列）。日志 `.codebuddy/a2ui-followup-local-publish.log`、`.codebuddy/a2ui-followup-artifact-gate.log`。其它渠道/平台未生成不宣称已验证。
- 既有唯一 `demo` 的 iOS simulator arm64 `linkPodDebugFramework` 实际链接通过，无重复 Kotlin framework，日志 `.codebuddy/a2ui-followup-ios-framework.log`。这关闭该 Debug simulator framework 链接缺口，不关闭 iOS 宿主 App/真机/Release ABI 验收。
- 最终使用 Gradle `--continue` 执行全量及独立任务：SDK 562 项、561通过，仅 golden 失败；Compose 21 项、demo 8 项和三个 Android 宿主 APK 均通过。整体退出码仍失败，没有过滤隐藏 golden。日志 `.codebuddy/a2ui-followup-final-regression.log`。项目架构守卫 14 项通过，IDE 本批检查无诊断。
- 仍未完成：旧 Adapter 完整共享 runtime 委托、其余 golden 非主题/主题差异及2新基线审阅、外部守卫语义同步、Markdown/任意字体/完整组件与UI状态矩阵、锁屏设备的交互/性能、iOS宿主/Release与OHOS/internal真实矩阵、正式远程发布/灰度和业务逐页迁移。未 remote publish/push，不能标记完整阶段验收结束。

### 2026-12-24：第六批旧 Adapter 渐进收敛

- 旧 Projection / ValueEngine / SemanticProperties 委托唯一中立依赖扫描，包含 Map/List/typed path/function、嵌套插值和 literal 排除。typed View 值只在 Adapter 边界映射，不新增 runtime 对旧 View 类型依赖；旧基础组件根订阅、精确路径、function/pending draft 策略保持。
- 嵌套 inline 模板完整性归 `A2UITemplateSemantics.isComplete`，旧模板物化与语义树薄委托，覆盖缺定义/缺类型/环/共享 DAG。旧 tag、复合控件展开、延迟挂载不迁入新 renderer。
- 旧 validation 与语义函数参数共用作用域转换，保留旧首错/默认消息与 semantic 多错误/diagnostics 适配；新增当前模型相对绑定与旧 typed 保真回归。
- 新纯语义 6 项，连同旧模板/RPC/writer/runtime 指定集合 101 项通过；Compose 21 项、demo 8 项通过，iOS simulator arm64共享模块编译通过。边界守卫 15 项通过。日志 `.codebuddy/a2ui-convergence-semantics.log`、`.codebuddy/a2ui-convergence-boundaries.log`。
- 全量 568 项，567通过，仍唯一 golden（2缺基线/249漂移）；未改基线，日志 `.codebuddy/a2ui-convergence-full.log`。本批是共享算法委托增量，未将旧 Adapter 整体替换为 semantic runtime：旧命令顺序/错误策略、模型事务、validation结果策略、RPC超时推进及物化状态仍需后续收敛。

### 2026-12-24：第七批 Compose 实例 UI 状态契约

- controller 新增按完整 semantic handle+typed key 管理的状态仓库；公开 `scope.retainedState` 供业务组件保存纯 UI 值。离屏不释放，模型/主题增量保留，inputs变化重新初始化；协议删除/换代/reset/close立即回收。不同 controller 或退役 handle 不能访问。禁止持有 View/Context/Job/painter 到保留状态。
- TextField保留文本选区，模型更新权威同步；离屏清除IME composition而非保存平台焦点。Choice过滤/literal选择、日期草稿及Tabs child identity使用同仓库。Modal开关/焦点仍挂载级，离屏关闭，不自动重开；动画/layout/coroutine不放保留状态。
- List与Table两轴只保留index/offset/可用child锚点，LazyListState按挂载重新创建，避免布局对象/预取任务跨宿主持有。恢复能处理锚点重排、删除/空列表；无稳定行ID的Table按index，当前挂载中的重排由Lazy实现处理。
- 同父重排保留handle/状态；跨父移动、组件替换、模板item续代遵循既有runtime换代策略重置，而不是强保留退役writer。新增6项仓库/生命周期/结构更新/滚动位置纯回归，Compose共27项、demo8项和iOS simulator arm64编译通过，日志 `.codebuddy/a2ui-ui-state-validation.log`。
- 验收边界：纯单测验证状态owner与位置规则，不是实际离屏滚动/焦点/IME/弹层视觉自动化；真实设备仍待验收。IDE外层workspace仍有既有Compose classpath导入诊断，实际Gradle两平台编译通过，不为消除IDE错误改变依赖隔离。

### 2026-12-24：第八批挂载资源取消与迟到结果契约

- controller资源仓库按semantic handle+稳定resource key管理一次性任务；`scope.ResourceEffect`在挂载/inputs变化启动并在离屏/替换时取消，delete/reset/close及换代立即使lease失效。完成经真实宿主dispatcher二次校验请求/handle，只接受一次，已排队结果在取消/重建后丢弃。不同controller独立。
- 取消前失效并移除任务，禁止取消过程重入注册；取消/错误报告器异常不中断其它资源清理。close先拒绝注册并清空回调；start异常取消后继续抛出。任务完成终止lease，不是持续订阅API；后端必须提供真实cancel，SDK不制造网络连接。
- Image增加handle/source挂载隔离，painter/加载对象不进入保留状态；全部保留文本草稿离屏清除IME composition。已审查发布版Compose 2.30.0-2.1.21源码：无显式fetch取消句柄、AsyncImagePainter/KuiklyPainter部分onForgotten仍TODO。因此不能声称标准Image底层网络已取消，不以空cancel注册伪实现；请求释放/迟到绘制仍需后端能力和设备验收。
- 新增8项资源纯controller回归：调度/一次提交、替换/已排队结果、离屏取消、delete重建、reset/close与重入、取消/报告器异常、失败wire与finish保活、双controller隔离。Compose35项、demo8项通过；项目架构守卫16项通过，iOS simulator arm64 renderer/demo及旧Android renderer编译通过。
- 最终共享SDK568项，567通过，仍唯一golden失败（2缺基线/249漂移），未改基线/弱化断言；整体全量Gradle退出码失败如实保留。日志 `.codebuddy/a2ui-resource-full-final.log`、`.codebuddy/a2ui-resource-boundaries.log`。
- 本批不执行设备安装/解锁，不宣称真实离屏/IME/焦点/弹层/图片网络和内存验收通过。旧Adapter整体runtime委托、完整UI矩阵、golden和特殊平台/灰度仍未全部关闭。

### 2026-12-24：第九批旧 Adapter 核心架构完整收敛

- 新增 `A2UIRuntimeSession`，两入口委托同一模型/decoder/求值/reactive/RPC/提交副作用实现，各 session 独立。协议图、metadata、实例生命周期和模板物化快照归共同 owner；共享层不查询旧 View 注册表，旧入口显式注入实现查询。旧 Projection 保留 tag、复合控件和延迟挂载映射，不把 DSL/native UI 引入 Compose。
- 模型、主题、求值缓存、订阅、writer、实例/模板与后端渲染计划均纳入逐操作保存点；失败恢复既有事实与 token，未提交副作用丢弃。嵌套保存点兼容旧宿主函数同步更新数据，最外层成功才外发候选 RPC；wire 转换仍拒绝重入。提交后的宿主副作用不承诺外部补偿回滚。
- validation 共用逐规则计算和结果集合，旧后端保留首失败/默认文案，新后端保留全部失败/diagnostics；成功不求值失败文案，函数结果文案优先。旧 action 返回与新 action 外发差异、失败 create 的错误 surfaceId 上下文分别完整断言，不删除差异字段伪造一致。
- RPC 共用双方向调度、超时、取消与异步结果推进；普通消息提交后推进 timeout，delete/reset 的代次检查过滤前代完成。同 ID recreate 的 reopen 排在远程表达式外发前，并仅在操作成功时执行。模板按 binding 唯一 owner 登记，删除 Modal 别名不清空存活物化；叶子 binding 编辑保留身份，整项/列表/嵌套结构替换退休陈旧 handle/writer。
- 新增 13 项 `A2UIAdapterConvergenceTest` 与 5 项 `A2UISessionTransactionTest`，覆盖独立原始输入的完整协议事实、整块/17字符分块的完整消息/快照、数据/求值/action、失败恢复、双方向 RPC/超时/取消/异步/迟到响应、模板追加/替换/删除、旧 writer 和结束/recreate。专项及旧宿主重入/回调替换回归通过，不以共同字段子集替代完整输出断言。
- 最终 SDK 586 项、585 通过，仅既有 `A2UIGoldenTest.corpus_matchesBaseline` 失败（2 缺基线/249 漂移）；在工作区临时隔离 HEAD `2f78b3b` 重跑严格 golden，failure message、完整 264 组实际快照/原始语料输出及 stderr 同本轮逐字一致。未修改/接受基线、删语料或跳过测试；隔离 worktree 已清理，证据为 `.codebuddy/a2ui-convergence-head-golden.xml` 和 `.codebuddy/a2ui-convergence-final-golden.xml`。
- Compose 35 项、demo 8 项、共享 SDK/Compose/demo iOS simulator arm64 及旧 Android renderer 编译通过，项目边界守卫 16 项通过。守卫改为验证 session 的真实异步代次/关闭取消及两入口委托，不取消原依赖/生命周期约束；日志 `.codebuddy/a2ui-convergence-final.log`、`.codebuddy/a2ui-convergence-boundaries.log`。整体 Gradle 退出码仍为失败，不宣称全量 SDK 验收通过。
- 本批关闭旧 Adapter 核心共享架构项，不关闭完整组件/布局/平台属性、golden、外部 harness、设备 UI/图片网络/性能与发布灰度矩阵；未 remote publish/push。

### 2026-12-24：第十批关闭既有 golden 与外部守卫验收失败

- 对 262 条既有基线逐条审阅：13 条完全不变，132 条仅主题/排版迁移，117 条含非主题变化（83 组）；另外 2 条真实 typed/scoped 绑定语料缺归档。主题以正式 `theme/tokens.json` 为依据；非主题按控件/附件、稳定 reactive 更新、validation action gate、复合控件、模板身份及平台字段分类，完整消息、顺序、属性、模型和结束状态全部保留，不用共同字段子集或删除字段消除漂移。
- 修复真实 CheckBox 问题：label 数据晚到仍建立稳定 Row/附件，模型和主题刷新更新同一 label，margin/flex 归外层、内部 label gap 和 Body 字体不回退。同 ID 换绑定/字面量同步 label spec，有无变化协调外层结构；原 label 订阅不再生成旧文案。ChoicePicker 当前选择进入属性 draft，只有 commit 更新活缓存，丢弃/rollback 不污染；主题读取已提交初选且不再次调用宿主函数，不让旧 internal 初值覆盖新定义，reset/release 释放缓存。
- 新增 6 项回归：CheckBox 晚到/主题与定义变更、ChoicePicker 规划/提交/回滚/退休及初选主题、两条新归档五类型 writer/只读镜像/嵌套 null/独立 scope/checks/真实 dispatch、writer token 别名保留复用/换代/冲突关系。两条新语料使用真实可写契约并额外归档实际 dispatch，旧 raw 查询行为保持独立；opaque token 只作全流一一映射，未修改生产 token 生成/失效策略或省略 token 字段。
- 外部 `ka2ui-harness` 守卫同步到 `A2UIAppliedState`、统一 `viewEvents`/CheckBox creator 状态及完整 `eventProps`。原六项 Applier 约束保留，另加事件 gate/最新目标/双实例身份和 writer token/echo 所有权，现 8 项通过；Adapter 8 项保持六职责模块真实组装，改验证共享 session 唯一 owner，新增 picker 规划不能提前写活状态的检查。项目 runtime 边界 16 项通过。
- harness 新增显式 `--approved-changes`：所有变化/新增必须逐条具备分类、理由/回归证据及旧/新/原始语料 SHA-256；拒绝漏审、重复/过期条目、删语料、哈希/路径变化和未来漂移。报告必须包含五项完整未跳过 Golden 回归，唯一失败只能是 baseline；不带归档不得覆盖既有漂移，主题分类仅作只读辅助，并双向守住新增/删除/改变 disabled 状态。归档为 `ka2ui-harness/fixtures/golden-review-2026-12-24.json`，记录 83 组差异和全部 251 条精确哈希，不是未来允许列表。
- 授权分类修复完成后，用完整严格报告和上述归档精确接受 249 条变化、补 2 条基线，总数 264；与当前 HEAD `88e07a3` 再核验已写快照的旧/新/语料哈希和 13 条原样保留。未删改 fixture/corpus、跳过测试、取消守卫或批量无审阅接受。审阅前报告 `.codebuddy/a2ui-golden-reviewed-report.xml`，审阅过程 `.codebuddy/a2ui-golden-nontheme-review.log`。
- 最终 SDK **592/592**、Compose **35/35**、demo **8/8**，SDK/Compose/demo iOS simulator arm64 与旧 Android renderer 编译通过；完整 Gradle **BUILD SUCCESSFUL**，日志 `.codebuddy/a2ui-golden-final.log`。外部 Golden 审阅器 19 项、Applier 8 项、Adapter 8 项（合计 35）通过，`golden --check` 确认 264 条精确匹配原始 fixture；日志 `.codebuddy/a2ui-golden-harness-tests.log`，项目守卫 `.codebuddy/a2ui-golden-runtime-guards.log`。
- 本批仅关闭既有自动验收失败；前九批失败记录作为历史证据保留，不代表当前仍失败。完整组件/布局、真机三入口 UI/资源/性能、特殊平台/ABI 和正式发布灰度仍未完成；未 commit/push 或远程发布。

### 2026-12-24：第十一批阶段 4 组件与布局契约增强

- 保持纯 Compose 路径且不引入 DSL/native View。标准 Text 复用共享 MarkdownParser，渲染标题、粗斜体、删除线、代码和 URL annotation；新增宿主 `LocalA2UIFontResolver`，命名字重/数值字符串字重正确解析，代码字体未注册时等宽回退。Button 的 default/primary/borderless 主题与子文本继承、表单/CheckBox/Slider/Divider/Tabs 主题使用当前 session，不使用默认 Material 色伪装主题映射；全模块字面 theme token 与正式默认定义只读核对，无缺项。
- 新增纯 Compose layout 单元：有限主轴使用组件顶层 `weight`，内部对齐归一化、默认 stretch 不覆盖显式交叉轴尺寸/上限；固定尺寸先服从 min/max，支持负 margin、overflow 裁剪、boolean visibility 绘制/辅助功能/祖先交互门禁。当前公开 `styles` 已删除 flex 系列和 alignSelf；内部布局参数保留，不允许从 JSON 绕过 Catalog。List 独立横/纵滚动保存键并隔离 axis/lazy-eager 挂载模式，无界同轴自然展开，不向 Lazy 容器传无限视口。
- slot 接受父布局参数并检查歧义 componentId；新增挂载 owner 索引，通过 DisposableEffect 拒绝活 handle 重复挂载，重组/退休/旧 owner dispose/reset 保持隔离。Tabs 不再按 child 去重，标题/child/同描述序号保留合法重复标签；有限高度内容使用剩余空间。Modal 正常树 trigger 使用父 modifier，Dialog 不复用父 weight/margin。原 register/override、Children()/Slot(componentId) 签名保留为重载，新增 validate/布局参数不替换旧调用形态；完整平台 ABI 仍独立验收。
- registry 后端校验在共享运行时候选事务内执行，可拒绝非法值或记录明确的能力 diagnostics。Chart/Table 实际 parser、颜色/尺寸/文本数值、SVG 和 DateTime 的模式/ISO/min-max 全入口校验；失败保留既有 snapshot/模型/writer。DateTime 草稿不污染模型，无 writer 的 TextField/日期只读，日期成功回写后才 dispatch；不声称已实现 native picker。
- 修复 Table 在实际 Composition 才会触发的问题：用存在的 `table_header/table_cell` typography 替代不存在的字体/颜色 token；只有有限宽度才挂 LazyRow，无界横向自然展开，有限垂直内容滚动保留。Chart 空数据重置动画入场历史，即使 animateDataChange=false，refill 仍重新入场；实际 Canvas 点击使用像素/密度到共享 scene 的转换，与 action/checks/祖先隐藏门禁一致。
- 增强现有 8 条路线而不新增页面：原 20 类卡片单步更新真实 Text 定义，逐次检查可见属性、changedNodeIds、所有 handle、reset/recreate；未复制或改动原始 JSON。已有多卡片覆盖七类 Chart 的实际几何/dispatch/空重填、Table 四种表头组合/列宽/行高/最新模型 action；已有 Binding 覆盖日期/时间/组合模式、范围与 Slider steps。demo 新增 3 项，Compose 新增 `A2UIComposeStage4Test` 16 项，不把语义/几何单测称为真实屏幕视觉测量。
- 全量 SDK **592/592**、Compose **51/51**、demo **11/11**，共享 SDK/Compose/demo iOS simulator arm64 及旧 Android renderer 编译通过；完整 Gradle **BUILD SUCCESSFUL**，日志 `.codebuddy/a2ui-stage4-final.log`。项目守卫 16 项、外部守卫/审批回归 35 项通过，264 条 baseline 与 fixture 精确一致；未修改 golden/baseline/corpus 或依赖渠道，日志 `.codebuddy/a2ui-stage4-boundaries.log`、`.codebuddy/a2ui-stage4-harness.log`。
- 本批历史支持范围明确但阶段 4 未整体关闭：当时 Video/Audio、SVG parser/native 日期弹层仍无纯 Compose 后端；absolute/transform、内部求解器的 shrink/basis、复杂阴影/文字缩进/行间距、非实线边框、baseline、justify=stretch、无显式高度 Row stretch 请求进入 diagnostics，后续批次记录增量能力。当前公开 `styles.flexShrink` / `flexBasis` 已删除，不能按“暂未实现样式”保留为可下发字段，Compose 对其拒绝。Markdown 当时不是完整 CommonMark/HTML/链接跳转，业务字体不自动下载。真实设备字体/无障碍/焦点/IME、动态高度、横向/嵌套滚动物理、Chart/Table 视觉/交互与网络资源仍独立验收；不对旧 layout 承诺像素一致。
- 本批未 commit/push、真机运行或远程发布。IDE 个别 Compose 文件仍有早于当前修改的依赖索引诊断；实际 Android/iOS 编译和全部回归通过，不为消除索引提示重写依赖配置。

### 2026-12-24：第十二批阶段 4 纯 Compose 能力补齐

- SVG path 新增纯解析模型与 Canvas：全部标准路径命令、相对坐标、smooth 控制点反射与椭圆弧转三次曲线；24×24 图标视口、单色 non-zero fill。输入长度、段数和坐标有限范围受限，非法 wire/绑定 writer 更新在候选事务内回滚；不解析 XML，不通过图片或旧 DSL 占位。
- 新增独立父级 flex 测量器：basis/shrink 与 min/max 冻结、绝对定位排除流/gap/weight、物理四边定位、relative 偏移、Row FirstBaseline、justify/stretch；普通布局路径保留。复杂容器没有 intrinsic 能力时须提供明确尺寸，不以零尺寸冒充；lazy List 不进行同轴 shrink，absolute 为视口叠层，不承诺旧后端像素一致。
- 变换按 KR 数值语义解析，translate 为自身 frame 比例，二维 anchor 通过中心旋转位移补偿；solid/dotted/dashed 圆角边框采用真实分段轮廓。skew、部分透视/非均匀 scale 组合和复杂 boxShadow 继续诊断，不以 elevation/硬阴影或未工作的 PathEffect 冒充。
- 日期输入增加纯 Compose Dialog 日历/时间选择，三模式与范围复用共享 ISO 规则，保留秒/时区后缀；取消不回写、成功 writer 后才 dispatch，弹层是挂载级状态，不是平台原生 picker。修复共享日期范围以大日期 Double 秒数比较丢失小数精度的问题，改为整数秒和小数逐位比较。组件级 writeProperty 过滤运行时回滚返回的旧 snapshot，不再误报成功。
- 文本新增首行缩进/额外行距/结构化阴影映射；Markdown 复用共享 inline parser，新增 fenced code、真实图片、GFM 表格块以及 LinkAnnotation.Clickable span 链接。宿主通过 LocalA2UIMarkdownLinkHandler 决定导航；危险 URL 非交互，HTML 原样显示并诊断，不宣称完整 CommonMark。表格固定列宽/行高和两行文本，图片固定高度，均非完整网页排版；标准 painter 的真实 fetch cancel 仍缺 API。
- 新增 MountEffect 持续挂载资源入口：在实例退役/reset/close 立即取消，Composition dispose 幂等兜底；不使用一次性 ResourceEffect complete 承载持续播放/订阅。AudioPlayer 可显式 audioComponent(factory) 注册，Android 的 androidAudioComponent() 接真实 MediaPlayer 非 UI 引擎和纯 Compose 播放/暂停/进度控件；main 串行、原子 release、监听/任务清理和迟到状态隔离，默认不注册。其他平台音频、Video 画面输出和标准图片真正 fetch cancel 仍需上游可用 API，不制造假后端。
- 现有 A2UIComposeComponents 增强 SVG、basis/shrink、绝对定位、baseline/stretch、变换、点线/虚线、文本与 Markdown；Binding 的三日期模式自动进入新弹层。原 20 类卡片、8 条路由及共享 golden 不扩写、不复制语料。
- SDK **594/594**、Compose **133/133**、demo **14/14** 通过，共享 SDK/Compose/demo iOS simulator arm64 和旧 Android renderer 编译成功，联合 Gradle **BUILD SUCCESSFUL**。项目守卫 **17/17**、外部守卫 **35/35** 及 **264** 条 golden 精确匹配；证据 `.codebuddy/a2ui-stage4-capabilities-{sdk,build,boundaries,harness}.log`。阶段 4 全能力、真机、原生 picker、全平台媒体和发布矩阵仍未整体关闭。未 commit/push、设备安装或远程发布，未改 golden/baseline/corpus 或 Maven 渠道。

### 2026-12-24：第十三批正确性收尾与可实施能力扩展

- 交互门禁按单一最新 snapshot 读取节点属性和祖先链，退休 handle、更新后未重组的 disabled/visibility/touch 属性不能由旧回调绕过；显式无效编辑草稿始终拒绝，保留输入修正的 validation override。
- 动态 dotted/dashed 在分配几何前按实际 frame 检查 100000 点/段上限；超限保留组件内容、不绘制该边框，并通过 `onRenderDiagnosticsChanged`/`renderDiagnostics(handle)` 明确报告 skipped。不替换成 solid，也不让复杂度异常崩溃绘制；报告按实例/属性版本门禁、去重、恢复和 reset/close 清理。
- 音频引擎移入资源已登记的 MountEffect，新增错误终态、状态归一化、真实 prepared/transport、seek 边界、独立 callback Job 与 factory 内退役防护。Android 主队列/原子释放/任务 token/真实状态/Context content 接入；新增 iOS `iosAudioComponent()` 的真实 AVPlayer 非 UI 后端，主队列操作与 NSLock 立即逻辑取消。平台底层释放在非 main 调用时排队执行；音频会话、焦点、后台/通知及 OHOS 仍未实现。
- 日期弹层增加有界 LazyColumn 小屏滚动与秒/小数/时区后缀直接编辑，共享 ISO 校验和窄范围纳秒端点回归；仍是 Compose Dialog，不是平台 native picker，未做设备验收。
- 不支持 intrinsic 的非 flex 流子树可使用真实单次自然测量缓存；无需 grow/shrink/未来自然 stretch 分配，且已有固定 cross 时支持 stretch。需要重分配、无已知 cross 的显式 stretch 和未定长 absolute 仍须 intrinsic 或尺寸，普通快路径与 Lazy List 语义保持。
- 标准 Image/Markdown 共用 `LocalA2UIComposeImageLoader`，挂载 Job 取消及迟到 Painter 门禁。Android `androidImageLoader(decode,maxBytes)` 提供真实 OkHttp Call.cancel、字节上限与明确重定向策略；本地 HTTP 测试验证响应中断和 socket 关闭。HttpURLConnection 的阻塞读取消实测失败后改用 OkHttp，不放宽测试。宿主必须提供兼容 Kuikly Painter 的 decoder，默认旧 painter 未替换；iOS/OHOS 默认 fetch cancel 仍未关闭。OkHttp 4.12.0 仅 Android implementation，不改变 Maven 渠道。
- Markdown 图片支持有界嵌套括号、转义目的 URL、尖括号和标题；代码/转义隔离。仍不是完整 CommonMark/HTML，表格固定行列规格未改。
- SDK **594/594**、Compose **153/153**、demo **14/14**，SDK/Compose/demo iOS simulator arm64 和旧 Android renderer 编译通过；项目守卫 **17/17**、外部守卫 **35/35**、**264** golden 不变。最终日志 `.codebuddy/a2ui-stage4-correctness-{final,boundaries,harness}.log`。各可实施步骤按用户要求独立 commit，未 push/远程发布/真机安装；阶段 4 全能力仍未关闭。

### 2026-12-24：第十四批平台策略、动态文本与默认图片

- Android 新增显式 `androidAudioComponent(context,manageAudioFocus=true)`，实际申请焦点、loss/transient/duck 暂停且不自动恢复，暂停/完成/错误/释放归还焦点。iOS 新增 `iosAudioComponent(manageAudioSession=true)`，AVAudioSession Playback 激活与多引擎主队列引用计数，中断暂停、租约/观察者释放；默认不改变宿主会话策略，后台服务/通知/entitlement 仍未实现。独立 commit `644e9d7`。
- 日期旧弹层比较最新 value/mode/min/max，重组前范围变化不再允许旧回调提交；窄屏动作栏竖排。仍是纯 Compose Dialog，不新增平台 picker/native View。独立 commit `9012fdd`。
- 已由 basis/solver 解析主轴的 grow/shrink 子树，允许无 intrinsic 的交叉轴真实单次测量；缓存 placeable，不复制挂载，不改 Lazy List 的滚动轴无分配和视口 absolute 语义。未知自然 basis/未来 stretch 仍受限制。独立 commit `aecac56`。
- Markdown 引用/有序/无序列表可嵌套代码、图片、表格，8 层和全篇共享 512 块上限；表格使用真实文字 intrinsic 分配 80～320 dp 列宽、最终宽度一次测量、每行取实测最大高度，不再固定 56 dp/两行截断。不是完整 CommonMark/HTML，尚缺 reference/lazy continuation 等完整语法。独立 commit `bdeaff3`。
- Android/iOS HTTP 图片默认进入可取消源管道：Android OkHttp/BitmapFactory，iOS NSURLSession 下载任务/UIImage，默认 8 MiB 与 16M 像素；本地 data:image 通过公开 rememberAsyncImagePainter 绘制，不启动第二次远程请求。Kuikly 内部 Painter/Bitmap 类型不可访问，未反射/绕过；新增公开 source loader 保留原 Painter 注入 API 优先。iOS 进度/文件大小控制与重定向拒绝、task/session 取消已编译；未设备实测。data/resource 旧路径、OHOS loader 宿主注入仍保留能力边界。独立 commit `b6ff72b`。
- 确认当前匹配发布依赖没有 Video 纯 Compose 画面输出、平台原生 picker 和 OHOS 媒体桥接；RenderNodeLayer 仍有 renderEffect/transformOrigin TODO，skew/复杂阴影/部分透视组合不能仅凭 API 名字宣称可用。未制造占位、未引入 native View/旧 DSL、未修改外部 Kuikly checkout 或 Maven 渠道；这些完整能力仍待上游公开 API/匹配工具链。
- SDK **594/594**、Compose **161/161**、demo **14/14**，SDK/Compose/demo iOS simulator arm64 与旧 Android renderer 联合 **BUILD SUCCESSFUL**，项目守卫 **17/17**、外部守卫 **35/35**、**264** golden 精确不变。证据 `.codebuddy/a2ui-stage4-platforms-{final,boundaries,harness}.log`。平台原生焦点/codec/UI 仅编译与纯规则回归，不称设备验收完成；阶段 4 全能力仍未关闭，未 push/远程发布。

### 2026-12-24：设备验收第一步——实际宿主与首轮运行

- Android 连接设备已解锁，最新 KuiklyPage APK 构建、安装及纯 Compose List 实际运行成功；真实触摸单步后出现第九行，模型/节点日志同步更新。截图与层级保存在 `.codebuddy/a2ui-device-list{,-updated}.{png,xml}`；未操作锁屏凭据或修改系统设置。
- 启动现有 iOS 模拟器；旧 Pods 为 internal 而当前代码/Gradle 为 open，按现有 Podfile 执行标准 `pod install` 后实际宿主构建成功。复用原 Compose ViewController 增加八路由导航，旧桥接保留；Debug 白名单环境参数仅供 UI 测试，仍使用单一 `A2UIDemo` framework。
- 新增 Android instrumentation 与 iOS UI test target，实际执行首轮，不以 Kotlin 单测代替屏幕交互。Android `ACTION_CLICK` 返回 false（触摸单步有效），首轮测试失败；iOS Components 实际挂载/更新/重建成功，随后 Cards 因 `ComposeFlex` 无法推导非 intrinsic 子树自然宽度而崩溃，整组失败。原始失败保留于 `.codebuddy/a2ui-device-android-smoke.log`、`.codebuddy/a2ui-device-ios-smoke.xcresult`，后续需逐项定位，不能把八路由或阶段验收标记通过。
- iOS 物理设备当前 unavailable；模拟器结果不代表真机媒体/中断/内存验收。本步只关闭环境与首轮运行准备，模板/布局/输入/主题/Chart/Table/媒体/图片完整矩阵仍未关闭。

### 2026-12-24：设备验收第二步——模板与自然高度定向修复

- 修复实际 iOS Cards 崩溃：无主轴权重的普通 Column 不再套不必要的 `BoxWithConstraints`，使用可 intrinsic 的 Compose Column；保留 weight 分支、flex/absolute 限制及单挂载契约，不吞测量异常或伪造零尺寸。原 20 类语料未改。iOS 八路由实际 UI 挂载/触摸更新/重建全部通过，证据 `.codebuddy/a2ui-device-ios-routes.xcresult`。
- 现有 List 页面新增追加/重排/替换/长文与横纵轴切换；消息走正式 runtime，不复制原始语料。Android 真机及 iOS 模拟器均验证追加后重排的可见文本、替换20行、六行文本实际高度大于短文两倍、轴切换和重建；iOS 实际执行横向拖动并保存截图。证据 `.codebuddy/a2ui-device-android-list.log`、`.codebuddy/a2ui-device-ios-list-final.xcresult`。
- Android 八路由独立真实触摸 smoke 通过；原 `ACTION_CLICK` 严格用例仍失败并保留，整组2项1失败，不用触摸成功替代无障碍验收。证据 `.codebuddy/a2ui-device-android-routes.log`。Compose与demo纯回归及APK编译通过，仅作为辅助证据。
- 本步为首轮定向验收，尚未关闭完整离屏恢复、嵌套滚动物理、逐卡动态高度、Tabs/Modal/日期焦点、输入/字体、七Chart/Table与媒体/图片矩阵；iOS仍为模拟器，不能宣称物理设备验收完成。

### 2026-12-24：设备验收第三步——输入与主题首轮矩阵

- 现有 Binding 增加六模式切换，Theme 增加 Tabs/Modal/Markdown/命名宿主字体与 `@accessibility` 标签；使用正式 `@path`/`@accessibility` 字段。宿主 resolver 映射系统 monospace，不声称业务字体文件/下载已验收。demo 全量14项回归及最新APK编译通过。
- iOS 实际输入追加文本后，绑定镜像同步；原实例切换到 obscured 后存在真实 secureTextField，该 UI 用例通过。截图保存在 `.codebuddy/a2ui-device-ios-theme-input.xcresult`。未验证完整选区/中文IME候选与全部键盘行为。
- Android 真机实际验证主题 override/clear、Tabs 切换、Markdown/字体屏幕及Modal打开关闭，通过；日志 `.codebuddy/a2ui-device-android-theme.log`。iOS Tabs/主题/Markdown与标签层级已运行，但Modal触摸后仅有全屏遮罩节点，无Close/内容；日期Choose date触摸后同样无Cancel。两条严格UI用例失败并保留，不删断言，不将局部成功标成完整通过。证据 `.codebuddy/a2ui-device-ios-theme-input.xcresult`及附件/录屏。
- Android严格辅助功能点击仍未通过；iOS弹层需要核对发布版Dialog/ModalView窗口与子树链路，不能以外部源码API或编译证明能力。完整无障碍、真实字体、焦点/IME、日期三模式确认和物理iOS验收仍未关闭。

### 2026-12-24：设备验收第四步——七Chart与Table首轮

- 原 Custom 页面增加七Chart/Table单项选择，复用Cards现有扩展定义、数据与action，不复制原20类语料；单步明确更新被选Chart的数据，日志changed包含对应chart节点，不以无关名称/revision更新冒充图表更新。
- Android 真机/iOS 模拟器逐项挂载 pie/doughnut/line/area/bar/scatter/radar 并保存真实更新前后截图；Table验证表头与首行的屏幕位置，触摸合并的整行辅助功能节点后观察到真实 `tableRowTap` wire。两平台该UI测试最终通过，证据 `.codebuddy/a2ui-device-android-chart-verified.log`、`.codebuddy/a2ui-device-ios-chart-verified.xcresult`；截图含真实Canvas图表，不是golden/纯几何结论。
- 早期未挂载选择器/错误fixture首行定位失败原始报告保留；测试按实际合并语义 `商品 0, 1` 定位Button，而非把可点击行当独立StaticText。完整Chart选点payload、七图表视觉人工签收、Table列宽/行高/固定表头及横纵滚动完整矩阵仍未关闭，首轮通过不代表全量验收。

### 2026-12-24：设备验收第五步——实际音频后端首轮

- demo显式平台注册已有Android MediaPlayer（应用Context、manageAudioFocus=true）与iOS AVPlayer（manageAudioSession=true）；核心标准注册表/纯Compose边界不变。OHOS不注册假后端。原Custom页增加手动“音频”，使用公开样例 `https://samplelib.com/mp3/sample-15s.mp3`，不自动播放、不修改系统音量。
- iOS模拟器真实AVPlayer准备、播放进度、暂停/恢复与surface删除UI测试通过，证据 `.codebuddy/a2ui-device-ios-audio.xcresult`；仅为模拟器解码/生命周期结果，不证明真机可听输出、来电中断或AVAudioSession owner释放。
- Android真机首轮达到实际播放与MusicActive=true；竞争系统焦点请求被授予且UI回到Play，但即时MusicActive=false断言失败。保留有界异步状态等待后重跑，又在首次触摸Play等待Pause失败，未完成中断/删除完整验收。证据 `.codebuddy/a2ui-device-android-audio{,-final}.log`。不得以焦点规则单测、UI标签或iOS成功宣称Android音频整项通过；后续需核对屏幕可触达范围、系统音频状态及焦点栈。
- 本步提交真实可操作后端与失败记录；物理iOS unavailable、真实中断/会话释放及Android失败仍是明确未关闭项。

### 2026-12-24：设备验收第六步——实际图片解码与取消首轮

- 在原Custom页增加图片/慢请求，并通过业务Local观察平台公开loader；Android仍是实际OkHttp/BitmapFactory，iOS仍是实际NSURLSession download/UIImage，同默认实现，取消异常原样抛出。没有自定义fake Painter、关闭TLS或修改生产网络策略。活跃任务计数是demo下载任务，不是heap/像素缓存指标。
- Android真机/iOS模拟器均通过真实PNG解码和Image组件屏幕呈现、十秒延迟HTTPS请求的URL替换取消、取消后十一秒无旧成功结果、surface删除后任务归零；实际截图有花/蜜蜂图像而非占位Box。证据 `.codebuddy/a2ui-device-android-image.log`、`.codebuddy/a2ui-device-ios-image-final.xcresult`及截图附件。
- 延迟端点 `https://httpbin.org/delay/10` 本身返回JSON，只用于取消在途HTTP，不能作为有效图片解码样例；有效PNG为公开samplelib资源。已执行真实平台取消路径，但尚无受控服务器socket关闭/NSURLSession任务状态探针、内存/缓存压力及迟到解码故障注入，不能宣称iOS物理设备实际取消或全部内存释放验收完成。

### 2026-12-24：最终代码的全量设备复跑结论

- 六步分别提交；本节是最终提交后的完整复跑，不覆盖历史失败。Android真机7项运行、6通过/1失败；唯一失败为严格辅助功能 `ACTION_CLICK` 激活“单步”。模板、八路由触摸、主题/Modal、七Chart/Table、图片和实际音频系统焦点中断/删除均在本次全量通过。音频早期两次失败仍保留，本次通过不代表波动和长期稳定性已关闭。证据 `.codebuddy/a2ui-device-android-final-suite.log`。
- iOS模拟器11项运行、9通过/2失败；失败为 `testDateDialogs` 与 `testTheme` 的Dialog内容/Cancel不可见；输入/密码、原20类Cards、模板高度/轴切换、七Chart/Table、AVPlayer和图片取消等用例通过。证据 `.codebuddy/a2ui-device-ios-final-suite.xcresult`。物理iOS设备仍 unavailable。
- 辅助全量回归 SDK594/Compose161/demo14 项均零失败，日志 `.codebuddy/a2ui-device-final-regressions.log`；它们不是设备验收替代品。无新增IDE诊断。原20类语料未改，旧Compose桥接保留，新增平台配置仅在demo，未引入native View渲染回退。
- 整体仍未全量验收：需关闭Android无障碍点击、iOSDialog/日期内容链路；补物理iOS音频中断/AVAudioSession释放、业务字体/选区/中文IME与焦点、完整离屏/嵌套滚动/逐卡动态高度、Chart选点/七类视觉签收与Table列宽行高/固定表头滚动、受控图片传输取消探针及内存/缓存压力。已做首轮的条目不可再次当成“尚无实现”，也不可标成全部完成。

### 2026-12-24：独立 Android Compose App 与原示例复刻

- 新增并列 `androidAppForComposePage`，包名 `com.tencent.kuikly.a2ui.demo.composepage`，与旧DSL App并存；双Android settings注册、现有 `A2uiDep` source/artifact依赖选择与统一preBuild资源同步复用。新宿主仅直接依赖SDK/Compose renderer，不注册 `A2UISurfaceView`、旧DSL媒体View或 `MakeKuiklyComposeNode`。
- 从旧App移出Compose Activity、首页入口和原七项设备测试；新首页只保留一个 `ComposeExamplesActivity` 目录入口，内含八个已有纯Compose场景和天气示例。旧天气桥接页仅在共享demo保留作其它宿主兼容，新App路由使用直接 `A2UIComposeSurface` 的天气复刻。
- 其余原菜单/Activity/包目录结构与原生UI尺寸/色值复制；卡片三初始/20种追加、正式案例列表、Chart、Table、双向RPC、自定义DSL五类型编辑器及MyA2UIView全部改为纯Compose页面，旧Chart/Table与新页复用同一payload入口，原正式JSON不改。生命周期、dispatch、业务主题/日夜模式、函数metadata和Icon注册沿用统一运行时契约。
- 原assets仍是唯一源；新App assets由 `sync_demo_assets.sh` 生成且不提交。110个正式JSON、64个Icon与主题均通过字节一致检查。Android demo loader补实际assets/data图像解码与Bitmap回收，不将本地资源发送HTTP-only loader。Icon遵循原size=48；实际截图修复字距继承把px当em造成的“28”截断/“15”消失；Button去掉Material默认最小高度/重复padding，使原协议背景/圆角/padding一次生效。原生Activity视觉参数与纯边界25项守卫全部通过。
- 实际新App全组15项测试14通过/1原有无障碍ACTION_CLICK失败；补验MyA2UIView后最新八项复刻组全部通过。包括原44dp追加控件、负字距数字真实宽度、原Chart/Table操作、双向RPC、绑定切换、原函数与48dpIcon。日志 `.codebuddy/a2ui-compose-app-final-device.log`、`.codebuddy/a2ui-compose-app-myview-device.log`；实际截图 `.codebuddy/a2ui-compose-app-complete-screens/`。SDK594/Compose164/demo25项零失败，双App与测试APK编译成功。
- 原DSL参照截图已采集；新增辅助功能尺寸参照测试发现旧DSL不暴露文本节点，该测试不适用，已移除本轮错误测试，保留失败日志和截图，不把它当旧App功能回归。不能据此宣称逐像素一致。Web/Video仍缺纯Compose真实画面API，保留原导航/消息但明确不支持，不做native回退；自定义编辑器内部滚动和排版仍需要完整视觉签收。iOS/OHOS没有新增Compose App，原宿主兼容保留。

### 后续入口

1. 完成完整主题/组件属性与旧后端的设备级一致性，继续 Chart/Table 的设备视觉与交互矩阵；共享模型、七类几何及新增功能回归已完成，不宣称两套 layout 完全一致。
2. 剩余编码集中于 Video 真实画面输出、OHOS 媒体/图片与后台通知策略、平台原生 picker、复杂 boxShadow/skew/透视组合、无 intrinsic 且未知自然 basis/stretch 的动态布局，以及完整 CommonMark/HTML。Android 焦点/iOS会话、有限嵌套Markdown/动态表格、已解析主轴flex、Android/iOS默认HTTP fetch/codec已有实现；设备视觉/焦点/codec与iOS取消仍待实际验收，data/resource/OHOS仍须明确资源后端。20 类卡片与现有 8 demo 不另建页面。
3. 进入阶段 5 真机三入口并存、生命周期/视觉/性能和最终发布矩阵验收；既有 golden/Applier/Adapter 守卫偏差已关闭，不重复列为缺口。

### 可重复验证入口

- `node --test scripts/a2ui-runtime-boundaries.test.mjs`。
- 使用 JDK 17：`./gradlew -Pkuikly.useSource=false -Pa2ui.useSource=true :a2ui:testDebugUnitTest --tests '*A2UIComponentGraphTest*' --tests '*A2UITemplateSemanticsTest*' --tests '*A2UIDataPointerTest*' --tests '*A2UIRendererCapabilityTest*' --tests '*A2UIV10TemplateRenderingTest*' --tests '*A2UIDataPathV10Test*' --tests '*A2UICatalogIdentityIntegrationTest*' --tests '*A2UICatalogMultiplexTest*' --tests '*A2UIV10ComponentExtensionTest*' --tests '*A2UI*Architecture*Test*' --tests '*A2UIApplierReplayTest*' :a2ui-render-android:compileDebugKotlin --console=plain`。
- 本轮收敛专项（JDK 17）：`./gradlew -Pkuikly.useSource=false -Pa2ui.useSource=true :a2ui:testDebugUnitTest --tests '*A2UIAdapterConvergenceTest*' --tests '*A2UISessionTransactionTest*' --tests '*A2UIProjectionArchitectureTest*' --console=plain`。
- 全量（第十批 SDK 592 项全部通过）：`./gradlew -Pkuikly.useSource=false -Pa2ui.useSource=true :a2ui:testDebugUnitTest --console=plain`。
- 外部守卫与语料一致性（在工作区 `ka2ui-harness`）：`node --test scripts/applier-architecture.test.mjs scripts/adapter-architecture.test.mjs scripts/golden.test.mjs`；`node bin/ka2ui.mjs golden --check`。
- 新的既有快照漂移必须先分类修复，运行五项完整 Golden 回归，再提供逐条审阅归档：`node bin/ka2ui.mjs golden --review --from-report <xml> --approved-changes <json>`；确认后同参数改 `--accept`。本批归档只核验本批旧/新/原始语料哈希，不能复用于未来变化。
