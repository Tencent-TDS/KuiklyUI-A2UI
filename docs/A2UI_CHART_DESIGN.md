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
- 空数组、路径未就绪和数据删除：显示空图表，不将路径文本或 Kotlin 集合字符串当作图表内容。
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
- `options` 支持 showLegend、showGrid、showXAxis、showYAxis、smooth、showPoints、stacked、horizontal、ringWidth、centerText。showLegend 对七种图表均有效；showGrid/showXAxis/showYAxis 用于直角坐标图；smooth/showPoints 用于折线或面积图；stacked/horizontal 用于柱状图；ringWidth/centerText 用于饼/环形。showPoints 未设置时保留各图表自己的默认值。雷达本期不开放额外网格、轴、主题或交互配置。
- `id` 字段为后续稳定选择映射预留；本期 action 不附加选点数据，业务可在标准 event context 放置自己的上下文。
- 已切换到公开发布的 Chart 1.4.0，Android/iOS 与 OHOS 两条构建通道的版本、Chart 专用仓库同步更新，保留 `kuiklyChart.version` 覆盖参数。
- 通过 `-Dmaven.repo.local=<不存在的工作区目录>` 隔离 MavenLocal；Gradle `--info` 日志确认 Android AAR、iOS ARM64/Simulator ARM64 klib、OHOS ARM64 klib 实际从公开 `kuikly-open` 仓库下载，不再依赖此前本机发布的 1.2.1。
- 公开产物验证通过：Android SDK 全量 213 个单测及演示编译、iOS ARM64 与 Simulator ARM64 Debug framework 编译链接、OHOS ARM64 SDK shared library 编译链接。OHOS 使用已安装 Gradle 8.0 与 Kotlin 2.0.21-KBA-010，复用已有 DevEco sysroot 配置，未改 wrapper 或修补系统工具链；Android/iOS 使用 Kotlin 2.1.21。Core 实际解析保持 2.30.0。
- 之前已通过 Chart 6 个严格离线测试、现有 53 个 schema self-test，以及生成链路 13 个 Python 回归。本次仅调整产物版本及仓库，不修改 catalog 或图表适配实现，不重新接受 Golden 基线。
- 三端产物依赖及上述 SDK 链接不再阻塞；真机视觉、点击命中区域和 release 体积仍需验证，未宣称设备渲染或应用打包验收通过。
- Python 脚本全量回归存在一个历史缺失 fixture：`androidAppForTest/src/main/assets/v0_9/a2ui_examples/04_weather-current.json`。本次不补造该文件或放宽测试。
- 共享演示页面为 `A2UIChartDemoPager`，路由 `A2UIChartDemo`；Android Kuikly Page 主菜单新增“内置 Chart 图表”入口。演示无需注册 SDK 组件。
