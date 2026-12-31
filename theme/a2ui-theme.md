# A2UI 主题、设计 token 与日夜模式

## Compose Page 分流

纯 Kuikly Compose 使用独立 `a2ui-compose`，见 [Compose Page 接入指南](../docs/A2UI_INTEGRATION_COMPOSE_PAGE.md)。共享 `A2UITheme.setDefaultTheme(tokensJson)` / `setColorMode(mode)` 设置全局默认与日夜模式；`controller.runtime.setTheme(patchJson)` 设置单实例覆盖，`clearTheme()` 恢复默认继承。直接调用在所属 Kuikly Context 执行，UI 提示回主线程；不要将完整默认主题复制为每个 surface 的覆盖。下文 Native facade、DSL bridge 和 `A2UISurfaceDSLView` 是旧后端入口，不是 Compose API；token 与主题继承规则共用。

## 1. 方案与配置约定

采用“全局完整默认主题 + surface 稀疏增量主题 + 全局日夜模式 + 渲染时颜色 token 解析”。`theme/tokens.json` 与 SDK 的 `A2UIThemeDefaults.JSON` 一致，包含 53 个颜色、16 个排版角色和 105 个 shape 字段。主题字段仅用于客户端配置，不由服务端 A2UI JSON 定义；固定卡片只允许在组件 `styles` 内引用 token，AI 生成卡片不使用、不生成 `styles`（包括空对象）。

默认设计以清凉蓝为主：日间使用明亮的冷白背景和清晰蓝色强调，夜间使用深蓝背景、浅蓝强调及分层文字色，不做机械反色。图表提供舒适、明亮的 10 色独立配色，第 11 项起统一使用 `others`，避免无限扩展颜色。排版强化标题层级和正文可读性，组件采用更小圆角及适量内边距，整体紧凑但不拥挤；Card 保留内容留白，嵌套布局不重复叠加间距。

本轮取消二级背景和四级容器色，保留现有字段名、API 与组件消费语义。已移除小标签专属配置；后续若新增独立 Label 组件，再定义其主题配置。

- `colors.<token>.light/dark` 保存实际颜色，限定 `#RRGGBB` 或 `#AARRGGBB`；八位格式为 ARGB。
- `typography.<role>` 保存字号、绝对行高、数字字重、颜色 token、字体和字间距。
- `shape` 保存尺寸、内外边距、圆角、线宽、透明度等，以及 `tabs_style`。全部 shape 字段按单词边界使用 snake_case，例如 `check_box_size`、`card_shadow_offset_x`；原生渲染属性仍使用驼峰命名。
- 所有尺寸使用 Kuikly 逻辑单位；行高是绝对值，不是倍数。字重为 100～900，步长 100。透明度为 0～1；0 是有效覆盖值。
- 颜色名称使用开放的 snake_case 标识符，匹配 `^[a-z][a-z0-9_]*$`，不能使用固定枚举，因为 surface 可新增自有 token。
- 使用 `theme/tokens.json` 作为全量默认主题配置的起点。已有全量主题若未声明 `chart_label`，沿用各模式的 `text_secondary`；显式声明时日夜值都必须提供。
- surface 主题逐叶子增量更新；多次调用累计已设置字段，未传字段不变。`null` 删除相应覆盖及其子字段，恢复继承。`clearTheme()` 清除全部 surface 覆盖。
- 已有颜色 token 可以仅覆盖一个模式；新增自有颜色 token 必须在有效配置中同时拥有 `light`、`dark`。
- surface 可以新增自有字段，自定义组件通过 resolver 的 `value(path)` 读取；未知字段不会自动映射成原生属性。
- 配置先解析和完整校验，再提交；错误配置不会部分保存。源颜色错误包含组件和属性路径诊断，不静默降为透明色。

### 默认日夜配色

- 日间：`bg_primary=#FFFFFF`，`brand_primary=#0052D9`；主按钮使用同一蓝色背景，标题为白色 `#FFFFFF`。
- 夜间：`bg_primary=#151F30`，`brand_primary=#82B1FF`；浅蓝主按钮使用近黑色标题 `#0E1522`，选中选项使用深蓝背景和浅蓝标题。
- `button_primary_title` 日间为 `#FFFFFF`、夜间为 `#0E1522`，同时用于复选框勾选标记。完全透明色在日夜模式保持一致。其余内置颜色 token 均提供不同的日间、夜间值；输入框、表格、Tab、分割线、状态色及图表配色随模式分别解析。
- 白色标题在日间主按钮蓝底 `#0052D9` 上的对比度约为 6.54:1，近黑色标题在夜间浅蓝底 `#82B1FF` 上的对比度约为 8.43:1，均达到 4.5:1 的普通文本可读性要求。

SDK 只读取配置中当前模式的实际颜色，不做反色、调亮或颜色猜测。客户端可通过完整默认主题或 surface 增量进一步调整配色，单模式覆盖仍按既有继承规则处理。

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
- 固定卡片只在 `styles` 中使用颜色 token；`styles.backgroundColor` 按组件用途选择，卡片表面可用 `bg_primary`，无背景内容可省略或显式用 `transparent`，不要求统一铺底。颜色、边框、阴影和渐变 stop 的 token 均在该 styles 对象内部。
- AI 生成的创建、更新、替换和修复结果不得包含 `styles`，包括空对象；通过生成验收层拒绝，不影响固定卡片恢复。仅修改 Prompt 不足以保证此规则。
- Chart 的切片、系列、点、雷达系列不得有 `color`；Table options 不再提供 `headerBackgroundColor`／`stripeColor`，自定义组件不再提供 `textColor`。绑定目标按相同视觉字段约束检查，不扫描普通文本或无关业务数据。
- 图表前 10 项按顺序使用 `chart_series_1`～`chart_series_10`；第 11 项及以后全部使用 `chart_series_others`，不循环。pie／doughnut 按切片，line／area／bar／scatter／radar 按系列；点继承系列颜色。
- 固定 styles 内颜色按绑定求值 → token 查找 → 当前模式颜色 → 平台转换／结构序列化处理。渐变和阴影只使用结构对象；边框可以使用 `1 solid card_border` 简写。
- 普通内容和布局默认完全透明，包括 Text、Row／Column／List、Image／Icon、Chart／Table、Slider／CheckBox 及复合组件外层；显式 `styles.backgroundColor` 仍优先于默认值。`bg_primary` 仅作为 Card、Modal 弹窗面板和旧后端 Video／AudioPlayer 等表面背景，不用于给所有子组件铺底。输入框、按钮、分割线、选项和 Tab 内部状态层继续使用各自的语义 token；宿主 root、辅助绘制层及技术清除操作保持透明。Table 普通行透明，保留表头和启用的交替条纹背景。内部 renderer 的最终颜色不属于服务端 A2UI 属性。
- 对未知 token 或不允许的源视觉字段输出诊断，不静默删除后继续提交。

## 4. 全部颜色 token 中文说明

配置与下表均按字段名的字典序排列，不区分字段的加入时间；`typography`、`shape` 及各角色内部字段使用相同排序规则。字典序将 `chart_series_10` 放在 `chart_series_2` 之前，仅便于查阅，不改变图表按第 1～10 项编号取色的顺序。“业务扩展”表示当前没有统一默认角色，可供客户端自定义组件或固定 styles 使用，不属于 AI 输出字段。实际日夜颜色以 `theme/tokens.json` 为准。

| Token | 中文解释 | 消费位置与说明 |
|---|---|---|
| `bg_primary` | 主表面背景 | Card、Modal 弹窗面板、旧后端 Video／AudioPlayer；固定 styles 可按用途显式使用，普通文本和布局默认透明，宿主 root 保持透明 |
| `brand_primary` | 品牌主色／通用选中强调色 | Slider 进度、CheckBox 选中色；不替代主按钮专属色 |
| `button_borderless_title` | 无边框按钮标题色 | borderless Button |
| `button_gray` | 灰色／次级按钮背景 | default Button，仅代表背景 |
| `button_gray_border` | 次级按钮边框色 | default Button outline |
| `button_gray_title` | 次级按钮标题色 | default Button 内部标题 |
| `button_primary` | 主按钮背景色 | primary Button |
| `button_primary_title` | 主按钮标题色 | 主按钮文字、复选框勾选标记 |
| `card_border` | 卡片边框色 | Card outline |
| `card_shadow` | 卡片阴影基础颜色 | 与卡片当前模式阴影透明度共同计算 |
| `chart_label` | 图表数据文字色 | 百分比、环图中心文字和坐标刻度；默认也是图例排版的文字 token |
| `chart_series_1` | 图表第 1 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_10` | 图表第 10 项颜色 | 最后一个独立颜色，第 11 项起使用 others |
| `chart_series_2` | 图表第 2 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_3` | 图表第 3 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_4` | 图表第 4 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_5` | 图表第 5 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_6` | 图表第 6 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_7` | 图表第 7 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_8` | 图表第 8 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_9` | 图表第 9 项颜色 | 客户端按切片／系列顺序分配 |
| `chart_series_others` | 图表第 11 项及后续项颜色 | 全部共享此颜色，不循环；源图表数据不引用 |
| `checkbox_off` | 未选中复选框色 | CheckBox 未选中边框 |
| `choice_selected_bg` | 选中选项背景／强调色 | ChoicePicker 选中 chip / 标记 |
| `choice_selected_title` | 选中选项文字色 | ChoicePicker 选中 chip 标题 |
| `choice_unselected_bg` | 未选中选项背景色 | ChoicePicker 未选中 chip |
| `choice_unselected_border` | 未选中选项边框色 | ChoicePicker outline / 标记 |
| `choice_unselected_title` | 未选中选项文字色 | ChoicePicker 普通标题 |
| `divider_default` | 默认分割线色 | Divider、图表网格 |
| `divider_soft` | 柔和／次级分割线色 | 图表坐标轴、业务次级分隔 |
| `function_blue` | 信息／提示状态色 | 业务状态，当前无统一信息组件 |
| `function_green` | 成功／正向状态色 | 业务状态，当前无统一成功组件 |
| `function_orange` | 警告／提醒状态色 | 业务状态，当前无统一警告组件 |
| `function_red` | 错误／危险状态色 | 校验提示和错误边框 |
| `input_bg` | 输入框背景色 | TextField、DateTimeInput、选项搜索 |
| `input_border` | 默认输入边框色 | 输入框及选项搜索 |
| `input_border_focus` | 输入聚焦边框色 | 预留聚焦态角色，宿主需提供完整聚焦事件消费 |
| `markdown_code_text` | Markdown 代码文字色 | code 样式 |
| `modal_scrim` | 弹窗遮罩颜色及透明度 | Modal overlay |
| `slider_thumb` | Slider 滑块色 | Slider thumb |
| `slider_track` | Slider 未完成轨道色 | Slider track |
| `table_border` | 表格边框色 | Table outline / cell border |
| `table_header_bg` | 表格表头背景色 | Table 默认 options |
| `table_stripe_bg` | 表格交替条纹背景色 | Table striped rows |
| `tabs_selected_bg` | 选中 Tab 胶囊背景色 | segmented Tabs |
| `tabs_selected_title` | 选中 Tab 标题色 | Tabs 两种样式 |
| `tabs_track` | 胶囊 Tabs 轨道背景 | `segmented` 样式；下划线样式不用轨道 |
| `tabs_unselected_title` | 未选中 Tab 标题色 | Tabs 两种样式 |
| `text_link` | 链接文字色 | Markdown 链接 |
| `text_primary` | 主要文字色 | 正文、标题、输入值、表单 label 等 |
| `text_secondary` | 次要文字色 | 辅助文字、图标等 |
| `text_tertiary` | 第三级弱化文字色 | 输入 placeholder 等 |
| `transparent` | 完全透明色 | 无背景、清除边框／阴影等 |

默认分类色参考 [IBM Carbon 数据可视化色板](https://carbondesignsystem.com/data-visualization/color-palettes/#categorical-palettes)，以紫、蓝、青区分前三项，并针对 Kuikly 的日夜表面调整明度。默认实色系列相对 `bg_primary` 至少为 3:1，`chart_label` 相对各系列实色至少为 4.5:1（含 `chart_series_others`）。DSL / Native / Web 的交互图例由 KuiklyChart 绘制为浅色胶囊，所以图例使用排版角色所指定颜色的日间值；Compose 的透明图例使用当前模式值。第 11 项及以后共享 `chart_series_others`，不循环取色。自定义主题应一起检查系列色、文字和宿主背景的对比度。多类别图表不能仅靠颜色区分，还应使用类别名称、图例及数据标签。

## 5. 全部 typography token 中文说明

排版角色名和内部字段统一使用小写下划线命名，与颜色 token 一致；旧驼峰配置不再接受。Resolver 将 `size`、`line_height`、`weight`、`font_family`、`letter_spacing` 分别映射为原生渲染属性 `fontSize`、`lineHeight`、`fontWeight`、`fontFamily`、`letterSpacing`。原生属性命名不变，`shape` 字段统一使用 snake_case。

### 字段说明

| 字段 | 中文解释 | 约束 |
|---|---|---|
| `color` | 文字颜色 token | 裸颜色 token，按全局模式解析 |
| `font_family` | 字体族 | 空字符串表示系统默认；实际字体需客户端提供 |
| `letter_spacing` | 字间距 | 逻辑尺寸；平台字体实现存在差异 |
| `line_height` | 绝对行高 | 正的逻辑尺寸，不是字号倍数 |
| `size` | 字号 | 正的逻辑尺寸 |
| `weight` | 字重 | 100～900，步长 100，400 为常规字重 |

### 样式角色

| Token | 中文解释 | 默认字号 / 行高 / 字重 | 默认颜色 token |
|---|---|---|---|
| `body` | 正文 | 16 / 26 / 400 | `text_primary` |
| `caption` | 说明／注释 | 12 / 18 / 400 | `text_secondary` |
| `chart_legend` | 图表图例 | 12 / 18 / 500 | `chart_label` |
| `chart_title` | 图表标题 | 16 / 24 / 600 | `text_primary` |
| `code` | Markdown 代码样式 | 12 / 19.5 / 400 | `markdown_code_text` |
| `field_hint` | 表单校验提示 | 12 / 18 / 400 | `function_red` |
| `field_label` | 表单持久标签 | 14 / 22 / 500 | `text_primary` |
| `h1` | 一级标题 | 24 / 32 / 600 | `text_primary` |
| `h2` | 二级标题 | 18 / 28 / 600 | `text_primary` |
| `h3` | 三级标题 | 16 / 24 / 600 | `text_primary` |
| `h4` | 四级标题 | 14 / 22 / 600 | `text_primary` |
| `h5` | 五级标题 | 13 / 20 / 500 | `text_primary` |
| `h6` | 六级 Markdown 标题 | 12 / 18 / 500 | `text_primary` |
| `input` | 输入值样式 | 16 / 26 / 400 | `text_primary` |
| `table_cell` | 表格单元格文字 | 14 / 20 / 400 | `text_primary` |
| `table_header` | 表格表头文字 | 12 / 18 / 500 | `text_secondary` |

默认字体为 `Noto Sans SC`，`code.font_family=IBM Plex Mono`；实际字体需客户端提供，所有角色默认字间距为 0。按钮、chip 和 Tab 使用 `shape` 中的独立标题字段，不额外引入一套同名排版别名。原协议的 18 个组件保留官方属性约束，仅增加 `styles`；Text 不增加标签变体。

## 6. 全部 shape token 中文说明

### 6.1 字段说明

| Token | 中文解释 | 默认值 |
|---|---|---|
| `audio_height` | 音频播放器容器高度 | 64 |
| `button_border_width` | 次级按钮边框宽度 | 1 |
| `button_corner_radius` | 按钮圆角半径 | 8 |
| `button_disabled_opacity` | 禁用按钮整体透明度，保留显式透明度乘数 | 0.45 |
| `button_padding_horizontal` | 按钮左右内边距 | 16 |
| `button_padding_vertical` | 按钮上下内边距 | 8 |
| `button_title_line_height` | 按钮标题绝对行高 | 22 |
| `button_title_size` | 按钮标题字号 | 14 |
| `button_title_weight` | 按钮标题字重 | 500 |
| `card_border_width` | 卡片边框宽度 | 1 |
| `card_content_spacing` | 卡片内容项间距 | 0 |
| `card_corner_radius` | 卡片圆角半径 | 12 |
| `card_padding` | 卡片内边距 | 16 |
| `card_shadow_offset_x` | 卡片阴影水平偏移 | 0 |
| `card_shadow_offset_y` | 卡片阴影垂直偏移 | 2 |
| `card_shadow_opacity_dark` | 夜间卡片阴影透明度 | 0 |
| `card_shadow_opacity_light` | 日间卡片阴影透明度 | 0 |
| `card_shadow_radius` | 卡片阴影模糊半径 | 3 |
| `chart_font_size` | 图表轴／数据标签字号 | 12 |
| `chart_height` | 图表默认容器高度 | 240 |
| `chart_legend_padding` | 图表图例区域内边距 | 6 |
| `chart_line_width` | 图表线条宽度 | 2 |
| `chart_padding` | 图表标题区域左右内边距 | 8 |
| `chart_point_radius` | 折线／面积图数据点半径 | 3 |
| `chart_ring_width` | 环形图环宽 | 20 |
| `chart_scatter_point_radius` | 散点图数据点半径 | 4 |
| `chart_title_gap` | 图表标题与图表间距 | 6 |
| `check_box_border_width` | 复选框未选中边框宽度 | 1 |
| `check_box_corner_radius` | 复选框圆角半径 | 4 |
| `check_box_label_gap` | 复选框与标签间距 | 6 |
| `check_box_size` | 复选框外部宽高 | 16 |
| `choice_chip_corner_radius` | 选项胶囊圆角半径 | 6 |
| `choice_chip_gap` | 相邻 chip 水平／换行间距 | 4 |
| `choice_chip_padding_horizontal` | 选项胶囊左右内边距 | 8 |
| `choice_chip_padding_vertical` | 选项胶囊上下内边距 | 4 |
| `choice_chip_title_line_height` | 选项胶囊标题绝对行高 | 18 |
| `choice_chip_title_size` | 选项胶囊标题字号 | 12 |
| `choice_chip_title_weight` | 选项胶囊标题字重 | 500 |
| `column_gap` | Column 主轴子项间距 | 0 |
| `column_padding` | Column 默认内边距 | 0 |
| `divider_margin` | 分割线两侧间距 | 4 |
| `divider_thickness` | 分割线厚度，横线高度／竖线宽度 | 1 |
| `divider_vertical_fallback_height` | 竖分割线首次布局回退高度，随后跟随父布局 | 35 |
| `field_hint_gap` | 错误提示与控件间距 | 4 |
| `field_label_gap` | 表单 label 与控件间距 | 4 |
| `icon_glyph_size` | 字符图标字号 | 20 |
| `icon_size` | 图标外部尺寸 | 24 |
| `image_avatar_corner_radius` | 头像圆角 | 20 |
| `image_avatar_size` | 头像宽高 | 40 |
| `image_corner_radius` | 其他图片默认圆角 | 8 |
| `image_header_max_height` | header 图片最大高度 | 200 |
| `image_large_max_height` | largeFeature 自动尺寸最大高度 | 400 |
| `image_large_row_size` | Row 中 largeFeature 图片宽高 | 150 |
| `image_medium_max_height` | mediumFeature 自动尺寸最大高度 | 200 |
| `image_medium_max_width` | mediumFeature 自动尺寸最大宽度 | 300 |
| `image_row_size` | Row 中普通 feature 图片宽高 | 100 |
| `image_small_max_height` | smallFeature 自动尺寸最大高度 | 100 |
| `image_small_max_width` | smallFeature 自动尺寸最大宽度 | 100 |
| `leaf_margin` | 普通叶子外边距，Card／Button 内部避免重复叠加 | 4 |
| `list_item_gap` | List 子项间距 | 0 |
| `list_padding` | List 默认内边距 | 0 |
| `modal_close_padding` | 关闭按钮其余内边距 | 6 |
| `modal_close_padding_left` | 关闭按钮左内边距 | 8 |
| `modal_close_size` | 弹窗关闭字符字号 | 24 |
| `modal_header_padding` | 弹窗内容顶部内边距 | 6 |
| `modal_min_height` | 弹窗最小内容高度 | 80 |
| `modal_outer_padding` | 弹窗遮罩内的左右安全边距 | 16 |
| `modal_padding` | 弹窗内容内边距 | 16 |
| `modal_radius` | 弹窗内容圆角 | 14 |
| `row_gap` | Row 主轴子项间距 | 0 |
| `row_padding` | Row 默认内边距 | 0 |
| `slider_height` | Slider 容器高度 | 40 |
| `slider_thumb_size` | Slider 滑块尺寸 | 10 |
| `slider_track_thickness` | Slider 轨道厚度 | 4 |
| `table_border_width` | 表格边框宽度 | 1 |
| `table_cell_padding` | 表格单元格内边距 | 8 |
| `table_header_height` | 表格默认表头高度 | 40 |
| `table_max_height` | 表格默认视口最大高度 | 320 |
| `table_min_column_width` | 表格默认最小列宽 | 80 |
| `table_row_height` | 表格默认数据行高度 | 40 |
| `tabs_header_padding_bottom` | 下划线 Tab 标题底部内边距 | 0 |
| `tabs_header_padding_horizontal` | 下划线 Tab 标题左右内边距 | 10 |
| `tabs_header_padding_top` | 下划线 Tab 标题顶部内边距 | 6 |
| `tabs_height` | Tab 标题轨道高度，不包括内容区域 | 36 |
| `tabs_indicator_height` | 下划线指示器厚度 | 2 |
| `tabs_indicator_spacing` | 下划线与标题间距 | 4 |
| `tabs_pill_corner_radius` | 选中胶囊圆角 | 7 |
| `tabs_style` | Tabs 外观：`segmented` 胶囊或 `underline` 下划线 | `segmented` |
| `tabs_title_line_height` | Tab 标题绝对行高 | 18 |
| `tabs_title_size` | Tab 标题字号 | 12 |
| `tabs_title_weight` | Tab 标题字重 | 500 |
| `tabs_track_corner_radius` | 胶囊 Tabs 轨道圆角 | 10 |
| `tabs_track_padding` | 胶囊 Tabs 轨道内边距 | 3 |
| `text_field_accessory_size` | 输入附属图标尺寸 | 14 |
| `text_field_accessory_spacing` | 日期／输入图标与文字间距 | 6 |
| `text_field_border_width` | 输入边框宽度 | 1 |
| `text_field_corner_radius` | 单行输入圆角 | 8 |
| `text_field_long_corner_radius` | 多行输入圆角 | 8 |
| `text_field_long_height` | 多行输入固定高度 | 116 |
| `text_field_long_min_height` | 多行输入最小高度约束 | 64 |
| `text_field_long_padding` | 多行输入内边距 | 8 |
| `text_field_min_height` | 单行输入最小高度 | 40 |
| `text_field_padding_horizontal` | 单行输入左右内边距 | 12 |
| `text_field_padding_vertical` | 单行输入上下内边距 | 4 |
| `video_height` | 视频播放器容器高度 | 200 |

### 6.2 组件使用说明

- **Card / 布局**：`card_padding=16` 提供内容留白，`card_content_spacing=0`；Row、Column、List 的默认内边距及子项间距均为 0，避免嵌套时重复叠加。普通叶子外边距为 4，Card／Button 内部仍避免重复计入。卡片日夜阴影透明度均为 0，不以新增阴影制造层次。
- **Image**：头像尺寸为 `40×40`、半径为 20，保持圆形，不随其他组件的小圆角一起缩小。首次加载的 `1×1` 解码种子尺寸是技术参数，不是视觉 token。主题不能让首帧更新把已加载图片重置为这个种子尺寸。
- **Slider**：范围、步进、数值属于数据语义，不作为主题覆盖。
- **Table / Chart**：options 的显式配置优先。列宽、数据、系列选择和滚动位置不能因单纯换色而重置；主题字体／间距变化需要重新布局时，应保持既有节点和交互状态。
- **Tabs**：`tabs_track_*`、`tabs_pill_corner_radius` 仅在 `segmented` 生效；`tabs_header_padding_*`、`tabs_indicator_*` 仅在 `underline` 生效。两种结构保持一致以支持原地切换，保留当前选中 Tab。

## 7. 组件消费与平台边界

### 通用组件

Card 的圆角／内边距／边框／阴影透明度，Button 标题和内边距，Text 的 body / h1～h5 / caption，Choice chip，TextField 长短输入，Divider，CheckBox 外尺寸均有明确语义落点。默认值统一由主题提供，不保留一套字号 16 / Card padding 16 等固定值与主题叠加。

### 状态、辅助节点与扩展组件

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
