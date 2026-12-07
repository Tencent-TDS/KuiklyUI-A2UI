# A2UI Table 内置组件方案

## 定位与首版范围

Table 是 SDK 自动安装的共享 Kotlin 扩展，加入现有 `kuikly_a2ui_catalog_v1_0.json`，官方 catalog 原样保留。实现独立放在 `extensions/table/`，复用 Core 2.30.0 的文本、布局和 Scroller，不增加第三方依赖，不使用三端各自的原生 Table。

首版面向 AI 生成：列只定义标题、宽度和对齐，行使用二维字符串数组，按数组位置对应。不需要行对象、列标识或数据类型声明，不支持行选择及选择回写。保留统一列宽、固定表头、横纵滚动、展示配置、顶层绑定及标准 action。排序、分页、冻结列、合并单元格、可编辑单元格、富 A2UI cellTemplate、二维虚拟化不在首版。

## 属性

| 属性 | 默认/约束 | 说明 |
|---|---|---|
| component | Table | 固定组件名 |
| columns | 必填数组或 @path | 列的顺序即显示顺序 |
| rows | 必填二维字符串数组或 @path | 每行的单元格按列顺序对应 |
| options | 对象 | 表格内部配置 |
| styles | Kuikly 通用样式 | 外层宽高、边距、背景；默认高度320、宽度拉伸 |
| weight | 基础布局权重 | 不作为列宽 |
| action | 标准 A2UI action | 行区域点击触发一次，不改变数据或生成行详情 |

列定义仅保留：`title` 必填；`width` 默认120逻辑单位，范围24..2000；`align` 为 start/center/end，默认start。允许重复或空标题，位置就是列顺序，不使用 `key`、`field` 或 `type`。

options：showHeader=true、fixedHeader=true、rowHeight=44、headerHeight=44、cellPadding=8、bordered=true、striped=false、emptyText=暂无数据、emptyCellText=—；保留 headerBackgroundColor、stripeColor 两个 #RRGGBB/#AARRGGBB 颜色。行高/表头高范围24..200，padding范围0..32；垂直 padding 会进一步限制以保留文本空间。删除 selectionMode 和 selectedRowColor。

`rows` 例如 `[["苹果", "12", "有货"], ["香蕉", "0", "缺货"]]`。合法空字符串、`"0"`、`"false"` 原样展示；不自动转换数字或布尔值。缺少单元格用 emptyCellText 填充，超出列数的单元格忽略。严格 schema 拒绝对象行和非字符串单元格；SDK 对无效行跳过，对无效单元格用占位文字兜底，不执行其中的表达式。文本单行截断，不根据最长文本扫描列宽。保留整个 columns/rows 的顶层绑定。

## 布局与数据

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
    { "title": "名称", "width": 160 },
    { "title": "数量", "align": "end", "width": 100 },
    { "title": "启用", "align": "center", "width": 100 }
  ],
  "rows": [["产品 A", "12", "true"], ["产品 B", "0", "false"]],
  "options": { "striped": true, "fixedHeader": true, "rowHeight": 44, "headerHeight": 48 },
  "styles": { "height": 320 },
  "action": { "event": { "name": "tableClicked" } }
}
```

surface 使用 Kuikly catalog 时无需业务注册；官方 catalog 下需组件 @catalogId 指定 Kuikly catalog。

## 验收与后续

契约单写源放在 harness 的 `contracts/catalogs/kuikly-table-definition.json`，物化到已有 catalog；不是新 catalog 身份。覆盖官方隔离、字符串矩阵及顶层绑定、二维嵌套更新、清空、列宽/表头/滚动、模板 scope、通用 action 不写模型、函数权限、恰好一次分派、reset和移除。继续通过原 Golden 与公共 JVM 签名测试，不接受新基线消除回归。

### 2026-12-07 精简实施结果

- 保留 `extensions/table/` 默认布局、固定/随体表头、单一横向滚动源、有界纵向表体、尺寸更新和空态。行数据变为字符串矩阵，行数相同按位置复用文本节点；配置重建通过 Pager 布局结束回调恢复并限幅滚动位置。
- 删除列 `key/field/type`、Table `rowKey/selectedRowKeys`、options `selectionMode/selectedRowColor`，以及它们独占的选择状态、写回注册、扩展交互类型和 Bridge 接线；未删除任何展示配置、顶层绑定或标准 action。
- Table 使用原有通用 action 回调，不注入行详情或回写模型。保留已有嵌套 Map/List 路径复制逻辑，兼容二维字符串数组单元格更新和模板数据变化。
- 同步共享 `A2UITableDemo` 与三端入口文案，演示24行字符串数据、横纵滚动、更新、清空及通用 action。原对象行/选择协议不再兼容，严格 schema 明确拒绝；SDK 或 Chart 发行版本和依赖未变。

### 已执行验证

| 验证 | 结果 |
|---|---|
| SDK Android 全量单测（禁用构建缓存） | 236通过，0失败/跳过；包含原 Golden、公共 JVM API、Chart及精简Table回归 |
| 真实 Core Table | 固定/随体表头、列宽对齐、有界高度、按位置复用、滚动恢复、无 action/标准 action 不写模型、action取消、旧行及卸载保护通过 |
| Chart/Table leaf 严格契约 | 12通过；其中4组Table正反例，覆盖旧字段/对象行/非字符串单元格拒绝 |
| 离线严格 schema | 65正反例通过，包含Table、官方隔离及既有Icon用例 |
| catalog物化 | 7测试通过；精简Table leaf/defs与单写源一致、只登记一次、Icon保持不变 |
| 契约包装与架构回归 | 46测试全部通过；历史protocol-gates组合曾52中51通过，函数专属catalog直接创建Text的既有非法fixture本轮未修改或重跑 |
| Android | SDK、Demo及KuiklyPage应用Kotlin编译通过 |
| iOS | 包含SDK/Table Demo的ARM64、Simulator ARM64 `A2UIDemo` CocoaPods框架编译链接通过 |
| OHOS | SDK ARM64 shared library编译链接通过（JDK17、Gradle8、Kotlin2.0.21-KBA-010）；Demo离线KSP依赖缺失，未完成链接 |

### 未完成的环境与设备验收

- harness `protocol-gates.test.mjs` 的既有独立stream用例使用 `custom_functions_catalog_v1_0.json` 创建无 `@catalogId` 的Text；函数专属catalog不声明Text，失败符合现有严格契约。未放宽门禁或接受新Golden基线。
- OHOS Demo缺少缓存产物 `com.tencent.kuikly-open:core-ksp:2.30.0-2.0.21-ohos`；不得将SDK链接成功当作Demo或ArkTS应用成功。
- iOS Swift及OHOS ArkTS新增导航完成代码接线，未执行完整宿主应用构建或真机展示。三端嵌套手势、视觉、字体缩放、命中、长文本截断和负载性能仍需设备验收；不承诺万行表格能力。
