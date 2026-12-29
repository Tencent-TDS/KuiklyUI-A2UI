# A2UI 接入指南 · 同一 App 中同时接入 Native 页 & Kuikly 页

> 适用于**一个 App 里同时存在两类页面**：一部分是原生页（`Activity` / `UIViewController` / ArkTS `@Entry`），一部分是 Kuikly DSL Pager 页。二者都要能接入 A2UI。

本文档**只讲**依赖合并要点和平台陷阱。**接入代码**请查阅：

- [A2UI 接入指南 · Native 页面](A2UI_INTEGRATION_NATIVE_PAGE.md)
- [A2UI 接入指南 · Kuikly 页面](A2UI_INTEGRATION_KUIKLY_PAGE.md)

若同一 App 还包含纯 Kuikly Compose 页，另按 [Compose Page 接入指南](A2UI_INTEGRATION_COMPOSE_PAGE.md) 给业务 KMP 模块添加 `a2ui-compose` 并独立挂载 controller/surface。本文 Native + DSL 组合本身不强制依赖 Compose；iOS 仍只链接一份业务 Kotlin framework，不能因新增模块重复链接 A2UI 核心。

参考实现：仓库中的 [`androidAppForBothPages`](../androidAppForBothPages) / [`iosAppForBothPages`](../iosAppForBothPages) / [`ohosAppForBothPages`](../ohosAppForBothPages) 三个示例工程。

---

## 目录

1. [依赖合并总览](#依赖合并总览)
2. [Android 平台](#android-平台)
3. [iOS 平台](#ios-平台)
4. [HarmonyOS (OHOS) 平台](#harmonyos-ohos-平台)
5. [Action 回调协议约定](#action-回调协议约定)
6. [常见陷阱汇总](#常见陷阱汇总)

---

## 依赖合并总览

| 关注点 | Android | iOS | HarmonyOS |
|--------|---------|-----|-----------|
| A2UI 核心 KMP | 一份 `:a2ui` 依赖 | 一个 K/N framework（`a2ui_demo`） | 一份 `libshared.so` |
| Kuikly 渲染层 | `core-render-android` | `OpenKuiklyIOSRender` | `@kuikly-open/render` |
| A2UI 渲染层 | `a2ui-render-android` | `OpenKuiklyA2UIIOSRender` | `@kuikly-a2ui-open/render` |
| 业务 KMP 模块 | 必须（用于 Kuikly 页承载） | 必须（用于 Kuikly 页承载） | 必须（用于 Kuikly 页承载） |
| 全局初始化 | Application 里做 A + K 两侧初始化 | AppDelegate 一次 `A2UIIOSRuntime.install()`；standalone Surface 另配置 frameworkName | Ability 里做 A + K 两侧初始化 |

**核心原则**：Both 模式下**不要**同时链两份 A2UI KMP（例如 iOS `pod 'a2ui' + pod 'a2ui_demo'`）—— 静态 K/N framework 会产生重复的 stdlib-cache 符号或 runtime bridge 混乱。始终**只保留一份 A2UI KMP 产物**。

---

## 版本号速查（产物模式）

下文所有示例里出现的 `${a2uiVersion}` / `${kuiklyVersion}` 占位符，按平台替换为下表的值（当前默认版本）：

| 变量 | Android / KMP Maven 坐标 | iOS CocoaPods / OHOS ohpm | 说明 |
|------|--------------------------|---------------------------|------|
| `${a2uiVersion}` | `1.0.0-2.1.21` | `1.0.0` | 本仓库发布的 A2UI 产物版本 |
| `${kuiklyVersion}` | `2.30.0-2.1.21` | `2.30.0` | 底层 Kuikly 产物版本 |
| HarmonyOS 的 Android/KMP Maven 坐标 | `1.0.0-2.0.21-ohos` / `2.30.0-2.0.21-ohos` | 同上 | 仅 HarmonyOS 2.0 兼容构建时需要 |

> **源码模式**：本仓示例工程 `*AppForBothPages` 使用 `project(":a2ui")` 风格的工程依赖，由 `A2uiDep` / `KuiklyDep` 根据 `a2ui.useSource` / `kuikly.useSource` 开关自动切换，详见 [`SETUP-zh_CN.md`](../SETUP-zh_CN.md)。

---

## Android 平台

### 依赖合并

Kuikly 页宿主要求业务 KMP 模块（用于承载 `@Page` Pager）：

**产物模式（下游业务接入推荐）**：

```kotlin
// 业务 KMP 模块（承载 @Page 页面）——配置同 Kuikly 页宿主模式
//   详见 A2UI_INTEGRATION_KUIKLY_PAGE.md

// 宿主 App 模块：
dependencies {
    implementation(project(":mybiz"))                                                 // 业务 KMP
    implementation("com.tencent.kuikly-a2ui-open:a2ui:${a2uiVersion}")                 // A2UI 核心
    implementation("com.tencent.kuikly-a2ui-open:a2ui-render-android:${a2uiVersion}")
    implementation("com.tencent.kuikly-open:core-render-android:${kuiklyVersion}")
    implementation("com.github.bumptech.glide:glide:4.16.0")
}
```

**源码模式（仅本仓内示例工程使用）**：

```kotlin
// androidAppForBothPages/build.gradle.kts（本仓示例）
dependencies {
    implementation(project(":demo"))
    implementation(A2uiDep.a2ui(project))
    implementation(A2uiDep.a2uiRenderAndroid(project))
    implementation(KuiklyDep.coreRenderAndroid(project))
    implementation("com.github.bumptech.glide:glide:4.16.0")
}
```

> 相较单独接入，Both 模式的 App 依赖 = Native 页 App 依赖 **∪** Kuikly 页 App 依赖，本质上是取并集。**`:compose` 不需要**（Both 模式的示例不涉及 Compose 集成）。

### Application 初始化

Android 的 `core-render-android` 必须包含 `KuiklyRenderExtensionRegistry` 和新的 factory 创建 API，A2UI renderer 须使用对应全局扩展实现。该 SDK API 尚未对应已确认的发布版本，不能直接使用上表的 `2.30.0` 作为支持版本；当前使用包含该 API 的 SDK 源码，正式发布后再填写经验证的版本。

Both 模式**必须**安装 Kuikly Adapter，并在 `Application.onCreate()` 中调用一次 `A2UIAndroidNativeMethodHandler.install(this)`。已有调用即可：它自动注册内部 `A2UIRenderExtension`，提供 A2UI 专属组件和 `A2UIBridgeModule` 的全局兜底 factory；页面本地 factory 仍优先，不覆盖业务 delegate 或标准组件工厂。纯 Compose 页本身不需要该安装，Both App 的安装是为已有 DSL 页服务：

```kotlin
import com.tencent.kuikly.a2ui.render.android.A2UIAndroidNativeMethodHandler
import com.tencent.kuikly.core.render.android.adapter.KuiklyRenderAdapterManager

class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // ①【Native 页 & Kuikly 页共用】Kuikly Adapter
        KuiklyRenderAdapterManager.krImageAdapter = MyImageAdapter(this)
        KuiklyRenderAdapterManager.krVideoViewAdapter = MyVideoAdapter()
        KuiklyRenderAdapterManager.krAudioViewAdapter = MyAudioAdapter()

        // ②【仅 Kuikly 页宿主需要，但 Both 模式必须装】
        // 让 Kuikly 页里的 A2UI 组件能弹 DatePicker / 跑 functionCall
        // / 调用同步自定义函数。
        A2UIAndroidNativeMethodHandler.install(this)
    }
}
```

参考实现：[`androidAppForBothPages/A2UIDemoApplication.kt`](../androidAppForBothPages/src/main/java/com/tencent/kuikly/a2ui/demo/A2UIDemoApplication.kt)。

### Activity 侧

两类页面的 Activity 代码与单独接入完全一致，直接沿用即可。**业务原图 1 不需要改成图 2**：Android Kuikly DSL 页保留 `contextCodeHandler.openPage(container, moduleName, pageName, pageData)` → `KuiklyRenderViewBaseDelegator.onAttach(...)`，不更换业务 delegator，不包装原 delegate。`KuiklyBaseView` 只是可选便捷封装，不是 A2UI 的必需容器，也不新增它的 `onBackPressed()` 方法。

实际示例见 [`KuiklyPageCardActivity.kt`](../androidAppForBothPages/src/main/java/com/tencent/kuikly/a2ui/demo/KuiklyPageCardActivity.kt) 与 [`ContextCodeHandler.kt`](../androidAppForBothPages/src/main/java/com/tencent/kuikly/a2ui/demo/ContextCodeHandler.kt)；后者只是 demo 业务封装，可复用自己的 handler，而不是强制新增 A2UI handler。Android JVM 的四参数入口用 `moduleName = ""` 作为实际 contextCode；业务保持原有 contextCode 加载方式。demo handler 等待正宽高并传 `Size`，`onDetach()` 时取消布局等待；单实例只允许一次 `openPage()`，重复调用拒绝，换页应使用新实例，业务原 handler 的换页逻辑不要求照抄；Activity 转发 `onResume()` / `onPause()` / `onDetach()`，返回时 `onBackPressed()` 的 `true` 消费、`false` 继续原宿主逻辑。完整生命周期片段见 [Kuikly Page Android 接入](A2UI_INTEGRATION_KUIKLY_PAGE.md#3-activity-中加载-kuikly-页面)。

A2UI 专属组件/Module 仍必须由 Application 的一次 `install(this)` 和 SDK 全局扩展兜底提供，它们与业务 delegator 独立。纯 Compose 页仍使用原来的 `KuiklyBaseView` 宿主，不因该页面增加安装。iOS 改为下文的应用级无参数安装；OHOS 保持原 wrap/replay 方案。

---

## iOS 平台

### Podfile 合并（**最重要**）

**产物模式（下游业务接入推荐）**：

```ruby
platform :ios, '15.0'

target 'MyApp' do
  use_modular_headers!

  # ⚠️ 关键：Both 模式只能引 `pod 'a2ui_demo'`。
  # A2UIDemo.framework 已经把 :a2ui 的所有 Kotlin 符号打进去了
  #（见业务 KMP 模块的 build.gradle.kts），一个 K/N framework 就够两类
  # 页面共用了。同时链 `pod 'a2ui'` 会产生 duplicate stdlib-cache 符号。
  pod 'a2ui_demo', :path => '<path-to-biz-kmp-module>'

  pod 'OpenKuiklyIOSRender',     '2.30.0'
  pod 'OpenKuiklyA2UIIOSRender', '1.0.0'
end
```

**源码模式（仅本仓内示例工程使用）**：

```ruby
platform :ios, '15.0'

target 'MyApp' do
  use_modular_headers!

  pod 'a2ui_demo',               :path => '<path-to-biz-kmp-module>'
  pod 'OpenKuiklyIOSRender',     :path => '<path-to-repo-root>'
  pod 'OpenKuiklyA2UIIOSRender', :path => '<path-to-repo-root>'
end
```

参考实现：[`iosAppForBothPages/Podfile`](../iosAppForBothPages/Podfile)（含关键注释原文）。

### AppDelegate 初始化

Both 模式中的 standalone Native `A2UISurfaceView` 需要指定业务 KMP `frameworkName`（例如 `A2UIDemo`）以解析 `A2UICoreEntry`；这不是 Kuikly Page 的安装参数。Kuikly adapters 配置完成后、自定义组件 / 函数 / Icon 注册前，在 AppDelegate 调用一次无参数 `A2UIIOSRuntime.install()`。安装仅注册 native 扩展与缓存、幂等、不预热业务 Page，不接受 `pageName` / `frameworkName`：

```swift
import OpenKuiklyA2UIIOSRender

@main
class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        // 仅 standalone Native Surface 用该名称解析核心；静态注册不启动 KMP。
        A2UISurfaceView.frameworkName = "A2UIDemo"
        A2UIIOSRuntime.install()
        // ...
        return true
    }
}
```

### Both 模式 iOS：保持原宿主链，无页面级预热

先打开 Native Surface 或自定义注册提前初始化 KMP，不应阻止随后打开业务 Kuikly Page。配套 SDK 将页面注册与 KMP 初始化 guard 解耦，并在每个 Context 启动前同步 A2UI native 注册；业务无需在 VC 预热或判断页面存在。

Kuikly 页继续用原 `KuiklyRenderViewControllerBaseDelegator(pageName:pageData:)`、原 delegate 的 `fetchContextCode` 返回业务 framework / contextCode，以及完整的布局、appear / disappear 生命周期。无需页面级 prepare，不替换 delegate，不改 framework 回调。Native 页保留原 `A2UISurfaceView.initSurface` / `writeStream` / `destroy` 链；两类页面仍共用一份业务 Kotlin framework，不能额外链接重复 `a2ui` 核心。

新安装 API 与 SDK 能力未发布时，使用匹配源码或已验证产物；前文旧版 Pod 示例不表示含新能力，不捏造新版本号。纯 Compose 应用不增加 A2UI renderer 或此安装；Both 的安装只为 Native/DSL 路径服务。OHOS 保持原 wrap/replay，Android 业务 ContextCodeHandler 原链不改。

完整参考：[`iosAppForBothPages/KuiklyPageCardViewController.swift`](../iosAppForBothPages/Sources/KuiklyPageCardViewController.swift) 与 [`iosAppForKuiklyPage/A2UISurfaceDSLDemoViewController.swift`](../iosAppForKuiklyPage/Sources/A2UISurfaceDSLDemoViewController.swift)。

---

## HarmonyOS (OHOS) 平台

### 依赖合并

**产物模式（下游业务接入推荐）**：

```json5
// entry/oh-package.json5
{
  "dependencies": {
    "@kuikly-open/render": "2.30.0",
    "@kuikly-a2ui-open/render": "1.0.0"
  }
}
```

**源码/`file:` 模式（仅本仓内示例工程使用）**：

```json5
// entry/oh-package.json5
{
  "dependencies": {
    "@kuikly-open/render": "file:../../core-render-ohos",
    "@kuikly-a2ui-open/render": "file:../../a2ui-render-ohos"
  }
}
```

**只需要一份 `libshared.so`**（业务 KMP 产物），两类页面共用。构建脚本与单独接入一致：

```bash
./a2ui/2.0_a2ui_ohos_build.sh          # Debug
./a2ui/2.0_a2ui_ohos_build_release.sh  # Release
```

### Ability 初始化

在 Ability `onCreate` 完成 adapters 后、自定义注册前调用一次无参数 `A2UIOhosRuntime.install()`，两类页面共用。安装幂等，不加载或预热业务 Page；Native Surface 内部 manager 由 library 处理，应用原业务 manager 不变。

```typescript
import { KuiklyRenderAdapterManager } from '@kuikly-open/render';
import { A2UIOhosRuntime } from '@kuikly-a2ui-open/render';

export default class MyAbility extends UIAbility {
  onCreate() {
    // 视频 / 音频 Adapter（两类页面共用）
    KuiklyRenderAdapterManager.krVideoViewAdapter = new MyVideoAdapter();
    KuiklyRenderAdapterManager.krAudioViewAdapter = new MyAudioAdapter();
    A2UIOhosRuntime.install();
  }
}
```

参考实现：[`ohosAppForBothPages/entry/src/main/ets/entryability/A2UIDemoAbility.ets`](../ohosAppForBothPages/entry/src/main/ets/entryability/A2UIDemoAbility.ets)。

### 页面侧

两类页面 ArkTS 代码与单独接入完全一致：

- **Native 页**：直接用 `A2UISurfaceView({ ... onReady })` 或便捷组件 `A2UISurface({ messages, finished })`。示例：[`NativeCardDemoPage.ets`](../ohosAppForBothPages/entry/src/main/ets/pages/NativeCardDemoPage.ets)
- **Kuikly 页**：保持 `Kuikly({ pageName, pageData, delegate: businessDelegate, nativeManager: businessNativeManager, onControllerReadyCallback })`；普通业务 manager 的 `loadNative` 调用 `Napi.initKuikly()`。原 delegate 不包装，标准 callback 保留控制器引用和返回键逻辑，`aboutToDisappear` 保留业务 cleanup，无回放或页面 bind。空业务 delegate 必须是实现抽象 map 方法的 `IKuiklyViewDelegate` 子类。示例：[`KuiklyPageCardDemoPage.ets`](../ohosAppForBothPages/entry/src/main/ets/pages/KuiklyPageCardDemoPage.ets)

### OHOS 特有说明

- OHOS 上 A2UI 的 Native 页和 Kuikly 页共享同一份 `libshared.so` 和 `A2UIDemoAbility`，**不存在** iOS 那种 framework 名字选择问题
- 配套 SDK 在 native load-ready 同步缓存并独立完成 KSP generic provider bootstrap，不要求 Native-first 后再预热业务 Page；native 优先、ArkTS 页面本地 factory 优先于全局 fallback。稳定专属名称的上层 factory 读取实时注册表，保证后续注册/注销可见；生命周期自动清理内部路由。
- 应用 `napi_init.cpp` 仅保留通用 `libshared_symbols()->kotlin.root.initKuikly()`、原 `napi_module` 注册与 CMake exports，不手写 17 类 A2UI 专属 NAPI 或 TSFN。generic API / 扩展 bootstrap 由 library 和 SDK KSP generic provider 自动注册，不手写 `RootA2UI*`。
- 匹配升级 SDK / `core-ksp` 后重新生成 provider 与 `libshared_api.h`，重新链接唯一业务 `libshared.so`；不新增独立 `libA2UI.so`、不复制 KMP singleton。新 API 未发布时使用匹配源码或已验证产物，不把既有版本当支持承诺、不猜新版号。纯 Compose 不引入旧 renderer 或安装入口，旧 Compose 嵌入 DSL 保留原页面路径。

---

## Action 回调协议约定

`A2UISurfaceView.onAction`（Native 页宿主）和 `A2UISurface { }` 的 `event.action { … }`（Kuikly 页宿主）收到的都是同一份 A2UI action JSON，且两种页面里协议行为完全一致：

- `action.event` → 服务端下发事件，宿主自己响应（推荐路径）
- `action.functionCall` → spec 内置仅 `openUrl`，其它需 `registerCustomFunction`

Both 模式下要注意：**如果只在 Native 页宿主里注册了 alert / event 处理逻辑，Kuikly 页里的 A2UI 组件不会自动继承**。两种宿主要各自实现自己的 event 分发，或者抽出一个共享的 handler 让两端调用。

详细规则与示例见：

- [Native 页文档 · Action 回调协议约定](./A2UI_INTEGRATION_NATIVE_PAGE.md#action-回调协议约定)
- [Kuikly 页文档 · Action 回调协议约定](./A2UI_INTEGRATION_KUIKLY_PAGE.md#action-回调协议约定)

---

## 常见陷阱汇总

| # | 平台 | 陷阱 | 解决 |
|---|------|------|------|
| 1 | iOS | 同时 `pod 'a2ui'` + `pod 'a2ui_demo'` | 只保留 `pod 'a2ui_demo'` |
| 2 | iOS | standalone Native Surface 未配置正确 `frameworkName` | 在 Native `initSurface` 前配置业务 framework；静态注册只更新 native 缓存，不要求此名称 |
| 3 | iOS | Native 页先访问后再进 Kuikly 页，`PagerNotFoundException` | 使用独立页面注册 guard 的配套 SDK，AppDelegate 安装一次 `A2UIIOSRuntime.install()`；保留原 delegator / `fetchContextCode`，无需 VC prepare 或预热 |
| 4 | Android | Kuikly 页里的 A2UI 弹不出 DatePicker、functionCall 不响应 | Application 里 `A2UIAndroidNativeMethodHandler.install(this)` |
| 5 | Android | Kuikly 页无法创建 A2UI 专属组件或 Module | 确认 SDK 包含新 `KuiklyRenderExtensionRegistry` / factory API，并在 Application 调用一次 `A2UIAndroidNativeMethodHandler.install(this)`；容器保持 `KuiklyBaseView(this)` 或原 delegate |
| 6 | OHOS | Kuikly 页 A2UI 自定义函数不生效 | Ability 调用一次 `A2UIOhosRuntime.install()`；匹配升级 SDK / core-ksp、重新生成 provider 并重新链接；普通业务 manager/delegate 保持不变 |
| 7 | 三端 | 图片 / 视频 / 音频不显示 | Application/Ability 里注册对应 Adapter |
| 8 | 三端 | 单次 `writeStream()` 传多条 envelope | 拆包，每次只传一个 JSON 对象 |
