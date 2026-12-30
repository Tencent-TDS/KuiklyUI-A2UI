# A2UI 接入指南 · Native 页面

> 适用于宿主是**纯原生页面**（Android `Activity`、iOS `UIViewController`、HarmonyOS ArkTS `@Entry`）、不使用 Kuikly DSL Pager 的场景。A2UI 内容以 `A2UISurfaceView` 作为一块子 View 嵌入原生视图树。

纯 Kuikly Compose 页使用独立 `a2ui-compose` 而非本页的 native Surface，见 [Compose Page 接入指南](A2UI_INTEGRATION_COMPOSE_PAGE.md)。Native/DSL 入口无需为了自身渲染强制添加 Compose 依赖。

参考实现：仓库中的 [`androidAppForNativePage`](../androidAppForNativePage) / [`iosAppForNativePage`](../iosAppForNativePage) / [`ohosAppForNativePage`](../ohosAppForNativePage) 三个示例工程。

---

## 目录

1. [选型速览](#选型速览)
2. [Android 接入](#android-接入)
3. [iOS 接入](#ios-接入)
4. [HarmonyOS (OHOS) 接入](#harmonyos-ohos-接入)
5. [Action 回调协议约定](#action-回调协议约定)
6. [JSON 消息流格式](#json-消息流格式)
7. [常见问题](#常见问题)

---

## 选型速览

| 场景 | 是否适用 |
|------|---------|
| 宿主是原生 App，UI 都是原生代码写的 | ✅ 推荐 |
| 宿主页本身是 Kuikly Pager，想内嵌 A2UI 子树 | ❌ 请看 [A2UI_INTEGRATION_KUIKLY_PAGE.md](A2UI_INTEGRATION_KUIKLY_PAGE.md) |
| 一个 App 里两种页面都要接入 | ⚠️ 依赖需合并，请看 [A2UI_INTEGRATION_BOTH_PAGES.md](A2UI_INTEGRATION_BOTH_PAGES.md) |

---

## 版本号速查（产物模式）

下面所有示例里出现的 `${a2uiVersion}` / `${kuiklyVersion}` 占位符，按平台替换为下表的值即可直接复制使用（当前默认版本）：

| 变量 | Android / KMP Maven 坐标 | iOS CocoaPods / OHOS ohpm | 说明 |
|------|--------------------------|---------------------------|------|
| `${a2uiVersion}` | `1.0.0-2.1.21` | `1.0.0` | 本仓库发布的 A2UI 产物版本。Android 走 `${semantic}-${kotlinVersion}`；iOS/OHOS 走纯 SemVer |
| `${kuiklyVersion}` | `2.31.0-2.1.21` | `2.31.0` | 底层 Kuikly 产物版本。规则同上 |
| HarmonyOS 的 Android/KMP Maven 坐标 | `1.0.0-2.0.21-ohos` / `2.31.0-2.0.21-ohos` | 同上 | 仅走 HarmonyOS 2.0 兼容构建时才需要（Kotlin `2.0.21-KBA-010`）|

> **源码模式**：如果你是**在本仓库内调试**（即用 `./gradlew :androidAppForNativePage:installDebug` 跑本仓示例工程），下方 Android 代码块里的坐标写法只是展示——仓库示例实际使用的是 `project(":a2ui")` 风格的工程依赖，由 `A2uiDep` / `KuiklyDep` 两个 helper 根据 `a2ui.useSource` / `kuikly.useSource` 两个开关自动切换；本仓默认 `a2ui.useSource=true`、`kuikly.useSource=false`。详见 [`SETUP-zh_CN.md`](../SETUP-zh_CN.md)。

---

## Android 接入

### 1. 添加依赖

**产物模式（下游业务接入推荐）**：

```kotlin
// build.gradle.kts（业务模块）
val a2uiVersion   = "1.0.0-2.1.21"    // A2UI 产物版本（本仓发布）
val kuiklyVersion = "2.31.0-2.1.21"   // Kuikly 底层产物版本

dependencies {
    // A2UI 核心（KMP）
    implementation("com.tencent.kuikly-a2ui-open:a2ui:${a2uiVersion}")
    // A2UI Android 渲染层（提供 A2UISurfaceView）
    implementation("com.tencent.kuikly-a2ui-open:a2ui-render-android:${a2uiVersion}")
    // Kuikly 原生渲染层
    implementation("com.tencent.kuikly-open:core-render-android:${kuiklyVersion}")
    // 图片加载（推荐 Glide）
    implementation("com.github.bumptech.glide:glide:4.16.0")
}
```

**源码模式（仅本仓内示例工程使用，下游业务请忽略）**：

```kotlin
// androidAppForNativePage/build.gradle.kts（本仓示例）
dependencies {
    implementation(A2uiDep.a2ui(project))                 // project(":a2ui")
    implementation(A2uiDep.a2uiRenderAndroid(project))    // project(":a2ui-render-android")
    implementation(KuiklyDep.coreRenderAndroid(project))  // 根据开关自动切 Maven / project
    implementation("com.github.bumptech.glide:glide:4.16.0")
}
```

### 2. Application 初始化

在 `Application.onCreate()` 中注册 Kuikly Adapter：

```kotlin
class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // 图片 Adapter（必须，否则 Image 组件无法显示）
        if (KuiklyRenderAdapterManager.krImageAdapter == null) {
            KuiklyRenderAdapterManager.krImageAdapter = MyImageAdapter(this)
        }
        // 视频 Adapter（可选，只有用到 Video 组件时需要）
        if (KuiklyRenderAdapterManager.krVideoViewAdapter == null) {
            KuiklyRenderAdapterManager.krVideoViewAdapter = MyVideoAdapter()
        }
        // 音频 Adapter（可选，只有用到 AudioPlayer 组件时需要）
        if (KuiklyRenderAdapterManager.krAudioViewAdapter == null) {
            KuiklyRenderAdapterManager.krAudioViewAdapter = MyAudioAdapter()
        }
    }
}
```

### 3. 在 Activity 中使用 `A2UISurfaceView`

```kotlin
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceViewListener

class MyActivity : AppCompatActivity() {

    private var surfaceView: A2UISurfaceView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val container = FrameLayout(this)
        val surface = A2UISurfaceView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT  // 或 MATCH_PARENT
            )
        }
        container.addView(surface)
        setContentView(container)

        // configJson 可以传 "{}"，也可以指定屏幕宽度等配置
        surface.init("{}")
        surface.setListener(object : A2UISurfaceViewListener {
            override fun onAction(surfaceId: String, tag: Int,
                                  action: String, params: String?) {
                // A2UI 1.0 事件是包含 version/action 的标准消息。
                //   val message = JSONObject(action)
                //   val evt = message.optJSONObject(if (message.optString("version") == "1.0") "action" else "event") ?: return
                //   when (evt.optString("name")) {
                //     "toast" -> AlertDialog.Builder(this).setMessage(...).show()
                //     ...
                //   }
            }
            override fun onDataModelChanged(dataModelJson: String, changedKey: String) = Unit
            override fun onOpenUrl(url: String) {
                // 处理 Markdown 链接点击
            }
        })

        // 写入协议流：每次 writeStream() 只能传 **一个** JSON envelope
        surface.writeStream(createSurfaceEnvelope)
        surface.writeStream(updateComponentsEnvelope)
        surface.finishStream()   // 标记结束，触发最终布局

        surfaceView = surface
    }

    override fun onDestroy() {
        surfaceView?.destroy()
        surfaceView = null
        super.onDestroy()
    }
}
```

### 4. 注册自定义组件 / 函数（可选）

```kotlin
// 自定义组件
// 注意：measurer 的输入/输出都是 Kuikly 的**逻辑单位 dp**，不要在这里
// 乘 `displayMetrics.density`——Kuikly native render handler 会在
// 布局到 Android View 时自己把 dp 转 px。
A2UISurfaceView.registerCustomRenderView(
    viewName = "A2UIWeb",
    creator = { context -> A2UIWebView(context) },
    measurer = A2UIAndroidCustomViewRegistry.A2UICustomViewMeasurer { cwDp, _ ->
        SizeF(cwDp, 240f)                       // 宽：父约束（dp）；高：240dp
    }                                           // 可选
)

// 自定义函数
A2UISurfaceView.registerCustomFunction(
    name = "formatPhone",
    returnType = A2UISurfaceView.RETURN_TYPE_STRING,
    invokeMode = A2UISurfaceView.INVOKE_MODE_SYNC
) { args -> args.optString("phone", "") }
```

详见 [A2UI_CUSTOM_COMPONENT_GUIDE.md](A2UI_CUSTOM_COMPONENT_GUIDE.md) / [A2UI_CUSTOM_FUNCTION_GUIDE.md](A2UI_CUSTOM_FUNCTION_GUIDE.md)。

---

## iOS 接入

### 1. 关于 iOS 产物依赖的重要说明

iOS 侧的三类 pod **消费姿势不同**，下游接入 A2UI 时必须注意：

| Pod | 内容 | 是否发布到 CocoaPods Trunk | 下游怎么用 |
|-----|------|---------------------------|-----------|
| `OpenKuiklyIOSRender` | Kuikly 原生渲染层（ObjC/C++） | ✅ 已发布 | 直接 `pod 'OpenKuiklyIOSRender', '${kuiklyVersion}'` |
| `OpenKuiklyA2UIIOSRender` | A2UI 原生渲染层（ObjC/C++，依赖 Kuikly） | ✅ 已发布 | 直接 `pod 'OpenKuiklyA2UIIOSRender', '${a2uiVersion}'` |
| `a2ui` | A2UI 核心 **Kotlin/Native A2UICore.framework** | 有手工发布流程，须确认所选版本实际可用 | 可消费已发布 framework Pod，或本仓内 `:path =>` 构建；见 [发布说明](../publish/README.md) |
| `a2ui_demo` | 示例业务 **A2UIDemo.framework**，包含 A2UI 核心 | 不发布 | 仅本仓内 `:path => '../demo'` 使用；下游使用自己的业务模块 |

**Native 页也必须提供一份含 A2UI 核心的 Kotlin framework**；两个 renderer Pod 仅提供原生渲染源码，不静态内置 Kotlin 核心。推荐业务侧自建 **KMP 业务模块**，在 `commonMain` 以 **Maven 坐标**依赖 `com.tencent.kuikly-a2ui-open:a2ui:${a2uiVersion}`，再以业务 Pod 链接生成的 framework，并把 `A2UISurfaceView.frameworkName` 设置为该业务 framework 名。也可使用确认已发布的 `a2ui` framework Pod，但不能与已包含同一核心的业务 framework 重复链接。涉及 DSL 页面时见 [Kuikly Page](A2UI_INTEGRATION_KUIKLY_PAGE.md)，纯 Compose 页面见 [Compose Page](A2UI_INTEGRATION_COMPOSE_PAGE.md)；后者不需要 A2UI renderer Pod。

### 2. Podfile

**产物模式（下游业务接入推荐）**：

```ruby
platform :ios, '15.0'

target 'MyApp' do
  use_modular_headers!

  pod 'mybiz', :path => '../mybiz'
  pod 'OpenKuiklyIOSRender', '2.31.0'

  # A2UI 原生渲染层（CocoaPods Trunk 产物）
  # 其 podspec 已 `spec.dependency 'OpenKuiklyIOSRender', '2.31.0'`，
  # 因此 Kuikly 版本会自动带出，无须额外指定
  pod 'OpenKuiklyA2UIIOSRender', '1.0.0'
end
```

`mybiz` 是下游自己的 KMP 业务模块，其 A2UI 依赖使用 Maven 产物，App 通过本地业务 podspec 链接 `MyBizFramework`；不是本仓库发布的 SDK Pod。仅 Native 页也可改用确认已发布的 `pod 'a2ui', '<已发布版本>'`，此时默认 framework 名为 `A2UICore`，不要同时保留含同一核心的业务 framework。

**源码/`:path` 模式（仅本仓内示例工程使用，下游业务请忽略）**：

```ruby
platform :ios, '15.0'

target 'MyApp' do
  use_modular_headers!

  pod 'OpenKuiklyIOSRender', :path => '<path-to-repo-root>'
  pod 'OpenKuiklyA2UIIOSRender', :path => '<path-to-repo-root>'

  # A2UI 核心（KMP）——由 Kotlin cocoapods 插件生成的本地 podspec，
  # 每次 Xcode Build 会触发 Gradle 编译 A2UICore.framework
  pod 'a2ui', :path => '<path-to-a2ui-module>'
end
```

仓库示例工程通过 `iosAppFor*/setup.sh` + `scripts/lib/kuikly_cocoapods.rb` / `scripts/lib/a2ui_cocoapods.rb` 由开关自动切换两种模式，详见 [`SETUP-zh_CN.md`](../SETUP-zh_CN.md)。

首次 `pod install` 前需要生成 dummy framework（**仅源码模式**）：

```bash
./gradlew :a2ui:generateDummyFramework
```

### 3. AppDelegate 初始化

使用上面的业务 Pod 时，指定业务 framework 名；若改用独立 `pod 'a2ui'`，framework 名为默认的 `A2UICore`，可省略赋值。渲染层通过该名称查找核心入口，不能仅链接 renderer Pod。

AppDelegate 可调用无参数、幂等 `A2UIIOSRuntime.install()` 保持 native 类引用，不安装全局工厂或预热 Page。View / Module 优先按匹配的 Objective-C 导出类名经 Kuikly 原通道创建；闭包自定义组件使用 A2UI 固定适配组件处理属性、事件、测量/Shadow 和复用，不包装业务容器。`frameworkName` 赋值只服务 standalone `A2UISurfaceView`，Surface 保留原 `initSurface` / `writeStream` / `destroy` 链。若同 App 还有 DSL Page，在原 `fetchContextCode` callback 显式调用 `A2UIIOSRuntime.prepare(frameworkName:completion:)`，完成后才回传原 framework / contextCode；保留原 delegator 与生命周期。页面注册与 BridgeManager 初始化解耦是独立 KSP 修复，不以预热或懒创建 Module 替代。

**发布边界**：新安装 API 和配套 SDK 能力未发布时，使用匹配源码或已验证产物；上述既有版本表和 Pod 版本不表示已包含新 API，也不推测新版本号。纯 Compose 不添加 A2UI renderer Pod、不调用此安装入口；OHOS 使用下文应用级 `A2UIOhosRuntime.install()`，普通业务加载链保持不变。

```swift
import UIKit
import OpenKuiklyA2UIIOSRender

@main
class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) -> Bool {
        A2UISurfaceView.frameworkName = "MyBizFramework"
        A2UIIOSRuntime.install()

        window = UIWindow(frame: UIScreen.main.bounds)
        window?.rootViewController = ViewController()
        window?.makeKeyAndVisible()
        return true
    }
}
```

> **说明**：`import OpenKuiklyA2UIIOSRender` 即可，不要 `import A2UICore`。渲染 pod 会用 `NSClassFromString` 在运行时按 `frameworkName` 解析 `A2UICoreEntry`，避免将 KMP 类型泄漏到业务代码。

### 4. UIViewController 使用 `A2UISurfaceView`

```swift
import UIKit
import OpenKuiklyA2UIIOSRender

class MyViewController: UIViewController {

    private var surfaceView: A2UISurfaceView?

    override func viewDidLoad() {
        super.viewDidLoad()

        let surface = A2UISurfaceView()
        surface.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(surface)
        NSLayoutConstraint.activate([
            surface.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
            surface.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            surface.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            surface.bottomAnchor.constraint(equalTo: view.bottomAnchor),
        ])

        surface.initSurface(configJson: "{}")
        surface.surfaceListener = self

        surface.writeStream(createSurfaceEnvelope)
        surface.writeStream(updateComponentsEnvelope)
        surface.finishStream()

        surfaceView = surface
    }

    deinit { surfaceView?.destroy() }
}

extension MyViewController: A2UISurfaceViewDelegate {
    func a2uiSurfaceView(_ surfaceView: A2UISurfaceView,
                         didReceiveAction action: String,
                         fromTag tag: Int,
                         inSurface surfaceId: String) {
        // A2UI 组件点击回调。按标准事件正文的 name 分派：
        //   guard let data = action.data(using: .utf8),
        //         let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
        //         let event = obj[(obj["version"] as? String) == "1.0" ? "action" : "event"] as? [String: Any],
        //         let name = event["name"] as? String else { return }
        //   switch name {
        //   case "toast": /* 弹 UIAlertController */ break
        //   default: break
        //   }
    }
    // 其余方法均为可选：didCreateSurface / didFinishStream /
    // didEncounterError / didChangeDataModel
}
```

### 5. 注册自定义组件 / 函数

```swift
A2UISurfaceView.registerCustomRenderView(viewName: "A2UIWeb") {
    A2UIWebView()   // UIView 子类 + KuiklyRenderViewExportProtocol
}

A2UISurfaceView.registerCustomFunction(
    name: "formatPhone",
    returnType: A2UISurfaceView.returnTypeString,
    invokeMode: A2UISurfaceView.invokeModeSync
) { args in args["phone"] as? String ?? "" }
```

---

## HarmonyOS (OHOS) 接入

### 1. 依赖

在 `entry/oh-package.json5` 中：

**产物模式（下游业务接入推荐）**：

```json5
{
  "dependencies": {
    "@kuikly-open/render": "2.31.0",         // Kuikly 原生渲染层（ohpm 产物）
    "@kuikly-a2ui-open/render": "1.0.0"      // A2UI 原生渲染层（ohpm 产物）
  }
}
```

**源码/`file:` 模式（仅本仓内示例工程使用，下游业务请忽略）**：

```json5
{
  "dependencies": {
    "@kuikly-open/render": "file:../../core-render-ohos",
    "@kuikly-a2ui-open/render": "file:../../a2ui-render-ohos"
  }
}
```

> 仓库 5 个 `ohosAppFor*/entry/oh-package.json5` 由 `scripts/apply-ohos-mode.sh` 自动在两种模式间切换（受 `kuikly.useSource` / `a2ui.useSource` 控制），详见 [`SETUP-zh_CN.md`](../SETUP-zh_CN.md)。

### 2. 构建并放置 KMP 产物

A2UI 核心 KMP 代码在 OHOS 上以 `libshared.so` 形式集成，需要手动构建：

```bash
# Debug（开发调试）
./a2ui/2.0_a2ui_ohos_build.sh
# 或 Release（正式发布）
./a2ui/2.0_a2ui_ohos_build_release.sh
```

产物会自动放入：
- `entry/libs/arm64-v8a/libshared.so`
- `entry/src/main/cpp/thirdparty/biz_entry/libshared_api.h`

同时需要放入 `entry/libs/arm64-v8a/libkuikly_entry.so`（Kuikly C++ 入口）。

### 3. Ability 初始化

Ability 的 `A2UIOhosRuntime.install()` 幂等保存 runtime 配置，不安装全局工厂或预热 Page。Native `A2UISurfaceView` 的内部 manager 仍由 library 处理；同 App 若有 DSL Page，业务原 delegate 的 View / Module map 调用 `registerViews/registerModules`，原 NativeManager 的 `loadNative` 成功加载业务库后显式 `onNativeLoadReady()`，完成后再创建 A2UI 组件。保留原 `Kuikly({ pageName, pageData, delegate, nativeManager })`、标准 callback 和 cleanup，不包装或替换 manager/delegate。

load-ready 同步 A2UI 协议名单、catalog、函数和 Icon 缓存，与工厂/页面路由分离，不要求 SDK 自动 prepare 或生命周期扩展。名称全局唯一、工厂稳定由业务保证，不处理同名替换或 ArkTS/C++ 同步恢复。当前原 OHOS SDK 无 `hasNativeExtension/invokeNativeExtension`，A2UI transport 的通用协议调用尚未闭环，不能仅调用 `onNativeLoadReady()` 就认为同步成功；这是通用协议缺口，不是必须新增全局工厂 API。须检查匹配实现与 Native/KSP ABI，重新生成并链接唯一业务 `libshared.so`；不以此接入说明声称已编译或验收，也不另造专属 NAPI 或独立 `libA2UI.so` 绕过缺口。

```typescript
import { UIAbility } from '@kit.AbilityKit';
import { KuiklyRenderAdapterManager } from '@kuikly-open/render';
import { A2UIOhosRuntime } from '@kuikly-a2ui-open/render';

export default class MyAbility extends UIAbility {
  onCreate() {
    // 视频 / 音频 Adapter（仅当协议中用到 Video / AudioPlayer 时必需）
    if (KuiklyRenderAdapterManager.krVideoViewAdapter == null) {
      KuiklyRenderAdapterManager.krVideoViewAdapter = new MyVideoAdapter();
    }
    if (KuiklyRenderAdapterManager.krAudioViewAdapter == null) {
      KuiklyRenderAdapterManager.krAudioViewAdapter = new MyAudioAdapter();
    }
    A2UIOhosRuntime.install();
  }
  // ...
}
```

### 4. C++ 层 napi_init.cpp

```cpp
#include "napi/native_api.h"
#include "thirdparty/biz_entry/libshared_api.h"

static napi_value InitKuikly(napi_env env, napi_callback_info info) {
    auto api = libshared_symbols();
    int handler = api->kotlin.root.initKuikly();
    napi_value result;
    napi_create_int32(env, handler, &result);
    return result;
}
```

> 自定义组件的协议/catalog 注册见 [自定义组件指南](A2UI_CUSTOM_COMPONENT_GUIDE.md)；DSL 工厂另走原 View / Module map。应用保留通用 `initKuikly`、原 `napi_module` 注册和 CMake exports，不另造 A2UI 专属 NAPI、TSFN、Shadow 或 `RootA2UI*` 绕过通用协议缺口。OHOS generic native API / provider bootstrap 需核对实际 SDK 实现，不能仅凭 library 接口声称自动接通。Native/KSP ABI 匹配是独立要求：重新生成 provider、`libshared_api.h` 并链接唯一业务 `.so`；本文不表示该平台已构建或验收通过。

**升级边界**：匹配升级 Kuikly SDK / `core-ksp`，重新生成 provider 与 `libshared_api.h`，重新链接唯一业务 `libshared.so`；不要新增独立 `libA2UI.so` 或复制 KMP singleton。新 API / SDK 未发布时使用匹配源码或已验证产物，既有版本表不表示包含新 API，不猜新版号。纯 Compose 不引入旧 renderer，也不调用该安装入口；旧 Compose 嵌入 DSL 不等于纯 Compose。

### 5. ArkTS 页面使用

`A2UISurfaceView` 直接暴露 controller 语义：

```typescript
import { A2UISurfaceView, A2UISurfaceViewController, A2UISurfaceViewListener }
  from '@kuikly-a2ui-open/render';

@Entry
@Component
struct MyPage {
  private controller: A2UISurfaceViewController | null = null;

  private listener: A2UISurfaceViewListener = {
    onAction: (surfaceId, tag, action, params) => {
      // A2UI 组件点击回调。按标准事件正文的 name 分派：
      //   const obj = JSON.parse(action);
      //   const event = obj.version === '1.0' ? obj.action : obj.event;
      //   if (event?.name === 'toast') {
      //     AlertDialog.show({ title: event.context?.title, message: event.context?.message,
      //                        confirm: { value: 'OK', action: () => {} } });
      //   }
      console.info(`Action: ${action}`);
    }
    // 其余回调均为可选
  };

  build() {
    Column() {
      A2UISurfaceView({
        listener: this.listener,
        onReady: (ctrl: A2UISurfaceViewController) => {
          this.controller = ctrl;
          ctrl.writeStream(createSurfaceEnvelope);
          ctrl.writeStream(updateComponentsEnvelope);
          ctrl.finishStream();
        }
      })
        .width('100%')
        .height('100%')
    }
  }
}
```

如果协议流已经打包成 JSON 数组，可用便捷组件 `A2UISurface`（示例见 [`ohosAppForNativePage`](../ohosAppForNativePage) 中的 `A2UISurface.ets`）：

```typescript
A2UISurface({
  messages: '[{"version":"1.0","createSurface":{...}},{"version":"1.0","updateComponents":{...}}]',
  finished: true
})
```

### 6. 注册自定义组件 / 函数

```typescript
import {
  registerA2UICustomRenderView,
  registerA2UICustomFunction
} from '@kuikly-a2ui-open/render';

registerA2UICustomRenderView('A2UIWeb', () => new A2UIWebRenderView());

registerA2UICustomFunction('formatPhone', 'string', 'sync', (args) => {
  return (args['phone'] as string) ?? '';
});
```

---

## Action 回调协议约定

A2UI v1.0 的 `action.event` 在真实点击时由 SDK 转为官方 Renderer→Agent 消息：`{"version":"1.0","action":{"name":"submit_form","surfaceId":"form_surface","sourceComponentId":"submit","timestamp":"2026-11-27T08:00:00.123Z","context":{"value":"当前输入"}}}`。宿主读取 `message.action`，不能再从顶层 `event` 读取 v1.0 事件。`name/context/userMessage` 来自事件声明并在点击时解析绑定；`surfaceId/sourceComponentId/timestamp` 由 SDK 从真实协议状态生成，回调参数 `surfaceId` 与正文一致，整数 `tag` 不是组件 ID。缺失的 context 输出 `{}`，可选 `userMessage` 为解析后的字符串。宿主资源归属、业务字段与请求幂等仍需独立校验，不能仅凭 SDK envelope 授权。

本地 `action.functionCall` 保留原调用结构与现有执行分支，不包装成用户事件，也不因此启用远程 RPC。`A2UIProtocolAdapter.getActionForTag()` 仍供原始声明求值及确定性快照使用；SDK 点击入口使用统一标准派发接口，不由各平台宿主重复封装。

本项目仅支持 A2UI 1.0。`Button.action` 的声明是以下二选一结构；声明与点击回传的标准消息不是同一个对象：

| Action 类型 | 组件中的声明 | 语义 |
|---|---|---|
| `action.event` | `{"event":{"name":"submit","context":{}}}` | 通知宿主；点击回传 `{"version":"1.0","action":{...}}`，从 `message.action` 读取事件 |
| `action.functionCall` | `{"functionCall":{"@call":"openUrl","args":{"url":"https://example.com/"}}}` | 执行当前 catalog 中允许的函数；自定义函数需精确注册 `(catalogId, name)` |

弹窗、路由、埋点等宿主业务可通过 `action.event` 处理。函数调用不携带 `returnType` 等 native 元数据，也不能使用未知名称绕过能力与本地权限检查。

**Demo 里的约定**：本仓库 demo（`NativeCardDemoActivity` / `NativeCardDemoViewController` / `NativeCardDemoPage`）统一约定 `event.name == "toast"` 表示"弹一个原生 alert"，`event.context.title` / `event.context.message` 为标题和内容。宿主 App 可以按需自定义更多 `name`（如 `"track.play"`、`"cart.add"` 等），保持"服务端只描述事件、客户端决定 UI"的解耦。

**告警日志**：当 JSON 里的 `action.functionCall` 使用了既非注册的自定义函数、也非 spec 保留名（当前仅 `openUrl`）时，`A2UIBridgeManager` 会打印一条 `[A2UI] warn: …` 提示，帮助你快速发现拼写错误或非 spec 用法。

---

## JSON 消息流格式

A2UI 使用 **JSONL**（JSON Lines）。每次 `writeStream()` 只能传一个 JSON envelope。以一张最小示例卡片为例：

```jsonc
// envelope 1: 声明 surface
{
  "version": "1.0",
  "createSurface": { "surfaceId": "hello", "catalogId": "kuikly_a2ui_catalog_v1_0.json" }
}

// envelope 2: 组件树
{
  "version": "1.0",
  "updateComponents": {
    "surfaceId": "hello",
    "components": [
      { "id": "root", "component": "Column", "children": ["title"],
        "styles": { "padding": 16, "backgroundColor": "bg_primary" } },
      { "id": "title", "component": "Text", "text": "Hello A2UI!",
        "styles": { "fontSize": 20, "fontWeight": "bold", "color": "text_primary" } }
    ]
  }
}
```

> `styles` 是 Kuikly 1.0 catalog 的**可选扩展**，使用时需指定对应 catalog ID。字段全集见 [`catalogs/kuikly_a2ui_catalog_v1_0.json`](../catalogs/kuikly_a2ui_catalog_v1_0.json)。

---

## 常见问题

**Q1：`writeStream()` 能一次传多条 envelope 吗？**
不能。协议要求每次调用只能是一个 JSON 对象。如果数据源是 JSON 数组（如批量测试文件），调用方需自行拆包。

**Q2：`A2UISurfaceView` 是 WRAP_CONTENT 好还是 MATCH_PARENT 好？**
两种都支持。A2UI 内部会根据外部宽度约束进行 FlexBox 布局，然后回报内容实际高度——因此**推荐把外部高度设成 WRAP_CONTENT**，把控制权交给协议。

**Q3：`onDestroy()` 一定要调 `surfaceView.destroy()` 吗？**
是。它会释放 Kuikly Pager 实例、清理 tag→view 映射、解注册 native bridge。iOS 侧对应 `deinit` 里 `surfaceView.destroy()`。

**Q4：iOS 上如果既想用 `A2UISurfaceView`，又想让业务 KMP framework 里也包含 A2UI 逻辑？**
请看 [A2UI_INTEGRATION_BOTH_PAGES.md](A2UI_INTEGRATION_BOTH_PAGES.md) —— 需要 `pod 'a2ui_demo'` + 手动指定 `frameworkName`，且不能同时链 `pod 'a2ui'`。
