# KuiklyUI-A2UI 工程 — 环境配置指南

本工程的运行依赖 KuiklyUI。A2UI 对 KuiklyUI 提供**两种依赖模式**，由
`kuikly.useSource` 单一开关控制（详见下文）。

- **产物模式（默认）** —— 从 `com.tencent.kuikly-open:*` 的 Maven /
  Pod / OHPM 已发布包消费，不需要本地 KuiklyUI 源码。
- **源码模式（显式开启）** —— 从本地 KuiklyUI 仓库源码依赖以下模块：
  `:core`、`:core-render-android`、`:compose`、`:core-annotations`、
  `:core-ksp`、`core-render-ohos`、`core-render-ios`、
  `OpenKuiklyIOSRender`。用于与 KuiklyUI 一起源码联调。

> 除了对上游 Kuikly 的 `kuikly.useSource` 之外，本仓库还有一个**独立
> 开关 `a2ui.useSource`** 用来控制 A2UI **自身模块**（`:a2ui` /
> `:a2ui-compose` / `:a2ui-render-android`）在 Android / KMP 及适用的
> 平台消费路径中是走源码还是产物。两者互不绑定，各端场景约束不同，详见 §2。

> 作用范围：`kuikly.useSource` 开关同时影响三端的 Kuikly 依赖消费
> 方式：
>
> - **Android / KMP**（Kotlin 2.1.21，`settings.gradle.kts` /
>   `settings.2.1.21.gradle.kts`）—— 产物模式用
>   `com.tencent.kuikly-open:*` Maven 坐标；源码模式用
>   `includeBuild(<kuikly.projectDir>)`。
> - **iOS CocoaPods** —— 产物模式用 CocoaPods trunk 的
>   `'<kuikly.version>'`；源码模式用
>   `:path => <kuikly.projectDir>`。
> - **HarmonyOS**（`settings.2.0.ohos.gradle.kts` + 各
>   `ohosAppFor*/entry/oh-package.json5` + `a2ui-render-ohos/oh-package.json5`
>   + `ohosAppFor*/build-profile.json5`）—— 产物模式从 ohpm registry
>   消费 `"@kuikly-open/render": "<kuikly.version>"`；源码模式由
>   [`scripts/apply-ohos-mode.sh`](scripts/apply-ohos-mode.sh) 自动把
>   `oh-package.json5` 改写为 `"file:../..?/core-render-ohos"` 并在
>   `build-profile.json5` 的 `modules` 数组中补回 `{"name":"render",
>   "srcPath":"../core-render-ohos"}` 块，由
>   [`scripts/link-kuikly.sh`](scripts/link-kuikly.sh) 统一驱动（详见
>   §4 HarmonyOS 段）。
>
> 仓库内 Kotlin Pod（`pod 'a2ui'` / `pod 'a2ui_demo'`）使用本地
> `:path =>` podspec；Native/DSL 的 `OpenKuiklyA2UIIOSRender` 随
> `a2ui.useSource` 切换，纯 Compose App 不依赖此 renderer，详见 §5 iOS 段。

## 1. 选择依赖模式：`kuikly.useSource`

默认 `false`（产物模式）。

解析优先级（命中即停止）：

1. Gradle 命令行 `-Pkuikly.useSource=true|false`
2. `KUIKLY_USE_SOURCE=true|false` 环境变量
3. `<project-root>/local.properties` → key `kuikly.useSource`
4. `<project-root>/gradle.properties` → key `kuikly.useSource`

```bash
# 单次：以源码模式打开 IDE / 跑 Gradle
./gradlew -Pkuikly.useSource=true :androidAppForKuiklyPage:installDebug

# 持久（推荐 Kuikly 贡献者）：
echo "kuikly.useSource=true" >> local.properties
```

## 2. 选择 A2UI 自身的依赖模式：`a2ui.useSource`

**默认 `true`（源码模式）**。此开关与 `kuikly.useSource` 完全独立，
只影响 A2UI 自身模块（`:a2ui` / `:a2ui-compose` / `:a2ui-render-android`）在
`settings.*.gradle.kts` 中是否被 `include(...)`，进而影响 iOS 侧
`pod 'a2ui'` 能否被解析、HarmonyOS 侧 `:a2ui:linkShared…` Gradle 任
务是否存在。

解析优先级（与 `kuikly.useSource` 完全对称）：

1. Gradle 命令行 `-Pa2ui.useSource=true|false`
2. `A2UI_USE_SOURCE=true|false` 环境变量
3. `<project-root>/local.properties` → key `a2ui.useSource`
4. `<project-root>/gradle.properties` → key `a2ui.useSource`

### 2.1 各端场景的约束

A2UI 的 Native 入口类必须打进 Kotlin/Native 链接产物（iOS 的
`A2UICore.framework`、OHOS 的 `libshared.so`）。这类 `.framework` /
`.so` 是**链接产物**，不是能从 Maven / CocoaPods / ohpm 直接下发的东
西，所以某些场景强制要求 `a2ui.useSource=true`。详见下表：

| 场景 | 消费的 A2UI 产物 | 是否支持 `a2ui.useSource=false`（产物模式） |
|---|---|---|
| **Android / KMP**：所有 `androidAppFor*` | 所选渠道 A2UI group 的 `a2ui:<ver>` / `a2ui-render-android:<ver>`；Compose 页使用 `a2ui-compose:<ver>` | ✅ 支持 — 对应产物及传递依赖必须已发布 |
| **iOS**：`iosAppForKuiklyPage` / `iosAppForBothPages` / `iosAppForComposePage` | `pod 'a2ui_demo', :path => '../demo'` → `:demo` 消费 `A2uiDep.a2ui(…)` / `a2uiCompose(…)` | ✅ 支持 — artifact 模式需 `a2ui`、`a2ui-compose` 及匹配 Kuikly 产物均已存在，链接为单一业务 framework |
| **iOS**：`iosAppForNativePage` / `iosAppForTest` | `pod 'a2ui', :path => '../a2ui'` → 直接消费 `:a2ui/iosMain` 原件 | ❌ **强制 `true`** — 本地 `a2ui.podspec` 要求 `:a2ui:generateDummyFramework` 任务存在，而该任务只有在 `:a2ui` 作为本地 subproject 被 include 时才存在 |
| **HarmonyOS**：`ohosAppForKuiklyPage` / `ohosAppForBothPages` | `:demo:linkSharedDebugSharedOhosArm64` 产的 `libshared.so`（`:demo` 以 `api(A2uiDep.a2ui(…))` 消费 A2UI） | 原理上可行 — artifact 模式下 `:demo` 从 Maven 拉 `a2ui:<ver>-<kotlin>-ohos`。但统一入口脚本 `2.0_a2ui_ohos_build.sh` 为简化流程**无条件 `export A2UI_USE_SOURCE=true`**，详见 §2.3 |
| **HarmonyOS**：`ohosAppForNativePage` / `ohosAppForTest` | `:a2ui:linkSharedDebugSharedOhosArm64` 产的 `libshared.so` | ❌ **强制 `true`** — 该 Gradle 任务只有在 `:a2ui` 作为本地 subproject 被 include 时才存在；Kotlin/Native `.so` 是链接产物，发布的 `.klib` 无法替代 |

### 2.2 iOS `setup.sh` 的行为

各 `iosAppFor*/setup.sh` 对 `a2ui.useSource=false` 的处理方式按上表
场景区分：

- `iosAppForKuiklyPage/setup.sh`、`iosAppForBothPages/setup.sh`：
  在 artifact 模式下**跳过 `:a2ui:generateDummyFramework`**（该任务
  不存在），仅运行 `:demo:generateDummyFramework`，然后 `pod install`
  安装其 Podfile 中的依赖。
- `iosAppForComposePage/setup.sh`：仅生成 `:demo:generateDummyFramework`，同步正式资源后生成工程并安装 `a2ui_demo` + `OpenKuiklyIOSRender`，不依赖旧 `OpenKuiklyA2UIIOSRender`。产物模式需要 `a2ui-compose`、`a2ui` 及匹配 Kuikly 产物已存在，详见 [Compose Page 接入指南](docs/A2UI_INTEGRATION_COMPOSE_PAGE.md)。
- `iosAppForNativePage/setup.sh`、`iosAppForTest/setup.sh`：
  在 artifact 模式下**直接 `exit 1` 并打印友好提示**，要求切回
  `a2ui.useSource=true`，因为这两个场景的 Podfile 用了
  `pod 'a2ui', :path => '../a2ui'`，artifact 模式下 `:a2ui` 不被
  include，Gradle 侧 dummy framework 任务不存在，`pod install` 阶段
  一定失败且报错晦涩。

### 2.3 HarmonyOS 构建脚本 `2.0_a2ui_ohos_build.sh` 为什么无条件开源码模式

[`2.0_a2ui_ohos_build.sh`](2.0_a2ui_ohos_build.sh) 一次性构建两份
`libshared.so`：

| Gradle 任务 | 产物 | 消费者 app |
|---|---|---|
| `:a2ui:linkSharedDebugSharedOhosArm64` | A2UI 运行时精简版 `libshared.so` | `ohosAppForNativePage`、`ohosAppForTest` |
| `:demo:linkSharedDebugSharedOhosArm64` | A2UI 运行时 + demo Pager 全量版 `libshared.so` | `ohosAppForKuiklyPage`、`ohosAppForBothPages` |

其中前一个任务对源码模式有**硬性要求**（Kotlin/Native `.so` 必须由
声明 `binaries.sharedLib(...)` 的本地模块链接产出，`.klib`
无法替代）。因此脚本在开头 `export A2UI_USE_SOURCE=true`，
**优先级高于** `gradle.properties` / `local.properties` 的任何设置，
保证脚本在仓库被调成 App 侧 artifact 测试状态时也能正常跑通。

> 严格地说，只有 NativePage/Test 的那条产线强制源码；
> KuiklyPage/BothPages 对应的 `:demo:linkShared…` 单独跑在 artifact
> 模式下也能成立。但脚本图省事统一开了源码模式。

## 3. 产物模式下配置上游 Kuikly 版本

产物模式下，`kuikly.maven.channel=open/internal` 分别选择
`com.tencent.kuikly-open` / `com.tencent.kuikly`。Kuikly、Chart、A2UI 的 Maven
下载和 A2UI 发布共用渠道地址：open 为 `https://mirrors.tencent.com/repository/maven/kuikly-open/`，
internal 为 `https://mirrors.tencent.com/repository/maven/kuikly/`。Web 仅支持 open。

`kuikly.version` / `KUIKLY_VERSION` 是**基础版本**；
[`KuiklyDep.kuiklyCoordinateVersion`](buildSrc/src/main/java/KuiklyDep.kt) 自动拼接 Kotlin 后缀。
完整 Maven 版本用 `kuikly.artifactVersion` / `KUIKLY_ARTIFACT_VERSION` 原样覆盖，
不要把 `2.31.0-2.1.21` 填进基础版本，否则会重复拼接。

Gradle 解析顺序为 `-P` → 环境变量 → `local.properties` → 项目属性（包括
`gradle.properties`）→ 代码默认值。Shell / Ruby 没有 `-P`，从环境变量开始解析。
显式基础版本会覆盖渠道默认值；升级及切换渠道前，检查本机与 CI 是否还固定旧版本。
非 Web 构建可显式使用 `-SNAPSHOT`，工具链段插入其前；Web 只接受固定 release。

### 3.1 升级 Kuikly 版本：一次改完清单

**本次版本矩阵（Kuikly 2.31）：**

| 依赖 | open | internal |
|---|---|---|
| Kuikly 基础版本 | `2.31.0` | `2.31.0-beta` |
| Kotlin `2.1.21` Maven Core / annotations / KSP / Android render / Compose | `2.31.0-2.1.21` | `2.31.0-beta-2.1.21` |
| Web Core / h5 / base（含 JS variant） | `2.31.0-2.1.21` | 不支持 |
| iOS renderer Pod | `OpenKuiklyIOSRender`：`2.31.0` | `KuiklyIOSRender`：`2.31.0-beta`，需确认内部 Specs 已发布 |
| OHOS renderer HAR | `@kuikly-open/render`：`2.31.0`（已发布） | `@kuikly/render`：以内部 OHPM 实际发布的 HAR 版本为准，不能推导为 Maven beta 号 |
| OHOS Maven，工具链 `2.0.21-KBA-010` | `2.31.0-2.0.21-ohos` | `2.31.0-beta-2.0.21-mini-009` |
| OHOS Maven，工具链 `2.0.21-mini-009` | 非默认工具链 | `2.31.0-beta-2.0.21-mini-009` |

OHOS 表中 Maven 版本是**解析规则**，不等于已发布或二进制兼容保证。
内网 HAR 可能有独立 `fix*-beta` 序列，必须从内部 registry / 发布记录确认准确版本；
外网 registry 不提供 `@kuikly/render`，不要凭旧注释猜版本。
Pod / HAR 不带 Kotlin 后缀。此次不升级 Kotlin/KSP 工具链、Chart `1.4.3`、A2UI `1.0.0` 或 Web npm 自身版本。

`gradle.properties` 当前没有启用 `kuikly.version` 键，**不是唯一版本真源**。
升级默认依赖需要同步以下配置：

| 文件 / 配置 | 必须同步的内容 |
|---|---|
| [`KuiklyDep.kt`](buildSrc/src/main/java/KuiklyDep.kt) | `DEFAULT_KUIKLY_VERSION` 和 `DEFAULT_INTERNAL_KUIKLY_VERSION`；保留双渠道独立默认值，不写一个全局 open 基础版本覆盖 internal |
| [`gradle.properties`](gradle.properties)、本机 `local.properties`、CI 环境 | 更新示例；移除或更新旧基础版本和完整版本覆盖项；本机文件及凭据不提交 |
| [`kuikly-mode.sh`](scripts/lib/kuikly-mode.sh)、[`kuikly_cocoapods.rb`](scripts/lib/kuikly_cocoapods.rb) | 同步 open fallback；现有 helper 不会自动切换 internal 平台包名，internal 显式传对应版本 |
| [`OpenKuiklyA2UIIOSRender.podspec`](OpenKuiklyA2UIIOSRender.podspec) | open `_kuikly_version` fallback；决定下游传递依赖 |
| [`KuiklyA2UIIOSRender.podspec`](KuiklyA2UIIOSRender.podspec) | internal `_kuikly_version` fallback；不能漏改。两份 podspec 只读 `KUIKLY_VERSION` 或自身默认值，不读 properties |
| [`a2ui-render-ohos/oh-package.json5`](a2ui-render-ohos/oh-package.json5) | 上游 renderer 包键与 HAR 版本 |
| `ohosAppFor{KuiklyPage,NativePage,BothPages,Test}/entry/oh-package.json5` | 四份入口的 renderer 与 A2UI 依赖；总计五份上游 HAR 清单 |
| [`a2ui/build.2.1.21.gradle.kts`](a2ui/build.2.1.21.gradle.kts) 与 `a2ui/build.2.0.ohos.gradle.kts` | Core 和 annotations 都显式通过 `KuiklyDep` 对齐，避免 Chart 旧传递依赖留下旧 annotations |
| `buildSrc/src/test/kotlin/{MavenChannelTest,KuiklyWebDepTest}.kt` | 默认值和 Web 基准版本；版本漂移负例必须保持不同版本 |
| 当前 SETUP / Internal / Web 使用文档 | 同步现行配置与入口；不要把历史验证记录改写成新版本已通过 |

**OHOS：** `scripts/apply-ohos-mode.sh` 每次执行都会同步 open 的五份清单，
不是仅在切换模式时才执行，不需要先切源码再切回来。纯 open 版本升级可在根目录运行：

```bash
KUIKLY_USE_SOURCE=false A2UI_USE_SOURCE=true KUIKLY_VERSION=2.31.0 \
  bash scripts/apply-ohos-mode.sh
(cd a2ui-render-ohos && ohpm install)
for app in ohosAppForKuiklyPage ohosAppForNativePage ohosAppForBothPages ohosAppForTest; do
  (cd "$app" && ohpm install)
done
```

该脚本当前**只处理 open 包键**。internal 必须先对齐 HAR 包名、版本、ArkTS import 和脚本，
见 [Internal 平台切换](README_Internal.md#43-ohos-demo)；只切 Maven channel 不够。
若实际 HAR 版本不同于基础版本，直接填写正确 HAR 版本，并避免脚本用基础版本覆盖。
检查生成的 `oh-package-lock.json5`、`oh_modules` 原生类型路径、CMake 引用；不要手改 integrity / resolved URL。
需要新 KMP `.so` 时再运行 `2.0_a2ui_ohos_build.sh` / `2.0_a2ui_ohos_build_release.sh`，
使用对应 OHOS 工具链及 JDK 17；这不是发布 HAR 的命令。

**iOS：** 五个 `iosAppFor{KuiklyPage,NativePage,BothPages,Test,ComposePage}` 都需重新解析 Pod。
open 使用 `KUIKLY_VERSION=2.31.0 pod update OpenKuiklyIOSRender --repo-update`；
含 A2UI renderer 的四个 App 若锁有旧传递依赖，还需同时更新 `OpenKuiklyA2UIIOSRender`。
internal 先按 [Internal iOS 切换](README_Internal.md#42-ios-demo) 配置真实 Specs 和模块名，
再用 `KUIKLY_VERSION=2.31.0-beta` 更新 `KuiklyIOSRender` / `KuiklyA2UIIOSRender`。
保留 KMP Pod，通过工具生成 `Podfile.lock`，不手改 checksum；使用 `.xcworkspace` 构建。

**验证与交付：** 在根目录执行各渠道依赖校验，再重建 Web：

```bash
./gradlew :a2ui:validateOpenDependencies -Pkuikly.maven.channel=open \
  -Pkuikly.version=2.31.0 -Pkuikly.useSource=false -Pa2ui.useSource=true
./gradlew :a2ui:validateInternalDependencies -Pkuikly.maven.channel=internal \
  -Pkuikly.version=2.31.0-beta -Pkuikly.useSource=false -Pa2ui.useSource=true
(cd a2ui-render-web/npm && KUIKLY_VERSION=2.31.0 npm run build && npm test && npm run prepack)
```

Web 的 `dist/manifest.json`、runtime 和 SRI 必须由构建生成，不手改版本冒充升级。
`npm test` 目前有一项与 Kuikly 升级无关的既有 `travel fixture` 断言失败（实际 69 / 期望 64），
不要用该结果判断本次升级是否成功；应单独核对该测试与 fixture 的基线。
`2.31.0` 源码 tag 包含 Canvas DPR 修复（PR #1850），应在 DPR 1/2/3 下验证
`?card=chart-doughnut`：位图尺寸为 CSS 尺寸乘 DPR，绘图上下文缩放正确，resize 和点击选择不回退。
打包后更新下游安装；若发布新 npm 制品，另选未发布的 npm 版本。
Maven / Pod / HAR 发布流程见 [发布指南](publish/README.md)，本地验证用 `publishToMavenLocal`，
远程发布需显式任务和凭据，不自动降级。

## 4. 源码模式下配置 KuiklyUI 本地仓路径

仅当 `kuikly.useSource=true` 时需要。将 `kuikly.projectDir` 设置为你
本地 KuiklyUI 仓库路径。该值会被**所有**构建工具读取（Gradle、
Podfile、iOS setup 脚本、HarmonyOS DevEco Studio（通过
`.kuikly-external` 软链）、OHOS 构建脚本）。

解析优先级（命中即停止）：

1. Gradle 命令行参数 `-Pkuikly.projectDir=/path`，或
   环境变量 `KUIKLY_PROJECT_DIR=/path`
2. `<project-root>/local.properties` 中的 `kuikly.projectDir=/path`
3. `<project-root>/gradle.properties` 中的 `kuikly.projectDir=<path>`
   （默认：`../KuiklyUI`）

推荐：把绝对路径写在 `local.properties`（该文件已被 git ignore）。

## 5. 各平台说明

**Android Compose** — 使用独立 `androidAppForComposePage`，不是旧 DSL App。构建命令为 `./gradlew -Pkuikly.useSource=false -Pa2ui.useSource=true :androidAppForComposePage:assembleDebug`；产物模式还需要已发布的匹配 `a2ui-compose`、`a2ui` 和 Kuikly 依赖。详见 [Compose Page 接入指南](docs/A2UI_INTEGRATION_COMPOSE_PAGE.md)。

**iOS** — 本仓库中 iOS 侧使用两类 A2UI Pod：

| Pod | 产物 Framework | 内含的 `@ObjCName` 入口类来源 | 典型消费者 |
|---|---|---|---|
| `pod 'a2ui'` | `A2UICore.framework`（`:a2ui` 模块产物） | `:a2ui/iosMain` 原件（5 个入口类：`A2UICoreEntry` / `A2UICustomViewRegistryBridge` / `A2UIIconRegistryBridge` / `A2UICustomFunctionRegistryBridge` / `A2UIPickerResultBridge`） | `iosAppForNativePage`、`iosAppForTest` — Native 页接入场景 |
| `pod 'a2ui_demo'` | `A2UIDemo.framework`（`:demo` 模块产物） | `:demo/iosMain` 自家薄壳（同 5 个 `@ObjCName` 名，内部转调 `:a2ui` 的 commonMain 单例） | `iosAppForKuiklyPage`、`iosAppForBothPages`、`iosAppForComposePage` — 业务 KMP 页接入场景 |

> **二选一原则**：这两个 Pod 由于都注册同名的 `@ObjCName` 类（如
> `A2UICoreEntry`），不能同时链接进同一个 App。实际使用上，每个
> `iosAppFor*` demo 的 Podfile 要么用 `a2ui` 要么用 `a2ui_demo`，不会
> 两者并存。下游业务通常复刻 `a2ui_demo` 的模式（自建 KMP 业务模块、
> 自家 iosMain 持有 5 个 `@ObjCName` 薄壳），不直接依赖 `a2ui_demo`。
> 这些桥接薄壳用于 Native/DSL facade；纯 Compose 宿主不必为了渲染
> `A2UIComposeSurface` 额外添加旧 A2UI 桥接入口。

**在仓库内（本地开发期）** — Kotlin Pod `a2ui` / `a2ui_demo`
使用 `:path => '../a2ui'` / `:path => '../demo'`，随 Xcode 构建触发
Gradle `syncFramework` 生成选中的单一 framework。这是示例的本地约定，
不表示已发布的 `a2ui` framework Pod 永远不可消费。Native/DSL render Pod
`OpenKuiklyA2UIIOSRender` 随 `a2ui.useSource` 切换：源码模式通过
`:path => '../'` 使用根目录 podspec，产物模式使用选定语义版本。
纯 Compose 不消费此 render Pod。

**上游 Kuikly 侧** Pod（`OpenKuiklyIOSRender`）则由 `kuikly.useSource`
开关决定，与 Gradle 侧 [`KuiklyDep`](buildSrc/src/main/java/KuiklyDep.kt)
的行为完全对齐，具体映射规则：

| 模式 | `iosAppFor*/Podfile` 中 `OpenKuiklyIOSRender` 的声明 |
|---|---|
| 产物模式（默认，`kuikly.useSource=false`） | `pod 'OpenKuiklyIOSRender', '2.31.0'`（从 CocoaPods trunk 拉已发布版本） |
| 源码模式（`kuikly.useSource=true`） | `pod 'OpenKuiklyIOSRender', :path => <kuikly.projectDir>`（本地源码，用于与 Kuikly 一起联调） |

版本号解析顺序与 Gradle 侧 `kuikly.version` 完全一致（env /
`local.properties` / `gradle.properties` / 默认 `2.31.0`，详见
[`scripts/lib/kuikly_cocoapods.rb`](scripts/lib/kuikly_cocoapods.rb)）。
`OpenKuiklyIOSRender` 作为纯 ObjC/C++ Pod，trunk 上的 tag 使用纯
SemVer（无 Kotlin 后缀），所以 Podfile 侧只取 `kuikly.version` 的
SemVer 段，有 `-SNAPSHOT` 后缀会被剥去。

**产物模式下集成方（下游 Native/DSL App）** — 可以通过 CocoaPods trunk 拉已发布版本：

```ruby
pod 'a2ui', '~> 1.0.0'
pod 'OpenKuiklyA2UIIOSRender', '~> 1.0.0'
# OpenKuiklyIOSRender 通过 OpenKuiklyA2UIIOSRender 的 spec.dependency 自动引入
# （版本号已在 OpenKuiklyA2UIIOSRender.podspec 中锚定为 Kuikly 2.31.0）
```

**纯 Compose 下游 App**：业务 KMP 模块消费 `a2ui-compose`（传递 `a2ui` 与 Kuikly Compose），链接为一个业务 framework，iOS App 使用业务 Pod + `OpenKuiklyIOSRender`。没有单独的 Compose Pod，也无需旧 `OpenKuiklyA2UIIOSRender`；见 [Compose Page 接入指南](docs/A2UI_INTEGRATION_COMPOSE_PAGE.md)。

本仓库没有自动发布 iOS Pod 的脚本（与 Kuikly 工程保持一致），如需
发布请在对应目录执行 `pod trunk push <podspec> --allow-warnings`，
具体命令见 [publish/README.md](publish/README.md)。其中 `a2ui_demo`
pod 虽然在仓库内被 `iosAppForKuiklyPage` / `iosAppForBothPages` 以
`:path => '../demo'` 消费，但它定位是**业务侧示例**而非对外公共 API，
下游集成方会自行实现对应 KMP 模块并通过 `:path` 方式接入，因此该
pod 有意不发布到 trunk。

**HarmonyOS** — OHOS 侧**两种模式都支持**，由同一个 `kuikly.useSource`
开关驱动，与 Android / iOS 完全对齐。切换由
[`scripts/link-kuikly.sh`](scripts/link-kuikly.sh)（内部调用
[`scripts/apply-ohos-mode.sh`](scripts/apply-ohos-mode.sh)）统一驱动：

| 模式 | `a2ui-render-ohos/oh-package.json5` 中 `@kuikly-open/render` 的声明 | `ohosAppFor*/entry/oh-package.json5` 中 `@kuikly-open/render` 的声明 | `ohosAppFor*/build-profile.json5` 的 `modules` 数组 | 本地文件系统 |
|---|---|---|---|---|
| 产物模式（默认，`kuikly.useSource=false`） | `"@kuikly-open/render": "2.31.0"`（从 ohpm registry 拉已发布版本） | 同左（版本一致） | 仅 `entry` + `a2ui_render`，无 `render` 模块块 | 无 `.kuikly-external`，无 `core-render-ohos/` |
| 源码模式（`kuikly.useSource=true`） | `"@kuikly-open/render": "file:../core-render-ohos"` | `"@kuikly-open/render": "file:../../core-render-ohos"` | 额外包含 `{"name":"render", "srcPath":"../core-render-ohos", …}` 模块块 | `.kuikly-external` 软链指向 `kuikly.projectDir`；`core-render-ohos/` 是 `kuikly.projectDir/core-render-ohos` 的 rsync 本地镜像（git-ignored） |

> 版本号解析顺序与 Gradle / CocoaPods 侧 `kuikly.version` 完全一致
> （env / `local.properties` / `gradle.properties` / 默认 `2.31.0`，
> 任何 `-SNAPSHOT` 后缀会被剥去——ohpm registry 和 CocoaPods trunk 一样
> 只收录正式发布版）。

**C/C++ 侧统一入口**：`ohosAppFor*/entry/src/main/cpp/CMakeLists.txt`
对齐 Kuikly 工程写法，用
`find_package(render REQUIRED CONFIG)` + `add_library(kuikly_render
ALIAS render::kuikly)` 消费 Kuikly 的头文件与 `libkuikly.so`。两种模式
共用同一份 CMakeLists——无论是源码镜像还是 ohpm 产物，装到
`oh_modules/@kuikly-open/render/` 之后 ohpm 生成的 CMake Config 导出
路径一致，`PACKAGE_FIND_FILE` 由 hvigor 注入。

**源码模式工作流**（本仓库内 Kuikly 联调）：

```bash
# local.properties 中设置：
#   kuikly.useSource=true
#   kuikly.projectDir=/absolute/path/to/KuiklyUI
bash scripts/link-kuikly.sh
# ↑ 会把 kuikly.projectDir/core-render-ohos 整个 rsync 到
#   <A2UI-root>/core-render-ohos（排除 build/ oh_modules/ .hvigor/
#   .cxx/ 等生成目录），同时把 .kuikly-external 软链指向
#   kuikly.projectDir，然后把 5 份 oh-package.json5 与 4 份
#   build-profile.json5 改回源码版。镜像幂等，`rsync -a --delete`
#   每次重新同步；真实源头仍是 kuikly.projectDir/core-render-ohos。
```

**从源码模式切回产物模式**：

```bash
# 把 local.properties 中的 kuikly.useSource 改回 false（或删除此行）
bash scripts/link-kuikly.sh
# ↑ 会自动清理 .kuikly-external 软链与 core-render-ohos/ 镜像目录，
#   并把 5 份 oh-package.json5 / 4 份 build-profile.json5 改回产物版。
```

> 为什么需要 `core-render-ohos/` 本地镜像而不是软链？hvigor 的
> `build-profile.json5` 的 `modules[].srcPath` 校验器会拒绝任何
> 真实目标在 workspace 之外的路径（无论绝对路径还是软链）——因此
> 源码模式下必须以"真实在 workspace 内的目录"方式提供给 hvigor。镜像
> 已在 `.gitignore` 中过滤。

**ohpm 包 `@kuikly-a2ui-open/render` 的发布** — 本仓库当前没有自动发布
脚本（与 Kuikly 工程保持一致）。发布前请确保仓库处于**产物模式**
（即 `a2ui-render-ohos/oh-package.json5` 中 `@kuikly-open/render` 是
`"<kuikly.version>"` 形式，而不是 `"file:../core-render-ohos"`），然后
在 `a2ui-render-ohos/` 目录执行 `ohpm pack` / `ohpm publish`。

## 6. A2UI 产物版本策略

本仓库包含四类产物，采用**两套相关但不同**的版本方案：

| 产物 | 方案 | 示例 | 来源 |
|---|---|---|---|
| Maven 上的 Android AAR / KMP klib（所选 A2UI group 的 `a2ui`、`a2ui-compose`、`a2ui-render-android`） | `${semantic}-${kotlin}[-ohos][-SNAPSHOT]` | `1.0.0-2.1.21`、`1.0.0-2.0.21-ohos` | `A2uiVersion.getArtifactVersion(project)` |
| iOS pods（`a2ui`、`OpenKuiklyA2UIIOSRender`） | `${semantic}`（纯 SemVer，CocoaPods 要求） | `1.0.0` | `A2uiVersion.getSemantic(project)` |
| HarmonyOS ohpm（`@kuikly-a2ui-open/render`） | `${semantic}`（纯 SemVer，OHPM 要求） | `1.0.0` | `A2uiVersion.getSemantic(project)` |
| README / 展示用途 | `${semantic}` | `1.0.0` | `A2uiVersion.getSemantic()` |

Maven 坐标中的 Kotlin 后缀遵循 Kuikly Core 约定
（`com.tencent.kuikly-open:core:2.31.0-2.1.21-SNAPSHOT`）—— KMP `.klib`
与 metadata 二进制在不同 Kotlin 编译器版本间并不兼容，因此每个支持
的 toolchain 都需要独立坐标发布。

两个获取 A2UI 产物版本的 API 都位于
[`buildSrc/src/main/java/A2uiVersion.kt`](buildSrc/src/main/java/A2uiVersion.kt)。

### 覆盖 A2UI 语义版本

优先级（`getSemantic` 与 `getArtifactVersion` 共享同一 semantic 基础；
仅支持 env 覆盖，比
[`KuiklyDep.kuiklyBaseVersion`](buildSrc/src/main/java/KuiklyDep.kt) 更简
化）：

1. `A2UI_VERSION=1.0.0 ./gradlew ...`（环境变量）
2. 否则回退到 `A2uiVersion.kt` 中的 `DEFAULT_A2UI_SEMANTIC`

### 覆盖 Kotlin 后缀

Maven 坐标中的 Kotlin 片段始终读取 `Version.getKotlinVersion()`
（位于
[`KuiklyKotlinBuildVar.kt`](buildSrc/src/main/java/KuiklyKotlinBuildVar.kt)），
其会响应 `KUIKLY_KOTLIN_VERSION`。
通过 `2.0_a2ui_ohos_build.sh` 触发的 HarmonyOS 构建会自动设置
`KUIKLY_KOTLIN_VERSION=2.0.21-KBA-010`，从而在最终坐标中生成
`-ohos` 标记（`1.0.0-2.0.21-ohos`）。

### CI 一行命令

两个基于 Gradle 的发布脚本（`2.1.21_publish.sh`、
`2.0_ohos_publish.sh`）已对齐 Kuikly 工程：接受 `$1 = MODULE`
（默认 `all`）和 `$2 = PUBLISH_TASK`（默认 `publishToMavenLocal`）两个
位置参数，通过 `KUIKLY_AGP_VERSION` / `KUIKLY_KOTLIN_VERSION` 固定
toolchain，Maven Central 凭据统一交给 Gradle 发布插件自身读取。
`2.1.21_publish.sh` 强制 `KUIKLY_USE_SOURCE=false`，保证生成的 POM
以 Maven 坐标记录上游 Kuikly 依赖（而非 `project(":core")` 引用）。
A2UI 语义版本和 Kuikly 坐标版本可通过环境变量临时覆盖：

```bash
# 覆盖 A2UI 自身发布版本
A2UI_VERSION=1.0.0 bash publish/2.1.21_publish.sh

# 覆盖 A2UI 依赖的 Kuikly 坐标版本
KUIKLY_VERSION=2.31.0 bash publish/2.1.21_publish.sh
```

但发版主路径仍推荐直接修改 `A2uiVersion.kt` 中的
`DEFAULT_A2UI_SEMANTIC` 和 `gradle.properties` 中的 `kuikly.version`，
以保证不同环境下版本一致。

iOS Pod 没有发布脚本，请手工执行 `pod trunk push`（见
[publish/README.md](publish/README.md)）。

最终所有产物共享同一个 **semantic** 版本标签；
Maven 侧坐标会额外带上 Kotlin/ohos 后缀。

注意：**上游 Kuikly Core 依赖版本**由本仓库的 `kuikly.version`
（`gradle.properties`）单独控制，不受 `A2UI_VERSION` 影响。
