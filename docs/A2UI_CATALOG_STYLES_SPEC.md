# Kuikly A2UI Catalog 样式规范

## 1. 范围与阶段

本规范对应维护源 `catalogs/kuikly_a2ui_catalog_v1_0.json` 中全部组件的可选 `styles` 字段，包括官方基础组件的 Kuikly 变体以及内置 `Chart`、`Table`。

本轮将维护源 Catalog 的 Common 26、Text 39、Container 31 契约落实到客户端样式处理、离线校验、固定示例与相关回归测试，并对齐同源 Catalog 发布副本。DSL/native 先按组件过滤公开样式：未知、已删除或不适用字段不求值、不订阅且忽略；Compose 默认标准 registry Entry（含 opt-in Audio/Table/Chart）在候选事务中、表达式求值前拒绝这些键，避免非法 `@call` 副作用。自定义 catalog 与显式 override 保留宿主自行定义的合同和 validate，不强制套用标准键表。两种后端对非法标准样式的策略不同，不表示 DSL/native 仍支持旧字段。

本轮迁移不修改组件非样式契约，不把内部 Kuikly 布局参数、控件主题内边距或宿主样式当作公开 `styles`。代码与自动校验迁移不等于全部平台真机、视觉、性能或远程发布验收完成；测试结果仅以实际执行记录为准。

保持 Catalog 的 `$id`、`catalogId` 为 `kuikly_a2ui_catalog_v1_0.json`，`protocolVersion` 为 `1.0`，不改动组件非样式契约、函数契约以及其他叶子定义。

## 2. 官方格式依据

Catalog 使用 A2UI 1.0 的结构与 JSON Schema Draft 2020-12，不新增自定义 `extends`、`include` 等关键字：

- [官方 Catalog Definition Schema](https://a2ui.org/specification/v1_0/catalog_definition.json)：顶层支持 `$defs`，自定义叶子定义遵循 Draft 2020-12，且不得定义组件契约。
- [JSON Schema Draft 2020-12](https://json-schema.org/draft/2020-12/schema)：使用 `$ref`、`allOf` 组合定义，使用 `unevaluatedProperties` 在组合完成后闭合对象。
- 工作区验证依据：`ka2ui-harness/contracts/protocol/specification/v1_0/json/catalog_definition.json` 与同目录的 `common_types.json`。路径相对于工作区根目录。
- 官方快照来源见 `ka2ui-harness/contracts/protocol/source.json`：上游仓库 `https://github.com/a2ui-project/a2ui`，提交 `b4f91c26fcf62abc0720c21a65840220941d0a3f`。本次未修改官方快照。

Catalog 是组件与函数的能力契约，不是完整的 Agent → Renderer 消息 Schema；完整报文仍需遵循官方消息协议。

## 3. 三类样式与包括关系

| 样式类型 | 属性组成 | 有效属性数量 |
| --- | --- | --- |
| `KuiklyCommonStyles` | 公共属性 | 26 |
| `KuiklyTextStyles` | 全部公共属性 + 13 个文本专有属性 | 39 |
| `KuiklyContainerStyles` | 全部公共属性 + 5 个内边距属性 | 31 |

三类定义均位于 Catalog 的 `$defs` 中。`KuiklyTextStyles`、`KuiklyContainerStyles` 通过 `allOf` 中的 `$ref: "#/$defs/KuiklyCommonStyles"` 包括公共定义，其自身 `properties` 只声明专有属性，不重复公共属性定义。

这是 Schema 组合，不是报文嵌套。组件的 `styles` 仍然是一个扁平对象，公共属性与专有属性处于同一层，不增加 `common`、`text`、`container` 等子对象。

### 3.1 闭合规则

- `KuiklyCommonStyles` 作为复用基础，不在定义自身设置 `additionalProperties: false` 或 `unevaluatedProperties: false`，避免阻止组合类型新增合法专有属性。
- 直接使用 `KuiklyCommonStyles` 的组件，在 `properties.styles` 上并列声明 `$ref` 与 `unevaluatedProperties: false`，只允许公共属性。
- `KuiklyTextStyles`、`KuiklyContainerStyles` 在自身组合层声明 `unevaluatedProperties: false`，只允许公共属性与各自专有属性。
- 不得用专有属性所在层的 `additionalProperties: false` 替代上述组合闭合规则，否则继承的公共属性可能被错误拒绝。
- 嵌套结构（例如 `border`、`boxShadow`、`textShadow`）原有的 `additionalProperties: false` 保持不变。

本 Kuikly Catalog 定义的全部组件，其 `styles` 均在 Schema 校验中拒绝未知、已删除或不属于该组件样式类型的字段；这不规定宿主自定义 catalog 的样式字段。单独引用开放的 `KuiklyCommonStyles` 不能用于严格验证完整样式对象；应验证对应组件的 `properties.styles`，或在直接引用处补充 `unevaluatedProperties: false`。

## 4. KuiklyCommonStyles

### 4.1 保留的全部公共属性

| 分类 | 属性 |
| --- | --- |
| 尺寸 | `width`、`height`、`minWidth`、`minHeight`、`maxWidth`、`maxHeight` |
| 外边距 | `margin`、`marginTop`、`marginBottom`、`marginLeft`、`marginRight` |
| 背景 | `backgroundColor`、`backgroundLinearGradient` |
| 边框 | `borderRadius`、`border` |
| 显示与层级 | `opacity`、`visibility`、`overflow`、`zIndex` |
| 阴影与变换 | `boxShadow`、`transform` |
| 定位 | `positionType`、`top`、`left`、`bottom`、`right` |

除明确删除、移出的属性外，保留公共属性原有的类型、数值范围、枚举、默认值、结构化格式与颜色 token 约束。公开 `styles.width` / `height` 必须为数字，`"100%"` 仅是内部 modifier 能力，不属于 wire 合同；内部 Kuikly 布局参数、Button 的 `button_padding_horizontal` / `button_padding_vertical` 及 Card 主题默认 border/padding 保持，不扩大公开字段。

### 4.2 删除或移出的属性

| 属性 | 新规范 |
| --- | --- |
| `flex`、`flexGrow`、`flexShrink`、`flexBasis`、`alignSelf` | 从公共定义删除；三类样式均不支持，不迁移为其他样式字段 |
| `padding`、`paddingTop`、`paddingBottom`、`paddingLeft`、`paddingRight` | 从公共定义移出，仅由 `KuiklyContainerStyles` 声明 |
| `borderWidth`、`borderColor`、`borderStyle` | 删除独立字段，通过 `border` 表达宽度、颜色、线型 |

官方组件顶层的 `weight` 保持不变，不属于 `styles`；其仅适用于直接位于 `Row`、`Column` 内的组件。不能将全部被删除的 flex/对齐属性机械替换为 `weight`。

`id`、`action`、`@accessibility`、`touchEnable` 等协议层语义不引入样式定义。

### 4.3 border 统一表达

保留原有 `border` 的两种合法格式：

- 字符串：宽度、线型、颜色 token，以单个空格分隔，例如 `1 solid button_gray_border`。宽度为非负十进制数，单位为 dp/pt。
- 对象：`width`、`style`、`color` 三个字段均必填；`width` 为非负数，`style` 为 `solid`、`dotted` 或 `dashed`，`color` 为符合 `^[a-z][a-z0-9_]*$` 的颜色 token；禁止额外字段。

迁移时将原有 `borderWidth`、`borderStyle`、`borderColor` 对应到 `border.width`、`border.style`、`border.color`，或生成等价字符串。如果此前省略 `borderStyle` 并依赖其 `solid` 默认值，应在新 `border` 中显式补齐 `solid`。对象格式不放宽必填要求；历史配置只提供部分边框字段时，需要根据原有实际配置补齐宽度、线型和颜色 token，不能臆造缺失值。

`borderRadius` 保持独立，不并入 `border`。

## 5. KuiklyTextStyles

除包括精简后的全部公共属性外，完整保留以下 13 个文本专有属性及原有约束，不再进一步精简：

- 字体：`fontSize`、`color`、`fontWeight`、`fontStyle`、`fontFamily`。
- 对齐与装饰：`textAlign`、`textDecoration`。
- 行与字距：`lineHeight`、`lineSpacing`、`letterSpacing`、`numberOfLines`、`firstLineHeadIndent`。
- 文本阴影：`textShadow`。

`KuiklyTextStyles` 只用于 `Text`，不支持任何 `padding` 字段。

## 6. KuiklyContainerStyles

除包括精简后的全部公共属性外，只新增以下 5 个容器专有属性：

`padding`、`paddingTop`、`paddingBottom`、`paddingLeft`、`paddingRight`。

五个属性沿用原有 `type: "number"` 定义，本次不额外引入最小值、默认值或新的通用值与单边值覆盖规则。不得在容器样式中加入文本专有属性。

## 7. 全部组件的 styles 映射

| 样式类型 | 组件 |
| --- | --- |
| `KuiklyContainerStyles` | `Row`、`Column`、`Card`、`List`、`Tabs`、`Modal` |
| `KuiklyTextStyles` | `Text` |
| `KuiklyCommonStyles` | `Image`、`Icon`、`Video`、`AudioPlayer`、`Divider`、`Button`、`TextField`、`CheckBox`、`ChoicePicker`、`Slider`、`DateTimeInput`、`Chart`、`Table` |

按组件名称明确映射，不根据组件内部是否使用布局视图、是否显示文字自动扩大样式能力。例如 `Button`、`TextField`、`Table` 均使用公共样式，不直接支持 `padding` 或文本专有样式。

`TextField` 的 `width`、`height`、`minWidth`、`minHeight`、`maxWidth`、`maxHeight` 只约束可编辑输入框（包括其边框及主题内边距），不包括 `label` 和校验文案。有无标签或校验、单行或多行均使用同一规则。外边距、定位和顶层 `weight` 仍作用于整个字段；标签和校验文案参与字段外层的自然测量。

`Button` 的这六个尺寸样式只约束按钮本体（包括边框及主题内边距），有无校验均使用同一规则。校验文案显示时在按钮下方单独占位，隐藏时不占位；外边距、定位和顶层 `weight` 仍作用于整个组件。

`DateTimeInput` 的这六个尺寸样式只约束日期/时间输入区域，不包括 `label`。标签参与外层自然测量，外边距、定位和顶层 `weight` 仍作用于整个组件。

`Slider` 的这六个尺寸样式只约束可操作的滑块区域，不包括 `label`。外边距、定位和顶层 `weight` 仍作用于整个组件。

`AudioPlayer` 的这六个尺寸样式只约束播放器本体，不包括 `description`。说明参与外层自然测量，外边距、定位和顶层 `weight` 仍作用于整个组件。

`CheckBox` 的这六个尺寸样式约束整行，包括可选的 `label`；勾选框保持主题方形尺寸并在行内垂直居中。无标签时尺寸也约束行，不改变勾选框的大小。

`ChoicePicker` 的这六个尺寸样式约束每个选项行（`chips` 模式下为每个选项芯片），不约束整组选项、标签或搜索框。标签和搜索框仍按默认布局测量。

`Modal` 的这六个尺寸样式约束居中的弹窗盒子，不约束触发组件、全屏遮罩或弹窗内容组件自身。触发组件继续使用自己的样式。

全部组件的 `styles` 仍为可选，不加入任何组件的 `required`。

## 8. 保持不变的生成与主题规则

本次精简不改变 Catalog 已有 `instructions`：

- AI 生成消息必须完全省略 `styles`，包括空对象；不得生成主题或颜色 token 配置。
- 固定 A2UI 样式使用设计 token，颜色 token 为 snake_case 名称，不允许字面量颜色；固定 `styles.backgroundColor` 使用 `bg_primary`。
- 主题配置仅属于客户端，不把颜色或主题字段转移到组件非样式属性。
- Schema 允许省略 `styles`，也允许空样式对象；这不取消 AI 生成指令对空对象的禁止。生成规则与 Schema 类型校验是两个不同层面的约束。

## 9. 工程迁移与验收边界

### 9.1 本轮迁移规则

- 维护源与同源发布副本使用相同三类定义及组件映射；校验器须处理 `$ref`、`allOf`、`unevaluatedProperties`，不能只读取专有定义的 `properties` 就认为获得完整属性集。
- 固定 Surface 的 20 类卡片与原生卡片镜像删除旧 flex 字段。只有确认处于 `Row` / `Column` 直接子位置、原意为主轴剩余空间分配的增长因子才改为组件顶层 `weight`；收缩、basis 或单项对齐不作机械替换。
- `Button` 的显式 padding 移至其 `child` 引用的 `Row` 包装；保留原按钮 ID、事件及业务文本。需要 padding 的 `Text` 标签改用容器包装，背景、圆角、外边距随盒子迁移，原 Text ID 保留。
- Git 补丁交付 Android Test 的 `agenda.json` / `travel-plan.json` 两个跟踪源资源；当前工作区已有 iOS/OHOS Test 四个独立生成副本也逐文件精确迁移和验证，但它们被 `.gitignore` 忽略，不随 Git 补丁交付，未来平台构建沿用现有 Android 源资产同步。不新增文件或整目录覆盖，不覆盖平台已有的其它结构与数据，也不宣称本轮三个平台副本字节一致。边框宽度已明确时合并为完整 `border` 并补齐 `solid`；只有颜色、无法推断宽度的历史配置删除不完整边框，不臆造值。
- Compose fixture 改用新规范能表达的有限主轴 `weight` 分配、父 Row 端对齐、容器 stretch/padding，以及完整 border 对象/字符串；不继续展示已删除的 shrink/basis 或 `alignSelf` 基线配置。带 Kuikly 样式的 surface 使用 Kuikly Catalog 身份。

### 9.2 验证记录与未完成事项

Catalog 规范阶段已有工作区 AJV Draft 2020-12 验证记录：官方 Catalog Definition Schema、全部 20 组件映射及 424 项正反例，覆盖公共属性继承、闭合、未知/删除字段、尺寸、颜色 token、border、padding 与文本属性隔离。该历史记录不替代本轮变更后的实际校验。

示例迁移已通过只读解析检查：Surface 40 条 envelope（20 对 create/update）保持所有原始组件 ID、类型、文本及事件；Android 两个源资源与当前工作区已有 iOS/OHOS 四个生成副本均可解析，且无旧样式字段或错误 padding/文本属性归属。平台副本验证仅针对当前工作区，不表示四个被忽略的文件随补丁交付或跨平台字节同源。另使用工作区现有 AJV Draft 2020-12，按维护源每个组件的 `properties.styles` 及 `$defs` 验证上述卡片与资源，共 560 个样式对象通过。Compose fixture 和 Android 日程测试已更新到新契约；本轮已执行结果如下，不从代码修改推断通过。

### 9.3 本轮实际验证（2026-12-25）

| 范围 | 已执行结果与边界 |
| --- | --- |
| Compose 单元测试 | 最终 XML 核验 182 项全部通过，针对性复跑 `BUILD SUCCESSFUL` |
| Android 渲染模块单元测试 | 最终 XML 核验 15 项全部通过，针对性复跑 `BUILD SUCCESSFUL`；不等同于 Android 日程真机 UI 验收 |
| 共享核心 `a2ui` | 621 项中 619 通过、2 失败；新增回归无失败。两项失败为原 HEAD 已存在的 Golden 236 快照漂移与主按钮主题对比度约 2.79，未为使测试变绿修改主题或接受快照 |
| demo 单元测试 | 26 项全部通过 |
| Web 编译 | Web settings 下 `a2ui` 与 `render-web` 编译通过；不代表浏览器 UI 验收 |
| iOS 编译 | `a2ui`、`a2ui-compose`、`demo` 的 `compileKotlinIosSimulatorArm64` 均通过；仅编译验证，不是 UI 端到端测试 |
| 各端示例样式 | 全部可解析 demo 与宿主内嵌 JSON 去重后，1261 个组件样式对象通过维护源 Catalog 的 Draft 2020-12 校验；不代表视觉一致性验收 |
| 样式与服务端契约 | 3380 项共享字段矩阵、3712 项 harness 严格正反例通过；kuikly-chart 33/33、server model 68/68 和两包 typecheck 通过 |
| 契约全套 | 65/66 通过；唯一打包测试因清理被 IDE 安全删除守卫阻止，未绕过守卫，不宣称契约全套通过 |
| Catalog 同源副本 | 使用既有 `contracts/scripts/rpc-catalog.mjs --catalogs-only` 从维护源原字节同步，随后 `--check` 通过；20 组件名单与包版本不变 |

服务端模型 prompt 去除 `styles` 时同步移除 Common / Text / Container 三类定义，已断言所有本地引用闭合。以上只记录已执行范围，不宣称全部测试通过。

同一 Catalog ID 下删除字段属于契约收紧，发布前仍需确认客户端/服务端版本兼容、产物同步、平台布局与视觉。Android 日程历史三项真机结果属于迁移前证据；本轮新增 `weight:0` 用例只有上述单测验证，不据此宣称 Android/iOS/OHOS 真机、全平台视觉/性能或远程发布通过。
