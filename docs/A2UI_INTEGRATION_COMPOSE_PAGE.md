# A2UI 接入指南 · Compose Page

> 适用于宿主页继承 **Kuikly `ComposeContainer`**，希望在现有 Composition 中直接渲染 A2UI 的场景。入口为 `A2UIComposeController` + `A2UIComposeSurface`，依赖新增的 **`a2ui-compose`** 模块。这里的 Compose 是 **Kuikly Compose**，不是 Android Jetpack Compose UI，也不是把旧 `A2UISurface { }` / `A2UISurfaceView` 包装成 Composable。

参考工程：[Android Compose App](../androidAppForComposePage)、[iOS Compose App](../iosAppForComposePage) 和业务 KMP 模块 [`demo`](../demo)。组件、布局和平台能力的详细边界见 [A2UI_COMPOSE_INTEGRATION.md](A2UI_COMPOSE_INTEGRATION.md)。

## 目录

1. [选型与模块关系](#选型与模块关系)
2. [版本与依赖](#版本与依赖)
3. [最小 Compose 页面](#最小-compose-页面)
4. [Android 接入](#android-接入)
5. [iOS 接入](#ios-接入)
6. [消息、Action 与 RPC](#消息action-与-rpc)
7. [自定义组件与双向绑定](#自定义组件与双向绑定)
8. [主题、状态与生命周期](#主题状态与生命周期)
9. [资源文件与平台能力](#资源文件与平台能力)
10. [HarmonyOS 与 Web 边界](#harmonyos-与-web-边界)
11. [发布与验收](#发布与验收)
12. [参考实现与常见问题](#参考实现与常见问题)

## 选型与模块关系

| 宿主 | 接入方式 | 文档 |
| --- | --- | --- |
| Kuikly Compose Page | `A2UIComposeController` + `A2UIComposeSurface` | 本文 |
| Kuikly DSL Pager，需要共享 Flex 树 | `A2UISurface { }` | [Kuikly Page](A2UI_INTEGRATION_KUIKLY_PAGE.md) |
| 原生 Activity / UIViewController / ArkTS 页面 | 平台 `A2UISurfaceView` | [Native Page](A2UI_INTEGRATION_NATIVE_PAGE.md) |
| 同一 App 同时有 Native 和 Kuikly DSL 页 | 合并原有平台依赖 | [Both Pages](A2UI_INTEGRATION_BOTH_PAGES.md) |

```text
业务 KMP 模块（@Page + ComposeContainer）
  ├── a2ui-compose
  │     ├── api(a2ui)：协议、模型、绑定、主题、RPC、共享语义运行时
  │     └── api(Kuikly compose)：Composition、布局、控件、Canvas
  └── Kuikly core-annotations / core-ksp：页面注册
        ↓ 单一业务 Kotlin framework / Android 业务模块
Android KuiklyBaseView / iOS KuiklyRenderViewControllerBaseDelegator
        ↓
A2UIComposeSurface：直接进入宿主 Composition
```

`a2ui` 中的共享会话负责协议事务；Compose 与旧 DSL/native 分别布局。**Compose 不使用旧 Applier/Flex 子树，不需要仅为 A2UI 接入而添加 `a2ui-render-android` 或 `OpenKuiklyA2UIIOSRender`。** 同一 App 还使用 Native/DSL 页时，仍为那些页面保留其依赖和初始化，不能共用可变 controller/session。

## 版本与依赖

### 1. 版本和渠道

| 项目 | 主线默认值 | 说明 |
| --- | --- | --- |
| Kotlin / Compose compiler plugin | `2.1.21` | 使用匹配的 compiler，不以其它源码 checkout 推导 API |
| A2UI Maven 版本 | `1.0.0-2.1.21` | `a2ui`、`a2ui-compose` 和 Android renderer 统一由 `A2uiVersion` 计算 |
| Kuikly Maven 版本 | `2.30.0-2.1.21` | 由 `KuiklyDep` 计算，可被统一配置覆盖 |
| iOS Kuikly render Pod | `2.30.0` | CocoaPods 版本不带 Kotlin 后缀 |
| Android SDK / iOS | SDK minSdk 21 / iOS 15.0 | Android 示例 App minSdk 为 24，不等于 SDK 最低版本 |
| JDK | `17` | Java 字节码目标 1.8 不等于构建 JDK 8 |

`kuikly.maven.channel` 统一选择下载与 A2UI Maven 发布地址：

| 渠道 | A2UI group | Kuikly group | Maven 地址 |
| --- | --- | --- | --- |
| open | `com.tencent.kuikly-a2ui-open` | `com.tencent.kuikly-open` | `https://mirrors.tencent.com/repository/maven/kuikly-open/` |
| internal | `com.tencent.kuikly-a2ui` | `com.tencent.kuikly` | `https://mirrors.tencent.com/repository/maven/kuikly/` |

本仓库通过唯一 `MavenConfig.getRepoUrl(project)` 和 `exclusiveContent` 路由；**没有 Compose 专属仓库、Release/Snapshot 分仓或生产 Maven Local 兜底**。下游按所选渠道配置仓库与一致的 group。产物消费前先确认所选版本的 `a2ui-compose`、`a2ui` 和匹配 Kuikly 依赖已发布，文档中的版本不证明远程仓库已存在该产物。

### 2. 业务 KMP 依赖

主线的 Gradle Kotlin DSL 示例，版本变量按上表或统一版本管理填入：

```kotlin
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
    id("com.google.devtools.ksp")
}

kotlin {
    androidTarget()
    iosArm64()
    iosX64()
    iosSimulatorArm64()
    sourceSets.commonMain.dependencies {
        implementation("com.tencent.kuikly-a2ui-open:a2ui-compose:$a2uiVersion")
        implementation("com.tencent.kuikly-open:core-annotations:$kuiklyVersion")
    }
}

dependencies {
    add("kspCommonMainMetadata", "com.tencent.kuikly-open:core-ksp:$kuiklyVersion")
}
```

这是依赖片段，不替代业务模块自己的 Android library、CocoaPods/framework、KSP target 配置。完整双 buildfile 和 KSP 配置参考 [`demo/build.2.1.21.gradle.kts`](../demo/build.2.1.21.gradle.kts)。`a2ui-compose` 已以 `api` 传递依赖 `a2ui` 与 Kuikly `compose`；不必为了渲染重复声明 Android Compose UI/Material。

本仓库开发使用 `implementation(A2uiDep.a2uiCompose(project))`；需要向 Swift 导出公共类时，业务模块采用 `api` 和既有 framework export 配置。`a2ui.useSource=true` 选择工程模块，`false` 选择对应 Maven 坐标；`kuikly.useSource` 独立控制上游依赖。见 [SETUP-zh_CN.md](../SETUP-zh_CN.md)。

## 最小 Compose 页面

下面的页面可以放入已完成 Kuikly 页面注册和 Compose compiler 配置的业务 KMP 模块。示例 controller 由 Pager 拥有，异步完成使用 Kuikly timer 回到所属 Context；不创建第二个 Scene。

```kotlin
package sample

import com.tencent.kuikly.a2ui.compose.A2UIComposeController
import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.compose.A2UIComposeSurface
import com.tencent.kuikly.compose.ComposeContainer
import com.tencent.kuikly.compose.setContent
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.core.annotations.Page
import com.tencent.kuikly.core.datetime.DateTime
import com.tencent.kuikly.core.timer.clearTimeout
import com.tencent.kuikly.core.timer.setTimeout

@Page("MyComposePage")
class MyComposePage : ComposeContainer() {
    private val timers = mutableSetOf<String>()
    private var destroyed = false
    private lateinit var controller: A2UIComposeController

    override fun willInit() {
        super.willInit()
        val registry = A2UIComposeRegistry.Builder()
            .standardComponents()
            .tableComponent()
            .chartComponent()
            .build()
        controller = A2UIComposeController(
            registry,
            clock = { DateTime.currentTimestamp() },
            dispatch = { task ->
                if (!destroyed) {
                    var id = ""
                    id = setTimeout(pagerId, 0) {
                        timers.remove(id)
                        if (!destroyed) task()
                    }
                    timers.add(id)
                }
            },
        )
        controller.runtime.emitWireMessage = { json -> println(json) }
        controller.runtime.onProtocolError = { error -> println(error) }
        controller.onStreamError = { error -> println(error) }
        controller.loadInitialMessages(listOf(
            """{"version":"1.0","createSurface":{"surfaceId":"hello","catalogId":"kuikly_a2ui_catalog_v1_0.json"}}""",
            """{"version":"1.0","updateComponents":{"surfaceId":"hello","components":[{"id":"root","component":"Text","text":"Hello Compose Page","styles":{"fontSize":20}}]}}""",
        ))
    }

    override fun created() {
        super.created()
        setContent { A2UIComposeSurface(controller, Modifier.fillMaxWidth()) }
    }

    fun onChunkOnContext(chunk: String) { controller.writeStream(chunk) }
    fun onStreamDoneOnContext() { controller.finishStream() }

    override fun pageWillDestroy() {
        destroyed = true
        timers.forEach(::clearTimeout)
        timers.clear()
        controller.close()
        super.pageWillDestroy()
    }
}
```

调用 `onChunkOnContext()` 的传输层必须先切回这个 Pager 的合法 Kuikly Context。上例 `dispatch` 是 controller 异步完成调度器，不会自动把所有公开方法变为线程安全；不要在网络线程直接修改 controller，也不要把 Context 无条件替换为 `Dispatchers.Main`。

- `standardComponents()` 注册当前支持的标准组件，不包含默认未安装的音频或视频。
- Kuikly catalog 的 Table/Chart 必须显式 `tableComponent()` / `chartComponent()`；未注册会报告协议错误，不回退到旧 DSL。
- 根组件 ID 为 `root`。宽高由宿主 Modifier 约束；同轴无限尺寸的列表应由外层滚动容器管理。
- 跨 Lazy item 离屏保留 surface 使用 Pager 拥有的 controller；简单挂载级场景可用 `rememberA2UIComposeController()`，其离开 Composition 时自动 `close()`。

## Android 接入

### 1. 宿主依赖与初始化

```kotlin
dependencies {
    implementation(project(":mybiz"))
    implementation("com.tencent.kuikly-open:core-render-android:$kuiklyVersion")
}
```

业务模块负责 A2UI/Compose 依赖和页面代码。App 开启 `android.useAndroidX=true`；图片、字体等 Kuikly 平台 adapter 按宿主能力安装。**纯 Compose Surface 不依赖 `a2ui-render-android`，不要为它调用 `A2UIAndroidNativeMethodHandler.install()` 或注册 Android A2UI 全局扩展**；容器直接沿用 `KuiklyBaseView(this)`，已有业务 delegate 也保持原样。

若同一 App 另有旧 DSL 嵌入页，仅为该路径在 `Application.onCreate()` 调用一次 `A2UIAndroidNativeMethodHandler.install(this)`；它自动向 `KuiklyRenderExtensionRegistry` 注册内部 `A2UIRenderExtension`，页面本地 factory 优先、全局扩展兜底。**DSL 业务原图 1 不需要改成图 2**：保留自己的 `contextCodeHandler.openPage(container, moduleName, pageName, pageData)` → `KuiklyRenderViewBaseDelegator.onAttach(...)`，不更换 delegator 或包装 delegate；`KuiklyBaseView` 只是可选便捷封装，不是 A2UI 必须，也不为 DSL 返回新增它的 `onBackPressed()` 方法。示例业务 handler 与生命周期见 [Kuikly Page 指南](A2UI_INTEGRATION_KUIKLY_PAGE.md#3-activity-中加载-kuikly-页面)，下游可复用自己的 handler；Android JVM 的 moduleName/contextCode 使用 `""`，保留业务原有加载方式。该 DSL 路径仍必须保留 install 和 SDK 全局 fallback，与 delegator 独立。这种混合接入需要包含新 registry/factory API 的 SDK 和配套 A2UI renderer；SDK 发布版本尚未确认，当前使用包含该 API 的源码，不把现有版本占位符视为扩展 API 的支持承诺。纯 Compose 接入不因此增加该版本前提，下文纯 Compose 的 `KuiklyBaseView` 挂载方式不变。

### 2. 挂载与卸载

沿用 Kuikly `KuiklyBaseView` 加载 `@Page`：

```kotlin
val view = KuiklyBaseView(this)
container.addView(view, FrameLayout.LayoutParams(
    FrameLayout.LayoutParams.MATCH_PARENT,
    FrameLayout.LayoutParams.MATCH_PARENT,
))
container.post {
    view.onAttach(
        contextCode = "",
        pageName = "MyComposePage",
        pageData = emptyMap(),
        size = Size(container.width, container.height),
        assetsPath = null,
    )
}
```

片段所需类型为 `com.tencent.kuikly.core.render.android.expand.KuiklyBaseView`、`android.widget.FrameLayout`、`android.util.Size`。Activity 的 `onResume` / `onPause` 转发给 view；`onDestroy` 调用 `onDetach()` 并清除引用。先取得有效容器尺寸，再挂载。

参考 [`ComposePageDemoActivity.kt`](../androidAppForComposePage/src/main/java/com/tencent/kuikly/a2ui/demo/ComposePageDemoActivity.kt)。外部 pageName 应通过业务白名单解析；本仓库 [`ComposePageRoutes.kt`](../androidAppForComposePage/src/main/java/com/tencent/kuikly/a2ui/demo/ComposePageRoutes.kt) 只允许真实 Compose 页面，六个旧别名也只映射到 Compose 复刻页。

## iOS 接入

### 1. 单一 Kotlin framework

业务 KMP 模块把页面、`a2ui-compose` 和共享 `a2ui` 链接到**一个业务 framework**。本仓库是 `A2UIDemo.framework`，Podfile 只消费：

```ruby
platform :ios, '15.0'
target 'MyComposeApp' do
  use_modular_headers!
  pod 'mybiz', :path => '../mybiz'
  pod 'OpenKuiklyIOSRender', '2.30.0'
end
```

`mybiz` 是业务模块生成的 podspec，不是本仓库发布的 SDK Pod。需要调用 Swift 导出的 Compose/主题接口时，按业务 framework 的 export 规则配置；不要额外链接另一份包含相同 Kotlin 类的 `A2UICore.framework`。**`a2ui-compose` 没有独立 Compose Pod 发布入口**，其 iOS KLIB 经 KMP 业务模块消费。

本仓库的 [`Podfile`](../iosAppForComposePage/Podfile) 使用统一 `kuikly_cocoapods` helper 选择上游版本/源码路径，没有 `OpenKuiklyA2UIIOSRender`。运行：

```bash
(cd iosAppForComposePage && bash setup.sh)
open iosAppForComposePage/A2UIComposeApp.xcworkspace
```

### 2. UIViewController 挂载

沿用 `KuiklyRenderViewControllerBaseDelegator`，不是原生 `A2UISurfaceView`。**纯 Compose 应用不添加 `OpenKuiklyA2UIIOSRender`，也不调用 `A2UIIOSRuntime.install()`**；同一应用还含 Native/DSL 页时，仅为这些页在 AppDelegate 配置 Kuikly adapters 后、自定义注册前安装一次。这是无参数安装入口，不接受 `pageName` / `frameworkName` 且不预热页面；保留业务 `fetchContextCode`、原 delegator 和生命周期，由配套 SDK 自动注册页面并在 Context 启动前同步 native 注册项。新安装 API 与 SDK 能力尚未发布时使用匹配源码，不把下文既有 Pod 版本视为已包含新 API。

纯 Compose 宿主示例：

```swift
import UIKit
import OpenKuiklyIOSRender

let exists = KuiklyBaseView.isPageExist(withPageName: "MyComposePage", frameworkName: "MyBiz")
precondition(exists)
let delegator = KuiklyRenderViewControllerBaseDelegator(pageName: "MyComposePage", pageData: [:])
delegator.delegate = self
delegator.viewDidLoad(with: container)
```

控制器持有 delegator，实现其 delegate 的 `fetchContextCode`，回调业务 framework 名（不带 `.framework`），并转发 `viewDidLayoutSubviews`、appear/disappear 生命周期。完整可编译实现见 [`ComposePageDemoViewController.swift`](../iosAppForComposePage/Sources/ComposePageDemoViewController.swift)。

Swift/ObjC 配置 Kotlin 默认主题、Icon 或函数时，使用 `KuiklyRenderThreadManager.performOnContextQueue(_:sync:)`；UI 提示再 `DispatchQueue.main.async`。本仓库的 [`A2UIComposeIosHost.kt`](../demo/src/iosMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/A2UIComposeIosHost.kt) 是**示例业务导出层，不是 `a2ui-compose` SDK API**，可参考但不能假设下游依赖里自带此类。

## 消息、Action 与 RPC

| 操作 | 语义 |
| --- | --- |
| `applyMessage(Map<String, Any?>)` | 输入解析后的单个 wire envelope，不传内部 `A2UIMessage` |
| `writeStream(String)` | 输入连续 JSON 对象流，支持任意分块；不是顶层 JSON 数组 |
| `finishStream()` | 结束当前输入段，报告截断并清空解析缓冲，保留当前 surface，可继续更新 |
| `loadInitialMessages(chunks, finish)` | 仅空且尚未挂载的 controller；逐消息独立提交，只合并首次 Compose State 应用 |
| `reset()` | 清除 surface、流、资源及保留状态，旧 handle/writer 失效，可重新创建 |
| `close()` | 终止 controller，幂等清理，不可再输入 |

每个 envelope 包含 `version:"1.0"` 和一个命令。协议失败保留此前提交，不把多条消息变为一个大事务。

- `runtime.emitWireMessage` 输出完整 action/RPC/error JSON。业务层负责上传、鉴权、路由和网络，SDK 不建立 Agent 连接。
- `runtime.onProtocolError` 与 `controller.onStreamError` 分别观察协议/解析错误；不要只监听 UI 日志。
- `scope.dispatchAction()` 使用当前实例与最新绑定值，并发送 wire；不要同时再手动发同一 action。
- 本地函数使用共享函数 descriptor/registry 和 `runtime.invokeLocalFunction`；远程函数设置 `runtime.onRpcRequest` / `onRpcCancel`，响应送回该 controller。需要自行按 surface/实例路由。
- 宿主无新输入时仍需 timer 调用 `runtime.expireRpcRequests()`；异步响应必须经 Context 调度，重建后的旧请求不能更新新实例。
- `runtime.onSnapshotChanged` 已由 controller 占用以更新 Compose State，业务**不要覆盖**。观察模型使用业务传输记录或读取 `runtime.snapshot()`；当前没有与旧 DSL `dataModelChanged` 完全等价的自动整模型上传回调。

## 自定义组件与双向绑定

注册业务 Composable，而非旧 creator 或 `A2UISurfaceView`：

```kotlin
import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.compose.material3.TextField

val registry = A2UIComposeRegistry.Builder()
    .standardComponents()
    .register("my_catalog.json", "MyInput", mapOf("value" to "string")) { scope ->
        TextField(
            value = scope.properties["value"] as? String ?: "",
            onValueChange = { value ->
                if (scope.interactionEnabled() && scope.writeProperty("value", value) != null) {
                    scope.dispatchAction()
                }
            },
            modifier = scope.modifier,
        )
    }
    .build()
```

对应 catalog 必须声明 `MyInput` 和属性，创建 surface 使用匹配 catalogId；组件属性应是精确 path binding，例如 `"value":{"@path":"/name"}`。`updateDataModel` 驱动模型到 UI；`writeProperty()` 驱动 UI 到模型。

- 可写类型为 `string`、`number`、`boolean`、`stringList`、`json`，不是任意强转；字面量和表达式不自动变为可写路径。
- writer 校验路径、类型、token 与活实例。组件换代、解绑或删除后，旧 writer 拒写；同路径只改值不等于 token 自动失效。
- `writeProperty()` 返回 null 可能是无 token、拒绝或同值 no-op；不要据此伪造成功/action。日期同值确认等纯 UI 关闭逻辑应单独处理。
- `scope.Children()` / `ChildAt()` / `Slot(originalComponentId)` 渲染当前 A2UI 子树；同一 handle 同时只能挂载一次。存在重复原 ID 时使用 `ChildAt()`，不要自行查图创建第二棵树。
- 替换已注册标准组件必须 `override()`，新组件用 `register()`；自定义 `validate` 在候选事务内检查属性和主题，抛错拒绝错误提交。

## 主题、状态与生命周期

### 1. 默认继承和局部覆盖

- `A2UITheme.setDefaultTheme(tokensJson)`：全局默认主题；同值成功输入不重复解析。不要在每个 surface 上复制整份默认 tokens。
- `A2UITheme.setColorMode("light" / "dark")`：全局日夜模式。
- `controller.runtime.setTheme(patchJson)`：单实例覆盖；`clearTheme()` 恢复全局继承，不影响其它 controller。
- `LocalA2UITheme` 在 Surface 内提供实例 resolver，保留业务自己的 CompositionLocal。不要使用协议已拒绝的 `createSurface.theme`。

上述操作在 Context 执行，非法主题不覆盖成功主题。与旧 DSL 使用同一共享主题定义，但不把旧平台 facade 当作 Compose 入口。

### 2. 状态与资源所有权

纯 UI 状态可用稳定 `A2UIComposeStateKey<T>` + `scope.retainedState()`，活实例离屏后可恢复；inputs 变化和实例换代会重置。不要保存 View、Context、Painter 或 Job。

一次性异步资源用 `scope.ResourceEffect()`，完成通过 `lease.complete { ... }`；持续播放器/订阅用 `scope.MountEffect()`，回调自行回 Context 并检查挂载存活。资源后端必须实现真实 cancel。离屏、inputs 改变、删除/reset/close 会释放；UI 状态保留不等于挂载资源保留。

Pager 销毁时取消业务网络/timer，再 `close()`。单 controller 对应独立 runtime；wire surfaceId 相同不代表两个 controller 共享状态。

## 资源文件与平台能力

- JSON、主题和 Icon 保持同源，禁止为了 Compose 渲染改协议样例或偷偷缩减属性。使用 [`sync_demo_assets.sh`](../sync_demo_assets.sh) 复制，`python3 scripts/check_formal_demo_assets.py` 与 `python3 scripts/generate_demo_asset_manifest.py --check` 验证。
- iOS 使用 folder reference 打包 `a2ui_components`、`a2ui_custom_components`、`a2ui_custom_functions`、`a2ui_icons`、`v1_0`，不能扁平化文件名。新增 App 的 `project.yml` / `setup.sh` 已接入统一复制链。
- HTTP 图片后端使用 `LocalA2UIComposeImageSourceLoader`；字体与 Markdown 链接分别由 `LocalA2UIFontResolver`、`LocalA2UIMarkdownLinkHandler` 提供策略。Bundle/asset 路径要限额、校验目录边界，不把任意服务器字符串当本地文件路径。
- iOS Kuikly 图片渲染仍需要正确的 component expand handler。新 App 复用 [`A2UIComponentExpandHandler.m`](../iosShared/Sources/A2UIComponentExpandHandler.m)；这属于宿主图片契约，不是重新引入旧 A2UI renderer。
- Audio 默认不注册；显式使用 `androidAudioComponent()` / `iosAudioComponent()` 或 `audioComponent(factory)`。平台会话/焦点可选择显式管理，后台播放和通知仍由宿主负责。
- Video 当前没有完整纯 Compose 画面后端，不能用占位图冒充支持。iOS 示例 Web 使用真实 Compose 原子节点承载 `WKWebView`；这是示例平台扩展，不是通用 SDK 默认 Web 组件。
- 日期/Modal 使用 Compose 弹层；目前支持取消、确认、外部关闭，保留 SDK modal 生命周期和宽度规则，不调用旧 native picker。

## HarmonyOS 与 Web 边界

`a2ui-compose/build.2.0.ohos.gradle.kts` 配置 `ohosArm64`，依赖共享 `a2ui` 和 Kuikly Compose；该工具链没有 Compose Android target。本仓库尚无 `ohosAppForComposePage`，OHOS 特殊 Kotlin/compiler、平台扩展与设备运行需要单独验收，不能照搬 Android/iOS 成功结果。

OHOS 纯 Compose 不引入旧 renderer，也不调用 `A2UIOhosRuntime.install()`。同时包含 Native/DSL 的应用才在 Ability `onCreate` 完成 adapters 后、自定义注册前调用一次该无参数幂等入口；它只安装 native 扩展与缓存，不预热业务 Page。普通业务 NativeManager 保留 `loadNative` → `Napi.initKuikly()`，页面保留原 `pageName` / `pageData` / delegate、标准 callback 和 cleanup，不 wrap、回放或页面 bind。SDK 的 native load-ready 同步缓存并自动生命周期清理；native 优先、ArkTS 页面本地 factory 优先，稳定专属名称的上层 factory 读取实时注册项保证后续变化可见。generic API / 扩展 bootstrap 由 library 和 KSP generic provider 自动注册，不手写 17 类专属 NAPI 或 `RootA2UI*`；须升级匹配 SDK / `core-ksp`，重新生成并重新链接唯一业务 `libshared.so`，不新增 `libA2UI.so` 或复制 KMP singleton；新 API 未发布时不猜版号。现有 `KuiklyPageComposeDemoPage` / `ComposeSampleWithA2UI` 是 Compose 嵌入 DSL 页面，不是本页纯 Compose 入口，保留原页面但不用包装。

本模块没有 JS/Web Compose target，不进入 Web npm SDK；Web 沿用现有 renderer。Native/iOS Pod/OHPM 专用发布流程不因新增 KMP 模块而增加虚构 Compose Pod 或 npm 包。

## 发布与验收

发布入口已支持 `a2ui-compose`，`all` 包含 `a2ui`、`a2ui-compose`、`a2ui-render-android`。三者版本/渠道统一；完整 target、产物内容门禁与远程发布要求见 [`publish/README.md`](../publish/README.md)。

```bash
# 仅本地发布，不上传；主线完整矩阵需要可用 Android SDK 和 macOS/Xcode
bash publish/2.1.21_publish.sh a2ui-compose publishToMavenLocal
# OHOS 使用匹配的特殊工具链，不代表当前环境已验证
bash publish/2.0_ohos_publish.sh a2ui-compose publishToMavenLocal

# 同仓源码回归
./gradlew -Pkuikly.useSource=false -Pa2ui.useSource=true \
  :a2ui:testDebugUnitTest :a2ui-compose:testDebugUnitTest :demo:testDebugUnitTest
node --test scripts/a2ui-compose-app.test.mjs scripts/a2ui-ios-compose-app.test.mjs
python3 -m unittest discover -s publish/tests
```

本文最小页面与 registry 示例已提取到业务模块通过 Android 编译，临时验证源码已删除；三模块回归共 800 项通过（SDK 599、Compose 175、demo 26），发布测试 31 项、文档/架构守卫 34 项通过。open/2.1.21 完整五项 Maven publication 已生成到 `.codebuddy/maven-docs-compose` 并通过 `--matrix mainline` 内容门禁；internal/OHOS 实际产物和远程上传未验收。

2026-12-24 新 iOS App 验收包含 4 项宿主单测和 22 项 UI 回归，旧 App 4 项通过；模拟器、generic iOS arm64 构建与三架构 Kotlin 编译通过。已覆盖图表清空、日期同值/修改确认、主题弹层内外关闭、绑定、Icon、Web 等。**这不是实体设备运行、手动 VoiceOver、逐页像素级一致性或远程 Maven 上传验收。** Android 性能对比使用带采样的页面创建指标，不等于无采样首帧。

## 参考实现与常见问题

| 用途 | 文件 |
| --- | --- |
| Pager 生命周期、消息输入、同源资源 | [A2UIComposeReplicaSupport.kt](../demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/A2UIComposeReplicaSupport.kt) |
| 卡片/图表/表格/天气/RPC 复刻 | [A2UIComposeReplicaPages.kt](../demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/A2UIComposeReplicaPages.kt) |
| Compose 自定义组件及五类型绑定 | [A2UIComposeCustomDSLPage.kt](../demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/A2UIComposeCustomDSLPage.kt) |
| Android 挂载与白名单 | [androidAppForComposePage](../androidAppForComposePage) |
| iOS framework/资源/主题与白名单 | [iosAppForComposePage](../iosAppForComposePage) |
| 发布配置与内容门禁 | [publish](../publish/README.md) |

- **仍使用 `KuiklyBaseView` 是否就不是 Compose？** 它是宿主；判断内容是否继承 `ComposeContainer` 并调用 `A2UIComposeSurface`，不能仅看宿主类名。
- **旧 `ComposeSampleWithA2UI` 是否可直接迁移？** 旧页面包含 DSL Surface 桥接，专用 Compose App 使用 `A2UIComposeWeatherDemo` 同源复刻，旧路由不作为纯 renderer 入口。
- **列表覆盖顶部按钮？** 为原生滚动节点提供独立布局容器，参考 Chart 页的加权 `Box` 包裹 `LazyColumn`；不要改按钮坐标或用测试绕过覆盖。
- **挂载后无内容？** 核查页面注册/framework 名、有限容器尺寸、`root` 组件、catalog 与 registry、协议错误、Context 调度及依赖版本。不要回退到旧 Surface 掩盖错误。
