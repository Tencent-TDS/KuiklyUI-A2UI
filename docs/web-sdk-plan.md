# Kuikly A2UI Web SDK 方案与实施记录

## 目标与边界

将 Kuikly A2UI 的 Kotlin 公共实现编译到 JavaScript，配套 Kuikly Web renderer，供 React、Vue、原生 JavaScript 和 Kuikly Web 业务接入。四端共享协议、DataModel、表达式、组件投影和布局实现；浏览器字体、控件、测量仍需兼容性和视觉回归，不能承诺绝对像素一致。

当前 `ka2ui-web` 使用 `@a2ui/react`、`@a2ui/web_core`，不是 Kuikly A2UI 同核。本阶段保留现有 React 渲染，不自动切换业务，不上传远端制品。

参考工程：`/Users/etkm/git_kuikly/KuiklyUI1008`，仅供分析接口和实现，不参与实际编译、打包或许可证读取。无需锁定/提交/清理参考目录的代码。`h5App`、`h5App-js` 是应用示例，不是 SDK。

## 当前依赖方案（2026-12-21修正）

本节取代12月18日记录中的源码构建和commit锁定建议。Web仅支持open；Kuikly、Chart、A2UI与Web的Maven下载和A2UI发布统一按 `kuikly.maven.channel` 选择地址，见 [Maven渠道统一方案](MAVEN_CHANNEL_UNIFICATION.md)。

- Core：`com.tencent.kuikly-open:core:2.31.0-2.1.21`。
- Web renderer：`com.tencent.kuikly-open.core-render-web:h5:2.31.0-2.1.21`；Gradle解析h5-js，传递依赖同版本base-js。2026-12-30 升级到包含 Canvas DPR 修复的 2.31，历史验收记录不代表新版已验收。
- Core与renderer使用同一个 `KuiklyDep.kuiklyCoordinateVersion` 配置来源，默认 `2.31.0-2.1.21`，annotations 同步显式对齐。不单独配置renderer版本，禁止动态版本/SNAPSHOT/不同Kotlin ABI，并检查实际解析图中版本漂移。完整流程见 [升级清单](../SETUP-zh_CN.md#31-升级-kuikly-版本一次改完清单)。
- Maven下载与A2UI发布仓：open固定为 `https://mirrors.tencent.com/repository/maven/kuikly-open/`；internal固定为 `https://mirrors.tencent.com/repository/maven/kuikly/`，但Web不支持internal。地址由 `MavenConfig.getRepoUrl(project)` 统一获取，不配置独立Web/Chart或Release/Snapshot URL；实际镜像产物与上传权限由流水线验收。
- 独立Web构建禁用mavenLocal，Core/Chart/A2UI/renderer仅从统一open渠道仓解析；仓库隔离和跨渠道检查由 `MavenRepositories` 提供，`KuiklyWebDep` 不再配置仓库。npm入口明确使用open与artifact模式，Web模块拒绝internal或源码模式，不生成内网Web产物。
- 移除upstream源码包装和settings引用，废弃 `A2UI_WEB_RENDERER_DIR`、`A2UI_WEB_RENDERER_COORDINATE` 及对应Gradle属性。残留配置明确报错，不回退到参考源码。
- manifest记录外网channel、实际Core/renderer坐标、来源仓和传递依赖，不再记录参考Git commit/dirty。npm pack校验这些信息，拒绝旧源码产物。

“锁定来源”在本工程中指确定的外网仓库、配置的固定release版本与实际依赖图，不是锁定本机参考checkout。

## 推荐架构

业务消息/SSE 解帧 → JS/TS SDK → Kotlin/JS A2UI 公共核心 → Kuikly DSL/Core → Kuikly Web renderer → DOM。

- `a2ui` 增加 JS IR target 和 JS 平台 actual，继续作为 KMP 库发布。
- `a2ui-render-web` 提供专用 Kuikly 页面，内部承载 `A2UISurfaceDSLView`，实现 Web `A2UIBridgeModule`、容器生命周期和事件回传。
- npm 包 `@kuikly-a2ui/web` 为建议名称，发布前确认 scope 权限。稳定 JS facade 隔离 Kotlin 集合、Long 和内部桥接 ABI。
- SDK 不接管业务路由，不内置某个服务器，不在 import 时挂载页面。鉴权、SSE framing、重试仍属于业务。
- 核心、renderer、宿主从源码/KLib统一链接，不能拼接多个完整 webpack bundle。显式安装并校验 `callKotlinMethod`、`registerCallNative`，保护已有 Kuikly runtime，支持多实例和销毁。
- 首版单 runtime 包；资源随 npm 包交付，CDN 为可选加速渠道。Compose/demo 不进入 SDK。

## 产物与分发

| 产物 | 用户 | 发布位置 |
| --- | --- | --- |
| 完整 npm SDK，含 JS、types、runtime、必要 CSS/assets、manifest、许可证 | 普通 Web 业务 | npm registry与认证由流水线单独配置 |
| a2ui JS variant 和 Web 适配 KMP 库 | Kuikly/Kotlin Web 业务 | 统一open渠道Maven仓，与下载地址一致 |
| 带不可覆盖版本目录的 runtime/assets/manifest | 可选静态加载 | 企业 CDN/对象存储，支持业务自托管 |
| Web 示例应用 | 接入验证 | 静态站点，非 SDK 依赖 |

建议 npm 结构：`dist/index.js`、`dist/index.d.ts`、`dist/runtime/kuikly-a2ui-web.js`、必要 `dist/styles.css`、`dist/assets/`、`dist/manifest.json`、`LICENSE`、`THIRD_PARTY_LICENSES`。

npm 使用 SemVer；KMP 沿用带 Kotlin 后缀的版本。manifest 记录 A2UI、Kotlin、Kuikly、renderer 来源及已验收能力，不能把未实现能力标为支持。npm registry、凭据和 scope 权限由流水线单独配置；Maven固定使用统一open渠道地址，`publish` 与远程任务缺凭据明确失败，不降级到Maven Local，本地须显式使用 `publishToMavenLocal`；发布动作必须独立于本地构建。

## API 方向

- mount/destroy、pause/resume、resize。
- writeStream/finishStream、applyMessages、reset。
- setTheme/setColorMode。
- onAction/onError/onOpenUrl/onDataModelChanged/onContentHeightChanged。
- alpha.3 已实现：`rpcFunctions`、`callAgentFunction`、`handleRpc`、`cancelSurfaceCalls`、`onRpcEnvelope`，支持公共核心双向 RPC 与实例级异步函数 handler。
- 后续：完整 Catalog/自定义 View 注册、自定义测量和未验收资源能力；日期选择宿主接口已提供，但业务灰度暂不启用日期组件。

同步自定义函数不能以 Promise 替代同步返回。pagerId、embedded instanceId、协议 surfaceId 必须分别管理。reset 重建 bridge 后重新挂接 RPC；超时 tick、主题监听、ResizeObserver、DOM 实例须销毁清理。

## 实施阶段与验收

1. JS 编译：补 a2ui target/actual，解析 Core、Chart、coroutines 的 JS variant，保持三端构建不变。
2. 最小闭环：真实 DOM 挂载，流式协议、基础组件、Action、重置、尺寸变化、多实例、销毁。
3. 能力补齐：双向 RPC 已在 alpha.3 完成；Module、自定义 View、Chart/Table/媒体、主题、资源和测量继续按兼容矩阵验收。
4. 产物发布：可重现 npm 构建/pack，KMP Maven JS 发布，必要 CDN 上传。检查许可证、依赖图和重复 runtime。
5. 业务切换：适配 ka2ui-web 消息/快照/revision/Action/RPC，使用 harness fixtures 做协议、交互和四端视觉回归。

## 初始调研与本轮状态

2026-12-18：方案已保存，开始第一阶段实施。

已确认：a2ui 主线 Kotlin 2.1.21 缺 JS target，公共核心只有五个 expect 平台 API；Core 2.30.0 JS klib 已有本机缓存，Chart 元数据声明 JS variant，但 Chart JS/coroutines JS/Web renderer 缓存不完整。不能据此宣称已通过构建或全部能力可用。

初版曾错误地建议用参考checkout构建并锁定commit；2026-12-21已根据用户要求纠正，改为配置版本的外网Maven依赖，源码入口已删除。

## 历史实施结果（2026-12-18）

以下保留首轮验证记录；源码构建和commit信息仅为历史，不是当前操作指引，以本文“当前依赖方案”和12月21日修正记录为准。

### 已实现

- `a2ui/build.2.1.21.gradle.kts` 增加 JS IR 库目标，`a2ui/src/jsMain` 补齐五项平台 actual。JS 主题任务支持取消；系统主题订阅暂由业务显式 setColorMode，不自动跟随 matchMedia。
- `settings.web.gradle.kts` 提供独立 Web 构建入口；`a2ui-render-web/upstream/base,h5` 只读编译上游源码，所有输出留在本工程。
- `a2ui-render-web` 统一链接 A2UI Core、Kuikly Core 和 Web renderer。专用页面承载公共 embedded Surface，注册 A2UIBridgeModule；显式安装 NativeBridge 和 H5 展平开关，拒绝覆盖其他 runtime。
- 提供 mount、流消息、reset、主题、Action、内容高度、resize、暂停恢复、销毁和日期结果回传。同步宿主请求保留字符串协议，未实现请求报错。RPC仅提供出站观察，不宣称完整双向支持。
- SDK DOM 根尺寸与 Core 同步，修复绝对布局子节点导致零高度裁剪的问题。公共 embedded bridge 的解析错误和协议校验错误接入原有 onError，避免静默丢弃。
- `a2ui-render-web/npm` 提供 ESM 门面、TypeScript 类型、CSS、生产 runtime、manifest、许可证、锁定依赖、构建/pack/发布前校验、双实例示例和 Chromium 测试。

### 实际产物

- npm 包：`@kuikly-a2ui/web@1.0.0-alpha.1`。
- 本地文件：`a2ui-render-web/npm/kuikly-a2ui-web-1.0.0-alpha.1.tgz`，约347 kB压缩、1.2 MB展开。runtime约1.10 MB，尚未做专项体积优化。
- 目录：`a2ui-render-web/npm/dist/`，含 `index.js`、`index.d.ts`、`styles.css`、`runtime/kuikly-a2ui-web.js`、`manifest.json`、`licenses/`。本轮没有额外必需图片/字体资源，也没有交付 source map。
- Maven核心JS：生成 `com.tencent.kuikly-a2ui-open:a2ui-js:1.0.0-2.1.21` 的 klib POM，未上传。
- 实际Core：`com.tencent.kuikly-open:core-js:2.30.0-2.1.21`；Chart JS：`com.tencent.kuiklybase:KuiklyChart-js:1.4.3-2.1.21`；Kotlin：2.1.21。运行时依赖图校验只有一套 Core JS。
- renderer源码基线commit：`80ea8e5335557fd6fea7fb0ae54325fd51984d74`。参考checkout本身存在未提交修改，manifest标记 `dirty: true`。因此是本地集成验证版本，不是可重现的正式发布基线。

### 已验证

- `:a2ui:compileKotlinJs`、`:a2ui-render-web:jsBrowserProductionWebpack`、npm完整构建成功。
- 五项 Chromium 集成测试通过：双实例真实DOM/双实例Action、reset/resize/destroy、重复挂载与remount、错误协议回传、分块JSON/主题/自动resize/runtime隔离、下载失败重试（其中相关项合并为测试用例）。无 force click、无 mock renderer。
- SSR安全导入测试1项通过；npm pack与版本/文件/SRI校验通过。
- 核心JS Maven POM生成成功。源码renderer模式禁止Web适配库生成远端不可消费的Maven POM；正式Maven发布须配置真实上游坐标。
- IDE检查未发现新增诊断；git diff空白检查通过。

### 回归与剩余风险

Android `:a2ui:testDebugUnitTest` 共366项，363通过、3失败：Table的两个replay测试布局高度断言不一致，以及Golden的249条快照背景色漂移。本轮未修改Table/主题默认值/Golden基线，也没有以接受新基线消除失败；未执行修改前对照构建，故不声称已经确认是既有失败。测试报告位于 `a2ui/build/reports/tests/testDebugUnitTest/index.html`。

iOS/OHOS本轮未执行构建。四端视觉一致性、完整Catalog、Chart/Table/媒体/自定义View、RPC入站与超时维护、资源解析、自动系统主题仍待后续实施和验收。`setColorMode` 当前沿用公共全局主题管理，影响同一runtime内全部实例。

首轮未替换 `ka2ui-web` 的React renderer，未上传npm/Maven/CDN，也未提交Git。企业npm地址/scope权限、上述能力与回归以及许可证审阅仍待完成；参考checkout锁定已不是前置任务。上游KuiklyUI许可证对增加动态代码加载/热更新能力有专项限制，本阶段不提供业务代码热更新。

## 外网依赖实施与验收（2026-12-21）

已完成：增加 `KuiklyWebDep`，从Core配置生成renderer坐标并校验版本；删除两个upstream源码包装；npm构建不再接收参考目录；manifest/pack拒绝旧源码产物。当前仓库路由已统一到 `MavenRepositories` 的open渠道地址，不再指定独立Web release仓；移动端按同一渠道入口选择open/internal，Web仅支持open。

验证结果：

- 不传renderer路径/坐标，直接 `npm run build` 成功，实际Core/h5/base均为 `2.30.0-2.1.21`。
- 使用外网已发布renderer的5项Chromium测试、1项SSR测试全部通过。
- 新增4项 `KuiklyWebDepTest` 全部通过，buildSrc测试成功，覆盖共用版本、拒绝internal/source/旧覆盖、拒绝非release和其他Kotlin ABI。
- `:a2ui-render-web:generatePomFileForJsPublication` 成功，POM引用 `com.tencent.kuikly-open.core-render-web:h5-js:2.30.0-2.1.21`，不是本地包装模块。
- npm pack前版本/渠道/renderer传递依赖/SRI校验通过；本地tgz已重建，约346.8 kB压缩，runtime约1.09 MB。没有上传。
- 本轮未重跑Android/iOS/OHOS回归，历史失败与未验收能力不因依赖修正视为已解决。

### 当前构建和使用

在 `a2ui-render-web/npm` 执行 `npm ci`、`npm run build`；不配置参考目录。默认外网版本为 `2.31.0-2.1.21`，升级由现有Core版本配置统一驱动，实际制品必须已发布。完整升级步骤见 [升级清单](../SETUP-zh_CN.md#31-升级-kuikly-版本一次改完清单)。

`npm run demo` 启动示例（127.0.0.1:4178），`npm run test:browser` 执行Chromium验收，`npm pack` 生成业务可安装的本地包。首次测试可用 `npx playwright install chromium` 安装浏览器。普通Web业务从tgz安装后使用 `mount` 门面；发布动作独立执行，需显式registry与实验版确认。

alpha.3 已补齐双向 RPC 并接入 ka2ui-web 灰度，验收见下文。后续继续定位 Android 历史回归、扩展组件矩阵和资源能力并进行四端视觉验收；不再要求锁定参考工程 commit。

## 完整卡片预览（2026-12-21）

原首页只是双实例按钮冒烟验证，不能展示完整卡片。现首页 `http://127.0.0.1:4178/` 改为三栏预览工作台，默认咖啡订单。左侧可选择登录表单、联系人、商品展示与聊天消息；中间为真实Kuikly卡片，可调整宽度/深浅色和自适应内容高度；右侧编辑A2UI JSON、重渲染、恢复示例和查看Action/DataModel/错误事件。直达商品卡：`/?card=product-card`。原最小验证页保留在 `/demo/smoke.html`。

语料同步脚本读取 `androidAppForTest/src/main/assets/v1_0/a2ui_examples` 的5个canonical示例，不修改原JSON；`npm run demo` 自动同步，已有服务也可运行 `node scripts/sync-demo.mjs` 后刷新。生成语料、预览UI与测试不进入SDK发布包。远程图片受网络/CSP影响，页面显示提示；购买/登录等只记录事件，不连接真实业务。成功状态等待实际DOM出现，不以提交消息即视为渲染成功。

本轮发现并修复两个真实问题：

- embedded Surface reset仅清状态/registry，未移除旧Kuikly子树，导致卡片切换残留。公共bridge现在先移除当前host registry拥有的直接子树，再销毁applier；处理时恢复pager上下文，不清除业务其他DOM。
- 商品卡reviews嵌套 `formatString/formatNumber/pluralize` 触发3处 `Regex("(?s)…")`，该写法不兼容Kotlin/JS。改为跨平台 `[\\s\\S]` 多行匹配，商品卡正常显示 `(2,847 reviews)`、价格与操作。未篡改语料绕过表达式。

Web delegate另将renderer异常交给SDK onError。浏览器回归加强reset后的旧文本消失断言；所有11项Chromium测试通过，包括5张完整卡片/底部不裁剪、编辑/恢复/切换/主题/Action，以及原SDK实例生命周期回归。SSR测试1项和A2UIAdapterExtractionTest的8项JVM测试通过；生产runtime重建与npm pack成功，本地tgz约347.5kB。本轮未重跑全部Android回归，不宣称历史3项失败已解决；完整组件矩阵/RPC/四端视觉验收仍待完成。

## ka2ui-web灰度接入（2026-12-21）

已在相邻 `ka2ui-web` 接入本地npm产物，不从4178示例服务或参考Kuikly checkout加载。React上方增加可切换renderer，顶部选择“Kuikly（实验）”或URL `?renderer=kuikly` 可启用，默认保持React。

SDK 当前本地制品为 `1.0.0-alpha.3`，包含 alpha.2 的 React 卸载后延迟布局修复，并补齐公共核心双向 RPC。Core/renderer 仍统一读取工程配置，当前外网 `2.30.0-2.1.21`。业务 `package.json`/lock 依赖对应 tgz；跨仓 CI 正式使用前需发布企业 npm 仓，不要求提交/锁定参考 checkout。

`ka2ui-web/scripts/kuikly-runtime.ts` 验证 manifest、Core/renderer 版本和 SRI；开发及生产交付版本化 runtime/manifest/许可证，支持 base 子路径。React 适配处理 StrictMode、异步 mount/迟到实例销毁、尺寸/内容高度、Action 最新 card/revision 与输入、fieldset/inert 禁用及错误回退/显式重试。继续消费原 contracts/ChatController 已提交消息，inline create 展开标准消息，增量只应用追加，权威快照 reset 回放，Surface 删除释放实例。未放宽 wire 限额，未改服务端接口或能力协商。

灰度边界：离线基础/增量/Action fixture、普通预览及符合组件白名单的服务卡片使用真实 Kuikly，不再仅因 RPC 上下文回退；复用原 `RpcBinding`、renderer 注册、Action 提交和 RPC 重试/取消。组件选择/编辑、未注册自定义 Catalog、日期/Table/Chart 等未验收能力仍回退；服务上下文允许 RPC Catalog，但同步表达式 `getGreeting` 未接入，不能用 Promise 冒充同步求值。不能宣称服务模式或完整业务全面替换 React。

最终验收：ka2ui-web typecheck、119 项单测、14 项新旧 renderer 真实 Chromium 测试、4 项生产子路径 Playwright 测试通过；后者覆盖单份 runtime 加载、切换、预览 Action、失败重试、下载期间卸载，以及服务卡实际使用 Kuikly、无回退且 RPC 注册成功。生产根路径构建通过，`dist` 已恢复普通根路径。SDK 15 项完整卡片/生命周期/RPC 浏览器测试、1 项 SSR 测试和 build/prepack/pack 通过，最终 tgz 约 353.0 kB；业务重装后已校验 `rpc.js`/manifest 与最终构建一致。未执行移动端全量回归、真实模型或数据库验收。构建仍保留原大包和 Zod 注释警告；Vite 会额外静态收集 SDK 默认 runtime（显式 runtime 实际只请求一份），后续可做体积优化。

当前不上传 npm/Maven/CDN、不删除旧 React renderer、不改服务消息契约。详细业务使用与部署说明见 `ka2ui-web/README.md` 的灰度接入章节。

## 双向 RPC 补齐与服务卡片扩围（2026-12-21）

本节取代前面历史章节中“仅 RPC 出站观察”“RPC 入站/超时待实施”和“服务卡片因 RPC 上下文回退”的边界；历史测试数量与 Android 失败记录保留，不据此宣称全量移动端回归已通过。

- 公共核心增加默认关闭的实例级 `preferHostRpcHandler`；Web 显式开启后，在 Catalog 权限/preflight 通过后将 RPC 路由到异步宿主 handler。默认 typed evaluator 优先顺序不变，同步表达式不改成异步。
- Kotlin Web bridge 注册实例 Catalog，reset 后重绑 RPC，并在所属 pager 上下文执行调用/响应；超时 tick 随实例销毁清理。JS handler 留在实例会话，不进入全局函数表。
- JS `RpcSession` 提供 `callAgentFunction`/`handleRpc`/`cancelSurfaceCalls`，映射业务 wire callId 与公共核心 requestId，处理两向 pending、超时、AbortSignal、重复请求和冲突 ID；reset/destroy 结束 Promise，代际检查过滤迟到异步结果。
- 业务抽取最小 `RpcRuntime` 让 React 与 Kuikly 共用 `RpcBinding`，保持原 API/SSE 协议、POST 重试、revision/跨卡片归属校验。权威快照、revision、会话或 ready 状态变化时注销旧 binding，轮换 rendererId 并必要时 reset/回放。
- 新增 4 项 SDK RPC 浏览器测试和 3 项业务 RPC 浏览器测试，覆盖两向调用、wire ID、去重、超时/取消/reset/destroy、未知函数/错误 Surface、冲突 ID/迟到结果，以及原 POST 重试与 revision/跨卡片隔离。
- 公共核心 JVM RPC 专项报告：Adapter 28 项、Dispatcher 18 项、JSON 7 项，共 53 项全部通过；Adapter 新测试明确验证默认同步实现优先、显式设置才走异步宿主。此报告不是 Android 全量验收，历史 Table/Golden 失败未据此标记已解决。

## A2UI 1.0 Basic18 Web 支持与放行（2026-12-21）

本节替代上述历史章节的组件白名单、日期未接入、fullCatalog 待验收与 alpha.3 当前制品描述。当前本地 SDK 为 `1.0.0-alpha.4`，仍未上传 npm/Maven/CDN。

- 标准范围为 `Text/Image/Icon/Video/AudioPlayer/Row/Column/List/Card/Tabs/Modal/Divider/Button/TextField/CheckBox/ChoicePicker/Slider/DateTimeInput`，不是扩展的 Table/Chart。业务 `ka2ui.ts` 复用正式 contracts 的 `CAPABILITY_PROFILE.components` 放行全部 18 项，编辑、未注册 Catalog 和同步 `getGreeting` 边界保留。
- 组合投影抽取 `A2UIProjectionComposites.kt`，主树、Modal 内容与 ChildList 模板复用专用展开，支持 Tabs 标题/选中索引/子树变化和 ChoicePicker 动态标签、选项、checkbox 默认值、单多选/过滤及数组写回。模板只跟踪相关子树变化，不因无关组件更新重建并丢状态。隐藏页/过滤选项使用真实 inert/visibility，避免仅高度归零仍误交互。
- Web 增加真实 AudioPlayer 控制与 Video poster/播放/错误/资源清理。Image 保留 object-fit=none/scale-down 等标准值。Icon 的 svgPath 用安全 createElementNS/setAttribute 构造真实 SVG，不用圆点占位。
- Slider 的 steps 为分段数，吸附值与 thumb 进度一致，范围/分段变更重算。输入 binding 解除使用结构投影的显式 null marker，不能从模型 value-only 刷新猜测解绑；这修复了首次 dataModel 回显即误删 TextField/Slider/DateTimeInput 注册的问题。
- 日期请求用安全 JSON 序列化；三模式值保留合法日期、时间、秒和时区，动态 min/max 支持清除。SDK 给每次宿主请求唯一 token，`pickerResult(tag,value,token)` 与 `cancelPicker(tag,token)` 校验当前请求，连续相同 tag 不接受无 token 的迟到结果。业务提供原生日期模态 UI，revision/快照换代、禁用、卸载时关闭。
- Modal 真正缺口不是只有 zIndex：Core 默认 ModalView 在 Web nativeBuild 下走非窗口降级，额外 ModalContentView 会挡住可见关闭按钮，内容还被卡片高度裁剪。新增 common expect/平台 actual 工厂，JS 直接使用 Kuikly KRModalView 容器，Web renderer 扩展为全屏 fixed dialog；原生三端 actual 保留原 ModalView。关闭/reset/destroy 恢复卡片 overflow/zIndex，真实点击不使用 force 绕过。
- 验收：业务 typecheck、226 项单测、155 项真实 Chromium 测试通过；其中全部 100 份 harness 正式组件语料（校验索引 SHA-256、不改 canonical JSON）、18 项组件内容断言与组合/输入交互组成 137 项，另 4 项日期宿主 UI 与既有 renderer/Action/RPC 回归保留。媒体/图片受控交付，避免依赖外网偶然成功。fixture loader 仅接入测试配置，不进入生产 JS。
- SDK 20 项浏览器与 1 项 SSR 测试通过；新增可选 `@checks.message` 与结构化校验消息恢复的真实浏览器回归，以及可控 WAV 与浏览器录制 WebM 验证实际播放/解码、源更新、错误反馈及资源释放，并验收 picker token 隔离。公共核心组合/控件/模板/属性/RPC 共 12 类 JVM 专项全部通过。移动端全量、四端视觉与真实模型/数据库未验收。
- 生产子路径 5 项通过，包括新增 Tabs/Modal/ChoicePicker/Slider/DateTimeInput 服务卡片实际 Kuikly 渲染且沿用 RPC 注册；fixture wire 消息必须通过 contracts 的 apply/replay 投影生成 canonical 快照，不放宽业务快照契约。普通根路径交付需再次 build。manifest 宣告 basicCatalog18 和标准组件清单，仍保留 customViews/assetsResolver/fourPlatformVisualParity 待办。
- 更新本地制品后重启业务 dev 并整页刷新，不能在同页热替换 Kuikly 全局桥接。生产 CSP 需允许实际媒体来源；测试 Blob WebM 不要求生产一律放开 blob。原大包/Gradle 弃用告警保留。
- 延迟协作报告复核：`@checks.message` 标准可选但最终代码原仍强制必填，现已修复。一次性求值 boolean/structured condition，结果 message 优先于规则 fallback，再使用 `Invalid value`，成功不产生错误；新增 3 项 commonTest 和 1 项 SDK 浏览器回归。日期宿主仅有原 `onHostRequest` 与 token API，已移除的 `onPickerRequest`/`onPickerCancel` 不再写作可用接口。模板普通 TextField 的独立 label/check wrapper 未在本次新增组合专项中扩展验收，不把 18 名称放行等同于所有嵌套/属性排列穷尽验收。

## Web 扩展隔离与三端兼容保护（2026-12-21）

### 实施范围

- 新增 `A2UIHostCapabilities` 源集级 expect/actual：仅 JS 开启，Android/iOS/OHOS 关闭。公共 mapper/文本管线不再因 SVG 清空原生文本；普通/模板 Icon 保留原 glyph 或已注册图片 fallback，Web SVG 固定高度不影响原生。属性管线和媒体 renderer 只在 Web 转发 SVG、CSS fit、DOM hidden、图片/音频描述；原生保留 resize、opacity、touchEnable 和 accessibility 语义。Modal 的原生 actual 继续使用原 ModalView，Web 专用窗口仍在 JS 宿主。
- 三端日期宿主与公共三模式对齐：纯时间不再依赖 `T` 初始化，浮动时间不制造 `Z`；确认保持未编辑秒/fraction/offset，只输出当前 date/time/date-time 模式；取消不回写、越界或逆序范围不成功提交。Android 用纯 Kotlin helper，iOS 用 Foundation 模型，OHOS 直接复用实际 ArkTS 生产 helper，保持既有 bridge 签名。分钟级选择器不是秒编辑器，保留原秒精度而非静默清零；非空非法单边界的处理仍有平台差异：Android/iOS 严格拒绝，OHOS 与公共值引擎兼容忽略；有效边界和逆序范围仍需校验，不能声称三端策略完全一致。
- 新回归确证并修复：无 binding 的 Choice 用户选择（含清空）在标签/选项刷新时被初值覆盖，现按权威 initial 与 local selection 区分，真正 value 替换/reset/release 则更新或清理；Slider 仅更新 min/max/steps、不带 binding marker 时同步事件范围并保持路径，取消旧范围 pending，模型与实际内层 thumb 一致。
- 原生回放只调整明确的标准语义差异：日期输出、Slider 分段，以及新增 internal JVM mangled 方法；未删测试、未忽略全部 native trace。未改变的音频/CheckBox/普通视图仍与 legacy 精确对照，whole/chunk 流完整轨迹保持一致。新增原生真实 DSL/Flex 回放覆盖 partial Slider 范围、清除 steps、拖动结束和内层尺寸/进度。

### 验收结果与阻碍

- 修改前基线来自 `git archive HEAD` 独立快照，commit `fdd5af3`，不切换用户 checkout；基线 390 项 JVM 测试、3 失败。修改后完整 449 项、446 通过/3 失败；两项 Table 与一项 Golden 的失败名称及完整断言输出逐项完全一致。没有修改 Golden/table 基线，不把完整任务标记通过；临时快照验证后清理。
- Android：`a2ui-render-android:compileDebugKotlin`、15 项日期 helper 测试和 `androidAppForNativePage:assembleDebug` 通过。adb 可用但未连接设备，未进行真机视觉/交互验收。
- iOS：KMP 真机/模拟器 commonMain 及模拟器 commonTest 编译通过；Swift 模型 8 组/109 断言通过，真实 UIKit SDK typecheck、renderer Pod 和整个 `A2UIDemoApp` 模拟器构建通过。只按现有 Pod lock 刷新源码清单，未升级依赖。`iosSimulatorArm64Test` 链接缺 `Kuikly_IsCurrentOnContextThread`，未伪造符号绕过；编译成功不代表这些 Native test 已运行，未做设备视觉验收。
- OHOS：直接读取生产 ArkTS helper、Node stripTypes 后在 UTC/Asia-Shanghai/America-New-York 三组时区逻辑测试通过，dialog 为测试宿主，不是设备 UI。实际 `settings.2.0.ohos.gradle.kts :a2ui:compileKotlinOhosArm64` 被 KuiklyChart `1.4.3-2.1.21` 缺 ohos_arm64 variant 阻断；没有擅自换参考仓库/依赖版本。尚未完成正式 Hvigor/SDK/hdc 配置及构建验收，不据 PATH 查询断言机器未安装相关工具；ArkTS 与设备渲染仍需正式工具链验收。
- Web：保留标准 18 项及双向 RPC，最终本地 alpha.4 重新构建/安装并回归；SDK 20 项浏览器、1 项 SSR，业务 typecheck/226 项单测/155 项浏览器及5 项生产子路径通过，普通根路径 dist 恢复。未上传 npm/Maven/CDN、未提交 Git。

后续发布门槛：补齐 OHOS Chart/toolchain、iOS Native test 正式链接配置，运行三端同语料视觉与交互（Tabs/Choice/Modal/Slider/DateTime/Input binding/template）对照；不能把“无新增 JVM 失败”和“Web 18 项放行”等同于三端设备全部无影响。

## Kuikly Chart/Table 接入（2026-12-21）

### 实施与制品

- `alpha.5` 复用公共 Chart → KuiklyChart Kotlin/JS → 真实 canvas，支持 pie/doughnut/line/area/bar/scatter/radar；Table 复用 Div/Text/Scroller，不新增 ECharts 或独立 HTML Table。
- 业务按两种 Profile 和有效 Catalog 身份放行，合法组件 `@catalogId` 可混用；未知 Catalog、Basic 身份的 Chart/Table、同步 `getGreeting` 与扩展编辑保持门禁。新会话按当前 renderer 偏好请求 Basic 或 Kuikly20，切换不重建 Controller、不篡改已有会话能力。React 不支持 Kuikly Catalog，失败只显示明确提示与切换/重试，不伪装回退成功。
- Table 最小修复：默认 touchEnable=1，让无 Action 表格仍能横纵滚动，业务 Action 继续按真实 binding 过滤；视口变更时恢复并夹紧 offset，修复显式列总宽恒定时漏限幅；正文与空态采用已有 table_cell 字体主题；按最新要求默认表头与行高均40，Catalog 默认与主题示例/文档同步。Catalog 仅修描述为内容驱动、默认上限320，不增加排序/分页/编辑等能力。
- Android/iOS/OHOS/Web 共用 Table 默认表头恢复40：两行短表总高120，单行/空表80；默认长表总高320、固定表头 body 高280。隐藏表头、显式 headerHeight 和主题覆盖不变；滚动/限幅和 table_cell 字体修复不回退。builtin action marker 保持原字段缺席；新增测试曾错误假定 false/true，已按明确投影边界纠正为严格 absence，真实无/有/取消 Action 和 reset 前活跃绑定清理的强断言全部保留，未改公共 adapter 或 Golden。
- 已完成最终 SDK build/prepack/pack 并安装业务；runtime/manifest 逐字一致，外网 Core/renderer 同为2.30.0-2.1.21，SRI 校验通过。当前本地 tgz 为 `a2ui-render-web/npm/kuikly-a2ui-web-1.0.0-alpha.5.tgz`，未上传 npm/Maven/CDN、未提交 Git。

### 已验证与剩余阻碍

- Chart 19 项在 alpha.5 真实 Chromium 通过：七种彩色像素/图形、绑定更新/清空恢复、实际鼠标各一次 Action 和空白不命中、类型/主题/尺寸与双实例、动画真实帧及 clear/reset/destroy 计时器归零。
- 用户手动清理指定五个生成目录后，最终 SDK 原20+Chart19+Table11共50项真实 Chromium 全部通过。Table 含真实横纵滚轮、固定/滚动/隐藏表头、列宽/对齐、更新保留与限幅、空态、真实点击、绑定/取消 Action、reset/destroy 与主题；无 Action 横纵滚轮两项已在最终runtime正式通过，未注入CSS、force点击或偏移赋值。
- 最终业务 typecheck、236 项单测、162 项真实浏览器组件测试再次通过；扩展 fixture 通过服务官方 Catalog schema 与实际解析，组件ID符合 UAX #31。重新打包安装后8项生产子路径测试全部通过。原业务端到端本轮10项9过1失败，模板副本已通过；服务 RPC 注册仍报请求过于频繁，未改服务限流或弱化断言。独立复核被再次累积的输出清理门槛阻断，保留失败trace，不宣称该套件全部通过。
- 最终公共 JVM452项451过，仅既有 Golden 失败，原两项 Table 失败已修复；Android renderer 和 iOS 真机/模拟器公共核心编译通过，不代表设备验收。OHOS Chart variant、iOS Native test 链接等阻碍仍保留。
- 已重新pack/install且runtime/manifest逐字一致、SSR/prepack/SRI校验通过；已执行普通 `npm run build` 并核查 `dist/index.html` 为 `/assets/` 根路径，不再是 `/kuikly-test/` 产物。未绕过安全门槛，未提交Git或上传npm/Maven/CDN。

### 默认表头与行高均40（最新要求）

- 恢复内建 table_header_height 和 table_row_height 为40；table_cell字体、无Action滚动、offset限幅与生命周期修复保持；options与主题的显式覆盖不变。SDK Catalog、harness规范源/物化Catalog、主题资料和设计示例同步40。
- 默认两行短表120、单行/空表80，长表默认上限320且固定表头body280；公共测试精确调整默认几何，显式headerHeight44的SDK用例保留，数据行不指定时仍40。其24行正文960、默认maxHeight下最大offset684，12行缩短后offset204。
- 本轮公共JVM452项451过仅既有Golden，所有Table回放/默认与主题测试通过；SDK重建、SSR/prepack/打包安装和根路径产物验证使用最新40/40默认；业务typecheck、236单测、162真实浏览器组件再次全部通过。
- 本轮SDK50项Playwright重跑被既有test-results的累计清理门槛阻断，未绕过；上文50项与8项生产子路径通过属于表头恢复前，不能代替恢复后的专项复验。

上述接入不等于完整 `kuikly_a2ui_catalog_v1_0.json` 所有函数、属性、styles、资源和四端视觉的穷举验收。后续仍需处理原业务服务RPC限流失败与既有Golden，补充完整Catalog及三端设备验收。
