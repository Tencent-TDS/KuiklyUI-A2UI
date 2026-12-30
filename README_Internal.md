# Open / Internal 版本使用说明

本文说明本项目的依赖与发布通道、默认行为，以及使用 internal 时的依赖配置和各平台 demo 修改方法。命令默认在 `KuiklyUI-A2UI` 项目根目录执行。

> `open` / `internal` 是依赖与发布通道，不是两套 A2UI 协议或业务代码。通道开关控制 Gradle Maven 坐标与相关校验，不会自动替换 CocoaPods 名称、OHPM 包名及平台源码中的 import。

## 1. 两个通道的区别

| 项目 | open | internal |
| --- | --- | --- |
| Kuikly Maven group | `com.tencent.kuikly-open` | `com.tencent.kuikly` |
| A2UI Maven group | `com.tencent.kuikly-a2ui-open` | `com.tencent.kuikly-a2ui` |
| Kuikly 基础版本默认值 | `2.31.0` | `2.31.0-beta` |
| Kotlin 2.1.21 下的默认 Core 版本 | `2.31.0-2.1.21` | `2.31.0-beta-2.1.21` |
| Kotlin 2.1.21 下的默认 A2UI 版本 | `1.0.0-2.1.21` | `1.0.0-2.1.21`，group 不同 |
| KuiklyChart Maven 坐标 | `com.tencent.kuiklybase:KuiklyChart` | 坐标相同，必须使用基于 internal Core 构建的产物 |
| Maven 下载与发布地址 | `https://mirrors.tencent.com/repository/maven/kuikly-open/` | `https://mirrors.tencent.com/repository/maven/kuikly/` |
| 混用限制 | 禁止混入 internal Core / A2UI 的直接或传递依赖 | 禁止混入 open Core / A2UI 的直接或传递依赖 |
| Web | 仅支持 open，与其他平台共用渠道地址 | 不支持 |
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

> 默认 open 指 Gradle 的通道默认值。当前有效 OHOS manifest 与 iOS Podfile 均使用 open 包名，切换 Gradle channel 不会自动切换平台包。升级时同步两个渠道的默认值、iOS Pod 和 OHOS HAR，见 [完整升级清单](SETUP-zh_CN.md#31-升级-kuikly-版本一次改完清单)。

## 3. 使用 internal：依赖配置

### 3.1 推荐配置入口

在已有 `local.properties` 中追加以下配置，保留原来的 SDK 路径等内容；无需配置业务仓库 URL：

```properties
kuikly.maven.channel=internal
kuikly.useSource=false
a2ui.useSource=true
```

也可以通过命令行或流水线环境变量配置：

```bash
export KUIKLY_MAVEN_CHANNEL=internal
export KUIKLY_USE_SOURCE=false
export A2UI_USE_SOURCE=true
```

`MavenConfig.getRepoUrl(project)` 是唯一生产地址入口。Kuikly、KuiklyChart、A2UI 和 Web 的 Maven 下载，以及 A2UI 远程发布，共用第 1 节的渠道地址，不设置 Chart / Web 独立地址，也不按 Release / Snapshot 分仓。Web 仅支持 open；非 Web 的 `-SNAPSHOT` 后缀及 Gradle 快照语义保留，实际仓库产物、上传权限与 Snapshot 支持需由流水线验收。

open / internal 两渠道均通过每项目一个渠道仓库和一份 `exclusiveContent` 路由当前渠道的 Kuikly / A2UI 精确 group、`com.tencent.kuiklybase` 下的 `KuiklyChart` / `KuiklyChart-*` 模块，以及 open Web renderer group。上述依赖在两渠道均不会回退到通用代理或 `mavenLocal()`；`com.tencent.kuiklybase` 下的非 Chart 模块仍可从通用代理解析，不独占整个 group。本地发布是显式任务 `publishToMavenLocal`，不是依赖下载的回退来源，也不是远程发布失败后的降级。

旧 `a2ui.maven.releaseUrl`、`a2ui.maven.snapshotUrl`、`kuiklyChart.repositoryUrl` 及对应环境变量 `A2UI_MAVEN_RELEASE_URL`、`A2UI_MAVEN_SNAPSHOT_URL`、`KUIKLY_CHART_REPOSITORY_URL` 仅保留迁移检查：空值忽略；与渠道地址一致（忽略末尾斜杠）时提示废弃；不一致时明确报错。请删除旧 URL 配置和流水线中修改仓库地址的 `sed`，不以旧参数覆盖渠道地址。

当前内部下载仓库没有自动配置 credentials。`KUIKLY_MAVEN_USERNAME` / `KUIKLY_MAVEN_PASSWORD` 是发布仓库凭据；下载仓库若需要认证，还需在相应 Gradle 仓库声明中单独配置。不要将凭据提交到版本库。

### 3.2 版本覆盖方法

| 配置键 | 环境变量 | 含义 |
| --- | --- | --- |
| `kuikly.version` | `KUIKLY_VERSION` | Kuikly 基础版本，自动拼接 Kotlin 后缀 |
| `kuikly.artifactVersion` | `KUIKLY_ARTIFACT_VERSION` | Kuikly 完整 Maven 版本，原样使用，优先于基础版本拼接 |
| `a2ui.version` | `A2UI_VERSION` | A2UI 基础版本，自动拼接 Kotlin 后缀 |
| `kuiklyChart.version` | `KUIKLY_CHART_VERSION` | KuiklyChart 完整版本，原样使用 |

例如主线 internal 的默认版本可显式写为：

```properties
kuikly.version=2.31.0-beta
a2ui.version=1.0.0
kuiklyChart.version=1.4.3-2.1.21
```

以上值只是代码默认值示例，并不保证仓库已经发布对应产物。应以内部仓库实际发布版本为准；已有完整 Core 版本时使用 `kuikly.artifactVersion`，不要再把完整版本填入 `kuikly.version` 导致重复拼接。

### 3.3 模块依赖修改方式

本项目已经通过依赖 helper 切换坐标，无需逐个修改现有 Gradle 文件中的 group：

- Kuikly：`KuiklyDep.core(project)`、`coreAnnotations(project)`、`coreKsp(project)`、`coreRenderAndroid(project)`、`compose(project)`。
- A2UI：`A2uiDep.a2ui(project)`、`a2uiCompose(project)`、`a2uiRenderAndroid(project)`。纯 Kuikly Compose Page 选择 `a2ui-compose`，由其传递依赖共享 `a2ui`。
- Chart：`KuiklyChartDep.version(project)`。

新增或迁移 demo 依赖时，优先使用上述 helper；遗留的硬编码 Maven 依赖应将 group 切换到表中 internal group，并配置对应的已发布版本。

KuiklyChart 在两个 `a2ui/build.*.gradle.kts` 中声明，而不是直接在 `demo` 中声明。其坐标没有自动追加 `-open`，也没有自动把 POM 中的 open group 替换成 internal：如果出现 open 传递依赖，必须换成统一 internal 渠道仓中基于 internal Core 发布的 Chart，并配置其已发布版本，不能用独立 Chart URL 或仅排除依赖来掩盖混用。

### 3.4 OHOS 的 Kotlin 版本与仓库

`KUIKLY_KOTLIN_VERSION` 是工具链环境变量，不是上述 `local.properties` 配置键。OHOS 根插件默认 `2.0.21-KBA-010`，但依赖版本 helper 的环境变量缺省值是 `2.1.21`，直接使用 OHOS settings 时应显式指定实际工具链版本。

当前版本拼接规则如下，表中使用默认基础版本：

| 通道 / 工具链环境变量 | Kuikly 完整版本 | Chart 默认完整版本 | A2UI 完整版本 |
| --- | --- | --- | --- |
| open / `2.0.21-KBA-010` | `2.31.0-2.0.21-ohos` | `1.4.3-2.0.21-KBA-010` | `1.0.0-2.0.21-ohos` |
| internal / `2.0.21-KBA-010` | `2.31.0-beta-2.0.21-mini-009` | `1.4.3-2.0.21-mini-009` | `1.0.0-2.0.21-ohos` |
| internal / `2.0.21-mini-009` | `2.31.0-beta-2.0.21-mini-009` | `1.4.3-2.0.21-mini-009` | `1.0.0-2.0.21-mini-009` |

`2.0.21-mini-009` 也被内网 Kuikly 工程用于实际 Kotlin 插件版本，不能仅因产物映射就认定该插件版本错误。选择 `KBA-010` 还是 `mini-009` 应与内部工具链、已发布依赖及宿主兼容要求一致；字符串映射本身不是二进制兼容性保证。尤其注意两个工具链值下的 A2UI 发布版本不同。

使用 `mini-009` 的流水线需分别补齐插件仓库与项目依赖仓库：

```bash
sh publish/add_ohos_plugin_repositories.sh
sh publish/add_ohos_dependency_repositories.sh
```

两个脚本可重复执行，分别修改：

- `settings.2.0.ohos.gradle.kts` 的 `pluginManagement.repositories`；
- `build.2.0.ohos.gradle.kts` 的 `allprojects.repositories`。

它们仅补充普通工具链 / 第三方依赖仓库 `tencentvideo`、`tmm-snapshot`，与业务渠道无关，不再写入 `kuikly` 业务地址或添加渠道条件分支。两个脚本使用临时文件替换，目标仓库块缺失或不完整时失败并保留原文件；也可传入文件路径对临时 fixture 验证幂等。业务 Maven 地址仍只由 `MavenConfig.getRepoUrl(project)` 决定；脚本不设置凭据，也不保证工具链仓库有目标版本。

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

任务模块可替换为 `androidAppForNativePage`、`androidAppForComposePage`、`androidAppForBothPages`、`androidAppForTest`、`androidAppForAgent`。Agent 使用默认 settings；OHOS settings 不包含这些 Android App 模块。

**验证已发布的 internal A2UI：** 设置 `a2ui.useSource=false`，并把 `a2ui.version` 设置为该产物的基础版本，确保当前 Kotlin 后缀与发布时一致：

```bash
./gradlew :androidAppForKuiklyPage:assembleDebug \
  -Pkuikly.maven.channel=internal -Pkuikly.useSource=false -Pa2ui.useSource=false \
  -Pa2ui.version=1.0.0
```

此时 settings 不再包含本仓库的 `:a2ui`、`:a2ui-compose` 和 `:a2ui-render-android`，demo 使用内部 Maven 坐标。上述 `1.0.0` 是示例，必须与仓库实际产物匹配。

**同时调试 Kuikly 源码：** 设置 `kuikly.useSource=true` 和 `kuikly.projectDir` 为相应内部 Kuikly checkout 路径；这与 `a2ui.useSource` 独立。源码模式不会自动修复 Chart 的 open 传递依赖。

### 4.2 iOS demo

包括 `iosAppForComposePage` 在内的 `iosAppFor*/Podfile` 当前仍使用 open Pod 名称，`scripts/lib/kuikly_cocoapods.rb` 和 `a2ui_cocoapods.rb` 不读取 Maven channel，需要手动对齐实际使用的 Pod：

| 当前 open Pod / Swift 模块 | internal Pod / Swift 模块 |
| --- | --- |
| `OpenKuiklyIOSRender` | `KuiklyIOSRender` |
| `OpenKuiklyA2UIIOSRender` | `KuiklyA2UIIOSRender` |

操作步骤：

1. 仅修改所用 demo 实际依赖的 render Pod 名称，保留需要的本地 `a2ui` 或 `a2ui_demo` KMP Pod。纯 Compose App 只使用业务 Pod + Kuikly renderer，不为切换 internal 新增 A2UI renderer Pod。
2. 使用本仓库 A2UI render 时，内部 Pod 为 `pod 'KuiklyA2UIIOSRender', :path => '../'`，对应根目录 `KuiklyA2UIIOSRender.podspec`；内部 Kuikly render 可使用含该 Pod 的 checkout，或实际的内部 Specs 源及发布版本。
3. 显式配置 `KUIKLY_VERSION` 为内部 Pod 基础版本（例如当前 internal podspec 默认的 `2.31.0-beta`）。Ruby helper 不会随 Gradle channel 自动改默认版本；CocoaPods 版本不要填写 Maven 的 Kotlin 后缀。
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
2. A2UI render 本地依赖可使用 `"@kuikly-a2ui/render": "file:../../a2ui-render-ohos"`（相对于 entry）。外网 Kuikly HAR 当前为 `2.31.0`；内部 HAR 必须从内部 registry / 发布记录取得准确版本（可能有独立 `fix*-beta` 序列），不能把 Maven 的 `2.31.0-beta-2.1.21` 或推测的 `2.31.0-beta` 直接用于 OHPM。
3. 修改页面、Ability、音视频 adapter 等 `.ets` 文件中的上述 open 包 import。当前五份有效 manifest 仍使用 open renderer，四个 demo 均需检查，不要把旧 internal 注释当成已完成切换。
4. 调整或替代 `scripts/apply-ohos-mode.sh` 中的包名处理，使其识别 internal 包键；`scripts/link-kuikly.sh` 和 OHOS 构建入口会调用该脚本。只改 manifest，而让脚本继续操作 open 键，并不是完整切换。
5. 检查 `build-profile.json5` 的本地模块路径与 source / artifact 模式一致，重新安装 OHPM 依赖并构建。CMake 的 `find_package(render)` / `render::kuikly` 不需要因 npm 风格包名前缀变化而机械替换。

确认平台包名及脚本对齐后，可使用现有 `2.0_a2ui_ohos_build.sh` / `2.0_a2ui_ohos_build_release.sh` 生成并分发 KMP shared library；同时设置 internal 通道、实际 Kotlin 工具链版本，并按需补充普通工具链仓库。

## 5. Internal 发布

确认统一 internal 渠道仓可访问，并配置 `username` / `password`（流水线环境变量为 `KUIKLY_MAVEN_USERNAME` / `KUIKLY_MAVEN_PASSWORD`）后，使用 internal 专用入口：

Gradle `publish` 与远程发布任务始终指向当前渠道地址；缺少凭据时明确失败，不自动降级到 Maven Local。POM 元数据和法律附件保留，open 渠道可配置 `signing.*` 进行可选签名，internal 跳过签名。npm 发布地址、凭据及流程由流水线单独配置，不复用 Maven 配置。

```bash
sh publish/2.1.21_internal_publish.sh all

KUIKLY_KOTLIN_VERSION="2.0.21-mini-009" \
  sh publish/2.0_ohos_internal_publish.sh all
```

`all` 包含 `a2ui`、`a2ui-compose` 和 `a2ui-render-android`；也可以传入单个模块。纯 Compose Page 接入见 [A2UI_INTEGRATION_COMPOSE_PAGE.md](docs/A2UI_INTEGRATION_COMPOSE_PAGE.md)，其主线发布含根 metadata、Android 和三种 iOS KLIB；OHOS 工具链另含根 metadata 与 OHOS KLIB，不发布 Compose Pod 或 Web npm。两个入口默认任务为 `publishAllPublicationsToMavenRepository`，强制 `kuikly.useSource=false`、`a2ui.useSource=true`。

仅发布到本地时可显式指定：

```bash
sh publish/2.1.21_internal_publish.sh a2ui publishToMavenLocal
sh publish/2.1.21_internal_publish.sh a2ui-compose publishToMavenLocal
```

`publishToMavenLocal` 不要求远程凭据，但不会绕过依赖校验；依赖仍从固定 internal 渠道仓下载，不会回退到 Maven Local。OHOS 两个普通工具链仓库补丁脚本目前不会被发布入口自动调用，流水线按需在发布前执行它们。

## 6. 常见问题

- **Kotlin 插件找不到**：检查实际 OHOS settings 的 `pluginManagement.repositories`、版本、认证与 CI 网络。
- **插件成功，但编译器从 Central 下载返回 403**：检查实际 OHOS build 的项目依赖仓库；插件仓库和项目仓库是两层配置。通过 `--info` 判断内网仓库返回的是未找到、认证失败还是访问异常，不要靠跳过校验解决。
- **`Internal Maven channel cannot depend on ...`**：依赖图混入了 open Core / A2UI，优先检查 Chart 和其他传递依赖的 POM，换用真正基于 internal 构建的版本。
- **`validateInternalDependencies` 失败**：该任务会解析符合名称规则的可解析配置，包含可能的编译器工具配置；失败不一定是业务依赖混用，也可能是下载或版本问题。
- **版本存在但下载不到**：核对基础版本与完整版本、Kotlin 后缀、当前渠道的固定仓库地址、`exclusiveContent` 限定，以及 CI 初始化脚本是否重写仓库；Release / Snapshot 不分仓。
- **Gradle 已是 internal，iOS / OHOS 仍报 Open 模块不存在**：按第 4 节同步修改 Pod / OHPM 包名、平台 import 和相关脚本，不能只设置 Maven channel。

## 7. 相关实现

- [Maven 渠道统一方案](docs/MAVEN_CHANNEL_UNIFICATION.md)：已保存的统一下载 / 发布设计、迁移检查与验收要求。
- [MavenChannel.kt](buildSrc/src/main/java/MavenChannel.kt)：通道默认值及校验。
- [BuildProperties.kt](buildSrc/src/main/java/BuildProperties.kt)：配置读取优先级。
- [KuiklyKotlinBuildVar.kt](buildSrc/src/main/java/KuiklyKotlinBuildVar.kt)：group、工具链版本与发布仓库配置。
- [KuiklyDep.kt](buildSrc/src/main/java/KuiklyDep.kt)、[A2uiDep.kt](buildSrc/src/main/java/A2uiDep.kt)、[KuiklyChartDep.kt](buildSrc/src/main/java/KuiklyChartDep.kt)：依赖与版本解析。
- [A2uiVersion.kt](buildSrc/src/main/java/A2uiVersion.kt)：A2UI 版本拼接。
- [MavenRepositories.kt](buildSrc/src/main/java/MavenRepositories.kt)：双渠道统一依赖路由、跨渠道混用检查及发布校验。
- [settings.2.0.ohos.gradle.kts](settings.2.0.ohos.gradle.kts)、[build.2.0.ohos.gradle.kts](build.2.0.ohos.gradle.kts)：OHOS 构建入口。
