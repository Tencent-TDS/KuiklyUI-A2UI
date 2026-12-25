# A2UI Table 内置组件方案

## Compose Page 分流

纯 Kuikly Compose 页面使用独立 `a2ui-compose`，见 [Compose Page 接入指南](A2UI_INTEGRATION_COMPOSE_PAGE.md)。构建 registry 时必须显式调用 `tableComponent()`；`standardComponents()` 不包含 Table，未注册不会回退到旧 DSL。下文“自动安装”“无需业务注册”与 `extensions/table/`、Scroller、ExtensionView 是旧 DSL/native 的实现说明。Compose 共享数据/列宽/主题模型，自行布局和滚动；既有 catalog 与历史验收记录保持不变。

## 定位与首版范围

Table 是 SDK 自动安装的共享 Kotlin 扩展，加入现有 `kuikly_a2ui_catalog_v1_0.json`，官方 catalog 原样保留。实现独立放在 `extensions/table/`，复用 Core 2.30.0 的文本、布局和 Scroller，不增加第三方依赖，不使用三端各自的原生 Table。

首版面向 AI 生成：AI 优先提供表头与字符串矩阵，宽高、列对齐尽量由本地自适应。列只要求标题，宽度、对齐和类型提示均可省略；类型仅用于默认对齐，不改变单元格字符串数据契约。不需要行对象或列标识，不支持行选择及选择回写。保留统一列宽、固定表头、横纵滚动、展示配置、顶层绑定及标准 action。排序、分页、冻结列、合并单元格、可编辑单元格、富 A2UI cellTemplate、二维虚拟化不在首版。

## 属性

| 属性 | 默认/约束 | 说明 |
|---|---|---|
| component | Table | 固定组件名 |
| columns | 必填数组或 @path | 列的顺序即显示顺序 |
| rows | 必填二维字符串数组或 @path | 每行的单元格按列顺序对应 |
| options | 对象 | 表格内部配置 |
| styles | Kuikly 通用样式 | 外层宽高、边距、背景；默认宽度拉伸，高度由内容决定且最大320；显式 height 为固定高度 |
| weight | 基础布局权重 | 不作为列宽 |
| action | 标准 A2UI action | 行区域点击触发一次，不改变数据或生成行详情 |

列属性：

| 属性 | 必填 | 默认行为 |
|---|---|---|
| title | 是 | 字符串表头，允许重复或为空 |
| width | 否 | 未指定时按实际可用父宽/总列数均分，自动列至少 minColumnWidth；显式值范围24..2000 |
| align | 否 | start/center/end；显式设置优先，否则按 type 决定 |
| type | 否 | text/number/boolean，默认text；分别默认左/右/中对齐，表头与所有数据行一致；仅为对齐提示，不转换字符串 |

位置就是列顺序，不使用 `key` 或 `field`。AI 不必生成 width、align、type 或行高；数字/布尔列可只补充 type，让本地自动对齐。

options 均可选：showHeader=true、fixedHeader=true、rowHeight=40、headerHeight=40、cellPadding=8、bordered=true、striped=false、emptyText=暂无数据、emptyCellText=—；保留 headerBackgroundColor、stripeColor 两个 #RRGGBB/#AARRGGBB 颜色。minColumnWidth 默认80，范围24..2000；maxHeight 默认320，范围24..10000。行高/表头高范围24..200，padding范围0..32；垂直 padding 进一步限制以保留文本空间。selectionMode 和 selectedRowColor 仍不支持。

`rows` 例如 `[["苹果", "12", "有货"], ["香蕉", "0", "缺货"]]`。合法空字符串、`"0"`、`"false"` 原样展示；不自动转换数字或布尔值。缺少单元格用 emptyCellText 填充，超出列数的单元格忽略。严格 schema 拒绝对象行和非字符串单元格；SDK 对无效行跳过，对无效单元格用占位文字兜底，不执行其中的表达式。文本单行截断，不根据最长文本扫描列宽。保留整个 columns/rows 的顶层绑定。

## 布局与数据

### 本地自适应原则

1. AI 优先生成 columns.title 和 rows 内容；布局字段都可省略。不根据内容猜测类型，type 缺省一律text。
2. 以 Table 实际布局可用宽度作为父宽 P（已由父容器处理其 padding，Table 可通过 styles.width 缩窄），列数为 N。未指定 width 的基础列宽为 max(P/N, minColumnWidth)，默认最小80；指定 width 的列使用显式值作为基础宽。最小宽度只约束自动列，显式 width=60 仍合法。
3. 基础列宽总和 S 小于 P 时，全列各加 (P-S)/N，包含显式宽度列；S 大于等于 P 时不缩小，超宽横向滚动。全部列共享同一计算结果，余量不是只补到最后一列，也不是在表末留白。0列显示空态，不做除法。父宽变化重新计算，尽量复用现有行。
4. 未指定 align 时按 type 决定整列对齐：text=start（左）、number=end（右）、boolean=center（中）；显式 align 覆盖类型默认值。所有单元格仍是字符串。
5. 未指定行高或表头高时均为40。内容总高 C=可见表头高度+行数×行高；空数据或无列时表体保留一个行高的空提示。默认 Table 高度=min(C, maxHeight)，maxHeight 默认320，包含表头；短表后续组件紧随内容，不预留320空白。
6. 超过上限时只有表体纵向滚动；fixedHeader=false 时表头也在滚动内容中，但总高度上限相同。showHeader=false 时不计表头高度。
7. 显式 styles.height 保留固定高度模式（可超过 maxHeight）；移除该字段的完整组件快照恢复自动模式。内部 height=null 表示自动模式，不要求 AI 在协议中生成 null。局部只更新宽度/数据不取消此前固定高度。
8. 行/配置/尺寸变化后滚动偏移按新内容范围限幅，避免长表变短或窄容器变宽后保留越界偏移。长文本依然单行截断，不扫描全文自动测量列宽。

### 内部结构

一个横向 Scroller 包含共享宽度的表头和有界纵向 Scroller。fixedHeader=true 时表头放在纵向表体之外，false 时随表体滚动。表头及每行复用同一列宽模型；不为每行建立横向滚动源，不复用会自动覆盖 viewport 高度的 A2UIScrollerView。

外层 Table 保持稳定。列和配置不变且行数相同的数据更新按位置复用行节点，仅更新文本和条纹背景；列、配置或行数变化重建内部布局。不修改原始 rows。普通数据更新保留滚动位置；配置重建按实际 Core API 恢复并限幅滚动偏移。清空保留表头/布局并展示空提示。完整投影提供默认值，局部宽高更新不能误清数据。

首版全量创建当前输入行的 Kotlin/文本节点，复杂度 O(行×列)，适用于小中型表格，不宣称万行或二维虚拟化；业务应分页下发。三端嵌套手势、实际命中和设备表现仍需验收。

## 交互与绑定

保留现有 `A2UIExtensionView.bindExtensionAction` 通用点击接口，不新增公开 Applier 方法。配置 action 时行区域点击触发一次标准 action；未配置时只展示，点击不写模型、不产生选择或事件。不自动附加 `context.table` 或行信息，业务提供的 action context 原样按标准求值。

`event` 保留标准 envelope、surfaceId、sourceComponentId 和 timestamp；functionCall 保持顶层调用形状及原权限/可信激活链。事件参数在点击时读取实时模型和模板 item scope，不执行由单元格内容提供的表达式。

顶层 columns/rows 路径绑定沿用既有属性投影。模板数据变化按现有 ChildList 机制重建受影响实例，新实例使用正确作用域，旧 tag 不再分派。内部行重建有代次保护，卸载清空 action 和布局监听。所有行选择状态、选择高亮、选择回写及其独占扩展交互基础设施均已删除。

## 使用示例

```json
{
  "id": "orders",
  "component": "Table",
  "columns": [
    { "title": "名称" },
    { "title": "数量", "type": "number" },
    { "title": "启用", "type": "boolean" }
  ],
  "rows": [["产品 A", "12", "true"], ["产品 B", "0", "false"]],
  "options": { "striped": true },
  "action": { "event": { "name": "tableClicked" } }
}
```

surface 使用 Kuikly catalog 时无需业务注册；官方 catalog 下需组件 @catalogId 指定 Kuikly catalog。

### 已构造的窄表与短表示例

`A2UITableDemoPager` 同页提供四个实例，均不要求行高或固定高度：

| 示例 | 输入 | 预期 |
|---|---|---|
| 短表 | 3列无width/align；2行；数字/布尔列只指定type | 300父宽时每列100，总高120；表头及数据左/右/中对齐 |
| 窄表 | styles.width=180；3列均无width；1行 | 每列80，总宽240横向滚动，总高80 |
| 显式宽度不足 | styles.width=240；2列基础width为60和100；1行 | 余量80每列加40，最终100和140，整表总高80 |
| 长表 | 4列自适应；24行绑定数据 | 默认总高320，固定表头40，表体280滚动；清空自动缩到80 |

真实 Core 回归在 Pager 根宿主和嵌入宿主各执行一次，并覆盖父宽300→180→450、自动/指定混合宽度、自定义 minColumnWidth/maxHeight、固定/自动高度切换及短表后续兄弟位置。

## 验收与后续

契约单写源放在 harness 的 `contracts/catalogs/kuikly-table-definition.json`，物化到已有 catalog；不是新 catalog 身份。覆盖官方隔离、字符串矩阵及顶层绑定、二维嵌套更新、清空、列宽/表头/滚动、模板 scope、通用 action 不写模型、函数权限、恰好一次分派、reset和移除。继续通过原 Golden 与公共 JVM 签名测试，不接受新基线消除回归。

### 2026-12-07 自适应实施结果

- `A2UITableData.widths` 统一计算自动列/指定列基础宽和余量，`A2UITableColumn.resolvedAlign` 根据可选type或显式align决定整列对齐，行数据仍为二维字符串矩阵。
- `A2UITableView` 跟随实际父宽更新所有表头/数据单元格，不重建同布局行；缺省高度根据可见内容计算并限高。完整快照height=null恢复自动模式，局部更新保持已指定高度。内容/尺寸变化限幅滚动。
- 保留固定/随体表头、单一横向滚动源、空态、按位置行复用及通用 action。恢复可选type只为对齐；列key/field、rowKey/selectedRowKeys、selectionMode/selectedRowColor以及选择回写继续不支持。
- `A2UITableDemo` 增加短表、窄表、显式宽度不足父宽和长表四例；实际Demo JSON经严格catalog验证通过。未修改SDK/Chart发行版本或依赖，官方与Icon定义保持不变。

### 已执行验证

| 验证 | 结果 |
|---|---|
| SDK Android 全量单测（禁用构建缓存） | 241通过，0失败/跳过；包含原 Golden、公共 JVM API、Chart及自适应Table回归 |
| 真实 Core Table | 根Pager与嵌入两种宿主通过：短/窄表、父宽变更、余量均分、类型/显式对齐、内容高度、长短切换、固定/自动高度、随体表头、自定义上限、无模型写入与卸载保护 |
| Chart/Table leaf 严格契约 | 12通过；4组Table用例包括省略width/align/行高、合法type、无效类型/尺寸及旧字段/对象行/非字符串单元格拒绝 |
| 离线严格 schema | 70正反例通过，包含Table自适应、官方隔离及既有Icon用例；实际四种Demo组件JSON校验通过 |
| catalog物化 | 7测试通过；自适应Table leaf/defs与单写源一致、只登记一次、Icon保持不变 |
| 契约包装与架构回归 | 46测试全部通过；历史protocol-gates组合曾52中51通过，函数专属catalog直接创建Text的既有非法fixture本轮未修改或重跑 |
| Android | SDK、Demo及KuiklyPage应用Kotlin编译通过 |
| iOS | 包含SDK/Table Demo的ARM64、Simulator ARM64 `A2UIDemo` CocoaPods框架编译链接通过 |
| OHOS | SDK ARM64 shared library编译链接通过（JDK17、Gradle8、Kotlin2.0.21-KBA-010）；Demo离线KSP依赖缺失，未完成链接 |

### 未完成的环境与设备验收

- 历史 harness `protocol-gates.test.mjs` 独立 stream 用例曾使用旧 `custom_functions_catalog_v1_0.json` 创建无 `@catalogId` 的 `Text`；当时函数专属 catalog 不声明 `Text`，失败符合严格契约。当前目录已合并为 `demo_custom_catalog_v1_0.json`，仍不声明 `Text`，应使用 basic 默认目录或给 `Text` 显式指定 basic 身份；本条保留当时未放宽门禁、未接受新 Golden 基线的记录，不代表合并后的复验结果。
- OHOS Demo缺少缓存产物 `com.tencent.kuikly-open:core-ksp:2.30.0-2.0.21-ohos`；不得将SDK链接成功当作Demo或ArkTS应用成功。
- iOS Swift及OHOS ArkTS新增导航完成代码接线，未执行完整宿主应用构建或真机展示。三端嵌套手势、视觉、字体缩放、命中、长文本截断和负载性能仍需设备验收；不承诺万行表格能力。
