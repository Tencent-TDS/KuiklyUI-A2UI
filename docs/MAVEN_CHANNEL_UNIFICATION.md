# Maven 渠道统一方案

## 目标与范围

Kuikly、KuiklyChart、A2UI 和 Web 的 Maven 依赖下载，以及 A2UI Maven 远程发布，统一使用当前渠道的固定地址：

| 渠道 | Maven 下载与发布地址 | 平台 |
| --- | --- | --- |
| open | https://mirrors.tencent.com/repository/maven/kuikly-open/ | Android、iOS、OHOS、Web |
| internal | https://mirrors.tencent.com/repository/maven/kuikly/ | 非 Web 平台 |

Web 只支持 open。npm 发布地址、认证和发布流程由流水线单独配置，本方案不增加 npm registry 或上传代码。镜像地址与上传能力以用户确认的信息为设计前提，实际权限及非 Web Snapshot 支持需在流水线验收。

## 配置设计

- MavenConfig.getRepoUrl(project) 是唯一生产地址入口，仅由 kuikly.maven.channel 决定，不接收版本参数。
- 删除 Chart/Web 专属地址、Release/Snapshot 地址分流及 Sonatype 默认地址。不新增地址覆盖键。
- 保留渠道、凭据、源码模式、版本拼接、POM 元数据和可选签名。
- 旧 a2ui.maven.releaseUrl、a2ui.maven.snapshotUrl、kuiklyChart.repositoryUrl 及对应环境变量短期用于迁移检查：空值忽略；与渠道地址一致（忽略末尾斜杠）时提示废弃；不一致时明确报错，不静默换源。

## 依赖下载

MavenRepositories 为每个项目创建一个渠道 Maven 仓库和一份 exclusiveContent：

- 当前渠道 Kuikly 和 A2UI 的精确 group。
- com.tencent.kuiklybase 下的 KuiklyChart 及 KuiklyChart-* 平台模块。
- open 渠道的 com.tencent.kuikly-open.core-render-web。

不独占整个 com.tencent.kuiklybase，不使用过宽 group 正则，不添加 releasesOnly/snapshotsOnly。普通第三方依赖继续使用 Google、Maven Central 和通用代理。所选依赖不能回退到 Maven Local 或其他仓库；保留直接与最终解析结果的跨渠道校验。测试通过内部单 URL 入口使用临时本地 Maven 仓库，不修改真实环境。

## Web

KuiklyWebDep 不再配置仓库，保留仅 open、源码模式限制、固定版本、Kotlin ABI、Core/renderer 版本一致性及废弃 renderer 配置校验。跨渠道检查统一由 MavenRepositories 提供。

## 发布

远程 Maven 仓库始终指向当前渠道地址，缺少凭据时明确失败，不自动降级到 Maven Local。显式 publishToMavenLocal 不要求远程凭据，但仍校验依赖。远程发布保留源码模式、凭据和依赖图校验。Release/Snapshot 不分地址，版本后缀及 Gradle 快照语义保留。Web npm 发布独立于 Maven 发布。

## 测试与迁移

合并下载测试：渠道地址映射、下载/发布一致、版本不影响地址、统一根与平台模块路由、错误来源不回退、正确来源可解析、非 Chart 同 group 边界、双向跨渠道依赖校验、远程/本地发布边界、Web 兼容性。

删除缺失 Chart/Release 地址、Chart 独立覆盖和回退、Release/Snapshot 分仓、旧默认地址、三仓库结构及 Web/Chart 双仓库共存测试。保留版本、源码模式、发布依赖图和传递依赖保护。

同步清理根 build/settings 中重复业务仓库及 OHOS 补充脚本，保留工具链插件和普通依赖仓库。更新内部与发布说明，流水线删除源码地址 sed 和旧 URL 参数，只注入渠道、版本、工具链、凭据及任务。

## 验收

1. JDK 17、Gradle 7.6.3 下全部 buildSrc 测试通过。
2. 本地临时 Maven 仓库验证双渠道根/平台模块及同坐标错误来源隔离。
3. 旧配置同地址可迁移、不同地址报错，测试不继承真实业务环境。
4. 检查构建与发布入口，不执行远程 Maven/npm 上传。
5. 流水线单独验证真实镜像产物、上传权限和 Snapshot 支持。

## 实施结果

- 已统一地址解析、下载排他路由和 Maven 发布；Web 仅保留兼容性校验，构建信息使用统一地址。
- 已清理重复业务仓库，OHOS 补仓脚本仅添加普通工具链仓库，发布和内部说明已同步。
- JDK 17 / Gradle 7.6.3 下 50 个 buildSrc 测试通过；模拟流水线渠道、版本、旧仓库地址和凭据环境后，强制重跑仍通过。
- 发布脚本 17 个测试及全部 shell 脚本语法检查通过。
- 主线 open、internal 以及 Web open 的真实 settings/build 入口执行 help 均通过。这是配置验证，不代表业务模块编译或真实镜像下载已验证。
- 未执行远程 Maven/npm 发布，也未修改用户新增的 demo/demo.podspec。镜像上传权限及非 Web Snapshot 支持仍由流水线验收。
