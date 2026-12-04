# A2UI Chart 内置组件方案

## 1. 定位与依赖

Chart 是 KuiklyUI-A2UI 内置组件，契约加入现有 `kuikly_a2ui_catalog_v1_0.json`，业务不需要调用注册接口。官方 catalog 不变。

使用 [KuiklyChart](https://github.com/etkmao/KuiklyChart) 的公开 Maven/KMP 产物，不复制图表源码、不加入外部源码子工程，也不需要自行发布到 MavenLocal。默认版本：

- Android/iOS：`com.tencent.kuiklybase:KuiklyChart:1.4.0-2.1.21`。
- OHOS：`com.tencent.kuiklybase:KuiklyChart:1.4.0-2.0.21-KBA-010`。
- 消费仓库：`https://mirrors.tencent.com/repository/maven/kuikly-open/`。
- 可通过 `-PkuiklyChart.version=<完整发布版本>` 覆盖；版本必须包含对应 Kotlin 工具链后缀，不使用裸版本 `1.4.0`。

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
- Chart 8 个严格离线测试、现有 53 个 schema self-test、生成链路 13 个 Python 回归通过。真实 Core 回放验证了默认无动画帧调度、重复数据不重播、数据变化一次重播、清空和移除后旧帧回调失效。未重新接受 Golden 基线。
- 三端产物依赖及上述 SDK 链接不再阻塞；真机视觉、点击命中区域和 release 体积仍需验证，未宣称设备渲染或应用打包验收通过。
- Python 脚本全量回归存在一个历史缺失 fixture：`androidAppForTest/src/main/assets/v0_9/a2ui_examples/04_weather-current.json`。本次不补造该文件或放宽测试。
- 共享演示页面为 `A2UIChartDemoPager`，路由 `A2UIChartDemo`；Android Kuikly Page 主菜单的“内置 Chart 图表”入口展示七类图表，提供动画开关、更新数据和清空数据按钮。演示显式开启入场及更新重播，SDK 默认仍为静态，业务无需注册。

## 8. 动画契约与适配（2026-12-04）

动画通过 `options.animation` 显式开启，使用已发布 KuiklyChart 1.4.0 的 `ChartAnimationConfig`。适配代码仅位于 `extensions/chart/`，不新增基础渲染分支、扩展函数、播放完成 action 或客户端帧泵。

| 字段 | 默认值 | 约束与语义 |
|---|---|---|
| `enabled` | `false` | 兼容旧消息，缺省不播放 |
| `mode` | `auto` | 仅支持 `auto` 和 `none`；不透传所有上游枚举 |
| `durationMs` | `800` | 0～10000 的整数，0 表示无动画 |
| `easing` | `easeOut` | `linear`、`easeIn`、`easeOut`、`easeInOut` |
| `animateDataChange` | `false` | 显式开启时，数据变化重播入场；不是旧值到新值插值 |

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
- 静态模式保留原来的空图行为。默认情况下未添加动画配置不会改变首期显示方式。
- 移除整个 Chart 或 surface 交由 KuiklyChart 的 viewWillUnload 释放 animator。已通过真实 Canvas/16ms 回调测试，未采用猜测时长的额外定时器。

### 已发布上游行为限制

本次核实了远端 Android 1.4.0 source JAR 的真实动画 API、ChartAnimator 与图表调用路径；不是仅依赖本地源码。依赖保持公开 Maven 1.4.0，不复制源码、不改外部仓库。

- 首帧问题尚未在 A2UI 修复：上游进度初值为 1，start 不立即通知进度 0，而在约 16ms 后推进。可能首帧显示完整图，下一帧才生长；需要上游修正并发布，A2UI 不读取私有字段或遮盖 Canvas。
- 交互打断问题尚未修复：直角坐标图 touchDown 会取消播放并保留中间进度，而命中主要基于最终数据几何。不能宣称动画中点击一定落到最终态；建议上游提供取消并完成的公开/内部一致语义。
- 不开放 initialDelayMs、X_REVEAL、FADE 或 OVERSHOOT。延迟虽有字段但发布实现未消费；其他模式需要逐图验证，当前契约不作承诺。也不提供动画完成事件或业务重播/取消函数。
- 动画期间标题/尺寸更新、连续流式重播、后台或离屏行为、系统减弱动态效果和真实点击仍需设备验收。可由宿主下发 enabled=false 关闭；未自动接入平台减弱动态效果开关。

上述上游修复和真机验收是剩余待办，不影响本期保守配置及自动模式可用，但不代表已消除动画视觉/交互边缘问题。
