# Kuikly A2UI Catalog 样式规范

## 1. 范围与阶段

本规范对应维护源 `catalogs/kuikly_a2ui_catalog_v1_0.json` 中全部组件的可选 `styles` 字段，包括官方基础组件的 Kuikly 变体以及内置 `Chart`、`Table`。

本次只调整维护源 Catalog 并保存本规范，不修改客户端、服务端、样式解析与渲染实现、示例、现有测试或发布副本。工程实现与发布同步将在后续阶段调整；本规范不表示当前客户端已经完成迁移。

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

所有组件的 `styles` 均拒绝未知、已删除或不属于该组件样式类型的字段。单独引用开放的 `KuiklyCommonStyles` 不能用于严格验证完整样式对象；应验证对应组件的 `properties.styles`，或在直接引用处补充 `unevaluatedProperties: false`。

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

除明确删除、移出的属性外，保留公共属性原有的类型、数值范围、枚举、默认值、结构化格式与颜色 token 约束。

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

全部组件的 `styles` 仍为可选，不加入任何组件的 `required`。

## 8. 保持不变的生成与主题规则

本次精简不改变 Catalog 已有 `instructions`：

- AI 生成消息必须完全省略 `styles`，包括空对象；不得生成主题或颜色 token 配置。
- 固定 A2UI 样式使用设计 token，颜色 token 为 snake_case 名称，不允许字面量颜色；固定 `styles.backgroundColor` 使用 `bg_primary`。
- 主题配置仅属于客户端，不把颜色或主题字段转移到组件非样式属性。
- Schema 允许省略 `styles`，也允许空样式对象；这不取消 AI 生成指令对空对象的禁止。生成规则与 Schema 类型校验是两个不同层面的约束。

## 9. 验收与后续工程迁移

本次 Catalog 已使用工作区现有 AJV Draft 2020-12 校验器验证：

- 通过官方 Catalog Definition Schema 校验。
- 全部 20 个组件的样式引用符合第 7 节映射。
- 424 项正反例检查覆盖公共属性继承、空对象、未知字段、尺寸范围、颜色 token、两种 `border` 格式、已删除字段、padding 归属和文本属性隔离，以及两类扩展定义的直接引用与闭合行为。

后续工程调整需对齐三类样式的解析、渲染与校验，处理旧字段迁移及示例回归，并确认消费者能正确处理 `$ref`、`allOf`、`unevaluatedProperties`，不能只读取专有定义的 `properties` 就认为获得了完整属性集。

发布副本 `ka2ui-harness/contracts/catalogs/kuikly_a2ui_catalog_v1_0.json` 本次不修改；后续应从维护源统一同步，不独立编辑。同一 Catalog ID 下删除字段属于契约收紧，发布前需要确认客户端与服务端版本兼容，不能把本次规范阶段变更直接当作全工程已完成迁移。
