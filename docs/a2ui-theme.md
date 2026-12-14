# A2UI 主题、设计 token 与日夜模式

## 1. 方案与配置约定

采用“全局完整默认主题 + surface 稀疏增量主题 + 全局日夜模式 + 渲染时颜色 token 解析”。`theme/tokens.json` 与 SDK 的 `A2UIThemeDefaults.JSON` 一致，包含 52 个颜色、16 个排版角色和 105 个 shape 字段。主题字段仅用于客户端配置，不由服务端 A2UI JSON 定义；固定卡片只允许在组件 `styles` 内引用 token，AI 生成卡片不使用、不生成 `styles`（包括空对象）。本轮取消二级背景和四级容器色，图表使用前十项独立颜色和第十一项起的统一 `others`。其余主题字段仍待后续逐条确认，不因本轮自动删改。已移除小标签专属配置；后续若新增独立 Label 组件，再定义其主题配置。

- `colors.<token>.light/dark` 保存实际颜色，限定 `#RRGGBB` 或 `#AARRGGBB`；八位格式为 ARGB。
- `typography.<role>` 保存字号、绝对行高、数字字重、颜色 token、字体和字间距。
- `shape` 保存尺寸、内外边距、圆角、线宽、透明度等，以及 `tabs_style`。全部 shape 字段按单词边界使用 snake_case，例如 `check_box_size`、`card_shadow_offset_x`；原生渲染属性仍使用驼峰命名。
- 所有尺寸使用 Kuikly 逻辑单位；行高是绝对值，不是倍数。字重为 100～900，步长 100。透明度为 0～1；0 是有效覆盖值。
- 颜色名称使用开放的 snake_case 标识符，匹配 `^[a-z][a-z0-9_]*$`，不能使用固定枚举，因为 surface 可新增自有 token。
- 默认主题全量替换，必须提供全部 SDK 内置叶子字段；使用 `theme/tokens.json` 作为完整配置起点。
- surface 主题逐叶子增量更新；多次调用累计已设置字段，未传字段不变。`null` 删除相应覆盖及其子字段，恢复继承。`clearTheme()` 清除全部 surface 覆盖。
- 已有颜色 token 可以仅覆盖一个模式；新增自有颜色 token 必须在有效配置中同时拥有 `light`、`dark`。
- surface 可以新增自有字段，自定义组件通过 resolver 的 `value(path)` 读取；未知字段不会自动映射成原生属性。
- 配置先解析和完整校验，再提交；错误配置不会部分保存。源颜色错误包含组件和属性路径诊断，不静默降为透明色。

### 日夜示例的重要说明

为保留原始设计示例，本文件中 `light`、`dark` 暂时相同，新增颜色也没有未经确认的夜间设计值。因此模式切换链路可以运行，但仅切换模式不会自动把白色改成黑色。客户端应在完整默认主题或 surface 增量中填写真实夜间色值；SDK 不做反色、调亮或颜色猜测。

## 2. 接口与生命周期

| 作用域 | 接口 | 语义 |
|---|---|---|
| 共享 Kotlin 核心 | `A2UITheme.setDefaultTheme(designTokensJson)` | 设置完整全局默认主题，仅一个 JSON 字符串参数 |
| 共享 Kotlin 核心 | `A2UITheme.setColorMode(mode)` | 全局切换 `light` 或 `dark` |
| 协议 adapter | `setTheme(designTokensJson)` / `clearTheme()` / `refreshTheme()` | 返回已有节点的属性更新，便于宿主提交 |
| Native surface | `surfaceView.setTheme(designTokensJson)` / `clearTheme()` | 指定当前 surface 的增量主题 |
| Android / iOS / HarmonyOS | 各渲染 SDK 的 `A2UITheme.setDefaultTheme` / `setColorMode` | 三端统一全局入口，不要求已有 surface |
| Kuikly 内嵌 surface | `A2UISurfaceDSLView.setTheme` / `clearTheme`，初始化 `designTokensJson` | 与 Native 入口使用同一解析和继承规则 |
| Native 初始化 | `configJson.designTokensJson` | 值为同一份配置的 JSON 字符串，不拆主题和设计颜色参数 |

直接调用共享核心 setter 时应位于 Kuikly Context Thread；Native 入口负责调度。全局变化通知每个活动 DSL bridge，调度到对应宿主上下文执行更新、布局和 UI flush。bridge 销毁时移除监听并取消待执行刷新。首次创建之前的 surface 配置暂存为稀疏增量，初始化完成后移交 adapter，不保存一份合并默认配置。

HarmonyOS 的全局 API 在 ArkTS 全局 store 中只暂存一份默认 JSON 和模式，通过 `A2UIBridgeModule` 的标准保活回调送到共享核心，不依赖额外 NAPI 导出。没有 surface 时可先设置；Native／业务 Pager 内嵌 surface 初始化后立即订阅当前值，页面和 surface 销毁时退订并释放 callback。完整配置校验在回调到达 Context Thread 后执行，错误通过 `onError` 异步报告；核心不提交非法配置。

删除协议 surface 会清除该 surface 的增量；宿主主动 reset stream 时若保持主题，只传递稀疏覆盖快照，不能复制完整默认主题。此客户端配置能力不恢复 strict v1.0 的 `createSurface.theme` 协议字段。

### 存储与优先级

| 对象 | 保存内容 |
|---|---|
| 全局 | 完整默认主题、模式和配置版本；SDK 自带完整默认值 |
| 每个 surface | 仅显式传入的覆盖叶子和本地版本；不合并、不缓存一份完整默认主题 |
| 原始组件定义 | 保留颜色 token 和绑定表达式，不能永久替换为首次解析的 ARGB |
| 渲染节点 | 最终绘制属性及共享 resolver 引用；引用不透传到 Native 属性序列化 |

读取路径为 **A2UI JSON 显式样式 → surface 主题 → 全局默认**。颜色按当前模式读取 `colors.<token>.<mode>`，surface 只覆盖 dark 时，light 继续继承默认。默认更新后，未覆盖字段立即使用新值。

刷新只更新视觉属性，提交物化节点快照，不重新注册动作、初始化数据、销毁重建组件或重放协议。普通节点、模板实例、表单 label / error、选项、Tab 标题、打开的 Modal 等均纳入更新；保留输入、选中、Tab、禁用及弹窗状态。重复设置相同配置不重复刷新。

## 3. Catalog 与 A2UI JSON

项目尚未正式发布，直接更新现有 Kuikly Catalog，不更换 catalogId；官方协议快照和原 18 个基础组件属性保持不变，只有固定卡片增加的 `styles` 例外。

- 主题只通过客户端默认／surface 接口设置，A2UI JSON 不携带主题定义、排版角色、shape 字段或图表调色板。
- 固定卡片只在 `styles` 中使用颜色 token；所有 `styles.backgroundColor` 统一为 `basic_bg_primary`。颜色、边框、阴影和渐变 stop 的 token 均在该 styles 对象内部。
- AI 生成的创建、更新、替换和修复结果不得包含 `styles`，包括空对象；通过生成验收层拒绝，不影响固定卡片恢复。仅修改 Prompt 不足以保证此规则。
- Chart 的切片、系列、点、雷达系列不得有 `color`；Table options 不再提供 `headerBackgroundColor`／`stripeColor`，自定义组件不再提供 `textColor`。绑定目标按相同视觉字段约束检查，不扫描普通文本或无关业务数据。
- 图表前 10 项按顺序使用 `chart_series_1`～`chart_series_10`；第 11 项及以后全部使用 `chart_series_others`，不循环。pie／doughnut 按切片，line／area／bar／scatter／radar 按系列；点继承系列颜色。
- 固定 styles 内颜色按绑定求值 → token 查找 → 当前模式颜色 → 平台转换／结构序列化处理。渐变和阴影只使用结构对象；边框可以使用 `1 solid card_border` 简写。
- `basic_bg_primary` 是所有组件的通用默认背景，组件已有独立状态背景可以覆盖；宿主 root、按钮内辅助绘制层及技术清除操作保持透明，避免反复叠绘。内部 renderer 的最终颜色不属于服务端 A2UI 属性。
- 对未知 token 或不允许的源视觉字段输出诊断，不静默删除后继续提交。

## 4. 全部颜色 token 中文说明

下表中的“直接对齐”表示存在明确客户端消费点；“业务扩展”表示当前没有统一默认角色，可供客户端自定义组件或固定 styles 使用，不属于 AI 输出字段。补充色的数值属于实现起点，仍需由设计确认。本轮删除的二级背景与四级容器色不再列入配置；其余角色待后续确认。

### 4.1 基础颜色 token

| Token | 中文解释 | 对齐与消费说明 |
|---|---|---|
| `basic_bg_primary` | 所有组件的通用默认背景 | 只由客户端设置，固定 demo 的 styles.backgroundColor 使用此名；宿主 root 保持透明 |
| `basic_text_primary` | 主要文字色 | 正文、标题、输入值、表单 label 等 |
| `basic_text_secondary` | 次要文字色 | 辅助文字、图标、图表图例等 |
| `basic_text_tertiary` | 第三级弱化文字色 | 输入 placeholder 等 |
| `basic_text_link` | 链接文字色 | Markdown 链接 |
| `basic_function_green` | 成功／正向状态色 | 业务状态，当前无统一成功组件 |
| `basic_function_orange` | 警告／提醒状态色 | 业务状态，当前无统一警告组件 |
| `basic_function_blue` | 信息／提示状态色 | 业务状态，当前无统一信息组件 |
| `basic_function_red` | 错误／危险状态色 | 校验提示和错误边框 |
| `basic_divider_default` | 默认分割线色 | Divider、图表网格 |
| `basic_divider_soft` | 柔和／次级分割线色 | 图表坐标轴、业务次级分隔 |
| `button_primary` | 主按钮背景色 | primary Button |
| `button_primary_title` | 主按钮标题色 | 主按钮文字、复选框勾选标记 |
| `button_gray` | 灰色／次级按钮背景 | default Button，仅代表背景 |
| `card_border` | 卡片边框色 | Card outline |
| `brand_primary` | 品牌主色／通用选中强调色 | Slider 进度、CheckBox 选中色；不替代主按钮专属色 |
| `tabs_track` | 胶囊 Tabs 轨道背景 | `segmented` 样式；下划线样式不用轨道 |
| `checkbox_off` | 未选中复选框色 | CheckBox 未选中边框 |

### 4.2 补充颜色 token

| Token | 中文解释 | 消费位置 |
|---|---|---|
| `basic_transparent` | 完全透明色 | 无背景、清除边框／阴影等 |
| `button_gray_title` | 次级按钮标题色 | default Button 内部标题 |
| `button_gray_border` | 次级按钮边框色 | default Button outline |
| `button_borderless_title` | 无边框按钮标题色 | borderless Button |
| `input_bg` | 输入框背景色 | TextField、DateTimeInput、选项搜索 |
| `input_border` | 默认输入边框色 | 输入框及选项搜索 |
| `input_border_focus` | 输入聚焦边框色 | 预留聚焦态角色，宿主需提供完整聚焦事件消费 |
| `choice_selected_bg` | 选中选项背景／强调色 | ChoicePicker 选中 chip / 标记 |
| `choice_selected_title` | 选中选项文字色 | ChoicePicker 选中 chip 标题 |
| `choice_unselected_bg` | 未选中选项背景色 | ChoicePicker 未选中 chip |
| `choice_unselected_title` | 未选中选项文字色 | ChoicePicker 普通标题 |
| `choice_unselected_border` | 未选中选项边框色 | ChoicePicker outline / 标记 |
| `tabs_selected_bg` | 选中 Tab 胶囊背景色 | segmented Tabs |
| `tabs_selected_title` | 选中 Tab 标题色 | Tabs 两种样式 |
| `tabs_unselected_title` | 未选中 Tab 标题色 | Tabs 两种样式 |
| `card_shadow` | 卡片阴影基础颜色 | 与卡片当前模式阴影透明度共同计算 |
| `modal_scrim` | 弹窗遮罩颜色及透明度 | Modal overlay |
| `markdown_code_text` | Markdown 代码文字色 | code 样式 |
| `slider_track` | Slider 未完成轨道色 | Slider track |
| `slider_thumb` | Slider 滑块色 | Slider thumb |
| `table_header_bg` | 表格表头背景色 | Table 默认 options |
| `table_stripe_bg` | 表格交替条纹背景色 | Table striped rows |
| `table_border` | 表格边框色 | Table outline / cell border |
| `chart_series_1` | 图表第 1 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_2` | 图表第 2 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_3` | 图表第 3 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_4` | 图表第 4 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_5` | 图表第 5 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_6` | 图表第 6 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_7` | 图表第 7 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_8` | 图表第 8 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_9` | 图表第 9 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_10` | 图表第 10 项颜色 | 最后一个独立颜色，第 11 项起使用 others |
| `chart_series_others` | 图表第 11 项及后续项颜色 | 全部共享此颜色，不循环；源图表数据不引用 |

前六项保持原调色板的顺序；第七至十项与 others 的工程默认值复用已有设计色，客户端可统一替换，不能视为已确认的新配色设计。

## 5. 全部 typography token 中文说明

排版角色名和内部字段统一使用小写下划线命名，与颜色 token 一致；旧驼峰配置不再接受。Resolver 将 `size`、`line_height`、`weight`、`font_family`、`letter_spacing` 分别映射为原生渲染属性 `fontSize`、`lineHeight`、`fontWeight`、`fontFamily`、`letterSpacing`。原生属性命名不变，`shape` 字段统一使用 snake_case。

### 字段说明

| 字段 | 中文解释 | 约束 |
|---|---|---|
| `size` | 字号 | 正的逻辑尺寸 |
| `line_height` | 绝对行高 | 正的逻辑尺寸，不是字号倍数 |
| `weight` | 字重 | 100～900，步长 100，400 为常规字重 |
| `color` | 文字颜色 token | 裸颜色 token，按全局模式解析 |
| `font_family` | 字体族 | 空字符串表示系统默认；实际字体需客户端提供 |
| `letter_spacing` | 字间距 | 逻辑尺寸；平台字体实现存在差异 |

### 样式角色

| Token | 中文解释 | 默认字号 / 行高 / 字重 | 默认颜色 token |
|---|---|---|---|
| `body` | 正文 | 11 / 17.05 / 400 | `basic_text_primary` |
| `h1` | 一级标题 | 45 / 45 / 400 | `basic_text_primary` |
| `h2` | 二级标题 | 25 / 25 / 400 | `basic_text_primary` |
| `h3` | 三级标题 | 19 / 19 / 400 | `basic_text_primary` |
| `h4` | 四级标题 | 13 / 20.15 / 400 | `basic_text_primary` |
| `h5` | 五级标题 | 10 / 15.5 / 400 | `basic_text_primary` |
| `caption` | 说明／注释 | 9 / 13.95 / 400 | `basic_text_primary` |
| `h6` | 六级 Markdown 标题（补） | 9 / 13.95 / 400 | `basic_text_primary` |
| `field_label` | 表单持久标签（补） | 11 / 17.05 / 400 | `basic_text_primary` |
| `field_hint` | 表单校验提示（补） | 9 / 13.95 / 400 | `basic_function_red` |
| `input` | 输入值样式（补） | 11 / 17.05 / 400 | `basic_text_primary` |
| `code` | Markdown 代码样式（补） | 11 / 17.05 / 400 | `markdown_code_text` |
| `table_header` | 表格表头文字（补） | 11 / 17.05 / 600 | `basic_text_primary` |
| `table_cell` | 表格单元格文字（补） | 11 / 17.05 / 400 | `basic_text_primary` |
| `chart_title` | 图表标题（补） | 13 / 20.15 / 600 | `basic_text_primary` |
| `chart_legend` | 图表图例（补） | 9 / 13.95 / 400 | `basic_text_secondary` |

除 `code.font_family=monospace` 外默认字体为空，所有角色默认字间距为 0。按钮、chip 和 Tab 使用 `shape` 中的独立标题字段，不额外引入一套同名排版别名。原协议的 18 个组件保留官方属性约束，仅增加 `styles`；Text 不增加标签变体。

## 6. 全部 shape token 中文说明

### 6.1 原始 Card / Button 字段

| Token | 中文解释 | 默认值 |
|---|---|---:|
| `card_corner_radius` | 卡片圆角半径 | 18 |
| `card_padding` | 卡片内边距 | 0 |
| `card_content_spacing` | 卡片内容项间距 | 0 |
| `card_border_width` | 卡片边框宽度 | 1 |
| `card_shadow_opacity_light` | 日间卡片阴影透明度 | 0 |
| `card_shadow_opacity_dark` | 夜间卡片阴影透明度 | 0 |
| `button_corner_radius` | 按钮圆角半径 | 8 |
| `button_padding_vertical` | 按钮上下内边距 | 8 |
| `button_padding_horizontal` | 按钮左右内边距 | 13 |
| `button_title_size` | 按钮标题字号 | 11 |
| `button_title_line_height` | 按钮标题绝对行高 | 17.05 |
| `button_title_weight` | 按钮标题字重 | 400 |

### 6.2 原始 Choice chip 字段

| Token | 中文解释 | 默认值 |
|---|---|---:|
| `choice_chip_corner_radius` | 选项胶囊圆角半径 | 6 |
| `choice_chip_padding_vertical` | 选项胶囊上下内边距 | 5 |
| `choice_chip_padding_horizontal` | 选项胶囊左右内边距 | 10 |
| `choice_chip_title_size` | 选项胶囊标题字号 | 10 |
| `choice_chip_title_line_height` | 选项胶囊标题绝对行高 | 15.5 |
| `choice_chip_title_weight` | 选项胶囊标题字重 | 400 |
| `choice_chip_gap` | 相邻 chip 水平／换行间距 | 6 |

### 6.3 原始 Tabs / CheckBox / TextField / Divider 字段

| Token | 中文解释 | 默认值 |
|---|---|---:|
| `tabs_height` | Tab 标题轨道高度，不包括内容区域 | 29.5 |
| `tabs_track_padding` | 胶囊 Tabs 轨道内边距 | 3 |
| `tabs_track_corner_radius` | 胶囊 Tabs 轨道圆角 | 7 |
| `tabs_pill_corner_radius` | 选中胶囊圆角 | 5 |
| `tabs_title_size` | Tab 标题字号 | 10 |
| `tabs_title_weight` | Tab 标题字重 | 400 |
| `check_box_size` | 复选框外部宽高 | 14 |
| `text_field_corner_radius` | 单行输入圆角 | 8 |
| `text_field_min_height` | 单行输入最小高度 | 35 |
| `text_field_padding_vertical` | 单行输入上下内边距 | 8 |
| `text_field_padding_horizontal` | 单行输入左右内边距 | 11 |
| `text_field_border_width` | 输入边框宽度 | 1 |
| `text_field_long_corner_radius` | 多行输入圆角 | 0 |
| `text_field_long_height` | 多行输入固定高度 | 116 |
| `text_field_long_padding` | 多行输入内边距 | 0 |
| `text_field_accessory_size` | 输入附属图标尺寸 | 14 |
| `divider_thickness` | 分割线厚度，横线高度／竖线宽度 | 1 |

### 6.4 补充通用间距、状态和描边

| Token | 中文解释 | 默认值 |
|---|---|---:|
| `leaf_margin` | 普通叶子外边距，Card／Button 内部避免重复叠加 | 8 |
| `row_gap` | Row 主轴子项间距 | 0 |
| `column_gap` | Column 主轴子项间距 | 0 |
| `row_padding` | Row 默认内边距 | 0 |
| `column_padding` | Column 默认内边距 | 0 |
| `list_padding` | List 默认内边距 | 0 |
| `list_item_gap` | List 子项间距 | 0 |
| `divider_margin` | 分割线两侧间距 | 8 |
| `field_label_gap` | 表单 label 与控件间距 | 4 |
| `field_hint_gap` | 错误提示与控件间距 | 4 |
| `button_border_width` | 次级按钮边框宽度 | 1 |
| `button_disabled_opacity` | 禁用按钮整体透明度，保留显式透明度乘数 | 0.4 |
| `card_shadow_offset_x` | 卡片阴影水平偏移 | 0 |
| `card_shadow_offset_y` | 卡片阴影垂直偏移 | 1 |
| `card_shadow_radius` | 卡片阴影模糊半径 | 2 |
| `check_box_corner_radius` | 复选框圆角半径 | 3 |
| `check_box_border_width` | 复选框未选中边框宽度 | 1 |
| `check_box_label_gap` | 复选框与标签间距 | 8 |
| `text_field_long_min_height` | 多行输入最小高度约束 | 35 |
| `text_field_accessory_spacing` | 日期／输入图标与文字间距 | 8 |
| `divider_vertical_fallback_height` | 竖分割线首次布局回退高度，随后跟随父布局 | 35 |

### 6.5 补充 Tabs 样式

| Token | 中文解释 | 默认值 |
|---|---|---|
| `tabs_style` | Tabs 外观：`segmented` 胶囊或 `underline` 下划线 | `segmented` |
| `tabs_title_line_height` | Tab 标题绝对行高 | 15.5 |
| `tabs_header_padding_horizontal` | 下划线 Tab 标题左右内边距 | 16 |
| `tabs_header_padding_top` | 下划线 Tab 标题顶部内边距 | 10 |
| `tabs_header_padding_bottom` | 下划线 Tab 标题底部内边距 | 0 |
| `tabs_indicator_spacing` | 下划线与标题间距 | 6 |
| `tabs_indicator_height` | 下划线指示器厚度 | 2 |

`tabs_track_*`、`tabs_pill_corner_radius` 仅在 `segmented` 生效；`tabs_header_padding_*`、`tabs_indicator_*` 仅在 `underline` 生效。两种结构保持一致以支持原地切换，保留当前选中 Tab。

### 6.6 补充 Icon / Image / Slider / Media

| Token | 中文解释 | 默认值 |
|---|---|---:|
| `icon_size` | 图标外部尺寸 | 24 |
| `icon_glyph_size` | 字符图标字号 | 20 |
| `image_avatar_size` | 头像宽高 | 40 |
| `image_avatar_corner_radius` | 头像圆角 | 20 |
| `image_corner_radius` | 其他图片默认圆角 | 0 |
| `image_row_size` | Row 中普通 feature 图片宽高 | 100 |
| `image_large_row_size` | Row 中 largeFeature 图片宽高 | 150 |
| `image_small_max_width` | smallFeature 自动尺寸最大宽度 | 100 |
| `image_small_max_height` | smallFeature 自动尺寸最大高度 | 100 |
| `image_medium_max_width` | mediumFeature 自动尺寸最大宽度 | 300 |
| `image_medium_max_height` | mediumFeature 自动尺寸最大高度 | 200 |
| `image_large_max_height` | largeFeature 自动尺寸最大高度 | 400 |
| `image_header_max_height` | header 图片最大高度 | 200 |
| `slider_height` | Slider 容器高度 | 40 |
| `slider_track_thickness` | Slider 轨道厚度 | 5 |
| `slider_thumb_size` | Slider 滑块尺寸 | 10 |
| `audio_height` | 音频播放器容器高度 | 64 |
| `video_height` | 视频播放器容器高度 | 200 |

图片首次加载的 `1×1` 解码种子尺寸是技术参数，不是视觉 token。主题不能让首帧更新把已加载图片重置为这个种子尺寸。Slider 的范围、步进、数值属于数据语义，不作为主题覆盖。

### 6.7 补充 Modal / Table / Chart

| Token | 中文解释 | 默认值 |
|---|---|---:|
| `modal_outer_padding` | 弹窗遮罩内的左右安全边距 | 24 |
| `modal_radius` | 弹窗内容圆角 | 12 |
| `modal_padding` | 弹窗内容内边距 | 16 |
| `modal_header_padding` | 弹窗内容顶部内边距 | 8 |
| `modal_min_height` | 弹窗最小内容高度 | 80 |
| `modal_close_size` | 弹窗关闭字符字号 | 24 |
| `modal_close_padding_left` | 关闭按钮左内边距 | 12 |
| `modal_close_padding` | 关闭按钮其余内边距 | 8 |
| `table_row_height` | 表格默认数据行高度 | 44 |
| `table_header_height` | 表格默认表头高度 | 44 |
| `table_cell_padding` | 表格单元格内边距 | 8 |
| `table_min_column_width` | 表格默认最小列宽 | 80 |
| `table_max_height` | 表格默认视口最大高度 | 320 |
| `table_border_width` | 表格边框宽度 | 0.5 |
| `chart_height` | 图表默认容器高度 | 240 |
| `chart_font_size` | 图表轴／数据标签字号 | 12 |
| `chart_line_width` | 图表线条宽度 | 2 |
| `chart_ring_width` | 环形图环宽 | 40 |
| `chart_point_radius` | 折线／面积图数据点半径 | 3 |
| `chart_scatter_point_radius` | 散点图数据点半径 | 4 |
| `chart_title_gap` | 图表标题与图表间距 | 8 |
| `chart_padding` | 图表标题区域左右内边距 | 12 |
| `chart_legend_padding` | 图表图例区域内边距 | 8 |

表格 options 和图表 options 的显式配置优先。列宽、数据、系列选择和滚动位置不能因单纯换色而重置；主题字体／间距变化需要重新布局时，应保持既有节点和交互状态。

## 7. 对齐结论、已补项与平台边界

### 可直接对齐

Card 的圆角／内边距／边框／阴影透明度，Button 标题和内边距，Text 的 body / h1～h5 / caption，Choice chip，TextField 长短输入，Divider，CheckBox 外尺寸均有明确语义落点。原始示例数值取代旧官方固定推荐值，不保留一套字号 16 / Card padding 16 等默认与主题叠加。

### 需要结构或消费能力补齐

- Tabs 从仅下划线扩展为轨道胶囊，轨道和 pill token 得以实际使用。
- `CheckBox` 增加可控容器边框、圆角、大小、颜色及刷新，勾选标记使用 Canvas 绘制，不依赖系统字符字体。`ChoicePicker` 的 checkbox 文字标记仍可能受字体影响，应与独立复选框区分。
- 阴影透明度为 0 时显式清除旧阴影；渐变与边框清理按样式来源，不比较固定旧默认值。
- 自动生成的 label / error / options / Tab / Modal 子节点也从主题读取并参与更新。
- Markdown、Slider、日期输入、媒体容器、Table、Chart 的默认色、尺寸、字体和间距已分离为对应 token。

### 当前无默认消费／需要宿主支持

成功／警告／信息角色允许业务引用，但没有对应的统一组件状态，不为了“全部用到”误替其他颜色。`input_border_focus` 可配置，但聚焦边框需要宿主事件及状态消费；按钮禁用仍主要通过整体透明度实现，不能以此宣称所有平台控件状态已经一致。

输入控件的字体、字重、行高、字间距按底层属性通道设置，具体是否完全生效由各端原生 Input / TextArea 实现决定。系统日期选择器只接受当前模式外观适配；键盘、原生音视频播放器内部控件不能仅靠这份 JSON 达到三端视觉一致。自定义字体必须由客户端注册。

`hidden` 的零尺寸、图片解码种子、组件 ID／tag、数据校验边界、图表数据范围等属于技术或语义常量，不机械 token 化。

## 8. 实施与验收

实施顺序为主题核心 → 基础和辅助节点 → 三端与内嵌入口 → 扩展组件 → Catalog / 提示 / 演示资产 / 回归快照。验证覆盖：

1. surface 只覆盖一个字段时只保存一个叶子；重复 patch 累计，`null` 删除，0 不丢失。
2. 完整默认配置校验、非法更新原子性、自有字段和双模式自有颜色。
3. 默认改变时未覆盖字段自动继承；全局模式对多个 resolver 生效。
4. 已显示卡片不 CREATE / REMOVE、不重写 text / value，模板相对绑定、动作、输入数据、禁用及选中状态保持。
5. 所有源颜色入口禁止具体颜色，未知 token 有诊断；内部已解析颜色允许重复消费。
6. 阴影非零→零、字体／边框删除覆盖、Tabs 样式切换及系统控件边界。
7. Catalog 正反例、资产迁移、真实 Kuikly 树渲染、图表／表格解析与主题视觉快照回归。

构建结果以本次终端实际执行为准，不将 Swift 语法检查等同于完整构建，也不将 Android 测试通过等同于 HarmonyOS 设备视觉验证。
