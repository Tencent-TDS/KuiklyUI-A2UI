# A2UI Chart 内置组件方案

## Compose Page 分流

纯 Kuikly Compose 页面使用独立 `a2ui-compose`，见 [Compose Page 接入指南](A2UI_INTEGRATION_COMPOSE_PAGE.md)。构建 registry 时必须显式调用 `chartComponent()`；`standardComponents()` 不包含 Chart，未注册不会回退到旧 DSL。下文“无需注册”“自动安装”和包装 ComposeView 的实现属于旧 DSL/native；纯 Compose 使用自己的 Canvas 布局，复用共享数据/options/animation模型，不复制旧 View 子树，也不承诺逐像素相同。既有 catalog 与历史验收记录保持不变。

## 1. 定位与依赖

Chart 是 KuiklyUI-A2UI 内置组件，契约加入现有 `kuikly_a2ui_catalog_v1_0.json`，业务不需要调用注册接口。官方 catalog 不变。

使用 [KuiklyChart](https://github.com/etkmao/KuiklyChart) 的公开 Maven/KMP 产物，不复制图表源码、不加入外部源码子工程，也不需要自行发布到 MavenLocal。默认版本：

- Android/iOS：`com.tencent.kuiklybase:KuiklyChart:1.4.1-2.1.21`。
- OHOS：`com.tencent.kuiklybase:KuiklyChart:1.4.1-2.0.21-KBA-010`。
- 消费仓库：`https://mirrors.tencent.com/repository/maven/kuikly-open/`。
- 可通过 `-PkuiklyChart.version=<完整发布版本>` 覆盖；版本必须包含对应 Kotlin 工具链后缀，不使用裸版本 `1.4.1`。
- 2026-12-07 已升级公开 1.4.1。远端 source JAR 已确认包含零进度首帧、依赖收集后启动及交互 finish 修复。隔离 MavenLocal 验证了 222 个 SDK 单测（禁用构建缓存重跑）、Android Demo 编译、iOS ARM64/Simulator ARM64 framework 链接和 OHOS ARM64 shared library 链接。下文 1.4.0/临时版本的说明为升级前历史记录，不再代表当前默认依赖。

远端元数据及实际 Android AAR、iOS/OHOS klib 均已核实。产物 POM 依赖 Kuikly Core 2.15.0，而本 SDK 默认使用 2.30.0；本次 Android、iOS ARM64/Simulator ARM64、OHOS ARM64 的真实编译或链接均通过，Core 实际解析保持 2.30.0。不同 Core 版本仍需重新验证兼容性。若远端产物不可用，应明确报告依赖阻塞，不能静默切换为源码或替代绘图库。

## 2. 支持范围

支持 `pie`、`doughnut`、`line`、`area`、`bar`、`scatter`、`radar` 七种常用图表。专业股票及高级图表明确不支持，也不作为后续待办；底层 KuiklyChart 的其他类型不自动暴露给 A2UI。

参考官方历史 `samples/agent/adk/rizzcharts/rizzcharts_catalog_definition.json` 的 `type`、`title`、`chartData` 语义。该历史文件采用 `literalString/literalArray/path` 包装，新契约使用 A2UI 1.0 直接字面值与 `@path`，不复制旧包装或其不完整约束。

## 3. 属性与数据

- `component` 固定为 `Chart`。
- `type` 为首期类型枚举，必填。
- `title` 为可选字符串或顶层 `@path`。
- `chartData` 为必填结构化数组、雷达对象或顶层 `@path`。
- 饼/环形数据项使用 `label`、`value`，可选 `id`、`color`。
- 系列图表使用系列数组：`name`、`points`，可选 `id`、`color`；点包含 `x`、`y`，可选 `label`、`id`、`color`。
- 雷达对象包含 `dimensions` 和 `series`。至少三个维度，每个维度为 `label`、`maxValue`，上限必须为正数；系列为 `name`、`values`，可选 `id`、`color`。数值非负，按维度顺序对应，值超过上限时底层绘制会截断到上限。`values` 长度必须等于维度数：JSON Schema 无法直接表达两个数组的长度相等约束，运行时忽略不匹配的系列，不截断或移动维度索引。
- 雷达可通过保留维度并设置 `series: []` 显示空数据；路径缺失或 `value: null` 删除绑定数据时清空维度和系列。雷达字面量不使用空数组 `[]`，而使用对象。无效维度会清空整个雷达数据，防止轴与数值错位。
- `options` 只开放适配器明确支持的配置，不透传任意底层属性或可执行 formatter。
- `styles` 复用 Kuikly 通用布局样式。默认宽度随父布局拉伸，高度为 240 个逻辑单位，显式尺寸优先。
- `action` 复用标准 A2UI action；需要选择结果时，后续通过明确的数据绑定入口接入，不扩展官方 action 格式。
- 首期仅承诺属性顶层绑定，不支持数组内部任意字段递归表达式求值。

### 雷达图使用示例

surface 默认 catalog 为 `kuikly_a2ui_catalog_v1_0.json` 时，可以使用以下组件定义。也可将整个 `chartData` 替换为 `{"@path":"/radar"}`，并通过 `updateDataModel` 更新对应对象。

```json
{
  "id": "radarChart",
  "component": "Chart",
  "type": "radar",
  "title": "方案对比",
  "chartData": {
    "dimensions": [
      { "label": "性能", "maxValue": 100 },
      { "label": "稳定性", "maxValue": 100 },
      { "label": "兼容性", "maxValue": 100 }
    ],
    "series": [
      { "name": "方案 A", "values": [85, 90, 75], "color": "#5470C6" },
      { "name": "方案 B", "values": [75, 80, 90], "color": "#91CC75" }
    ]
  },
  "options": { "showLegend": true },
  "styles": { "height": 300 },
  "action": { "event": { "name": "radarSelected" } }
}
```

点击雷达数据维度触发标准 action，但本期不额外附加系列/维度索引或数值；不把图表内部索引当作业务数据 ID。

## 4. 渲染接入

基础渲染链路增加通用的共享 Kotlin 扩展入口：catalog-qualified 身份查找、默认属性、视图 creator、typed 属性应用。扩展实现与安装清单位于独立 `extensions/` 包。

Chart 采用稳定容器包装 KuiklyChart 的共享 ComposeView。外部 A2UI 节点身份稳定，内部图表根据类型和初始化配置创建。基础组件工厂及属性流水线不包含 Chart 专属属性分支。

KuiklyChart 接收 `() -> ObservableList<T>`。适配器拥有响应式数据列表，将已解析的 Map/List 转为图表库模型；更新列表而非重建整个 surface。基础层和公开接口不暴露 KuiklyChart 类型。

## 5. 更新、事件和生命周期

- `chartData` 变化：更新响应式列表；保留同类型图表实例，避免普通数据变化重建节点。雷达同时更新响应式维度和系列，并清除旧选择状态，防止维度变化后索引失效。
- `type` 或首期初始化配置变化：替换内部图表，清理旧生命周期及事件。
- 空数组、路径未就绪和数据删除：静态模式显示空图表，不将路径文本或 Kotlin 集合字符串当作图表内容。主动动画模式首次等待有效数据再创建内部子图；后续清空会卸载内部图表并取消帧泵，重新填充开始新的入场生命周期。外层 A2UI Chart 的身份及布局容器保持稳定。
- 标题、尺寸变化应正确更新；类型切换不得保留不兼容的选择状态。
- 点击事件只触发一次标准 action，避免同时绑定容器点击和选点点击造成重复。动态选点写回、视口事件和本地下钻按独立契约后续扩展，不假称已有完整支持。
- 不首期暴露 `drillDown`：KuiklyChart 的饼图实现未提供内置下钻，可由 action 驱动服务端更新数据。
- 拆卸 surface 时交由 Kuikly 生命周期销毁图表子节点，不保留跨 surface 的数据或选择状态。

## 6. 验证与实施边界

- 扩展安装幂等，Chart 仅属于 Kuikly catalog，官方 catalog 不宣告 Chart。
- 单测覆盖七种类型的数据转换、空数据、绑定更新和删除、类型切换及默认/显式尺寸；雷达额外覆盖维度更新、系列长度匹配和选择清理。
- 复用现有真实 Core replay 测试条件验证属性应用，禁止通过 dump 视图树或接受新 Golden 基线绕过测试。
- 离线 catalog 校验覆盖合法与非法数据结构；同时维护生成脚本，保留既有 Icon 条目不变。
- Android/iOS/OHOS 编译与链接结果分别记录，未执行的设备渲染和平台链接不能宣称通过。
- 雷达已完成；图表选点数据写回、视口控制、下钻及产物体积测量见 `TODO.md`。专业股票及高级图表不在支持计划中。

## 7. 实施结果与使用入口（更新至 2026-12-04）

- 已实现独立 `extensions/chart/` 包和通用共享组件接入，基础层不包含 Chart 专属分支。
- Kuikly catalog 已包含七种图表；官方 catalog 与既有 Icon 名称/size 定义未修改。
- 契约叶子单写源位于 harness 的 `contracts/catalogs/kuikly-chart-definition.json`。它是构建输入，不是新 catalog；生成脚本将其物化到现有 Kuikly catalog，客户端不加载这些 JSON。
- `options` 支持 showLegend、showGrid、showXAxis、showYAxis、smooth、showPoints、stacked、horizontal、ringWidth、centerText、animation。showLegend 对七种图表均有效；showGrid/showXAxis/showYAxis 用于直角坐标图；smooth/showPoints 用于折线或面积图；stacked/horizontal 用于柱状图；ringWidth/centerText 用于饼/环形。showPoints 未设置时保留各图表自己的默认值。雷达本期不开放额外网格、轴、主题或交互配置。
- `id` 字段为后续稳定选择映射预留；本期 action 不附加选点数据，业务可在标准 event context 放置自己的上下文。
- 已切换到公开发布的 Chart 1.4.0，Android/iOS 与 OHOS 两条构建通道的版本、Chart 专用仓库同步更新，保留 `kuiklyChart.version` 覆盖参数。
- 通过 `-Dmaven.repo.local=<不存在的工作区目录>` 隔离 MavenLocal；Gradle `--info` 日志确认 Android AAR、iOS ARM64/Simulator ARM64 klib、OHOS ARM64 klib 实际从公开 `kuikly-open` 仓库下载，不再依赖此前本机发布的 1.2.1。
- 动画适配后公开产物验证通过：Android SDK 全量 221 个单测及交互演示编译、iOS ARM64 与 Simulator ARM64 Debug framework 编译链接、OHOS ARM64 SDK shared library 编译链接。OHOS 使用已安装 Gradle 8.0 与 Kotlin 2.0.21-KBA-010，复用已有 DevEco sysroot 配置，未改 wrapper 或修补系统工具链；Android/iOS 使用 Kotlin 2.1.21。Core 实际解析保持 2.30.0。
- Chart 8 个严格离线测试、现有 53 个 schema self-test、生成链路 13 个 Python 回归通过。真实 Core 回放覆盖动画帧调度、重复数据不重播、数据变化一次重播、清空和移除后旧帧回调失效；默认值现已改为入场与数据更新重播均开启。未重新接受 Golden 基线。
- 三端产物依赖及上述 SDK 链接不再阻塞；真机视觉、点击命中区域和 release 体积仍需验证，未宣称设备渲染或应用打包验收通过。
- 上述 Python 全量回归记录曾包含一个历史归档 fixture 缺失，不能据此推导当前 1.0 样本覆盖率；本项目当前仅支持 A2UI 1.0，验证应使用现行样本与契约，不补造旧输入或放宽测试。
- 共享演示页面为 `A2UIChartDemoPager`，路由 `A2UIChartDemo`；Android Kuikly Page 主菜单的“内置 Chart 图表”入口展示七类图表，提供动画开关、更新数据和清空数据按钮。演示显式开启入场及更新重播；SDK 缺省同样开启，业务无需注册。

## 8. 动画契约与适配（2026-12-04）

动画默认开启，缺省 `options`、`options.animation` 或其中的布尔字段均启用入场动画和数据更新重播；显式 `false` 优先于默认值。通过 `options.animation` 覆盖配置，复用 KuiklyChart 的 `ChartAnimationConfig`。适配代码仅位于 `extensions/chart/`，不新增基础渲染分支、扩展函数、播放完成 action 或客户端帧泵。

| 字段 | 默认值 | 约束与语义 |
|---|---|---|
| `enabled` | `true` | 缺省播放入场动画；显式 false 关闭全部动画 |
| `mode` | `auto` | 仅支持 `auto` 和 `none`；不透传所有上游枚举 |
| `durationMs` | `800` | 0～10000 的整数，0 表示无动画 |
| `easing` | `easeOut` | `linear`、`easeIn`、`easeOut`、`easeInOut` |
| `animateDataChange` | `true` | 数据变化默认重播入场；显式 false 仅关闭更新重播；不是旧值到新值插值 |

在已有 Chart 的 options 中配置：

```json
{
  "animation": {
    "enabled": true,
    "mode": "auto",
    "durationMs": 800,
    "easing": "easeOut",
    "animateDataChange": true
  }
}
```

`auto` 对应折线/面积/柱状/散点的 `Y_GROW`（横柱沿水平方向），饼/环形的 `RADIAL_SWEEP`，雷达的 `RADAR_GROW`。网格、标题和图例不是整体动画对象。`enabled: false`、`mode: none` 或 `durationMs: 0` 均落到静态模式。

### 数据与配置更新

- 三类数据列表使用响应式委托的完整 ObservableList 替换，不先 clear 再 addAll；相同转换结果不发布新列表，因此不会仅因重复消息重播。
- 动画配置先在子图初始化闭包内应用，早于 created/body。options 或 type 改变先卸载旧图，再发布新数据和创建新图，避免旧图先接收新数据而短暂起播。配置变化本期沿用重建语义，不承诺播放中热更新。
- 仅更新数据保持同类型内部图表；雷达维度与系列分别更新响应式字段，清理旧选择。仅修改维度而系列不变，底层 1.4.0 不保证重播；不以重建节点伪造维度更新动画，也不承诺两份字段的跨字段原子提交。
- 主动动画首次没有有效数据时，仅保留 A2UI 容器，不创建内部图表。饼/环形需要至少一个正数值，直角图需要至少一个有效点，雷达需要有效维度与至少一个系列。后续清空卸载内部图表并取消调度；再次填充启动新的入场，即使 animateDataChange=false。这是新生命周期，不是数据更新重播。
- 显式关闭动画的静态模式保留空图行为。默认动画模式首次空数据只保留容器，填充有效数据后才创建内部图表并播放入场。
- 移除整个 Chart 或 surface 交由 KuiklyChart 的 viewWillUnload 释放 animator。已通过真实 Canvas/16ms 回调测试，未采用猜测时长的额外定时器。

### 已发布上游行为限制

已核实远端 Android 1.4.0 source JAR 的真实动画 API。2026-12-07 经用户授权直接修复外部 `KuiklyChart_etk` 仓库，源码修复与已发布产物必须区分：SDK 默认仍使用公开 1.4.0，本地修改不会自动进入远端产物。

- 首帧源码已修复：进度初值为 0，ChartAnimator.start 同步输出 0。图表回放延后到 Core 依赖收集结束后执行，避免在 Canvas 观察闭包内写进度丢失订阅；无需额外首帧定时器。
- 触摸取消源码已修复：新增 ChartAnimator.finish 停止调度并输出最终进度，直角图触摸或视口交互取消改为 finish，绘制落到最终几何。卸载仍使用静默 dispose。
- 帧泵增加独立 running 和 generation 检查，避免 onProgress 内重播、取消或销毁后旧轮继续调度。
- 上述修复已用隔离本机 Maven 版本 `1.4.0-a2ui-animationfix-2.1.21` 验证 A2UI 回归及 iOS Simulator ARM64 framework 链接；未发布远端、未覆盖 1.4.0。正式生效需要上游发布修复版，再更新 SDK 的完整产物版本，不能宣称当前公开 1.4.0 已包含源码修复。
- 不开放 initialDelayMs、X_REVEAL、FADE 或 OVERSHOOT。延迟虽有字段但发布实现未消费；其他模式需要逐图验证，当前契约不作承诺。也不提供动画完成事件或业务重播/取消函数。
- 动画期间标题/尺寸更新、连续流式重播、后台或离屏行为、系统减弱动态效果和真实点击仍需设备验收。可由宿主下发 enabled=false 关闭；未自动接入平台减弱动态效果开关。

上游源码修复已完成，正式产物发布和真机验收仍是待办；不能把本机源码验证当作公开 1.4.0 已修复。

## 9. 雷达 Demo 刷新修复（2026-12-07）

- 根因之一：写入 `/radar` 对象后，依赖失效错误使用对象内部 `dimensions`、`series` 键，而非实际写入路径，导致绑定 `@path: /radar` 的组件没有收到 UPDATE_COMPONENT。现按非根写入路径失效绑定，根对象替换仍按根键失效；保留既有 UPDATE_DATA 消息形状，未修改或重新接受 Golden 基线。
- 根因之二：Demo 初始五维，而更新按钮写入了三维对象。数据模型变化没有立即刷新，动画开关重新投影/重建后才暴露三维，造成开关像是修改了维度。
- 修复后更新按钮只写 `/radar/series` 的五维值；清空只清空系列，保留维度；动画开关仅写组件 options，不写数据模型。因此开关不会改变维度或数据，动画关闭时数据仍更新，但不重播。
- 回归覆盖整个 `/radar` 对象替换、嵌套系列更新、动画配置更新不写数据、同实例雷达值变化触发真实 Canvas 重绘与一次重播、重复数据不重播、关闭动画仍保留五维。
- A2UI 默认公开 1.4.0 与上游临时修复产物两种依赖模式均通过 222 个 SDK 单测、Android Demo 编译和 iOS Simulator ARM64 framework 链接；此次未重新运行 OHOS 或设备视觉验收。
- 上游动画相关 71 个单测与 iOS Simulator ARM64 Kotlin 编译通过。上游全量 309 个单测中，未改动的股票指标白名单测试 `stockPaneSlots_exposeExactIndicatorWhitelists` 失败；不修改该无关测试或宣称全量通过。
