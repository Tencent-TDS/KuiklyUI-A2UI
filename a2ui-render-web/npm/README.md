# Kuikly A2UI Web SDK（实验版）

此包将 Kotlin/JS A2UI 公共核心与 Kuikly Web renderer 统一链接，不是官方 React A2UI renderer 的包装。当前为 `1.0.0-alpha.5`，支持 A2UI 1.0 Basic Catalog 标准 18 组件、Kuikly Catalog 的 `Chart/Table` 与公共核心双向 RPC；不代表完整 Kuikly schema、自定义 Catalog、同步自定义表达式或四端视觉能力全部验收。

## 本地构建

在本目录运行 `npm ci`、`npm run build` 即可。macOS 构建脚本选择 JDK 17；其他系统请预先配置兼容的 `JAVA_HOME`。使用 Gradle Wrapper，首次构建需要下载外网 Maven、Kotlin/JS 和 webpack 依赖。

仅构建外网版本：npm入口明确选择 `kuikly.maven.channel=open`、`kuikly.useSource=false`；不提供内网 Web 产物。Core 和 renderer 共用 `KuiklyDep.kuiklyCoordinateVersion` 的版本配置，默认 `2.31.0-2.1.21`。`kuikly.version`/`kuikly.artifactVersion` 及既有环境变量仍按工程原有优先级解析；不接受动态版本、SNAPSHOT 或不同 Kotlin ABI。

实际依赖：`com.tencent.kuikly-open:core:2.31.0-2.1.21`、`com.tencent.kuikly-open.core-render-web:h5:2.31.0-2.1.21`；Gradle选择对应JS variant，h5-js传递依赖同版本base-js。下载仓与其他外网 Maven 依赖共用 `https://mirrors.tencent.com/repository/maven/kuikly-open/`，独立Web构建不使用mavenLocal。Core annotations 也通过 `KuiklyDep` 显式对齐，防止 Chart 的旧传递依赖造成版本漂移。`2.31.0` 包含 Canvas DPR 修复；升级须重建 runtime / manifest / SRI，并验证高 DPI 图表、resize 和点击选择，见 [升级清单](../../../SETUP-zh_CN.md#31-升级-kuikly-版本一次改完清单)。

参考目录 `/Users/etkm/git_kuikly/KuiklyUI1008/core-render-web` 仅供分析，不参与编译或打包，不需要锁定其commit、提交或清理其修改。旧 `A2UI_WEB_RENDERER_DIR`、`A2UI_WEB_RENDERER_COORDINATE` 和对应Gradle属性已删除支持；残留配置会明确报错。manifest记录外网channel、实际版本坐标、renderer下载仓与依赖图，不再记录参考Git状态。

## 接入

安装打包文件或制品仓中的 `@kuikly-a2ui/web`，导入 `mount`，调用 `await mount(container, options)`。容器必须已连接 DOM，且具有非零宽高；也可显式传 `width/height`。完整示例见 `demo/index.html`。

实例支持 `writeStream/finishStream/applyMessages/reset/setTheme/clearTheme/setColorMode/resize/pause/resume/pickerResult/destroy`。`applyMessages` 不自动结束流。组件销毁时必须调用 `destroy`；调用可重复，其他销毁后操作报错。React/Vue 只管理 DOM 容器和生命周期，不承担 A2UI 组件渲染。

SDK runtime 按 URL 共享、懒加载；同页只支持一套 Kuikly runtime。已有其他 Kuikly 全局桥接时拒绝覆盖，应使用 KMP 统一编译方式。`runtimeUrl` 可指向同版本自托管/CDN文件，`nonce/integrity` 支持 CSP/SRI。CSP 必须允许对应脚本来源；不使用 eval。

可选 CSS 导入为 `@kuikly-a2ui/web/styles.css`。SDK不重置业务样式；业务应避免对全部 div/span 的强制样式。`setColorMode` 沿用公共核心，作用于共享 runtime 内全部实例，不是独立实例主题；`setTheme` 为实例覆盖。

通过 `onAction/onOpenUrl/onDataModelChanged/onContentHeightChanged/onError` 接收事件。SDK不自动跳转 URL，不内置 SSE、鉴权或服务器。同步平台请求通过 `onHostRequest(method,payload)` 回传 string/null；未接入的请求报错，不模拟成功。日期选择通过宿主处理请求后调用 `pickerResult`。完整自定义组件仍需后续扩展。

### 标准 18 组件

支持 `Text/Image/Icon/Video/AudioPlayer/Row/Column/List/Card/Tabs/Modal/Divider/Button/TextField/CheckBox/ChoicePicker/Slider/DateTimeInput`。`Tabs` 支持切换与动态标题/子树，隐藏页使用 inert/visibility 禁止误交互；`ChoicePicker` 对齐 checkbox 默认值、动态标签、单多选与过滤；`Modal` 使用 JS 平台专用 Kuikly 容器与 Web renderer 窗口扩展，避免默认 Core 的降级遮罩拦截。`Icon.name.svgPath` 使用安全 DOM SVG 路径而非占位字符，`Image` 保留标准 object-fit。Web 宿主属性通过源集级 `expect/actual` 能力隔离，只有 JS 开启 SVG、CSS fit、DOM hidden/媒体描述扩展；原生三端保留 glyph/注册图片 fallback、原生 resize 与可见性交互元数据，不因 Web 清空图标文本。

`Video`/`AudioPlayer` 使用真实 HTML 媒体元素、可用原生控制与可见错误；更新源会停止旧播放，reset/destroy 释放资源。日期宿主沿用 `onHostRequest('showDateTimePicker', payload)`，请求带唯一 `token`；确认调用 `pickerResult(tag, value, token)`，取消调用 `cancelPicker(tag, token)`，返回 boolean 表示请求是否仍有效。相同 tag 的连续请求必须携带 token，reset/destroy 或取消后的结果不回写。宿主需自行关闭旧选择 UI，SDK 不提供额外 `onPickerRequest`/`onPickerCancel` 回调。业务 `ka2ui-web` 已提供原生 date/time/datetime-local 模态选择器，支持 min/max、取消和明确清空，不将合法时区/秒强改为 `:00Z`。

### Kuikly Chart/Table

`createSurface.catalogId` 使用 `kuikly_a2ui_catalog_v1_0.json`；混合 Catalog 组件以 `@catalogId` 指定合法归属。`Chart` 复用公共 `A2UIChartView` → `KuiklyChart` Kotlin/JS → 浏览器真实 canvas，支持 `pie/doughnut/line/area/bar/scatter/radar`，无需额外 ECharts 依赖。数据形状、绑定、options 和 Action 遵循工程 Catalog；图形命中触发通用 Action，不额外制造选择明细。

`Table` 复用公共 Div/Text/Scroller，接收 columns 与二维字符串 rows；自动列宽、显式列宽、类型对齐、空单元格、固定表头及横纵滚动使用同一核心布局。未指定高度时随内容收缩，默认上限 320；默认行高和表头高均为 40，可用 options 或客户端主题覆盖。数据更新保留有效滚动位置，结构/尺寸变化限幅；reset/delete/destroy 释放视图。规范未提供排序、分页、编辑、冻结列，不宣称这些能力已支持。

颜色由客户端主题管理；服务端 Chart 数据与 Table options 不携带主题颜色。实例 `setTheme` 与 runtime 共享 `setColorMode` 的作用域不同。新增专项以真实像素、图形命中与鼠标滚轮验收，而非仅 canvas 存在；完整 Catalog styles/函数/四端视觉仍按 `docs/web-sdk-plan.md` 的剩余门槛处理。

### 双向 RPC

- `mount` 的 `rpcFunctions` 声明实例级函数元数据、调用权限和可选 JS 异步 `handler`；函数元数据进入公共核心 Catalog，JS handler 不注入全局注册表。
- `callAgentFunction(surfaceId, callFunction, options)` 返回 Promise；`callFunction` 包含 `@call/catalogId/args`，`options` 支持 `functionCallId/timeoutMs/signal`。`onRpcEnvelope` 将公共核心出站消息交给宿主原有传输，不改变 wire 协议。
- `handleRpc` 接收 `agentFunctionResponse` 和 `callRendererFunction`；后者通过实例 handler 执行并发出 `rendererFunctionResponse`。同步 typed 表达式不能用异步 handler 替代。
- `cancelSurfaceCalls` 取消所属 Surface 的调用；超时、AbortSignal、reset、destroy 会结束未完成 Promise。重复入站请求共享结果，冲突 callId 拒绝；重置或销毁后的迟到 handler 结果不回写。

## 验证与打包

- `npm test`：1项 SSR import 契约通过。
- alpha.5 新增 Chart19项和Table11项，表头恢复前50项真实 Chromium 测试全部通过；含无Action横纵滚轮、绑定/取消Action、固定表头、更新/尺寸限幅与table_cell字体，不使用CSS注入、force点击或偏移赋值绕过。
- 最新默认表头和行高均40，显式headerHeight44和客户端主题覆盖不变；已重建/打包/安装，公共JVM452项451过仅既有Golden失败，业务236单测/162浏览器组件通过。SDK省略options测试已精确更新40/40/120，但本轮50项Playwright重跑被旧输出清理门槛阻断，未把恢复前结果当作恢复后通过；详见既有方案。
- `npx playwright install chromium`：首次安装测试浏览器。
- `npm run test:browser`：alpha.4 的原 20 项真实 Chromium 测试通过，覆盖可选 `@checks.message`、结构化校验消息优先与错误恢复，并保留完整卡片、JSON 编辑、切换、Action、双实例生命周期与双向 RPC；新增可控 WAV 音频和浏览器录制 WebM 的实际播放/解码、媒体源更新、错误反馈、reset/destroy 资源释放，以及日期 token 连续请求/取消/重置/销毁隔离。业务侧另用 harness 的 100 份正式组件语料及 37 项内容/交互测试验收 Basic18，不用 SDK 原测试数量冒充组件覆盖率。
- `npm run demo`：同步工程现有语料并启动本机 `http://127.0.0.1:4178/` 完整卡片预览。默认显示咖啡订单，可切换登录表单、联系人、商品、聊天消息、填写联系信息、深圳天气、阳台山登山攻略、图表和订单明细表。支持编辑messages JSON后重渲染、恢复示例、宽度/主题调整和事件查看；内容高度由SDK回调同步，不以固定小容器裁剪。
- 直达某张卡片：`/?card=product-card`、`/?card=contact-form`、`/?card=shenzhen-weather`、`/?card=yangtaishan-hiking` 或 `/?card=order-table`；最小双实例冒烟页保留在 `/demo/smoke.html`。使用已有服务时可先运行 `node scripts/sync-demo.mjs` 同步语料，再刷新首页。
- Android 共用语料读取自 `androidAppForTest/src/main/assets/v1_0/` 下的 `a2ui_examples` 和 `a2ui_pages`，不改 canonical JSON；生成文件不进入 npm 发布包。远程图片可能受网络/CSP影响，页面有提示；URL操作和购买/登录只记录事件，不自动执行实际业务。
- `npm pack`：先完成 build；prepack 校验版本、文件和 SRI。不上传远端。

## 发布

优先企业 npm 制品仓，开源后可申请 npm scope 并发布公开版本。发布独立于构建，需要显式设置 `A2UI_PUBLISH_REGISTRY`，并使用匹配的 `npm publish --registry=<HTTPS仓库地址>`。实验版发布另外要求 `A2UI_ALLOW_EXPERIMENTAL_PUBLISH=1`。不得把实验版当作完整四端兼容版本。

Maven KMP 产物沿用外网A2UI发布配置；独立 Web settings 可构建JS publication，POM依赖真实的同版本h5-js/base-js，不再引用源码开发模块。消费这些KMP产物的业务也需要配置上述外网Kuikly release下载仓。CDN可选上传runtime和manifest，使用不可覆盖的版本目录与HTTPS/CORS/缓存策略，不上传source map。

本包包含上游 KuiklyUI 许可证及声明。KuiklyUI 许可证对增加动态代码加载/热更新能力有专项限制；本阶段不提供业务代码热更新。正式分发前仍须审阅许可证与第三方声明。

总体方案、能力边界和实施记录见 `../../docs/web-sdk-plan.md`。
