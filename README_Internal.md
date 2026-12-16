# Open / Internal 版本使用说明

本文说明本项目的依赖与发布通道、默认行为，以及使用 internal 时的依赖配置和各平台 demo 修改方法。命令默认在 `KuiklyUI-A2UI` 项目根目录执行。

> `open` / `internal` 是依赖与发布通道，不是两套 A2UI 协议或业务代码。通道开关控制 Gradle Maven 坐标与相关校验，不会自动替换 CocoaPods 名称、OHPM 包名及平台源码中的 import。

## 1. 两个通道的区别

| 项目 | open | internal |
| --- | --- | --- |
| Kuikly Maven group | `com.tencent.kuikly-open` | `com.tencent.kuikly` |
| A2UI Maven group | `com.tencent.kuikly-a2ui-open` | `com.tencent.kuikly-a2ui` |
| Kuikly 基础版本默认值 | `2.30.0` | `2.30.0-beta` |
| Kotlin 2.1.21 下的默认 Core 版本 | `2.30.0-2.1.21` | `2.30.0-beta-2.1.21` |
| Kotlin 2.1.21 下的默认 A2UI 版本 | `1.0.0-2.1.21` | `1.0.0-2.1.21`，group 不同 |
| KuiklyChart Maven 坐标 | `com.tencent.kuiklybase:KuiklyChart` | 坐标相同，必须使用基于 internal Core 构建的产物 |
| 依赖来源 | 公共仓库与项目现有代理仓库 | 配置真实的内部依赖仓库，定制 Kotlin 还需配置工具链仓库 |
| 混用限制 | 没有 internal 专用检查 | 禁止混入 open Core / A2UI 的直接或传递依赖 |
| 发布签名 | 配置签名密钥后签名 | 跳过签名 |

切换通道不会修改 Kotlin 的源码包名，例如 `com.tencent.kuikly...`；不要对 Kotlin / Java 源码做 Maven group 的全局替换。

## 2. 默认是 open

未配置通道时，Gradle 默认值为：

```properties
kuikly.maven.channel=open
kuikly.useSource=false
a2ui.useSource=true
```

含义：Kuikly 使用已发布的 open Maven 依赖，A2UI 使用本仓库源码，`:demo` 为本仓库源码模块。

默认 `settings.gradle.kts` 选择 `build.2.1.21.gradle.kts`，主线 Kotlin 插件为 `2.1.21`。根目录 `build.gradle.kts` 只是占位文件，不是实际的主线或 OHOS 构建配置。

Gradle 通道和依赖配置的优先级为：

1. 命令行 `-P配置键=值`；
2. 对应环境变量；
3. 项目根目录 `local.properties`；
4. Gradle 项目属性，例如 `gradle.properties`；
5. 代码默认值。

只接受小写 `open` 和 `internal`。发布脚本还会显式传递通道参数：普通发布入口未设置 `KUIKLY_MAVEN_CHANNEL` 时默认 open，`*_internal_publish.sh` 固定为 internal。

> 默认 open 指 Gradle 的通道默认值。当前部分 OHOS manifest 已改为 internal，而其他 demo 仍有 open 包名，不能认为所有平台配置会随默认值自动保持一致。

## 3. 使用 internal：依赖配置

### 3.1 推荐配置入口

在已有 `local.properties` 中追加以下配置，保留原来的 SDK 路径等内容。下面的仓库地址是占位符，必须替换为实际可访问的内部仓库：

```properties
kuikly.maven.channel=internal
kuikly.useSource=false
a2ui.useSource=true

a2ui.maven.releaseUrl=https://YOUR_INTERNAL_MAVEN/repository/releases/
a2ui.maven.snapshotUrl=https://YOUR_INTERNAL_MAVEN/repository/snapshots/
```

也可以通过命令行或流水线环境变量配置：

```bash
export KUIKLY_MAVEN_CHANNEL=internal
export KUIKLY_USE_SOURCE=false
export A2UI_USE_SOURCE=true
export A2UI_MAVEN_RELEASE_URL="https://YOUR_INTERNAL_MAVEN/repository/releases/"
export A2UI_MAVEN_SNAPSHOT_URL="https://YOUR_INTERNAL_MAVEN/repository/snapshots/"
```

internal release 仓库默认是空地址；snapshot 默认仍是公共 Sonatype 地址，不是自动发现的内网仓库。使用对应类型的依赖前应配置真实地址。

内部 Core / A2UI group 通过 `exclusiveContent` 路由到内部 release / snapshot 仓库，不会回退到公共仓库或 `mavenLocal()`。因此，增加通用仓库或发布到 Maven Local 不等于内部 group 就可以从那里下载。

当前内部下载仓库没有自动配置 credentials。`KUIKLY_MAVEN_USERNAME` / `KUIKLY_MAVEN_PASSWORD` 是发布仓库凭据；下载仓库若需要认证，还需在相应 Gradle 仓库声明中单独配置。不要将凭据提交到版本库。

### 3.2 版本覆盖方法

| 配置键 | 环境变量 | 含义 |
| --- | --- | --- |
| `kuikly.version` | `KUIKLY_VERSION` | Kuikly 基础版本，自动拼接 Kotlin 后缀 |
| `kuikly.artifactVersion` | `KUIKLY_ARTIFACT_VERSION` | Kuikly 完整 Maven 版本，原样使用，优先于基础版本拼接 |
| `a2ui.version` | `A2UI_VERSION` | A2UI 基础版本，自动拼接 Kotlin 后缀 |
| `kuiklyChart.version` | `KUIKLY_CHART_VERSION` | KuiklyChart 完整版本，原样使用 |
| `kuiklyChart.repositoryUrl` | `KUIKLY_CHART_REPOSITORY_URL` | 内部 Chart 仓库，未设置时回退到内部 release 仓库 |

例如主线 internal 的默认版本可显式写为：

```properties
kuikly.version=2.30.0-beta
a2ui.version=1.0.0
kuiklyChart.version=1.4.3-2.1.21
```

以上值只是代码默认值示例，并不保证仓库已经发布对应产物。应以内部仓库实际发布版本为准；已有完整 Core 版本时使用 `kuikly.artifactVersion`，不要再把完整版本填入 `kuikly.version` 导致重复拼接。

### 3.3 模块依赖修改方式

本项目已经通过依赖 helper 切换坐标，无需逐个修改现有 Gradle 文件中的 group：

- Kuikly：`KuiklyDep.core(project)`、`coreAnnotations(project)`、`coreKsp(project)`、`coreRenderAndroid(project)`、`compose(project)`。
- A2UI：`A2uiDep.a2ui(project)`、`a2uiRenderAndroid(project)`。
- Chart：`KuiklyChartDep.version(project)`。

新增或迁移 demo 依赖时，优先使用上述 helper；遗留的硬编码 Maven 依赖应将 group 切换到表中 internal group，并配置对应的已发布版本。

KuiklyChart 在两个 `a2ui/build.*.gradle.kts` 中声明，而不是直接在 `demo` 中声明。其坐标没有自动追加 `-open`，也没有自动把 POM 中的 open group 替换成 internal：如果出现 open 传递依赖，必须换成基于 internal Core 发布的 Chart，并通过版本及仓库配置指向它，不能仅排除依赖来掩盖混用。

### 3.4 OHOS 的 Kotlin 版本与仓库

`KUIKLY_KOTLIN_VERSION` 是工具链环境变量，不是上述 `local.properties` 配置键。OHOS 根插件默认 `2.0.21-KBA-010`，但依赖版本 helper 的环境变量缺省值是 `2.1.21`，直接使用 OHOS settings 时应显式指定实际工具链版本。

当前版本拼接规则如下，表中使用默认基础版本：

| 通道 / 工具链环境变量 | Kuikly 完整版本 | Chart 默认完整版本 | A2UI 完整版本 |
| --- | --- | --- | --- |
| open / `2.0.21-KBA-010` | `2.30.0-2.0.21-ohos` | `1.4.3-2.0.21-KBA-010` | `1.0.0-2.0.21-ohos` |
| internal / `2.0.21-KBA-010` | `2.30.0-beta-2.0.21-mini-009` | `1.4.3-2.0.21-mini-009` | `1.0.0-2.0.21-ohos` |
| internal / `2.0.21-mini-009` | `2.30.0-beta-2.0.21-mini-009` | `1.4.3-2.0.21-mini-009` | `1.0.0-2.0.21-mini-009` |

`2.0.21-mini-009` 也被内网 Kuikly 工程用于实际 Kotlin 插件版本，不能仅因产物映射就认定该插件版本错误。选择 `KBA-010` 还是 `mini-009` 应与内部工具链、已发布依赖及宿主兼容要求一致；字符串映射本身不是二进制兼容性保证。尤其注意两个工具链值下的 A2UI 发布版本不同。

使用 `mini-009` 的流水线需分别补齐插件仓库与项目依赖仓库：

```bash
sh publish/add_ohos_plugin_repositories.sh
sh publish/add_ohos_dependency_repositories.sh
```

两个脚本可重复执行，分别修改：

- `settings.2.0.ohos.gradle.kts` 的 `pluginManagement.repositories`；
- `build.2.0.ohos.gradle.kts` 的 `allprojects.repositories`，在 internal 模式下优先添加内网仓库。

它们补充 `tencentvideo`、`tmm-snapshot`、`kuikly` 三个镜像地址，但不会设置通道、凭据或内部 Core / A2UI 的专属仓库地址，也不保证这些地址一定有目标版本。

先验证依赖，再发布：

```bash
KUIKLY_AGP_VERSION="7.4.2" KUIKLY_KOTLIN_VERSION="2.0.21-mini-009" \
  ./gradlew -c settings.2.0.ohos.gradle.kts :a2ui:validateInternalDependencies \
  -Pkuikly.maven.channel=internal -Pkuikly.useSource=false -Pa2ui.useSource=true \
  --refresh-dependencies --info --stacktrace
```

仅补 `pluginManagement` 不能解决项目依赖中的 `kotlin-compiler-embeddable` 下载错误。OHOS 发布脚本会按兼容 YAML 临时将 Wrapper 切换到 Gradle 8.0 并恢复；直接执行 `gradlew -c ...` 不会自动应用该切换，需要自行确保兼容的 Gradle / JDK 环境，OHOS 构建使用 JDK 17。

## 4. Demo 修改方法

### 4.1 Android / KMP demo

现有 `demo/build.2.1.21.gradle.kts`、`demo/build.2.0.ohos.gradle.kts` 和 Android App 的依赖已经使用 helper。切换 internal 一般只需改配置，不需要改业务页面或 Kotlin import。

**调试本仓库 A2UI 源码：** 保持 `a2ui.useSource=true`，使用内部 Kuikly Maven 依赖：

```bash
./gradlew :androidAppForKuiklyPage:assembleDebug \
  -Pkuikly.maven.channel=internal -Pkuikly.useSource=false -Pa2ui.useSource=true
```

任务模块可替换为 `androidAppForNativePage`、`androidAppForBothPages`、`androidAppForTest`、`androidAppForAgent`。Agent 使用默认 settings；OHOS settings 不包含这些 Android App 模块。

**验证已发布的 internal A2UI：** 设置 `a2ui.useSource=false`，并把 `a2ui.version` 设置为该产物的基础版本，确保当前 Kotlin 后缀与发布时一致：

```bash
./gradlew :androidAppForKuiklyPage:assembleDebug \
  -Pkuikly.maven.channel=internal -Pkuikly.useSource=false -Pa2ui.useSource=false \
  -Pa2ui.version=1.0.0
```

此时 settings 不再包含本仓库的 `:a2ui` 和 `:a2ui-render-android`，demo 使用内部 Maven 坐标。上述 `1.0.0` 是示例，必须与仓库实际产物匹配。

**同时调试 Kuikly 源码：** 设置 `kuikly.useSource=true` 和 `kuikly.projectDir` 为相应内部 Kuikly checkout 路径；这与 `a2ui.useSource` 独立。源码模式不会自动修复 Chart 的 open 传递依赖。

### 4.2 iOS demo

四个 `iosAppFor*/Podfile` 当前仍使用 open Pod 名称，`scripts/lib/kuikly_cocoapods.rb` 和 `a2ui_cocoapods.rb` 不读取 Maven channel，需要手动对齐：

| 当前 open Pod / Swift 模块 | internal Pod / Swift 模块 |
| --- | --- |
| `OpenKuiklyIOSRender` | `KuiklyIOSRender` |
| `OpenKuiklyA2UIIOSRender` | `KuiklyA2UIIOSRender` |

操作步骤：

1. 修改所用 demo 的 Podfile 中两种 render Pod 的名称，保留需要的本地 `a2ui` 或 `a2ui_demo` KMP Pod。
2. 使用本仓库 A2UI render 时，内部 Pod 为 `pod 'KuiklyA2UIIOSRender', :path => '../'`，对应根目录 `KuiklyA2UIIOSRender.podspec`；内部 Kuikly render 可使用含该 Pod 的 checkout，或实际的内部 Specs 源及发布版本。
3. 显式配置 `KUIKLY_VERSION` 为内部 Pod 基础版本（例如当前 internal podspec 默认的 `2.30.0-beta`）。Ruby helper 不会随 Gradle channel 自动改默认版本；CocoaPods 版本不要填写 Maven 的 Kotlin 后缀。
4. 修改 demo Swift 源码及 `iosShared/Sources` 的 Open 模块 import，改为对应内部模块，或增加 `canImport` 条件分支。A2UI render 中已有兼容分支的文件无需重复改写。
5. 在 macOS 上重新执行 `pod install` 并通过 `.xcworkspace` 构建；使用私有 Pod 时先配置真实 Specs 源。若有版本锁定冲突，再按需更新对应 Pod。

`iosAppForNativePage/setup.sh` 和 `iosAppForTest/setup.sh` 要求 A2UI 源码模式，不要将 Android 的 `a2ui.useSource=false` 示例直接套用于这些 iOS demo。

### 4.3 OHOS demo

OHPM 包名不受 Maven channel 控制，需同时修改 manifest 与 ArkTS import：

| open 包名 | internal 包名 |
| --- | --- |
| `@kuikly-open/render` | `@kuikly/render` |
| `@kuikly-a2ui-open/render` | `@kuikly-a2ui/render` |

操作步骤：

1. 检查 `a2ui-render-ohos/oh-package.json5` 和所用 `ohosAppFor*/entry/oh-package.json5`，统一内部包键及已发布版本，或保留正确的本地 `file:` 路径。
2. A2UI render 本地依赖可使用 `"@kuikly-a2ui/render": "file:../../a2ui-render-ohos"`（相对于 entry）。内部 Kuikly render 当前部分文件使用 `2.30.0-fix2-beta`，以实际内部 HAR 版本为准，不要照搬 Maven 完整版本。
3. 修改页面、Ability、音视频 adapter 等 `.ets` 文件中的上述 open 包 import。当前 `ohosAppForTest` 的 manifest 已部分切换 internal，但仍有 open A2UI import；其他三个 demo 也需逐一检查。
4. 调整或替代 `scripts/apply-ohos-mode.sh` 中的包名处理，使其识别 internal 包键；`scripts/link-kuikly.sh` 和 OHOS 构建入口会调用该脚本。只改 manifest，而让脚本继续操作 open 键，并不是完整切换。
5. 检查 `build-profile.json5` 的本地模块路径与 source / artifact 模式一致，重新安装 OHPM 依赖并构建。CMake 的 `find_package(render)` / `render::kuikly` 不需要因 npm 风格包名前缀变化而机械替换。

确认平台包名及脚本对齐后，可使用现有 `2.0_a2ui_ohos_build.sh` / `2.0_a2ui_ohos_build_release.sh` 生成并分发 KMP shared library；同时设置 internal 通道、实际 Kotlin 工具链版本和仓库配置。

## 5. Internal 发布

配置实际仓库和发布凭据后，使用 internal 专用入口：

```bash
sh publish/2.1.21_internal_publish.sh all

KUIKLY_KOTLIN_VERSION="2.0.21-mini-009" \
  sh publish/2.0_ohos_internal_publish.sh all
```

`all` 包含 `a2ui` 和 `a2ui-render-android`；也可以传入单个模块。两个入口默认任务为 `publishAllPublicationsToMavenRepository`，强制 `kuikly.useSource=false`、`a2ui.useSource=true`。

仅发布到本地时可显式指定：

```bash
sh publish/2.1.21_internal_publish.sh a2ui publishToMavenLocal
```

内部依赖下载仍需真实仓库；本地发布不会绕过内部依赖校验，且内部 group 的下载不会自动回退到 Maven Local。OHOS 两个仓库补丁脚本目前不会被发布入口自动调用，流水线需在发布前执行它们。

## 6. 常见问题

- **Kotlin 插件找不到**：检查实际 OHOS settings 的 `pluginManagement.repositories`、版本、认证与 CI 网络。
- **插件成功，但编译器从 Central 下载返回 403**：检查实际 OHOS build 的项目依赖仓库；插件仓库和项目仓库是两层配置。通过 `--info` 判断内网仓库返回的是未找到、认证失败还是访问异常，不要靠跳过校验解决。
- **`Internal Maven channel cannot depend on ...`**：依赖图混入了 open Core / A2UI，优先检查 Chart 和其他传递依赖的 POM，换用真正基于 internal 构建的版本。
- **`validateInternalDependencies` 失败**：该任务会解析符合名称规则的可解析配置，包含可能的编译器工具配置；失败不一定是业务依赖混用，也可能是下载或版本问题。
- **版本存在但下载不到**：核对基础版本与完整版本、Kotlin 后缀、release / snapshot 路由、`exclusiveContent` 限定，以及 CI 初始化脚本是否重写仓库。
- **Gradle 已是 internal，iOS / OHOS 仍报 Open 模块不存在**：按第 4 节同步修改 Pod / OHPM 包名、平台 import 和相关脚本，不能只设置 Maven channel。

## 7. 相关实现

- [MavenChannel.kt](buildSrc/src/main/java/MavenChannel.kt)：通道默认值及校验。
- [BuildProperties.kt](buildSrc/src/main/java/BuildProperties.kt)：配置读取优先级。
- [KuiklyKotlinBuildVar.kt](buildSrc/src/main/java/KuiklyKotlinBuildVar.kt)：group、工具链版本与发布仓库配置。
- [KuiklyDep.kt](buildSrc/src/main/java/KuiklyDep.kt)、[A2uiDep.kt](buildSrc/src/main/java/A2uiDep.kt)、[KuiklyChartDep.kt](buildSrc/src/main/java/KuiklyChartDep.kt)：依赖与版本解析。
- [A2uiVersion.kt](buildSrc/src/main/java/A2uiVersion.kt)：A2UI 版本拼接。
- [MavenRepositories.kt](buildSrc/src/main/java/MavenRepositories.kt)：内部依赖路由、混用检查及发布校验。
- [settings.2.0.ohos.gradle.kts](settings.2.0.ohos.gradle.kts)、[build.2.0.ohos.gradle.kts](build.2.0.ohos.gradle.kts)：OHOS 构建入口。
