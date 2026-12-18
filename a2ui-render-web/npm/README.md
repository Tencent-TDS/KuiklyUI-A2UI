# Kuikly A2UI Web SDK（实验版）

此包将 Kotlin/JS A2UI 公共核心与 Kuikly Web renderer 统一链接。不是官方 React A2UI renderer 的包装。当前为 `1.0.0-alpha.1`，不代表全部 Catalog、RPC 或四端视觉能力已验收。

## 本地构建

在本目录运行 `npm ci`，然后设置 `A2UI_WEB_RENDERER_DIR` 为含 `core-render-web/base` 和 `core-render-web/h5` 的 Kuikly checkout，运行 `npm run build`。macOS 构建脚本选择 JDK 17；其他系统请预先配置兼容的 `JAVA_HOME`。使用 Gradle Wrapper，首次构建需要下载 Kotlin/JS/webpack 依赖。

本机参考：`A2UI_WEB_RENDERER_DIR=/Users/etkm/git_kuikly/KuiklyUI1008 npm run build`。

也可配置经过验证的 `A2UI_WEB_RENDERER_COORDINATE` 使用上游 Maven renderer；目前没有默认猜测坐标。源码模式不修改上游 checkout，产物位于当前工程的 build 目录。manifest 记录实际 Core 版本、renderer commit 和 dirty 状态；正式发布需要锁定兼容来源。

## 接入

安装打包文件或制品仓中的 `@kuikly-a2ui/web`，导入 `mount`，调用 `await mount(container, options)`。容器必须已连接 DOM，且具有非零宽高；也可显式传 `width/height`。完整示例见 `demo/index.html`。

实例支持 `writeStream/finishStream/applyMessages/reset/setTheme/clearTheme/setColorMode/resize/pause/resume/pickerResult/destroy`。`applyMessages` 不自动结束流。组件销毁时必须调用 `destroy`；调用可重复，其他销毁后操作报错。React/Vue 只管理 DOM 容器和生命周期，不承担 A2UI 组件渲染。

SDK runtime 按 URL 共享、懒加载；同页只支持一套 Kuikly runtime。已有其他 Kuikly 全局桥接时拒绝覆盖，应使用 KMP 统一编译方式。`runtimeUrl` 可指向同版本自托管/CDN文件，`nonce/integrity` 支持 CSP/SRI。CSP 必须允许对应脚本来源；不使用 eval。

可选 CSS 导入为 `@kuikly-a2ui/web/styles.css`。SDK不重置业务样式；业务应避免对全部 div/span 的强制样式。`setColorMode` 沿用公共核心，作用于共享 runtime 内全部实例，不是独立实例主题；`setTheme` 为实例覆盖。

通过 `onAction/onOpenUrl/onDataModelChanged/onContentHeightChanged/onError` 接收事件。SDK不自动跳转 URL，不内置 SSE、鉴权或服务器。同步平台请求通过 `onHostRequest(method,payload)` 回传 string/null；未接入的请求报错，不模拟成功。日期选择通过宿主处理请求后调用 `pickerResult`。完整自定义组件和 RPC 入站 API 后续补齐。

## 验证与打包

- `npm test`：SSR import 契约。
- `npx playwright install chromium`：首次安装测试浏览器。
- `npm run test:browser`：真实 runtime 双实例渲染、Action、reset、resize、destroy 与 remount。
- `npm run demo`：本机 `http://127.0.0.1:4178`。
- `npm pack`：先完成 build；prepack 校验版本、文件和 SRI。不上传远端。

## 发布

优先企业 npm 制品仓，开源后可申请 npm scope 并发布公开版本。发布独立于构建，需要显式设置 `A2UI_PUBLISH_REGISTRY`，并使用匹配的 `npm publish --registry=<HTTPS仓库地址>`。实验版发布另外要求 `A2UI_ALLOW_EXPERIMENTAL_PUBLISH=1`。不得把实验版当作完整四端兼容版本。

Maven KMP 产物沿用 A2UI 发布配置；独立 Web settings 可构建 JS publication。源码 renderer 模式的 KMP renderer 依赖是本地开发模块，不能直接作为可消费的远端 Maven发布；正式 Maven发布需要使用上游真实Maven坐标。CDN可选上传 runtime和manifest，使用不可覆盖的版本目录与HTTPS/CORS/缓存策略，不上传source map。

本包包含上游 KuiklyUI 许可证及声明。KuiklyUI 许可证对增加动态代码加载/热更新能力有专项限制；本阶段不提供业务代码热更新。正式分发前仍须审阅许可证与第三方声明。

总体方案、能力边界和实施记录见 `../../docs/web-sdk-plan.md`。
