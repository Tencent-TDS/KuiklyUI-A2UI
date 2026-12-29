# Kuikly Compose A2UI 接入与发布指南

> 完整依赖、最小页面、Android/iOS 挂载和发布入口见 [Compose Page 接入指南](A2UI_INTEGRATION_COMPOSE_PAGE.md)。本文保留模块能力、布局契约与历史实施验收边界。

## 接入选择

| 页面 | 依赖 | 接入入口 |
| --- | --- | --- |
| Kuikly Compose | `a2ui-compose`，传递依赖 `a2ui` 与 Kuikly Compose | `A2UIComposeController` + `A2UIComposeSurface` |
| Kuikly DSL | `a2ui` | 现有 `A2UISurfaceDSLView` / `A2UISurface` |
| Android/iOS/Harmony native | 现有 A2UI 运行时与平台 renderer | 现有平台 `A2UISurfaceView` |

三入口共用协议与组件规格，Compose 和 Kuikly View 分别布局。DSL/native 不强制依赖 Compose，不把旧 Surface 包装为新 renderer。Chart/Table 共用模型和算法不意味着共用旧 View 子树。

纯 Compose 不引入旧平台 renderer，也不调用 `A2UIAndroidNativeMethodHandler.install()`、`A2UIIOSRuntime.install/prepare()` 或 `A2UIOhosRuntime.install()`。同 App 若含 Native/DSL 页，仅为这些路径接入：Android `install(this)` 只安装 native method handler，业务原 `registerExternalRenderView(export)` 调用 `A2UIRenderRegistration.register(export)`；iOS 优先按 Objective-C 导出类名原创建，闭包组件使用固定 `A2UICustomRenderView` 适配，原 `fetchContextCode` callback 显式 `prepare(frameworkName:completion:)` 后回传原 framework / contextCode，`install()` 仅保持类引用；OHOS 原 View / Module map 分别调用 `registerViews/registerModules`，原 `loadNative` 成功加载业务库后显式 `onNativeLoadReady()`，`install()` 只配置 runtime。三端保留原容器、delegator/delegate、NativeManager、标准 callback 与 cleanup，不包装或替换，不新增全局工厂或自动 prepare/生命周期通道；名称全局唯一、工厂稳定由业务保证，不处理同名替换或 ArkTS/C++ 同步恢复。

协议名单、catalog/RPC/页面路由与工厂注册分离，不能以懒创建 Module 替代创建前初始化。iOS KSP 页面注册与全局 BridgeManager 初始化解耦是独立必要修复；standalone `A2UISurfaceView.frameworkName` 只解析核心入口。OHOS 通用 native API / KSP provider 仍有实际缺口，不以 library 接口声称自动接通，也不另造专属 NAPI 或 `RootA2UI*` 绕过；Native/KSP ABI 匹配仍需独立检查，重新生成并链接唯一 `libshared.so`，不新增 `libA2UI.so` 或复制 singleton。旧 `ComposeSampleWithA2UI` 是 Compose 嵌入 DSL，不是纯 Compose。版本和平台能力以实际验证为准，不推测新版本号。

## 版本和平台

- 模块版本统一由 `A2uiVersion` 计算；group/repository 统一由 `kuikly.maven.channel` 选择。
- 已验证的 Kuikly Compose artifact 为 `2.30.0-2.1.21`。不要根据本地其它 Kuikly checkout 推导 artifact API。
- `a2ui-compose` 提供 Android、iOS arm64/x64/simulator arm64 和 OHOS 构建配置。OHOS 配置存在不代表其特殊 Kotlin/compiler 已验证。
- 本模块不提供 Web Compose 后端；Web 继续沿用已有接入。
- 新 artifact 未远程发布前，使用源码模式或经验证的工作区临时 Maven artifact，不能假定公共仓库已存在相同坐标。

## 页面接入

1. 页面继续继承现有 `ComposeContainer`，只调用已有 `setContent`。
2. 创建稳定 `A2UIComposeRegistry`。`standardComponents()` 注册目前支持的标准组件，`tableComponent()` / `chartComponent()` 显式注册 Kuikly catalog 的 Table/Chart；未注册组件会协议错误，不静默回退到 DSL。
3. 创建 `A2UIComposeController(registry, clock, dispatch)`。`clock` 返回毫秒时间戳；`dispatch` 必须切回这个 Pager 的合法 Kuikly context，不能简单等同 `Dispatchers.Main`。
4. 在当前 Composition 中调用 `A2UIComposeSurface(controller, modifier)`。根节点约束由页面提供。
5. 使用 `applyMessage()` 输入解析后的对象，或使用 `writeStream()` 输入任意分块的 JSON 对象流，然后 `finishStream()`。
6. 设置 `runtime.emitWireMessage`、`runtime.onProtocolError` 和 `controller.onStreamError`。前者输出 action/RPC/error，业务传输层负责鉴权、路由和网络；SDK 不创建网络连接。
7. 宿主拥有 controller 时，在 `pageWillDestroy` 取消自己的 timer/网络，再 `close()`。`rememberA2UIComposeController()` 由 Composition 拥有，不适合需要跨 Lazy item 离屏保留整个 surface 的场景。

示例实现见 `demo/.../A2UIComposeDemoPages.kt`，使用公开 Core `setTimeout(pagerId, ...)` 调度返回和 `clearTimeout()` 清理，而非创建独立 Scene。

## 流和生命周期

- wire 输入是连续 JSON 对象，每个 envelope 恰好一个 v1.0 命令。不要把多个命令塞进同一个对象，或传 internal `A2UIMessage`。
- `finishStream()` 结束当前输入段、报告截断并清空解析缓冲，但保留 runtime 的图、绑定、handle 和动作。后续还能接收更新。
- `reset()` 删除当前 surface 并重置流；旧 handle/writer 失效。`close()` 终止 controller，不可继续输入。
- 每个 controller 拥有独立 runtime，wire surfaceId 相同不代表共用一个可变实例。传输层必须先路由到正确 controller。
- DSL/native Adapter 与 Compose 语义入口委托同一 `A2UIRuntimeSession` 实现，各实例独立拥有模型、求值、订阅、RPC、实例代次和模板物化状态，不共用可变 session。
- 每次操作使用共同保存点，规划失败恢复事实、绑定与后端状态，未提交 RPC 外发/取消不泄漏；旧 Adapter 的宿主数据更新允许嵌套保存点，但 wire 转换仍拒绝重入。已提交的宿主副作用不作外部补偿回滚。
- validation 共用逐规则计算；旧 Adapter 保留首失败策略，Compose 保留全部失败与诊断。旧 `getDispatchActionForTag()` 返回消息但不自动发送，Compose `dispatchAction()` 返回并发送，不能将这类接口差异归一成相同调用行为。
- 实例重建以 generation 拒绝迟到 RPC/表达式回调。异步完成仍要经 `dispatch` 回宿主。每批普通消息提交后也推进 RPC 超时；无新输入时，宿主 timer 仍需调用 `expireRpcRequests()`，SDK 不创建后台计时线程。
- 模板叶子 binding 编辑保留活实例；整项/列表/嵌套结构替换按 index-based 规则换代，陈旧 handle/writer 拒写。删除后同 ID 重建在远程表达式外发前提交 reopen，不接收前代结果。
- 自定义一次性任务使用稳定 `A2UIComposeResourceKey` 与 `scope.ResourceEffect(key, inputs, cancel, start)`。start/cancel在宿主context执行；任务回调通过 `lease.complete { ... }` 提交，框架经宿主dispatch检查实例和请求identity，同请求只接受一次。任务完成即结束租约，不适合持续订阅。持续播放器/订阅使用 `scope.MountEffect(key, inputs, cancel, start)`：离屏或实例退役会取消，回调仍须自行回到所属宿主线程并检查挂载存活，不能调用一次性 complete。
- ResourceEffect离屏、inputs改变、handle换代、delete/reset/close会调用取消；后端必须实现真实cancel，SDK不代建网络。close先封闭controller，取消失败交给 `onResourceError` 且不中断其它清理；错误报告器本身失败也不打断销毁。start抛异常会取消并继续抛出。
- 标准Image按handle/source隔离挂载，不把painter/宿主存入保留状态。发布版KuiklyPainter/AsyncImagePainter没有可用显式fetch取消句柄、onForgotten部分仍为TODO；本SDK不能承诺网络请求已取消，也不将其接入伪cancel租约。底层请求释放/迟到绘制需升级后端能力及真机验证。

## 自定义组件与标准替换

- `Builder.register(catalogId, component, writableProperties) { scope -> ... }` 注册业务 Composable；不返回 `DeclarativeBaseView`。
- 标准组件替换必须使用 `override()`，不能依赖最后一次注册覆盖。
- `scope.properties` 是求值结果；`scope.node` 包含原 componentId、实例 handle、checks、accessibility 和 children。
- `scope.Children()` / `ChildAt()` / `Slot(originalComponentId)` 在当前 Composition 直接渲染 A2UI 子树。一个子树只能挂载一次。
- `ChildAt(index, modifier)` 可以传父布局作用域的 weight/align；`childProperties(index)` 用来读取子节点布局契约，不直接改组件图。
- `writeProperty(property, value)` 校验类型、路径、token 和实例存活；应用 props 不应作为用户事件写回。`dispatchAction()` 使用最新绑定值。
- 可写属性需要注册类型（`string/number/boolean/stringList/json`），wire 值必须是精确 `@path` binding。
- 同名标准组件替换不改 Prompt；新增业务语义仍需服务端 catalog。

## 主题和状态

- `LocalA2UITheme` 提供当前 resolver，业务 Local 不被替换。已有业务主题可在页面上层正常提供。
- `A2UITheme.setDefaultTheme(tokens)` / `setColorMode(mode)` 设置共享全局默认与日夜模式；`runtime.setTheme(json)` / `clearTheme()` 只影响单实例覆盖。不要将完整默认主题复制为各surface覆盖，也不要下发协议已拒绝的 `createSurface.theme`。
- 普通节点属性更新保留 handle；模板保持 index-based 语义，wire 数据替换可导致实例续代。不能承诺状态跟随业务 item.id 重排。
- 业务组件声明稳定 `A2UIComposeStateKey<T>`，使用 `scope.retainedState(key, inputs) { initial }` 保存纯UI状态：活handle跨离屏恢复，inputs改变重新初始化。不要保存Context/View/painter/Job等挂载资源。
- 同父重排与普通节点更新保留状态；跨父移动、组件替换、模板item续代、删除重建按runtime换代重置。reset/close删除全部保留状态。普通remember仍是挂载级。
- TextField保存选区、离屏清除IME composition；Tabs/Choice/日期草稿保留。Modal离屏关闭且不自动恢复。List/Table只保存滚动位置，布局/预取对象不跨挂载；Table无行ID时按index恢复。实际输入法/焦点/滚动仍需设备验证。
- Table 使用共享列宽/行/主题模型和 `table_header/table_cell` typography；Compose 自己管理双向滚动。只有有限横向视口才使用 LazyRow，无界宽度直接展开；视觉、焦点、字体及滚动需与旧路径同设备对照。
- 标准组件使用会话主题；Button 的 default/primary/borderless、TextField/CheckBox/Slider、Divider 轴与厚度、Tabs 标题色均有明确映射。`LocalA2UIFontResolver` 由宿主提供已注册字体名到 Kuikly `FontFamily` 的解析；不自动下载字体。未解析业务字体回退系统字体，代码字体回退 Monospace。
- Text 复用共享 `MarkdownParser` 的行内语法，并提供 fenced code、HTTP/HTTPS 图片和 GFM 表格块。表格支持转义 pipe/代码单元格/列对齐，列宽基于实际文字 intrinsic、80～320 dp 范围和可用视口分配，每单元格最终宽度只测量一次，行高取该行真实测量最大值；不再默认两行截断。有界宽度可横滚，无界展开。引用和有序/无序列表支持连续块与缩进嵌套，8 层上限、全篇共享 512 块预算；尚不覆盖完整 CommonMark 的 lazy continuation/reference/HTML。图片 160 dp 高度、Fit，与标准 Image 共用挂载加载管道。Android/iOS 的 HTTP/HTTPS 默认使用可取消 `A2UIComposeImageSourceLoader`：Android Call.cancel/BitmapFactory，iOS NSURLSession downloadTask.cancel/UIImage，格式限 PNG/JPEG/GIF/WebP、默认 8 MiB 和 16M 像素；验证后仅将本地 data:image 交给公开 Kuikly painter，不发起第二次远程 fetch。iOS 进度和文件大小上限、Android body 上限均拒绝超限；重定向需宿主策略。data/resource 仍走旧 painter，OHOS 默认不提供 loader，不能宣称它们真实取消。宿主可通过 `LocalA2UIComposeImageSourceLoader` 替换源后端；既有 `LocalA2UIComposeImageLoader`/`androidImageLoader(decode,maxBytes)` 的 Painter 注入优先且兼容；块图片支持嵌套/转义括号和尖括号目的 URL。输入限 128 KiB、512 块、表格 32 列/256 行，不是完整 CommonMark；HTML 原样显示并诊断，块级 numberOfLines 仅对各文本块有效。
- `LocalA2UIMarkdownLinkHandler` 由宿主提供导航策略；使用真实 `LinkAnnotation.Clickable` 按 span 触发，不将整段点击映射到首个 URL。仅 HTTP/HTTPS/mailto 允许交互，危险 scheme、控制字符、相对 URL 均拒绝；禁用/隐藏祖先仍门禁。未提供 handler 不自动跳转；现有 demo 记录链接命中日志。文本支持 firstLineHeadIndent、lineSpacing 与结构化 textShadow，单位映射已有回归，真机排版仍待验收。
- `@accessibility` 的 label/description/live/hidden 映射到语义；`styles.visibility=false`（兼容 `hidden`）保留布局但隐藏绘制和辅助功能并阻止自身/祖先下的交互。`@accessibility.hidden` 本身不等于禁用触摸。
- 默认标准 registry Entry（含 opt-in Audio/Table/Chart）的公开 `styles` 遵循 Common 26、Text 39、Container 31 三类[样式规范](A2UI_CATALOG_STYLES_SPEC.md)：只有 `Text` 接受文本专属属性，只有 `Row`、`Column`、`Card`、`List`、`Tabs`、`Modal` 接受 padding；未知、已删除或不属于组件的键在候选事务中、表达式求值前拒绝，避免非法 `@call` 副作用。自定义 catalog 与显式 override 保留宿主定义的合同和 validate，不强制套用标准样式键表。`flex` / `flexGrow` / `flexShrink` / `flexBasis` / `alignSelf` 不再对外开放，`weight` 只读取组件顶层且仅对 `Row` / `Column` 的直接子组件生效。公开 `styles.width` / `height` 必须为数字，`"100%"` 仅内部 modifier 支持。Button 不接受外部 padding，但保留内部 `button_padding_horizontal` / `button_padding_vertical`；Card 内部主题默认 border/padding 和宿主布局参数也不受精简影响。
- Row/Column 的有限主轴分配使用顶层 `weight`，对齐/分布使用协议顶层字段；内部求解器仍保留 basis/shrink、min/max 冻结、Row FirstBaseline、justify/stretch 等算法，不意味着对应字段可以放入公开 `styles`。无界主轴自然展开，不分配无限空间。无 intrinsic 的普通流子树可真实自然测量一次并缓存；主轴已由内部 solver 确定的子树可按最终主轴单次测量交叉尺寸，不复制挂载。未知自然 basis 仍不能分配，复杂子树须声明合法的显式尺寸或由宿主提供 intrinsic；absolute 各轴显式尺寸/双边可免 intrinsic，不以零尺寸冒充自然测量。
- absolute 子项不进入流、gap 或 weight，四边是物理 left/right/top/bottom 逻辑长度；双边约束可推导尺寸，relative 偏移不改变占位。List 的 absolute 位于视口叠层而非滚动内容；lazy List 支持明确尺寸及 relative 偏移，不进行同轴 shrink 分配，不通过公开样式输入 basis。固定尺寸先服从 min/max，支持负 margin、裁剪及轴/lazy-eager 挂载隔离，无界同轴 List 由外层容器负责滚动。
- `Children(modifier)`、`ChildAt(index, modifier)` 和 `Slot(componentId, modifier)` 可传父布局参数。歧义 Slot 要改用 ChildAt；同一个活 handle 不能在两个挂载点同时渲染。Tabs 保留合法的重复 child 标签并按标题/child/同描述序号保留选择；Modal 触发器使用正常树 modifier，Dialog 内容不复用父级 weight/margin。
- transform 解析 KR 固定位置字符串或正式结构化对象：旋转为度，translate 为自身 frame 比例，二维 anchor 通过位移补偿；uniform scale/中心 rotateXY 映射 graphicsLayer。skew、非中心 anchor 与 rotateXY、旋转叠加非均匀 scale 因当前后端限制进入 diagnostics。统一圆角边框支持 solid/dotted/dashed，非实线使用实际分段路径而非依赖未实现的 PathEffect。boxShadow 的模糊/内阴影仍未实现，保留诊断，不用 elevation 或硬阴影冒充。
- registry 的 `validate` 在共享候选事务内执行，可返回能力 diagnostics 或抛错拒绝操作。Chart/Table parser、颜色/尺寸/文本数值、SVG 和日期模式/ISO/范围错误不会等到 Composition 才发现；失败保留之前 snapshot/模型/writer。自定义 override 应同时提供自己的 validate。
- 无 writer token 的 TextField/DateTimeInput 明确只读；日期草稿不发布到模型，只有成功 writer 提交后才 dispatch。宿主 wire 或直接 writer 更新也校验日期模式、非法边界与范围。Dialog 使用有界 LazyColumn，可直接编辑秒/小数/时区后缀并校验窄范围；不是平台 native picker，极小屏/IME 仍待验收。
- 实际绘制诊断通过 controller `onRenderDiagnosticsChanged(handle,messages)` 和 `renderDiagnostics(handle)` 获取，独立于协议 node diagnostics；scope 提供 `reportRenderDiagnostic`。动态 patterned border 超过 100000 点/段时明确跳过边框并保留内容，不抛绘制异常或替换 solid。报告在宿主 dispatcher 执行，按实例与属性版本丢弃迟到报告，去重/恢复/reset/close 清理。

## 当前组件能力

| 组件 | 能力与边界 |
| --- | --- |
| Text/Row/Column/Card/Button/Divider/Image/TextField/CheckBox/Slider/List | 纯 Compose variant/主题、共享 Markdown、宿主字体、无障碍与有界/无界布局契约；剩余复杂 style 有诊断，设备输入法/字体/滚动未最终验收 |
| Icon | 名称/URI；SVG path 由纯解析器和 Canvas 绘制，支持 M/L/H/V/C/S/Q/T/A/Z 与相对命令、24×24 视口和 non-zero fill；不解析 SVG XML，输入长度/段数/有限坐标受限 |
| ChoicePicker | 共享选择切换、单/多选、筛选与 chips，stringList 回写 |
| DateTimeInput | 共享 ISO 三模式、范围校验和 string 回写；提供真实 Compose Dialog 日历及时间选择，取消不写模型，确认成功后才 dispatch；不是平台原生 picker |
| Tabs/Modal | 按原 componentId 渲染 slot；Modal 用真实 Dialog、局部激活观察与作用域隔离，支持内/外 trigger，设备焦点/返回仍待验证 |
| Table/Chart | 显式注册；Table 共享列/行/列宽，Chart 共享数据/options/animation模型，七类 Canvas；旧 KuiklyChart 内部几何未改写，不保证像素相等 |
| AudioPlayer | 默认不注册；显式 `audioComponent(factory)` 使用非 UI 引擎与纯 Compose 控制栏。Android `androidAudioComponent(context?)` 接 MediaPlayer，支持 HTTP/HTTPS/file，提供 Context 与 URI grant 可消费 content；iOS `iosAudioComponent()` 接真实 AVPlayer，支持 HTTP/HTTPS/file。引擎仅挂载效应内创建，错误终态、实际状态/seek、专属回调 Job、立即逻辑取消与主线程排队清理；未做设备播放验收；Android焦点/iOS会话已有显式管理重载，默认仍由宿主管理，OHOS/后台服务/通知尚未完成 |
| Video | 当前依赖无可用纯 Compose 视频画面输出 API，保持未注册，不用 native View/旧 DSL 或占位图冒充 |

Android 在 `standardComponents()` 后显式调用 `androidAudioComponent()`；可用 `androidAudioComponent(context, manageAudioFocus=true)` 显式管理焦点，loss/transient/duck 请求保守暂停、gain 不自动恢复，暂停/完成/错误/释放放弃焦点。iOS `iosAudioComponent(manageAudioSession=true)` 显式管理 Playback 会话，多个引擎主队列引用计数；中断暂停、无自动恢复，暂停/错误/释放清理租约与观察者。默认两个入口仍由宿主管理全局策略，不能与外部会话管理器混用；后台服务、entitlement、通知和 OHOS 桥接未完成。commonMain 使用 `audioComponent(factory)`，每个挂载独立创建引擎。引擎回调回到所属 Composition context 后才更新状态，URL/handle 变化、离屏、delete/reset/close 都释放；旧实例迟到状态不能更新新实例。模块声明 INTERNET 权限，HTTP 明文限制仍由宿主网络安全策略控制，不自动放宽。

## Demo 和迁移

纯 renderer 示例已迁至专用 [`androidAppForComposePage`](../androidAppForComposePage) / [`iosAppForComposePage`](../iosAppForComposePage)，收敛到一个综合示例入口；旧 KuiklyPage App 不再保留已迁移的 Compose 入口。九个综合示例包含 `A2UIComposeWeatherDemo` 同源天气复刻和以下八个页面；旧 `ComposeSampleWithA2UI` 含 DSL 桥接，被专用 App 白名单拒绝：

- `A2UIComposeComponents`：基础控件和布局。
- `A2UIComposeCards`：原20类同源卡片、表格及七类 Chart。
- `A2UIComposeBinding`：双向输入/选择/动作。
- `A2UIComposeCustom`：标准 override、业务折叠容器及 slot。
- `A2UIComposeList`：模板列表。
- `A2UIComposeTheme`：主题、Local 和容器。
- `A2UIComposeProtocol`：分块流、finish、错误、Mock RPC。
- `A2UIComposeCoexistence`：同名 surface 的独立 controller 生命周期。

先选择标准组件子集卡片，在同 fixture 和设备上比较动作/数据/截图，再逐页迁移。未实现组件不能用占位控件冒充协议支持。完整平台能力、媒体、动画和 UI 自动化以方案实施记录为准。

## 源码、artifact 与发布

- 同仓开发：`-Pkuikly.useSource=false -Pa2ui.useSource=true`，Kuikly 使用匹配的 Maven artifact，A2UI 使用项目模块。
- artifact 消费：`-Pa2ui.useSource=false`，`A2uiDep.a2uiCompose(project)` 生成当前渠道/版本的坐标；必须先确保该 artifact 与传递 `a2ui` 已存在。
- 如切换 Kuikly 源码，使用匹配 Kotlin/Compose compiler 的 checkout，保持版本检查；不要关闭兼容校验。
- 本地发布优先 `publishToMavenLocal`。可使用 `-Dmaven.repo.local=<workspace>/.codebuddy/maven` 避免改动系统 Maven 仓库。发布脚本接受 `a2ui-compose`，`all` 包含三个 Maven 模块；只发布部分平台可选择 `publishAndroidPublicationToMavenLocal` / `publishIosSimulatorArm64PublicationToMavenLocal` 和根 publication。
- Android 消费者启用 `android.useAndroidX=true` 和匹配 Kotlin 的 Compose compiler plugin。只需使用 Kuikly Compose UI，不必添加 Android Compose UI/Material renderer。
- 统一渠道 `exclusiveContent` 不允许所选 A2UI group 从其它仓库兜底。工作区 artifact 验证应在独立消费工程中将该 group 显式限定到临时 Maven 路径，其它 Kuikly/Chart group 仍限定到渠道仓库；不要在生产脚本添加本地兜底。
- 已验证 open/2.1.21 主线完整五项 publication：根 metadata、Android AAR、iOS arm64/x64/simulator arm64 KLIB，以及 POM/`.module` 实际坐标、API 依赖、平台链接、引用文件类型/大小/散列。独立仓库为 `.codebuddy/maven-docs-compose`，完整 `--matrix mainline` 门禁通过；上传前执行 `publish/verify_compose_artifacts.py`，用法见 `publish/README.md`。不代表 internal/OHOS 实际产物或远程上传已验证。
- 独立 Android artifact 公共 API 消费与 `demo` iOS simulator arm64 framework 链接已通过。专用 iOS App 已完成 26 项自动化回归、模拟器及 generic iOS arm64 构建和三架构 Kotlin 编译；仍保持单一 `A2UIDemo` framework。实体设备运行、Release framework、internal/OHOS 实际发布产物仍需独立验收，详见新接入指南。
- 远程发布必须配置正确 channel、凭据和签名策略；缺凭据明确失败。发布不等于 Git push，本次自动 commit 不授权 remote publish。
- iOS 使用现有单一宿主 Kotlin framework，不额外链接重复的 A2UI Kotlin framework。平台 native ABI 不因新模块改名。

## 验收边界

2026-12-24 第十批已关闭既有 golden 与外部 Applier/Adapter 守卫偏差。第十四批平台策略/动态文本/默认图片增强后，SDK **594** 项、Compose **161** 项、demo **14** 项全部通过，共享 SDK/Compose/demo iOS simulator arm64 与旧 Android renderer 编译成功，最终日志 `.codebuddy/a2ui-stage4-platforms-final.log`。Compose 包含真实 Android HTTP 取消/字节上限与格式预算回归；原生焦点/AVAudioSession/codec及iOS取消仅编译和纯规则验证，不等同设备播放/解码/视觉通过。264 条全字段基线与原始 fixture 集合一致，项目边界 **17** 项、外部守卫/审阅器 **35** 项通过，日志 `.codebuddy/a2ui-stage4-platforms-boundaries.log`、`.codebuddy/a2ui-stage4-platforms-harness.log`。249 条变化及 2 条新增曾经过分类修复和逐条旧/新/原始语料哈希归档，本批未改 baseline 或语料，也未以共同字段子集代替完整比较。

单测、POM、编译和包产物是自动验收的一部分，不等同真机视觉/焦点/输入法/滚动帧耗时通过。方案中的 stage4/5/6以逐项证据记录；本次关闭自动验收失败，不代表三入口设备验收、完整平台矩阵或正式发布完成。
