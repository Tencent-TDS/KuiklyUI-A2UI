# A2UI 接入指南 · Kuikly 页面

> 适用于宿主页本身就是**Kuikly Pager（`@Page` 注解的 Kotlin 类 + Kuikly DSL）**，希望在 DSL 组件树里直接嵌入 A2UI 子树。渲染路径为：Kuikly Pager 的 Flex 树 → `A2UISurface { }` DSL 组件 → A2UI 子树，全程只有一颗组件树、一次布局。

**本文只描述 Kuikly DSL 页。** 纯 Kuikly Compose 页依赖独立 `a2ui-compose` 并使用 `A2UIComposeController` / `A2UIComposeSurface`，见 [Compose Page 接入指南](A2UI_INTEGRATION_COMPOSE_PAGE.md)；不能把旧 `A2UISurface { }` 桥接包装当作纯 renderer。

参考实现：仓库中的 [`androidAppForKuiklyPage`](../androidAppForKuiklyPage) / [`iosAppForKuiklyPage`](../iosAppForKuiklyPage) / [`ohosAppForKuiklyPage`](../ohosAppForKuiklyPage) 三个示例工程，以及承载业务 Pager 的 [`:demo`](../demo) KMP 模块。

---

## 目录

1. [选型速览](#选型速览)
2. [业务集成模式](#业务集成模式)
3. [Android 接入](#android-接入)
4. [iOS 接入](#ios-接入)
5. [HarmonyOS (OHOS) 接入](#harmonyos-ohos-接入)
6. [`A2UISurface { }` DSL 用法](#a2uisurface---dsl-用法)
7. [事件回调与命令式 API](#事件回调与命令式-api)
8. [Action 回调协议约定](#action-回调协议约定)
9. [参考实现](#参考实现)

---

## 选型速览

| 场景 | 是否适用 |
|------|---------|
| 宿主是 Kuikly Pager（Kotlin DSL 页），要嵌 A2UI 子树 | ✅ 推荐 |
| 需要 A2UI 与宿主 DSL 组件共享同一颗 Flex 布局树 | ✅ 只有本模式支持 |
| 宿主是纯原生页面 | ❌ 请看 [A2UI_INTEGRATION_NATIVE_PAGE.md](A2UI_INTEGRATION_NATIVE_PAGE.md) |
| 一个 App 里两种页面都要接入 | ⚠️ 依赖需合并，请看 [A2UI_INTEGRATION_BOTH_PAGES.md](A2UI_INTEGRATION_BOTH_PAGES.md) |

**为什么选 Kuikly 页接入**：

- **单 Pager 单布局树**：A2UI 子树是宿主 Kuikly Pager Flex 树的一部分，Flex 联动、约束贯通，无二次布局
- **共享 NativeBridge / Adapter / Modal**：宿主 App 已注册的 `KRImageAdapter` / `KRVideoAdapter` / Modal 等能力 A2UI 自动复用
- **触摸事件与响应式属性天然对齐**：走 Kuikly Core 标准派发链
- **per-subtree flat-layer 开关**：A2UI 子树自动关闭扁平化，仅局部生效，不影响宿主

---

## 版本号速查（产物模式）

下文所有示例里出现的 `${a2uiVersion}` / `${kuiklyVersion}` 占位符，按平台替换为下表的值（当前默认版本）：

| 变量 | Android / KMP Maven 坐标 | iOS CocoaPods / OHOS ohpm | 说明 |
|------|--------------------------|---------------------------|------|
| `${a2uiVersion}` | `1.0.0-2.1.21` | `1.0.0` | 本仓库发布的 A2UI 产物版本 |
| `${kuiklyVersion}` | `2.31.0-2.1.21` | `2.31.0` | 底层 Kuikly 产物版本 |
| HarmonyOS 的 Android/KMP Maven 坐标 | `1.0.0-2.0.21-ohos` / `2.31.0-2.0.21-ohos` | 同上 | 仅 HarmonyOS 2.0 兼容构建时需要 |

> **源码模式**：本仓例工程使用 `project(":a2ui")` 风格的工程依赖，由 `A2uiDep` / `KuiklyDep` 根据 `a2ui.useSource` / `kuikly.useSource` 开关自动切换，详见 [`SETUP-zh_CN.md`](../SETUP-zh_CN.md)。

---

## 业务集成模式

DSL 接入的业务代码 = **Kuikly DSL Kotlin 页面**，因此业务方需要**维护一个自己的 KMP 模块**（就像本仓库的 `:demo`），把带 `@Page` 注解的 Pager 类编进该模块，宿主 App 再依赖它。仓库模块结构参考如下：

```
:core                    ─┐
:a2ui (KMP 库)       ├─►  :demo (业务 KMP 库)  ──►  :androidAppForKuiklyPage
:core-annotations         │    - 业务 @Page 页面示例         (Android 应用壳)
:core-ksp (KSP)           │    - core-ksp 生成 pageName     - 加载 pageName 渲染
:compose                  ─┘    - 里面的 A2UISurface { }
```

宿主 App 侧只负责通过原有 `contextCodeHandler.openPage(container, moduleName, pageName, pageData)` → `KuiklyRenderViewBaseDelegator.onAttach(...)`（Android）/ `KuiklyRenderViewControllerBaseDelegator`（iOS）/ `Kuikly({...})`（OHOS）加载页面。Android 不要求把业务原 delegator 换成 `KuiklyBaseView`；后者仅是可选便捷封装。

---

## Android 接入

### 1. 依赖

**Android SDK 前提**：使用匹配的 Kuikly Core、`core-render-android` 与 A2UI renderer；工厂走原 `IKuiklyRenderExport.renderViewExport/moduleExport`，不要求新增全局扩展 API。业务原 export callback 调用 `A2UIRenderRegistration.register(export)`，见下文。版本表仅为配置示例，实际兼容性以已验证产物为准。

**产物模式（下游业务接入推荐，SDK 满足上述前提后）**：

```kotlin
// 业务 KMP 模块（`:mybiz`）——承载 @Page Pager
dependencies {
    commonMainImplementation("com.tencent.kuikly-open:core:${kuiklyVersion}")
    commonMainImplementation("com.tencent.kuikly-open:core-annotations:${kuiklyVersion}")
    commonMainImplementation("com.tencent.kuikly-a2ui-open:a2ui:${a2uiVersion}")
    add("kspCommonMainMetadata", "com.tencent.kuikly-open:core-ksp:${kuiklyVersion}")
    // 如需 Compose DSL：
    commonMainImplementation("com.tencent.kuikly-open:compose:${kuiklyVersion}")
}

// 宿主 App 模块（`:myapp`）
dependencies {
    implementation(project(":mybiz"))                                                 // 业务 KMP 页面
    implementation("com.tencent.kuikly-a2ui-open:a2ui:${a2uiVersion}")
    implementation("com.tencent.kuikly-a2ui-open:a2ui-render-android:${a2uiVersion}")
    implementation("com.tencent.kuikly-open:core-render-android:${kuiklyVersion}")
    implementation("com.github.bumptech.glide:glide:4.16.0")
}
```

**源码模式（仅本仓内示例工程使用，下游业务请忽略）**：

```kotlin
// androidAppForKuiklyPage/build.gradle.kts（本仓示例）
dependencies {
    implementation(project(":demo"))                       // 本仓业务 KMP 示例模块
    implementation(A2uiDep.a2ui(project))                  // project(":a2ui")
    implementation(A2uiDep.a2uiRenderAndroid(project))     // project(":a2ui-render-android")
    implementation(KuiklyDep.coreRenderAndroid(project))
    implementation("com.github.bumptech.glide:glide:4.16.0")
}
```

### 2. Application 初始化

在 `Application.onCreate()` 调用 `A2UIAndroidNativeMethodHandler.install(this)` 安装 native method handler；它不注册 View / Module 工厂。工厂另在业务原 `registerExternalRenderView(export)` 回调调用 `A2UIRenderRegistration.register(export)`，保留原 delegate，其已有业务注册也在同一回调执行。自定义组件注册早于 export callback 与创建，名称全局唯一、工厂稳定由业务保证，不支持同名热替换。纯 Compose Surface 不需要这项安装。

```kotlin
import com.tencent.kuikly.a2ui.render.android.A2UIRenderRegistration
import com.tencent.kuikly.core.render.android.IKuiklyRenderExport

override fun registerExternalRenderView(kuiklyRenderExport: IKuiklyRenderExport) {
    A2UIRenderRegistration.register(kuiklyRenderExport)
}
```

将该方法加到业务已有 delegate，不新建包装 delegate；原业务 View / Module 注册保留。

```kotlin
import com.tencent.kuikly.a2ui.render.android.A2UIAndroidNativeMethodHandler
import com.tencent.kuikly.core.render.android.adapter.KuiklyRenderAdapterManager

class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Kuikly 图片/视频/音频 Adapter（同 Native 页）
        KuiklyRenderAdapterManager.krImageAdapter = MyImageAdapter(this)
        KuiklyRenderAdapterManager.krVideoViewAdapter = MyVideoAdapter()
        KuiklyRenderAdapterManager.krAudioViewAdapter = MyAudioAdapter()

        A2UIAndroidNativeMethodHandler.install(this)
    }
}
```

### 3. Activity 中加载 Kuikly 页面

**业务原图 1 不需要改成图 2。** 已有 `contextCodeHandler.openPage(container, moduleName, pageName, pageData)` → `KuiklyRenderViewBaseDelegator.onAttach(...)` 的加载链直接保留，不更换业务 delegator，不包装原 delegate。`KuiklyBaseView` 只是 SDK 对 delegator 的可选便捷封装，不是 A2UI 必须使用的容器，也不需要给它新增 `onBackPressed()` 方法。

下面引用本仓库 demo 的 [`ContextCodeHandler.kt`](../androidAppForKuiklyPage/src/main/java/com/tencent/kuikly/a2ui/demo/ContextCodeHandler.kt)，展示四参数入口与生命周期；它是**示例业务封装，不是 A2UI SDK API**。下游可复用自己的 handler，无须新增另一套 A2UI handler；已有 delegate 保留并在原 export callback 显式调用 `A2UIRenderRegistration.register(export)` 后注入，不包装或替换。

```kotlin
import android.os.Bundle
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import com.tencent.kuikly.a2ui.demo.ContextCodeHandler

class MyKuiklyPageActivity : AppCompatActivity() {
    private val contextCodeHandler = ContextCodeHandler()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = FrameLayout(this)
        setContentView(container)
        contextCodeHandler.openPage(container, "", "MyBizPage", emptyMap())
    }

    override fun onResume() { super.onResume(); contextCodeHandler.onResume() }
    override fun onPause() { contextCodeHandler.onPause(); super.onPause() }
    override fun onDestroy() {
        contextCodeHandler.onDetach()
        super.onDestroy()
    }

    override fun onBackPressed() {
        if (contextCodeHandler.onBackPressed()) return
        super.onBackPressed()
    }
}
```

示例 Android JVM 页面把 `moduleName` 实际作为 `contextCode` 传入，故这里使用 `""`，不能误填 iOS 的 framework 名。业务原有 contextCode 加载方式保持不变。demo handler 内部等待容器**宽高均大于 0**，向 SDK `onAttach()` 传入有效 `Size`，并在 `onDetach()` 时取消未完成的布局等待，避免销毁后挂载；挂载前的 `onResume()` / `onPause()` 也转发给原 SDK delegator，挂载后继续转发生命周期。**单个 demo handler 只允许一次 `openPage()`，重复调用拒绝；换页使用新实例。** 这是 demo 封装的生命周期约束，不要求业务照抄，自己的 handler 仍保留原换页逻辑。`onBackPressed()` 返回 `true` 表示页面消费，返回 `false` 则继续原宿主返回逻辑。

宿主加载链不变；工厂在业务原 export callback 调用 `A2UIRenderRegistration.register(export)`，Application `install(this)` 仅负责 native method handler。demo 默认 delegate 已提供原 export 调用，下游注入已有 delegate 时须显式调用，不能认为任意 delegate 原样注入就会自动注册。iOS 按下文原 context callback 显式 prepare；OHOS 走原 map 注册及成功 load-ready，不包装宿主。

### 4. Kuikly Pager 里嵌入 `A2UISurface { }`

在业务 KMP 模块里写：

```kotlin
import com.tencent.kuikly.a2ui.dsl.embed.A2UISurface
import com.tencent.kuikly.a2ui.dsl.embed.A2UISurfaceDSLView
import com.tencent.kuikly.core.annotations.Page
import com.tencent.kuikly.core.pager.Pager
import com.tencent.kuikly.core.views.RichText
import com.tencent.kuikly.core.views.View

@Page("MyBizPage")
class MyBizPage : Pager() {

    private var surface: A2UISurfaceDSLView? = null

    override fun body() = ViewBuilder {
        View {
            attr { flexDirectionColumn(); padding(16f) }

            RichText { attr { text("宿主 Kuikly DSL 组件") } }

            A2UISurface {
                surface = this                       // 拿到句柄给命令式流控用
                attr { flex(1f) }
                event {
                    action { surfaceId, tag, actionJson ->
                        // A2UI 组件点击回调。actionJson 是完整的 A2UI action JSON，
                        // 根据业务类型建议按以下路线处理：
                        //   - action.event   → 服务端发送事件，客户端自行决定 UI。
                        //                       例如约定 event.name == "toast" 时弹 Kuikly ModalView。
                        //   - action.functionCall → spec 内置只有 openUrl，其余为你注册的自定义函数。
                        // 参见下方“Action 回调协议约定”小节。
                    }
                    openUrl { url ->
                        // 处理 Markdown 链接
                    }
                    dataModelChanged { snapshotJson, changedKey ->
                        // 双向绑定回流（需协议启用 sendDataModel）
                    }
                }
            }
        }
    }

    // 例：网络回调 / SSE 分片调用
    fun onChunkReceived(chunk: String) { surface?.writeStream(chunk) }
    fun onStreamDone() { surface?.finishStream() }
}
```

完整可运行示例：[`A2UISurfaceDemoPager.kt`](../demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/A2UISurfaceDemoPager.kt)。

---

## iOS 接入

### 1. 关于 iOS 产物依赖的重要说明

详见 [A2UI_INTEGRATION_NATIVE_PAGE.md#iOS-接入](A2UI_INTEGRATION_NATIVE_PAGE.md#ios-接入)。核心要点回顾：

- `OpenKuiklyIOSRender` / `OpenKuiklyA2UIIOSRender` 是**产物 pod**，已发 CocoaPods trunk。
- `a2ui` / `a2ui_demo` 是**Kotlin cocoapods 插件生成的本地 podspec**，**不上 trunk**。下游业务必须自建 KMP 模块（就像本仓的 `:demo`），通过 Kotlin cocoapods 插件生成自己的 K/N framework。Kuikly 页接入场景里 **必须**自建，因为 @Page 页面代码必须被打包到业务 framework 里。

### 2. Podfile

Kuikly 页宿主推荐使用 `pod 'a2ui_demo'`——它把 A2UI KMP 逻辑和业务 KMP 逻辑一并编入同一个 K/N framework（默认名 `A2UIDemo`），运行时只有一个 KMP framework，无 duplicate-symbol 风险。

**产物模式（下游业务接入推荐）**：

```ruby
platform :ios, '15.0'

target 'MyApp' do
  use_modular_headers!

  # 承载业务 KMP Pager 的 framework（本地 Kotlin cocoapods 插件生成，
  # 注意：这是业务自己 KMP 模块的 podspec，始终 :path）
  pod 'a2ui_demo', :path => '<path-to-biz-kmp-module>'

  # Kuikly / A2UI 原生渲染层（CocoaPods Trunk 产物）
  pod 'OpenKuiklyIOSRender', '2.31.0'
  pod 'OpenKuiklyA2UIIOSRender', '1.0.0'

  # ⚠️ 不要再单独引 `pod 'a2ui'`——K/N 静态 framework 会产生
  #    duplicate stdlib-cache symbols
end
```

**源码模式（仅本仓内示例工程使用，下游业务请忽略）**：

```ruby
platform :ios, '15.0'

target 'MyApp' do
  use_modular_headers!

  pod 'a2ui_demo',               :path => '<path-to-biz-kmp-module>'
  pod 'OpenKuiklyIOSRender',     :path => '<path-to-repo-root>'
  pod 'OpenKuiklyA2UIIOSRender', :path => '<path-to-repo-root>'
end
```

本地源码联调时，上游 Kuikly podspec 与 A2UI podspec 都通过 `KUIKLY_VERSION` 读取版本。若上游默认版本与 A2UI 依赖不一致，使用同一个已配置版本执行 `KUIKLY_VERSION=<匹配版本> pod install --no-repo-update`；这是源码依赖解析标签，不表示新能力已经发布。

### 3. AppDelegate 初始化

AppDelegate 可调用无参数、幂等 `A2UIIOSRuntime.install()` 保持 native 类引用，不安装全局工厂或预热页面。View / Module 优先按 Objective-C 导出类名经 Kuikly 原通道创建，名称与类名匹配且确保链接。需要闭包构造的自定义组件使用 SDK 固定 `A2UICustomRenderView` 适配，处理测量/Shadow、属性、事件和复用，不包装业务宿主。standalone `A2UISurfaceView` 才配置其 `frameworkName`。

在原 `fetchContextCode` callback 显式调用 `A2UIIOSRuntime.prepare(frameworkName:completion:)`，完成 native 注册缓存同步后才回传原 framework / contextCode；不更换原 delegate/delegator，不改生命周期，不用预热或懒创建 Module 替代创建前初始化。Native-first 后页面仍须可注册；KSP 页面注册与全局 BridgeManager 初始化解耦是独立缺陷修复，不是自动 prepare 要求。

**发布边界**：使用匹配源码或已验证产物，不把示例 Pod 版本当能力承诺、不猜新版号。纯 Compose 应用不引入此 renderer 或安装；OHOS 按原 map 注册及成功 load-ready 接入。

```swift
import UIKit
import OpenKuiklyA2UIIOSRender

@main
class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        A2UIIOSRuntime.install()

        window = UIWindow(frame: UIScreen.main.bounds)
        window?.rootViewController = MyKuiklyPageViewController()
        window?.makeKeyAndVisible()
        return true
    }
}
```

### 3. ViewController 加载 Kuikly 页

```swift
import UIKit
import OpenKuiklyIOSRender
import OpenKuiklyA2UIIOSRender

final class MyKuiklyPageViewController: UIViewController {

    private static let pageName = "MyBizPage"

    private var delegator: KuiklyRenderViewControllerBaseDelegator?
    private let container = UIView()

    override func viewDidLoad() {
        super.viewDidLoad()

        setupContainer()

        let d = KuiklyRenderViewControllerBaseDelegator(
            pageName: Self.pageName,
            pageData: [:]
        )
        d.delegate = self
        delegator = d
        d.viewDidLoad(with: container)
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        delegator?.viewDidLayoutSubviews()
    }
    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated); delegator?.viewWillAppear()
    }
    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated); delegator?.viewDidAppear()
    }
    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated); delegator?.viewWillDisappear()
    }
    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated); delegator?.viewDidDisappear()
    }

    private func setupContainer() {
        container.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(container)
        NSLayoutConstraint.activate([
            container.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
            container.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            container.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            container.bottomAnchor.constraint(equalTo: view.bottomAnchor),
        ])
    }
}

extension MyKuiklyPageViewController: KuiklyRenderViewControllerBaseDelegatorDelegate {
    // 保留业务原有 framework / contextCode 加载方式，不属于安装参数。
    func fetchContextCode(withPageName pageName: String,
                          resultCallback callback: @escaping KuiklyContextCodeCallback) {
        A2UIIOSRuntime.prepare(frameworkName: "A2UIDemo") {
            callback("A2UIDemo", nil)
        }
    }
    func createLoadingView() -> UIView { UIView() }
    func createErrorView() -> UIView   { UIView() }
}
```

---

## HarmonyOS (OHOS) 接入

### 1. 依赖与应用级安装

依赖配置和 KMP 产物构建见 [Native Page](A2UI_INTEGRATION_NATIVE_PAGE.md#harmonyos-ohos-接入)。Ability 的 `A2UIOhosRuntime.install()` 只保存 runtime 配置，不安装全局工厂或预热 Page。业务原 delegate 的 View / Module map 调用 `registerViews/registerModules`，自定义注册早于 map 导出；名称全局唯一、工厂稳定由业务保证，不处理同名替换或 ArkTS/C++ 同步恢复。

原 NativeManager 保留 `loadNative` → `Napi.initKuikly()` 链，正常返回后显式调用 `A2UIOhosRuntime.onNativeLoadReady()`；初始化异常或后续能力/注册快照校验失败时，不得宣布 ready 或继续创建 A2UI 组件。当前原 SDK 的 `SetCallKotlin` 保存回调后固定返回 `0`，该整数不是成功/失败状态，不能用非零或正数判断成功。`onNativeLoadReady()` 只有在能力校验和协议快照同步均通过后才标记准备完成，不应捕获其异常后继续创建。SDK 没有静态 `nativeManager` setter，仍在原 `Kuikly` 参数中传入实例：

在业务现有 `loadNative` 中，`Napi.initKuikly()` 正常返回后、返回原 SDK 整数之前增加以下调用；保留业务已有的错误处理，不为该返回值添加猜测的成功码判断：

```typescript
A2UIOhosRuntime.onNativeLoadReady();
```

Ability 只保存 runtime 配置；下面的 `BusinessNativeManager` 路径指向业务**已有** manager 模块，自行替换为实际路径，不为 A2UI 另造 manager：

```typescript
import { UIAbility } from '@kit.AbilityKit';
import { KuiklyRenderAdapterManager } from '@kuikly-open/render';
import { A2UIOhosRuntime } from '@kuikly-a2ui-open/render';
export { businessNativeManager } from '../runtime/BusinessNativeManager';

export default class MyAbility extends UIAbility {
  onCreate(): void {
    KuiklyRenderAdapterManager.krVideoViewAdapter = new MyVideoAdapter();
    KuiklyRenderAdapterManager.krAudioViewAdapter = new MyAudioAdapter();
    A2UIOhosRuntime.install();
  }
}
```

### 2. 保持普通 Kuikly 页宿主

保留原 `pageName/pageData`、delegate 和 NativeManager，不包装或替换，不做回放或页面 bind。业务已有 map 内容先保留，再调用 A2UI 的 `registerViews/registerModules`；以下仅展示空业务 map 的最小调用。即使没有业务自定义组件，也须注册 `A2UIBridgeModule`，不能实例化抽象 `IKuiklyViewDelegate`：

```typescript
import {
  IKuiklyViewDelegate, KRNativeRenderController, KRRenderModuleExportCreator,
  KRRenderViewExportCreator, Kuikly
} from '@kuikly-open/render';
import { A2UIOhosRuntime } from '@kuikly-a2ui-open/render';
import { businessNativeManager } from '../entryability/MyAbility';

class BusinessDelegate extends IKuiklyViewDelegate {
  getCustomRenderViewCreatorRegisterMap(): Map<string, KRRenderViewExportCreator> {
    return A2UIOhosRuntime.registerViews(new Map<string, KRRenderViewExportCreator>());
  }
  getCustomRenderModuleCreatorRegisterMap(): Map<string, KRRenderModuleExportCreator> {
    return A2UIOhosRuntime.registerModules(new Map<string, KRRenderModuleExportCreator>());
  }
}

@Entry
@Component
struct MyKuiklyPage {
  private controller: KRNativeRenderController | null = null;
  private delegate = new BusinessDelegate();

  onBackPress(): boolean | void {
    return this.controller?.onBackPress() === true;
  }

  aboutToDisappear(): void {
    this.controller = null;
  }

  build() {
    Kuikly({
      pageName: 'MyBizPage',
      pageData: {},
      delegate: this.delegate,
      nativeManager: businessNativeManager,
      onControllerReadyCallback: (controller: KRNativeRenderController): void => {
        this.controller = controller;
      }
    })
    .width('100%')
    .height('100%')
  }
}
```

`onControllerReadyCallback` 是 SDK 原标准 callback，返回键引用、其他业务 callback 与 `aboutToDisappear` cleanup 原样保留。工厂走原 map，load-ready 只显式同步 A2UI 协议名单、catalog/函数/Icon 缓存，与页面路由分离；不新增全局工厂或自动 prepare/生命周期通道，不需要页面 bind，也不能以懒创建 Module 替代创建前初始化。

### 3. 通用 NAPI 与升级边界

`napi_init.cpp` 保留通用 `initKuikly`、原 `napi_module` 注册/CMake exports，不另造 A2UI 专属 NAPI、TSFN 或 `RootA2UI*` 绕过通用协议缺口。OHOS generic native API / KSP provider bootstrap 与 intrinsic-size 的实际实现仍需核对，接口存在不代表当前已接通或验证。

Native/KSP ABI 匹配为独立约束：Kuikly SDK、`core-ksp`、provider、`libshared_api.h` 和业务 `.so` 保持一致，重新生成并链接唯一 `libshared.so`；不新增 `libA2UI.so` 或复制 singleton。版本能力以实际验证为准，不猜新版号。纯 Compose 不引入旧 renderer 或安装；旧 `ComposeSampleWithA2UI` 为 Compose 嵌入 DSL，继续使用原宿主链。

---

## `A2UISurface { }` DSL 用法

Kuikly DSL 组件 `A2UISurface` 是本模式下 A2UI 子树的入口。它是**普通 DSL 组件**，可以作为任何父容器的子节点，参与父级 Flex 布局。

```kotlin
A2UISurface {
    attr {
        // 常规 View 属性都可用：flex / width / height / margin / padding …
        flex(1f)
        marginTop(8f)
    }
    event {
        action { surfaceId, tag, actionJson -> /* … */ }
        openUrl { url -> /* … */ }
        dataModelChanged { snapshotJson, changedKey -> /* … */ }
    }
}
```

---

## 事件回调与命令式 API

### 事件

| 回调 | 说明 |
|------|------|
| `action { surfaceId, tag, actionJson -> ... }` | A2UI 1.0 组件触发事件时，`actionJson` 为 `{"version":"1.0","action":{...}}` 标准消息；函数调用声明使用 `functionCall` 内字符串 `@call`，不包装为用户事件（见下方 [Action 回调协议约定](#action-回调协议约定)） |
| `openUrl { url -> ... }` | Markdown 链接被点击 |
| `dataModelChanged { snapshotJson, changedKey -> ... }` | 双向绑定数据变化（需协议启用 `sendDataModel`） |

### 命令式方法（用 `A2UISurfaceDSLView` 句柄调用）

| 方法 | 说明 |
|------|------|
| `surface.writeStream(chunk)` | 追加一段 A2UI 协议流；`didInit` 之前调用会自动缓冲 |
| `surface.finishStream()` | 通知流结束，触发最终布局 |
| `surface.resetStream()` | 清空当前 A2UI 子树、重置 parser，用于**替换**内容而非追加 |

---

## Action 回调协议约定

本项目仅支持 A2UI 1.0。`Button.action` 的声明采用下列二选一结构；`action.event` 的点击回调 `actionJson` 是包含 `version/action` 的标准 Renderer→Agent 消息：

| Action 类型 | 组件中的声明 | 语义 |
|---|---|---|
| `action.event` | `{"event":{"name":"submit","context":{}}}` | 点击回传 `{"version":"1.0","action":{...}}`；宿主从 `message.action` 读取事件 |
| `action.functionCall` | `{"functionCall":{"@call":"openUrl","args":{"url":"https://example.com/"}}}` | 执行当前 catalog 中允许的函数；自定义函数需精确注册 `(catalogId, name)` |

`sourceComponentId` 是协议组件 ID，不是整数 `tag`；`surfaceId` 与 `timestamp` 由 SDK 生成，context/userMessage 在点击时解析。函数 wire 不含 `returnType` 等 native 元数据，执行仍受本地权限与可信激活约束。

**Demo 里的约定**：本仓库 KMP demo（`A2UISurfaceDemoPager`）约定 `action.name == "toast"` 表示提示，`action.context.title` / `action.context.message` 为标题和内容。宿主 Pager 可在回调中读取 `message.action` 并弹 Kuikly `ModalView` / 派发路由。

**Kotlin 侧最小示例**：

```kotlin
event {
    action { surfaceId, tag, actionJson ->
        val obj = JSONObject(actionJson)
        val event = obj.optJSONObject("action")
        if (event?.optString("name") == "toast") {
            val ctx = event.optJSONObject("context")
            val title = ctx?.optString("title").orEmpty()
            val message = ctx?.optString("message").orEmpty()
            // 展示 Kuikly ModalView / RichText header 等原生反馈
        }
    }
}
```

**告警日志**：当 JSON 里的 `action.functionCall` 使用了既非注册的自定义函数、也非 spec 保留名（当前仅 `openUrl`）时，`A2UIBridgeManager` 会打印一条 `[A2UI] warn: …` 提示，帮助你快速发现拼写错误或非 spec 用法。

---

## 参考实现

| 平台 | 参考路径 |
|------|---------|
| Android Kuikly 页宿主 | [`androidAppForKuiklyPage`](../androidAppForKuiklyPage) |
| iOS Kuikly 页宿主 | [`iosAppForKuiklyPage`](../iosAppForKuiklyPage) |
| OHOS Kuikly 页宿主 | [`ohosAppForKuiklyPage`](../ohosAppForKuiklyPage) |
| 业务 KMP 模块示例 | [`:demo`](../demo) — 内含 `A2UISurfaceDemoPager` 等 `@Page` 示例 |
