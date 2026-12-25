# A2UI 1.0 测量、布局与 styles 优先级实施方案

## 1. 目标与依据

目标：统一有效属性解析、约束测量、主轴分配、最终测量与定位；纠正 Row 内 Column 的隐式均分；扩展 styles 对其影响属性优先覆盖；普通树、模板实例、Kuikly DSL 与 Compose 采用一致语义。

官方参考版本为 a2ui-project/a2ui 提交 b4f91c26fcf62abc0720c21a65840220941d0a3f。该版本 React 使用 web_core 的 universal Basic Catalog。协议、官方 Web 的 CSS 行为以及 Kuikly styles 扩展是不同层次，不能把 Web 默认像素样式当作跨平台协议要求。

参考文件：
- catalogs/basic/v1/catalog.json：Row、Column 的主轴/交叉轴及 Weight 定义；没有 weight 默认 1。
- typescript/core/web_core/src/universal/basic_catalog/components/basic-catalog-a2ui-lit-element.ts：weight 存在时设置数值 CSS flex，缺省时删除声明。
- 同目录 Row.ts、Column.ts、List.ts、Card.ts、Text.ts：Flex 方向、组件默认样式、内部包装盒；Column 的默认 width:100% 不等同于主轴增长。
- 同目录 basic-catalog-a2ui-lit-element.test.ts、Row.test.ts、List.test.ts：权重清除、对齐属性、未解析列表孩子不占位。
- typescript/renderers/react/a2ui_explorer/tests/v1_0/scaffold-row-layout.test.tsx：1.0 行布局文字烟测。

官方共享组件测试主要验证 DOM/属性，部分使用 v0.9 fixture；React 1.0 烟测也不证明几何尺寸正确。须补真实浏览器和原生布局断言。

## 2. 有效属性契约

优先级：平台基础默认 < Catalog/主题组件默认 < A2UI 显式属性 < 合法的扩展 `styles`。DSL/native 先按组件过滤样式字段，再解析绑定、订阅依赖并按影响属性归一化合并，不依赖 JSON 键顺序；Compose 默认标准 registry Entry（含 opt-in Audio/Table/Chart）在候选事务中、表达式求值前拒绝未知、已删除或不属于组件的样式键，自定义 catalog 与显式 override 保留宿主合同和校验。本节样式键范围针对标准组件，不强制自定义 Entry 使用同一键表。后续默认布局、顶层 `weight` 映射及父对齐修正不能覆盖最终合法的显式样式。

| `styles` 属性 | 影响范围 |
| --- | --- |
| `width` / `height` | 对应轴首选尺寸；抑制低优先级派生填充 |
| `minWidth` / `maxWidth`、`minHeight` / `maxHeight` | 尺寸上下界 |
| `margin` 及单边 | 主题/组件默认外边距 |
| `padding` 及单边 | 仅 `Row`、`Column`、`Card`、`List`、`Tabs`、`Modal` 的内边距 |
| 字体/行高/字距/行数等 | 仅 `Text` 的 variant 与主题文字测量参数 |
| `border` / `borderRadius` | 严格双格式边框及独立圆角；不接受独立边框宽度/颜色/线型字段 |
| `positionType` / `top` / `left` / `right` / `bottom` | 当前节点定位 |

`styles` 仅覆盖所属样式类型的对应属性域；明确尺寸仍遵守 min/max 和父约束。显式尺寸与顶层 `weight` 并非互斥；没有顶层权重的固定尺寸项不得隐式增长。

当前 Catalog 使用 Common 26、Text 39、Container 31 三类属性，组合与闭合规则见[样式规范](A2UI_CATALOG_STYLES_SPEC.md)。`flex`、`flexGrow`、`flexShrink`、`flexBasis`、`alignSelf` 已从所有公开样式中删除；顶层 `weight` 不读取 `styles.weight`，也不是全部已删除字段的机械替代。同一合法样式内单边 margin/padding 优先全边，全边值覆盖低优先级默认单边。DSL/native 忽略不适用字段且不求值或订阅，Catalog 校验和 Compose 拒绝它们；后端尚未实现的合法能力与非法字段应分别处理。

当前 Catalog 也不允许 `styles.align` / `justify` / `gap` / `flexDirection` / `flexWrap`、百分比字符串尺寸。协议布局使用组件顶层字段，不得未经扩展契约就添加样式字段。

## 3. 测量与盒模型

每轴区分确定尺寸、有限上界、无界。组件输出尺寸、可用 baseline、内容/溢出范围及测量依赖；有限上界不等于必须填满。

建议扩展统一 border-box：尺寸含 padding/border，margin 在盒外，gap 由父容器计算。官方 Web host/内部盒不统一，适配时应比较业务组件外盒，不按 DOM 标签名机械对应。该约定需通过各后端测量核实后发布。

流程：
1. 解析树、模板作用域及有效属性。
2. 从父约束扣除 padding/border，计算可用内容空间。
3. 取得孩子的自然/显式基础尺寸及 min/max。
4. 在有限主轴上分配 grow/shrink，冻结触界项后重分配。
5. 用最终宽度重测 Text、Markdown、输入框、图片与嵌套容器。
6. 计算交叉轴尺寸、baseline、align 与 justify，再定位。

自然 Row 主轴为子外尺寸之和加 gap，交叉轴取最大值；Column 轴向互换。绝对定位孩子不占普通流空间或 gap。

## 4. Flex 与对齐

- 不根据 Column/Row 的组件类型推断增长。无权重项按内容/显式尺寸测量。
- weight 仅按直接父 Row/Column 的主轴解释，不因 List 包装层改变语义。
- 官方 Web weight 使用数值 CSS flex；严格参考兼容时需处理零 basis、显式零、自动最小尺寸、grow 总和小于 1、无界轴等细节。不能简单把 weight 在某端映射为 grow，在另一端映射为完整简写。
- 对外只读取组件顶层 `weight`，不再由 `styles` 覆盖 grow/shrink/basis；内部派生布局参数及宿主 Kuikly 布局属性保持独立。
- 内部求解器正剩余按 grow 分配；负剩余按 shrink×basis 分配，margin 不参与收缩权重；min/max 触界冻结并重算。这些算法不代表公开样式可声明 grow/shrink/basis。
- 无界主轴不存在无限剩余空间，采用自然/明确尺寸。
- 顶层 `justify` 调整分配后的空白，不替代 `weight`；`justify:stretch` 不自动给所有项添加权重。
- 顶层 `align` 控制交叉轴，公开 `styles.alignSelf` 已删除；内部 stretch 仍尊重显式交叉尺寸和上下界。
- 文字换行不同于 Row 孩子换行；官方 Row 不默认 flex-wrap。不能用默认 wrap 掩盖缺失 shrink。
- 自动最小尺寸与 styles.minWidth:0 必须有明确语义，不统一对所有组件补 0。

## 5. 组件测量矩阵

| 组件 | 测量原则 |
| --- | --- |
| Row/Column | 自然尺寸 + 有界轴显式弹性；没有默认子权重 |
| Card | 外盒先确定，扣除 padding/border 后测量 child |
| Text | 最终文字样式及宽度下换行；自然宽度、行数限制、baseline |
| Image/Icon | variant/主题默认尺寸与加载状态；显式尺寸优先；fit 控制盒内图像 |
| Button | 外盒承接顶层 `weight`、公共 margin/尺寸，内部 child + 主题 padding + border 自然测量；不接受公开 `styles.padding` |
| TextField/DateTimeInput | 输入、标签、错误共同影响高度，内部文字受最终宽度约束 |
| CheckBox/Slider/ChoicePicker | 明确控件默认盒与内部布局，选项/错误变化触发重测量 |
| Divider | 方向、厚度及长度独立，显式尺寸可覆盖 |
| List | 内容与 viewport 分离；未解析项不占位；滚动轴无界不填无限权重 |
| Tabs | tab bar 与活动面板分别测量，切换失效高度 |
| Modal | 触发器原布局，弹层独立 viewport，不参与原主轴分配 |
| Audio/Video | 明确/默认媒体盒，媒体到达不改用户尺寸 |
| Chart/Table/自定义 | 声明有限 viewport/默认尺寸/可靠测量能力，不伪造零自然尺寸 |

官方 List 本身不是默认滚动容器，Kuikly Scroller 是后端策略差异；必须区分内容、viewport、虚拟化及有限交叉轴传播。复合原生控件不一定支持 intrinsic，多阶段测量需遵守后端约束并明确缺失能力。

## 6. 更新、失效与隐藏

更新时重建完整有效属性，再 diff。删除 style 应恢复协议/默认值；没有 fallback 时使用实际后端 reset，不用 0 代替 auto。清除旧 flex、边距、对齐提示、绑定与测量缓存。

缓存依赖：实例身份、布局属性、父约束、子结构、文本/字体/缩放/语言、图片/媒体版本。几何变化向依赖祖先传播，单纯颜色一般只重绘。异步图片/字体/Markdown 防止过期结果覆盖新数据。

区分 @accessibility.hidden、visibility、opacity、未挂载。官方 accessibility.hidden 不是 display:none；当前 visibility 是保留占位透明语义，恢复时重算 opacity；Tabs 非活动和 Modal 关闭按组件语义处理。

## 7. 测试策略

1. 属性层：顶层 `weight` 缺省/0/1/2/删除；三类合法字段与已删除字段隔离；仅六类容器 padding、仅 Text 文本属性；严格双格式 border；全边与单边、显式零、绑定、JSON 键顺序、主题与普通/模板/各端一致性。非法字段在 DSL/native 不求值/不订阅且忽略，在 Catalog/Compose 拒绝。
2. 内部求解器层：固定+弹性、自然+弹性、多权重、零 basis、min/max 冻结、shrink、无界、gap/margin、定位、RTL、舍入、重复布局无累计；测试内部算法不代表开放对应 `styles` 字段。
3. 组件几何层：标准组件组合，窄/中/宽与自然/固定高，长中文/不可断词/Markdown、字体缩放、图片/输入错误、baseline、溢出/滚动。
4. 官方对照层：同协议/Catalog 映射、字体、主题与 viewport，官方 React 真浏览器和原生后端比较业务外盒、排列与换行，允许字体引擎合理像素容差。

日程专门验收：无 width 时间栏按文字及容器的显式 padding/border 测量，不能将“自然宽度”误解为“没有内边距”；fixed58 不增长，右侧按顶层 `weight` 占余宽；顶层 `weight:0` 保留零权重，而无效 `styles.flexGrow:0` 不覆盖顶层权重；窄屏文字换行不擅自拆栏，模板更新不残留旧属性。旧的挂载/绑定烟测不是比例验收。

时间栏容器示例使用 `paddingLeft` / `paddingRight` 各 8，宽度应为文字宽度加 16，保留 `minHeight:32`、居中及无固定宽度。不得因为设置背景或圆角就对所有 Column 自动加 padding：留白属于组件主题或合法显式样式的设计意图。历史三项真机验证日志为 `build/agenda-padding-validation.log`，包含已删除 grow 字段的用例属于迁移前结果，不作为本轮验收通过证明。

## 8. 分阶段实施与状态

### 第一阶段：迁移前历史实施与验证

范围：共享样式归一化（单边优先全边、显式零及当时的 grow 优先级）；普通/模板取消 Row 子 Column 隐式增长；缓存样式解析结果并在最后合并；补属性回归及日程几何验证。不得重写大型投影文件或整个 Core。

状态：以下记录属于样式精简前的首批代码与验证，不代表本轮全量回归结果；其中旧 grow/alignSelf 输入已由当前三类样式契约替代。

已实施的历史工作包括：`A2UIStyleNormalization` 统一单边优先及应用顺序，取消普通与模板 Row 内 Column 默认增长，复合输入/CheckBox 的四边 margin 转移到外盒以避免内外双重边距。当时的 `styles` grow 优先和覆盖父对齐策略不再作为公开能力。

历史验证记录（保留原日志与数量，不据此宣称本轮全部测试通过）：
- a2ui 全量 609 项：607 通过；2 项为 A2UIGoldenTest 与 A2UIThemeDocumentationTest。已在 build 内独立导出修改前 HEAD 复现同名失败；主题失败为旧文档检查依赖的已移除源码段。没有盲目接受 Golden 基线。修改前与当前实际快照差异已审阅，23 个案例变动来自隐式 flex 移除、四边展开及末尾样式应用顺序。基线修复/正式更新单独处理。
- a2ui-compose 全量 176 项全部通过；期间本地 HTTP 图片用例曾发生一次读超时，完整重跑通过。
- 历史 `A2UIRowColumnLayoutProjectionTest` 六项包含普通/模板无权重、fixed58、当时的 styles grow/zero、键顺序、交叉轴及 Text 后布局提示；grow/zero 项需按本轮字段删除与过滤语义迁移。
- 历史 Android `A2UIAgendaLayoutTest` 三项真机通过，验证自然时间栏、fixed58 及当时的 `styles.flexGrow:0` 覆盖 weight，并断言 Core 行/时间/内容宽度与原生时间 View 宽度；当前无效 grow 字段不能覆盖顶层权重，旧结果不能代替迁移后重跑。
- Debug APK 已构建并安装连接设备；git diff --check 及编辑文件 IDE 检查无新增问题。

验证命令（使用 JDK 17，kuikly.useSource=false、a2ui.useSource=true）：:a2ui:testDebugUnitTest、:a2ui-compose:testDebugUnitTest、指定 A2UIAgendaLayoutTest 的 :androidAppForTest:connectedDebugAndroidTest 与 :androidAppForTest:installDebug。完整日志位于 build/layout-phase1-*.log。

### 第二阶段：后续实施

统一动态 reset、父交叉轴与 Text 纠偏、默认 Row wrap 迁移、复合组件包装盒与尺寸语义；完善完整 Flex basis/shrink/自动最小尺寸、有限/无界求解契约；确认 Core 后端能力。第一阶段不声称已完整解决这些问题。

### 第三阶段：后续实施

覆盖所有组件自然测量与异步失效，真实 React 浏览器对照、全后端几何矩阵与诊断。保持协议结构/schema 不变；需要新增 styles 字段时先变更 Catalog 并补验证。

## 9. 当前已知缺陷与风险

- 已修复普通与模板 Row 内 Column 自动 flex=1；日程自然/固定时间栏几何已验证。
- 首批曾修复 weight 后写的样式优先级；本轮只接受组件顶层 `weight`，已删除样式字段不能覆盖其值。
- 合法 margin 与六类容器 padding 的四边归一化保持；公开 grow/alignSelf 已删除，内部增长/对齐及 Text 后布局、复合控件的完整语义仍需后续矩阵验证。
- 布局属性删除尚缺通用 reset。
- Core shrink/basis 完整支持未确认，转发属性不等于引擎已消费。
- 默认 Row wrap、额外包装层、官方 Web 默认 CSS 与原生主题存在差异，需独立迁移与验证。

方案仅区分已实施/已验证与后续工作，不将局部修复声明为完整官方像素兼容。
