# A2UI Table 内置组件方案

## 定位与首版范围

Table 是 SDK 自动安装的共享 Kotlin 扩展，加入现有 `kuikly_a2ui_catalog_v1_0.json`，官方 catalog 原样保留。实现独立放在 `extensions/table/`，复用 Core 2.30.0 的文本、布局和 Scroller，不增加第三方依赖，不使用三端各自的原生 Table。

首版支持文本/数值/布尔单元格、统一列宽、固定表头、横纵滚动、稳定行选择、选择绑定写回及标准 action。排序、分页、冻结列、合并单元格、可编辑单元格、富 A2UI cellTemplate、二维虚拟化不在首版。

## 属性

| 属性 | 默认/约束 | 说明 |
|---|---|---|
| component | Table | 固定组件名 |
| columns | 必填数组或 @path | 列的顺序即显示顺序 |
| rows | 必填对象数组或 @path | 原始行数据 |
| rowKey | id | 行直接字段名；交互需要唯一非空字符串 |
| selectedRowKeys | 空字符串数组或 @path | 受控选择；只有路径规格可回写 |
| options | 对象 | 表格内部配置 |
| styles | Kuikly 通用样式 | 外层宽高、边距、背景；默认高度320、宽度拉伸 |
| weight | 基础布局权重 | 不作为列宽 |
| action | 标准 A2UI action | 行点击触发一次 |

列定义：`key`、`title` 必填，`field` 默认同 key；`width` 默认120逻辑单位；`align` 为 start/center/end；`type` 为 text/number/boolean，默认text。field 仅取行的直接字段，不混用根数据路径或点号语法。重复列 key 不重复安装。

options：showHeader=true、fixedHeader=true、rowHeight=44、headerHeight=44、cellPadding=8、bordered=true、striped=false、selectionMode=none/single/multiple（默认none）、emptyText=暂无数据、emptyCellText=—；支持 headerBackgroundColor、stripeColor、selectedRowColor 三个 #RRGGBB/#AARRGGBB 颜色。列宽范围24..2000，行高/表头高24..200，padding范围0..32；垂直 padding 会进一步限制以保留文本空间。single 模式仅高亮首个有效选中 key。

缺失/null/复杂对象/数组显示 emptyCellText；0、false 不当作空值。文本单行截断，不根据最长文本扫描列宽。不存在 formatter 脚本或递归嵌套表达式求值；支持整个 columns/rows/selectedRowKeys 的顶层绑定。

## 布局与数据

一个横向 Scroller 包含共享宽度的表头和有界纵向 Scroller。fixedHeader=true 时表头放在纵向表体之外，false 时随表体滚动。表头及每行复用同一列宽模型；不为每行建立横向滚动源，不复用会自动覆盖 viewport 高度的 A2UIScrollerView。

外层 Table 保持稳定。同 key 序列的数据更新复用行节点，仅更新文本和选中背景；行顺序/列/结构配置变化可重建内部行或布局。不修改原始 rows。普通数据更新尽量保留滚动位置；配置重建的滚动恢复按实际 Core API 验证。清空保留表头/布局并展示空提示。完整投影提供默认值，局部宽高更新不能误清数据。

首版全量创建当前输入行的 Kotlin/文本节点，复杂度 O(行×列)，适用于小中型表格，不宣称万行或二维虚拟化；业务应分页下发。三端嵌套手势、实际命中和设备表现仍需验收。

## 交互与绑定

新增可选的内部共享扩展交互接口，不改变 Chart 的旧点击接口，不新增公开 Applier 方法或构造器。扩展描述声明可写属性与事件命名空间。投影登记真实行选择绑定路径（相对路径合并模板 scope），不能从解析后的数组反推路径；无 action 时也允许选中写回。

行点击验证稳定 rowKey，再更新本地选择，写回 selectedRowKeys 绑定，然后通过原 action 求值/权限/可信激活链分派。事件详情放在 `context.table`，含 rowKey 和 selectedRowKeys，不覆盖 surfaceId、sourceComponentId、timestamp 或其他顶层字段；静态 action context.table 以本次详情为准。functionCall 保持原顶层调用结构和权限控制，读取写后模型，不添加 event envelope 或重复调用。

无效/重复 rowKey 的行可以展示，但不参与稳定行交互，不以 index 代替业务身份。外部选择更新不主动发 action，删除行会消除其本地高亮。移除、reset、tag复用必须清除旧绑定和回调。模板中的选择路径按其实际 item scope 写回，不写入根同名字段。

## 使用示例

```json
{
  "id": "orders",
  "component": "Table",
  "columns": [
    { "key": "name", "title": "名称", "width": 160 },
    { "key": "amount", "title": "数量", "type": "number", "align": "end", "width": 100 },
    { "key": "active", "title": "启用", "type": "boolean", "width": 100 }
  ],
  "rows": { "@path": "/orders" },
  "rowKey": "id",
  "selectedRowKeys": { "@path": "/selection" },
  "options": { "striped": true, "selectionMode": "multiple" },
  "styles": { "height": 320 },
  "action": { "event": { "name": "rowSelected" } }
}
```

surface 使用 Kuikly catalog 时无需业务注册；官方 catalog 下需组件 @catalogId 指定 Kuikly catalog。

## 验收与后续

契约单写源放在 harness 的 `contracts/catalogs/kuikly-table-definition.json`，物化到已有 catalog；不是新 catalog 身份。覆盖官方隔离、完整对象绑定、嵌套更新、清空、列宽/表头/滚动、单多选、无 action 写回、scope、写后 context、函数权限、恰好一次分派、reset和移除。继续通过原 Golden 与公共 JVM 签名测试，不接受新基线消除回归。

### 2026-12-07 实施结果

- 已实现 `extensions/table/` 的数据转换、默认布局、固定/随体表头、单一横向滚动源、有界纵向表体、尺寸更新、稳定行复用与空态。配置重建通过 Pager 布局结束回调恢复并限幅滚动位置；真实 Core 回归验证 native contentOffset 调用。
- 已自动安装 Table。扩展描述声明 `writableProperties` 和 `interactionNamespace`；属性规划/提交保存原始路径和 scope，Bridge 直接绑定内部可选交互接口，不新增公开 Applier API，也不把回调或 schema 放进协议 JSON。选择回写依赖刷新后求值标准 action，重入 reset/旧视图和旧行代次均被阻止。
- 嵌套数据回写按路径复制 Map/List，避免 JVM 不可变列表被误判为 MutableList 以及修改输入数据；相关模板选择、原有数据路径及 Golden 回归通过。
- 新增共享 `A2UITableDemo` 页面及 Android/iOS/OHOS KuiklyPage 列表入口。演示24行、横纵滚动、数据更新、清空、单多选与写后 action。未修改 SDK 或 Chart 发行版本。

### 已执行验证

| 验证 | 结果 |
|---|---|
| SDK Android 全量单测（禁用构建缓存） | 235通过，0失败/跳过；包含原 Golden、公共 JVM API、Chart及Table回归 |
| 真实 Core Table | 固定/随体表头、列宽对齐、有界高度、行复用、滚动恢复、单多选、无 action 回写、写后 context、重复 key/旧节点/卸载保护通过 |
| Chart/Table leaf 严格契约 | 12通过；其中4组Table正反例 |
| 离线严格 schema | 61正反例通过，包含Table、官方隔离及既有Icon用例 |
| catalog物化 | 7测试通过；Table leaf/defs与单写源一致、只登记一次、Icon保持不变 |
| 契约包装与架构组合回归 | 独立运行契约/生成包装/架构46测试全部通过；包含protocol-gates的组合52中51通过，1个既有独立stream测试使用函数专属catalog直接创建Text导致失败 |
| Android | SDK、Demo及KuiklyPage应用Kotlin编译通过 |
| iOS | 包含SDK/Table Demo的ARM64、Simulator ARM64 `A2UIDemo` CocoaPods框架编译链接通过 |
| OHOS | SDK ARM64 shared library编译链接通过（JDK17、Gradle8、Kotlin2.0.21-KBA-010）；Demo离线KSP依赖缺失，未完成链接 |

### 未完成的环境与设备验收

- harness `protocol-gates.test.mjs` 的既有独立stream用例使用 `custom_functions_catalog_v1_0.json` 创建无 `@catalogId` 的Text；函数专属catalog不声明Text，失败符合现有严格契约。未放宽门禁或接受新Golden基线。
- OHOS Demo缺少缓存产物 `com.tencent.kuikly-open:core-ksp:2.30.0-2.0.21-ohos`；不得将SDK链接成功当作Demo或ArkTS应用成功。
- iOS Swift及OHOS ArkTS新增导航完成代码接线，未执行完整宿主应用构建或真机展示。三端嵌套手势、视觉、字体缩放、命中、长文本截断和负载性能仍需设备验收；不承诺万行表格能力。
