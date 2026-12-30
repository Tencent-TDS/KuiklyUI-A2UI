# KuiklyUI-A2UI 工程 · 发版脚本索引

本目录聚合 KuiklyUI-A2UI 工程（对 Google A2UI 协议的 Kuikly 实现）的发版工具与兼容性 patch 配置：

| 目标产物 | 通道 | 脚本 |
|---------|------|------|
| **Android AAR + KMP klib**（open group 为 `com.tencent.kuikly-a2ui-open`，internal 为 `com.tencent.kuikly-a2ui`，Kotlin 2.1.21 主线） | 当前渠道 Maven / 显式 Maven Local | [`2.1.21_publish.sh`](2.1.21_publish.sh)、[`2.1.21_internal_publish.sh`](2.1.21_internal_publish.sh) |
| **HarmonyOS KMP klib + Android AAR**（`:a2ui` / `:a2ui-compose` / `:a2ui-render-android`；Compose 仅根 metadata + OHOS arm64 KLIB，无 Android AAR；默认 Kotlin `2.0.21-KBA-010` / `-ohos` 坐标） | 当前渠道 Maven / 显式 Maven Local | [`2.0_ohos_publish.sh`](2.0_ohos_publish.sh)、[`2.0_ohos_internal_publish.sh`](2.0_ohos_internal_publish.sh) |
| **iOS Pod**（`a2ui` / `OpenKuiklyA2UIIOSRender`；`a2ui_demo` 属业务示例代码不发布） | pod trunk / 私有 spec repo | 无脚本，手工发布（见下文） |

Maven 下载与 A2UI 远程发布由 `kuikly.maven.channel`（环境变量 `KUIKLY_MAVEN_CHANNEL`）统一选择：

| 渠道 | Maven 下载与发布地址 |
| --- | --- |
| open | `https://mirrors.tencent.com/repository/maven/kuikly-open/` |
| internal | `https://mirrors.tencent.com/repository/maven/kuikly/` |

Kuikly、Chart、A2UI 与 Web 共用渠道地址，无 Chart / Web 专属仓库，也不按 Release / Snapshot 分仓。Web 仅支持 open。npm 的发布地址、凭据和流程由流水线单独配置，不复用 Maven URL 或认证。

> HarmonyOS ohpm 包（`@kuikly-a2ui-open/render`）与 iOS Pod 当前都不在本仓库脚本范围内发布，与 Kuikly 工程保持一致。iOS Pod 请在对应目录手工执行 `pod trunk push`，ohpm 包请在 `a2ui-render-ohos/` 目录下手工执行 `ohpm pack` / `ohpm publish`。

分发产物时应保留适用的法律声明，第三方授权见根目录 `THIRD_PARTY_LICENSES`。

其中 [`FileReplacer.java`](FileReplacer.java) 是一个通用文本 patch 工具，[`compatible/`](compatible/) 目录下的 YAML 配置文件描述"切换到某个兼容构建（例如 HarmonyOS 2.0 + Gradle 8.0）时需要临时改哪些文件"，配合 `2.0_a2ui_ohos_build.sh` / `2.1.21_publish.sh` / `2.0_ohos_publish.sh` 使用。

## 主线 Maven 发版用法（`2.1.21_publish.sh`）

脚本结构完全对齐 Kuikly 工程（`KuiklyUI/publish/2.1.21_publish.sh`）：

```bash
# 显式发布三个 Maven 模块（含各自平台 publication）到本地 ~/.m2
bash publish/2.1.21_publish.sh all publishToMavenLocal

# 显式只发 :a2ui 到本地
bash publish/2.1.21_publish.sh a2ui publishToMavenLocal

# 单独发布 Compose（根 metadata + Android + iOS 三架构）
bash publish/2.1.21_publish.sh a2ui-compose publishToMavenLocal

# 发所有模块到 open 渠道 Maven（需凭据）
bash publish/2.1.21_publish.sh all publishAllPublicationsToMavenRepository

# 发单个模块到 internal 渠道 Maven（需凭据）
bash publish/2.1.21_internal_publish.sh a2ui
```

参数：

| 位置 | 名称 | 默认值 | 说明 |
|------|------|--------|------|
| `$1` | `MODULE` | `all` | 模块名 `a2ui` / `a2ui-compose` / `a2ui-render-android`；`all` 时发布三者 |
| `$2` | `PUBLISH_TASK` | `publishToMavenLocal` | Gradle 发布 task 名；本地显式用 `publishToMavenLocal`，远端用 `publishAllPublicationsToMavenRepository`，不分 Release / Snapshot 任务 |

脚本会在 Gradle 执行前后分别调用 `java publish/FileReplacer.java replace/restore publish/compatible/2.1.21.yaml`，用于按需做跨 Kotlin 版本的文件兼容性替换与还原（当前 2.1.21 配置为空占位，与 Kuikly 保持结构一致）。

Gradle `publish` 与 `publishAllPublicationsToMavenRepository` 始终发布到当前渠道的远程 Maven 地址。缺少 `username` / `password`（环境变量 `KUIKLY_MAVEN_USERNAME` / `KUIKLY_MAVEN_PASSWORD`）时明确失败，不自动降级到 Maven Local。仅本地发布请显式使用 `publishToMavenLocal`，该任务不要求远程凭据，但仍校验依赖；普通 wrapper 的默认任务目前仍是本地任务，不能把 wrapper 默认行为当成远程发布失败后的回退。

远程发布必须使用已发布 Kuikly 产物及本仓库 A2UI 源码，发布入口强制 `kuikly.useSource=false`、`a2ui.useSource=true`。POM 元数据保留，分发时应保留适用的法律声明；open 配置 `signing.keyId` / `signing.secretKey` / `signing.password` 后可选签名，internal 跳过签名；签名不会替代 Maven 仓库认证。不要将凭据提交到版本库。

旧 `a2ui.maven.releaseUrl`、`a2ui.maven.snapshotUrl`、`kuiklyChart.repositoryUrl` 及对应环境变量 `A2UI_MAVEN_RELEASE_URL`、`A2UI_MAVEN_SNAPSHOT_URL`、`KUIKLY_CHART_REPOSITORY_URL` 仅用于迁移检查：空值忽略，与渠道地址一致（忽略末尾斜杠）时提示废弃，不一致时明确报错。流水线删除这些旧 URL 参数和修改仓库地址的 `sed`，仅注入渠道、版本、工具链、凭据及任务。非 Web 的 `-SNAPSHOT` 版本语义保留，镜像产物、上传权限与 Snapshot 支持由流水线验收。

## HarmonyOS 端发版用法（`2.0_ohos_publish.sh`）

脚本结构完全对齐 Kuikly 工程（`KuiklyUI/publish/2.0_ohos_publish.sh`）：

```bash
# 显式发所有模块到本地 ~/.m2
bash publish/2.0_ohos_publish.sh all publishToMavenLocal

# 显式只发 :a2ui 到本地
bash publish/2.0_ohos_publish.sh a2ui publishToMavenLocal

# 发所有模块到 open 渠道 Maven（需凭据）
bash publish/2.0_ohos_publish.sh all publishAllPublicationsToMavenRepository

# 使用内部工具链发单个模块到 internal 渠道 Maven（需凭据）
KUIKLY_KOTLIN_VERSION=2.0.21-mini-009 bash publish/2.0_ohos_internal_publish.sh a2ui
```

参数：

| 位置 | 名称 | 默认值 | 说明 |
|------|------|--------|------|
| `$1` | `MODULE` | `all` | 模块名 `a2ui` / `a2ui-compose` / `a2ui-render-android`；`all` 时发布三者 |
| `$2` | `PUBLISH_TASK` | `publishToMavenLocal` | Gradle 发布 task 名；本地显式用 `publishToMavenLocal`，远端用 `publishAllPublicationsToMavenRepository`，不分 Release / Snapshot 任务 |

脚本会使用 `-c settings.2.0.ohos.gradle.kts` 切换到 HarmonyOS 构建变体，并通过 `KUIKLY_KOTLIN_VERSION=2.0.21-KBA-010` 环境变量驱动 Kotlin toolchain，最终产出带 `-ohos` 后缀的 Maven 坐标（例如 `com.tencent.kuikly-a2ui-open:a2ui:1.0.0-2.0.21-ohos`）。

配套的兼容性替换由 `publish/compatible/2.0_ohos.yaml` 定义（Gradle Wrapper 从 7.6.3 切到 8.0），执行前后由脚本自动 `replace` / `restore`。

## Compose 本地产物内容门禁

`all` 和单独 `a2ui-compose` 已由四个 wrapper 共用的 `publish_common.sh` 覆盖，无需新增 Compose 专用 Maven 仓库。主线完整矩阵为根 `a2ui-compose`、Android AAR 和 iOS arm64/x64/simulator arm64 KLIB；OHOS 工具链矩阵为根 metadata 与 OHOS arm64 KLIB，不生成 Compose Android publication。它们均依赖相同渠道/版本的共享 `a2ui` 与匹配 Kuikly Compose。

脚本契约测试不代表产物正确。先发布到工作区独立 Maven 仓库，上传前校验实际 POM、Gradle `.module`、API 依赖、平台链接、库文件类型/存在性/大小和散列。版本参数必须与本次 `A2uiVersion` / `KuiklyDep` 一致：

```bash
# 主线完整发布：缺任一平台或仅传子集都会失败
python3 publish/verify_compose_artifacts.py \
  --repository .codebuddy/maven-compose --channel open \
  --version 1.0.0-2.1.21 --kuikly-version 2.31.0-2.1.21 \
  --matrix mainline --modules a2ui-compose a2ui-compose-android \
  a2ui-compose-iosarm64 a2ui-compose-iosx64 a2ui-compose-iossimulatorarm64

# OHOS 完整发布：使用本次特殊工具链实际计算出的版本
python3 publish/verify_compose_artifacts.py \
  --repository .codebuddy/maven-compose-ohos --channel open \
  --version 1.0.0-2.0.21-ohos --kuikly-version 2.31.0-2.0.21-ohos \
  --matrix ohos --modules a2ui-compose a2ui-compose-ohosarm64
```

省略 `--matrix` 可以验证本机已生成的部分平台（仍必须包含根 publication），但不能作为完整发版验收。CI 必须串联完整矩阵门禁后再授权上传；wrapper 本身不会自动生成独立 staging 或调用此 Python 门禁。验证不上传、不改仓库，不替代远程权限/灰度验收。生产 `exclusiveContent` 不添加临时 Maven 兜底。Compose Page 用法见 [接入指南](../docs/A2UI_INTEGRATION_COMPOSE_PAGE.md)。

`python3 -m unittest discover -s publish/tests` 同时执行脚本契约和门禁负例回归；双渠道合成测试不等同 internal/OHOS 工具链实际产物验证。

## iOS 端发版用法（手工）

本仓库不提供 iOS Pod 发版脚本（与 Kuikly 工程保持一致）。以下两个 Pod（`a2ui`、`OpenKuiklyA2UIIOSRender`）服务于旧 Native/DSL 接入；纯 Compose 的 iOS KLIB 由前述 Maven 发布矩阵交付，业务模块把 `a2ui-compose` 与共享 `a2ui` 链接为单一 framework，App 使用业务 Pod + `OpenKuiklyIOSRender`。没有单独 Compose Pod，也不把 Compose 模块加入 OHPM/Web npm 专用发布。

旧 Pod 的发布流程如下：

### 1) `OpenKuiklyA2UIIOSRender`（纯 ObjC/Swift 源码 pod）

```bash
# podspec 位于仓库根目录（与 Kuikly 工程的 OpenKuiklyIOSRender.podspec 对齐）
pod trunk push OpenKuiklyA2UIIOSRender.podspec --allow-warnings
# 或私有 spec repo:
# pod repo push <repo-alias> OpenKuiklyA2UIIOSRender.podspec --allow-warnings
```

版本号由 [`OpenKuiklyA2UIIOSRender.podspec`](../OpenKuiklyA2UIIOSRender.podspec) 中的 `spec.version` 决定，默认与 `A2uiVersion.kt` 的 `DEFAULT_A2UI_SEMANTIC` 保持一致。如需临时覆盖，可用 `A2UI_VERSION=x.y.z pod trunk push ...`，但发版主路径仍推荐直接修改 `DEFAULT_A2UI_SEMANTIC` 后同步 podspec 默认值。

### 2) `a2ui`（KMP 产物 A2UICore.framework）

先在工程根目录生成 podspec 与 xcframework，再推送：

```bash
KUIKLY_AGP_VERSION=7.4.2 KUIKLY_KOTLIN_VERSION=2.1.21 \
  ./gradlew -c settings.2.1.21.gradle.kts \
            :a2ui:podspec :a2ui:podPublishXCFramework --stacktrace

cd a2ui
pod trunk push a2ui.podspec --allow-warnings
```

> `a2ui_demo` 属业务示例代码（`demo/a2ui_demo.podspec`），仅供下游 `:path` 本地消费，有意不发布。

## 通用前置

1. **依赖 KuiklyUI**：默认走 **产物模式**（`kuikly.useSource=false`），从 Maven 仓读取 `com.tencent.kuikly-open:core` 等坐标，无需 Kuikly 源码；需要和 Kuikly 一起源码调试时，参见 [`../SETUP-zh_CN.md`](../SETUP-zh_CN.md) 开启源码模式（`kuikly.useSource=true` + `kuikly.projectDir`）。
2. **JDK 17**：主线使用 Gradle 7.6.3，OHOS 兼容配置临时切换到 Gradle 8.0；本地或 CI runner 使用 JDK 17。JVM 字节码目标 1.8 不等于构建工具可使用 JDK 8。
3. **Kotlin / AGP 工具链**：`2.1.21_publish.sh` 使用 Kotlin 2.1.21，`2.0_ohos_publish.sh` 默认 Kotlin `2.0.21-KBA-010`，OHOS 入口可通过 `KUIKLY_KOTLIN_VERSION` 指定兼容的内部工具链。AGP 统一为 7.4.2。OHOS 按需先运行两个 `add_ohos_*_repositories.sh` 补充普通 `tencentvideo` / `tmm-snapshot` 工具链仓库；脚本幂等，不写业务仓库 URL 或渠道分支，详见 [`../README_Internal.md`](../README_Internal.md)。
4. **Kuikly 产物版本**：基础版本默认由 `KuiklyDep` 按渠道选择（open `2.31.0`、internal `2.31.0-beta`），拼上 Kotlin 后缀后形如 `2.31.0-2.1.21` / `2.31.0-beta-2.1.21`。可通过 `-Pkuikly.version=` / `KUIKLY_VERSION` env / `local.properties` 覆盖，详见下文和[完整升级清单](../SETUP-zh_CN.md#31-升级-kuikly-版本一次改完清单)。

> 发布脚本强制 `KUIKLY_USE_SOURCE=false`：发布态必须用 Maven 坐标依赖已发布的 Kuikly 产物，这样 POM 中记录的也是坐标而非 `project(":core")` 引用。源码调试使用相应构建 / 测试任务；本地发布显式使用 `publishToMavenLocal`，同样不能绕过依赖校验。internal 专用入口固定 internal 通道，默认远程任务为 `publishAllPublicationsToMavenRepository`。

## 版本号

版本号由 [`../buildSrc/src/main/java/A2uiVersion.kt`](../buildSrc/src/main/java/A2uiVersion.kt) 统一管理，提供两个 API：

- `A2uiVersion.getSemantic()` — 语义版本，形如 `1.0.0`。用于 iOS pod（CocoaPods 强 SemVer）、HarmonyOS ohpm 包（同上）、README 显示。
- `A2uiVersion.getArtifactVersion()` — Maven artifact 版本，形如 `1.0.0-2.1.21` / `1.0.0-2.0.21-ohos`。语义版本后拼当前 Kotlin 版本，规则完全对齐 Kuikly Core `getCoreVersion()`，避免不同 Kotlin toolchain 的 KMP 产物在 Maven 上互相覆盖。

版本号由 `buildSrc/A2uiVersion.kt` 内的 `DEFAULT_A2UI_SEMANTIC` 常量决定，发版时请直接修改源码。也支持通过环境变量临时覆盖（优先级高于默认值，对齐 Kuikly `KUIKLY_VERSION` 的用法）：

```bash
A2UI_VERSION=1.0.0 bash publish/2.1.21_publish.sh
A2UI_VERSION=1.0.0 bash publish/2.0_ohos_publish.sh
```

但发版主路径仍推荐直接修改 `DEFAULT_A2UI_SEMANTIC`，避免同一版本在不同环境产出不一致。

当前默认：

- 语义版本：`1.0.0`（iOS pod / ohpm 包直接使用）
- Maven artifact（Kotlin 2.1.21 主线，`2.1.21_publish.sh`）：`1.0.0-2.1.21`
- Maven artifact（HarmonyOS 2.0 兼容构建，Kotlin `2.0.21-KBA-010`，`2.0_ohos_publish.sh`）：`1.0.0-2.0.21-ohos`

## 上游 Kuikly 产物版本（`kuikly.version`）

A2UI 的上游 Kuikly 默认基础版本由 [`KuiklyDep`](../buildSrc/src/main/java/KuiklyDep.kt) 按渠道选择：open `2.31.0`、internal `2.31.0-beta`，可通过 `kuikly.version` / `KUIKLY_VERSION` 覆盖。升级时必须同步双渠道默认值、Pod 和 HAR，见 [完整升级清单](../SETUP-zh_CN.md#31-升级-kuikly-版本一次改完清单)。

- **基础版本被原样使用**：是否带 `-SNAPSHOT` 必须自己写明；已知完整版本使用 `kuikly.artifactVersion` / `KUIKLY_ARTIFACT_VERSION`，不要重复拼接。
- Kotlin `2.1.21`：open `2.31.0-2.1.21`，internal `2.31.0-beta-2.1.21`。
- OHOS Kotlin `2.0.21-KBA-010`：open `2.31.0-2.0.21-ohos`，internal `2.31.0-beta-2.0.21-mini-009`；需确认产物和工具链兼容，不由字符串映射保证。
- iOS renderer：open `OpenKuiklyIOSRender 2.31.0`，internal `KuiklyIOSRender 2.31.0-beta`（需实际 Specs 支持）；OHOS open HAR `@kuikly-open/render 2.31.0`，internal HAR 版本从内部 registry 独立确认，不能套用 Maven beta 号。

覆盖优先级（高 → 低）：

```bash
# 1) Gradle -P
./gradlew ... -Pkuikly.version=2.31.0

# 2) env
KUIKLY_VERSION=2.31.0 bash publish/2.1.21_publish.sh
KUIKLY_VERSION=2.31.0-beta bash publish/2.1.21_internal_publish.sh

# 3) local.properties / gradle.properties
```

与 `A2UI_VERSION` 相互独立：前者控制"依赖哪个 Kuikly 产物"，后者控制"A2UI 自身发布什么版本"。
