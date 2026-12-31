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

### 1.1 本轮复核基线（2026-12-26）

本轮只补齐实施规划，不修改运行时代码，不重跑历史布局测试。已复核维护源 Catalog、样式规范、上述提交的官方源码以及当前 DSL/Compose 实际入口。官方快照提交以工作区 `ka2ui-harness/contracts/protocol/source.json` 为准；官方本地参考 checkout 为 `/Users/etkm/git_a2ui/a2ui`，不将本机路径作为后续 CI 依赖。

- A2UI **协议 1.0**、npm 包版本、React 框架版本分别记录。目标提交的 `@a2ui/react` / `@a2ui/web_core` 源码包版本为 `0.16.0`，当前 `ka2ui-web/package.json` 及安装的 React 渲染包为 `0.16.1`，不能默认二者逐字或几何等价。
- React 的 `src/A2uiSurface.tsx` 复用 `web_core` 的 `SurfaceModel`、`NodeResolver` 和响应式订阅；`src/catalog/prepare_catalogs.ts` 保留 Web Component 实现，自定义 React Entry 也通过 adapter 与 `GenericBinder` 接入共享解析。默认 Basic Catalog 的布局并非另一套 React Flex 求解器，而是 universal Web Components + 浏览器 CSS 布局。
- 后续官方对照先选定固定提交构建或锁定的已发布包，记录 lockfile、Catalog、主题 CSS 和浏览器版本；若采用 `0.16.1`，先复核相关源码差异，不能把 `0.16.0` 源码结论直接当作该包的验证记录。
- 本文对齐的是组件有效语义和可验证的外盒几何，不要求 Kotlin 复制 DOM/Shadow DOM。第 10～13 节补充决策、代码落点、执行门槛；历史验证仍仅按第 8 节记录。

可复核的固定提交依据：[React Surface 入口](https://github.com/a2ui-project/a2ui/blob/b4f91c26fcf62abc0720c21a65840220941d0a3f/typescript/renderers/react/src/A2uiSurface.tsx)、[共享组件目录](https://github.com/a2ui-project/a2ui/tree/b4f91c26fcf62abc0720c21a65840220941d0a3f/typescript/core/web_core/src/universal/basic_catalog/components)、[Basic Catalog](https://github.com/a2ui-project/a2ui/blob/b4f91c26fcf62abc0720c21a65840220941d0a3f/catalogs/basic/v1/catalog.json)、[1.0 协议说明](https://github.com/a2ui-project/a2ui/blob/b4f91c26fcf62abc0720c21a65840220941d0a3f/specification/v1_0/docs/a2ui_protocol.md)。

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

当前 Catalog 也不允许 `styles.align` / `justify` / `gap` / `flexDirection` / `flexWrap`、百分比字符串尺寸。协议布局使用组件顶层字段，不得未经扩展契约就添加样式字段。顶层 `align` / `justify` 也只用于 Catalog 声明它们的组件；当前 Row/Column/List 没有公开顶层 `gap`，间距来自主题或宿主内部布局参数，不得将实现中的 `properties["gap"]` 自动当作合法 wire 字段。官方组件实现接受 `baseline` 不等于当前 Catalog 的 `align` 枚举允许它，baseline 计算可保留为内部测量能力。

当前三类 `styles` 叶子是静态类型，没有 `Dynamic*` 引用；运行时可递归求值不等于 wire 允许 `styles.width: {"@path": ...}` 或 `styles.color: {"@call": ...}`。本方案“绑定/订阅回归”在 wire 层仅覆盖 Catalog 已声明 Dynamic* 的属性（如 Text.text）；动态样式效果通过同 ID 完整 definition 的合法静态 styles 更新验收。styles 表达式案例仅作为内部兼容/宿主自定义合同或非法输入防副作用测试，不能记为公开契约正例。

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

- 已修复普通与模板 Row 内 Column 自动 flex=1；日程自然/固定时间栏仅有迁移前几何验证，本轮新 Catalog 的真机回归仍待执行。
- 首批曾修复 weight 后写的样式优先级；本轮只接受组件顶层 `weight`，已删除样式字段不能覆盖其值。
- 合法 margin 与六类容器 padding 的四边归一化保持；公开 grow/alignSelf 已删除，内部增长/对齐及 Text 后布局、复合控件的完整语义仍需后续矩阵验证。
- 布局属性删除尚缺通用 reset。
- Core shrink/basis 完整支持未确认，转发属性不等于引擎已消费。
- 默认 Row wrap、额外包装层、官方 Web 默认 CSS 与原生主题存在差异，需独立迁移与验证。

方案仅区分已实施/已验证与后续工作，不将局部修复声明为完整官方像素兼容。

## 10. 官方对齐决策与必须显式保留的差异

### 10.1 缺省、零权重、正权重不能混为一种状态

| 输入/场景 | 官方参考行为与执行约束 |
| --- | --- |
| 缺省或删除 `weight` | 基类移除内联 `flex`，由 CSS 默认/主题重新决定；未额外覆盖时是 `0 1 auto`，不是 `flex:1` |
| `weight:0` | 官方仍写数值 `flex:0`，通常展开为 `0 1 0%`；不增长不等于与缺省的自然 basis 等价，自动最小尺寸仍会影响结果 |
| 正数 `weight:n` | 官方写数值简写，通常为 `n 1 0%`；并非在内容 basis 上只增加 grow，也不能默认等同于 Compose `Modifier.weight(n)` |
| 显式主轴尺寸 + `weight` | 两者合法共存；尺寸参与约束/自动最小尺寸，但分配结果依简写 basis 和父约束决定。不能保证有权重项最终始终等于显式尺寸 |
| 没有权重的固定项 | 不隐式增长；仍须独立确定参考模式的 shrink/最小尺寸，不能将“不增长”写成“任何窄屏下绝不收缩” |
| 非 Row/Column 直接孩子 | Catalog 说明该权重不适用；按逻辑组件树判定，不因 Card、Button、List 的内部包装盒获得权重资格 |

执行时保留 `Absent` / `ExplicitZero` / `ExplicitPositive` 等来源信息，不能在解析入口全压成数值 0。负值在当前 `Weight` Schema 中没有被 `minimum` 排除，但 CSS 数值 flex 不接受负增长因子；先定义运行时无效值诊断与回退，再对照浏览器测试，不擅自改动现有非样式 Schema，也不将某端 clamp-to-zero 声称为官方结论。

内部参考映射必须覆盖百分比零 basis 在有限但非确定主轴与无界轴上的差别、自动最小尺寸及可替换元素。grow 总和小于 1 时，不得无条件归一化后耗尽全部剩余空间；冻结重分配和负空间收缩必须有独立期望值。上述能力属于内部实现，不重新开放已删除的 flex 样式字段。

### 10.2 Column 自然宽度是明确差异，不是官方默认结论

官方 `Column.ts` 的 host 默认 `width:100%`；这不是默认权重，却会改变 Row 内 Column 的基础宽度、收缩和溢出。仅移除 Kuikly 隐式 `flex=1`，不能据此宣称“官方无权重 Column 必然按文字自然宽度”。

本方案保留既定日程目标：Kuikly Row 内无权重、无显式 width 的时间 Column 按内容及合法 padding/border 测量，不补默认全宽；Column 在父 Column 的交叉轴仍可按 `align:stretch` 填充。这是当前 Kuikly 布局策略与官方 Web 默认 CSS 的显式差异。官方原始默认行为与主题覆盖为自然宽度的对照用例须分别运行，不能只改变官方 CSS 后隐去差异。

若后续要求严格复刻官方默认 Column 全宽，必须单独评审迁移及日程预期，而不是在此次求解器修复中暗改。缺省 `justify:start`、`align:stretch` 与显式相同值应有一致有效语义，删除字段恢复该默认；JSON Schema 的 `default` 是注解，不保证所有 validator/renderer 自动注入，需逐端核验。

### 10.3 一个组件可能有多个盒子，权重必须落到真实参与布局的盒子

- 官方 `Text.ts` 的 host 使用 `display:contents`，并在实际文字 `span` 上再次设置 `flex`。只验证 host.style.flex 不足以证明 Text 权重生效，外盒断言需落到有效 span/内容矩形。
- Row/Column 是 host 自身 Flex；Card 的 padding/border/margin 在内部 `.a2ui-card`；List 在内部列表和 item 包装上布局。不得假定“组件 ID 对应的 host 就是唯一 border-box”。
- Kuikly 的复合组件明确业务外盒、内容盒、原生控件盒三层归属：顶层 weight、公共尺寸/外边距/定位通常归业务外盒；`TextField`、`Button`、`DateTimeInput`、`Slider` 和 `AudioPlayer` 的公共尺寸归控件本体。外盒自然测量标签、说明和校验文案，同时继续承接 weight、外边距及定位。主题控件 padding 留在内部；公共背景/边框/圆角按设计作用到一个确定盒子，避免重复扣减。
- 无公开 padding 的 Button/TextField/Text 不能通过 renderer 私下接受旧字段。通过合法 Row/Column 包装实现留白时，保留原 ID、事件、绑定和无障碍语义；若组件自身是父 Row/Column 的直接孩子，权重仍留在该组件业务外盒，不随视觉 padding 下移。
- 每类组件提交盒模型说明及稳定测量目标，官方对照同时记录 host 与实际内容盒，区分 wrapper margin、业务 border-box 和可见图像矩形。

### 10.4 间距、定位、绘制与布局是不同能力

官方 Row/Column gap 来自 CSS 变量，Card 有主题默认 padding/border/margin；List 的垂直/水平 gap、起始缩进和 item 包装也不同。这些是主题默认，不是协议固定像素，也不是可公开的 `styles.gap`。间距统一由父层管理；模拟 gap 时保留用户 margin 原值，更新/重排/过滤未解析项后重新计算，不能将派生 gap 累计写回显式 margin。

| 能力 | 必须补齐的内部合同 |
| --- | --- |
| 尺寸与约束 | 区分用户数值、主题默认、父分配、纠偏尺寸；0 是合法显式尺寸。父硬约束最终生效，子内容可溢出；min>max 的冲突政策逐端统一并诊断，不能触发异常或依遍历顺序决定 |
| border-box | border 宽度影响内容空间，颜色/线型/圆角不应无故改变布局；全边与单边按第 2 节归一化。margin 不折叠；负 margin/padding 的 Schema 与后端接受范围分别核验，不借本次规划收紧 Catalog |
| relative | top/left/right/bottom 移动绘制位置，不改变普通流占位和兄弟 gap；两边同时给值时固定物理边优先规则，RTL 不把公开 left/right 偷换成 start/end |
| absolute | 相对于明确的包含块定位；在无显式尺寸且相对两边确定时推导尺寸，有尺寸时按已定义优先级定位；不参与普通流、gap、父自然尺寸或权重分配 |
| overflow | `visible` / `hidden` 决定溢出绘制/裁剪，不自动等价于 List 滚动，也不能默认改变内容自然尺寸；是否影响自动最小尺寸须按参考模式验证 |
| transform / shadow / zIndex | 通常不改普通流测量尺寸；保留变换后的绘制、命中与溢出范围。transform translate/pivot 按 Catalog 的自身 frame 比例解释，不误当 dp 或父百分比；不增加全局布局缓存失效 |
| visibility / opacity | 本 Catalog 的 visibility 是 boolean，false 保留布局占位；内部兼容字符串不代表合法 wire 输入。最终 opacity 由可见性和用户值共同决定，不能靠纠偏写 1 恢复；触摸/无障碍是否屏蔽需另列并验证，不凭透明度推断 |

baseline 可供内部测量、测试与自定义能力使用，但不因此扩大 Row/Column/List 的公开 align 枚举。主题 token 变化按影响域失效：字体、间距、边框宽度重布局，纯颜色通常只重绘。

## 11. 测量、更新与后端适配补充合同

### 11.1 根约束和收敛顺序

根 Surface 明确 viewport、宿主内边距/安全区、尺寸单位和滚动所有者；viewport 有限不代表根高度必须填满。测量至少保留“确定值 / 有限上界 / 无界”与来源，不能把当前 layoutFrame、窗口宽度或临时占位值直接当作长期确定约束。

统一逻辑顺序为：组件有效属性与来源 → 逻辑孩子及真实布局盒 → 基础/自然尺寸 → 主轴分配 → 最终宽度下的内容测量 → 交叉轴/baseline → 定位与绘制。它是跨端合同，不要求 Compose 在同一 measure pass 重复 measure 同一 Measurable；intrinsic、单次最终测量、原生预测与下一帧失效须符合各后端规则。

Text 宽度预算来自该孩子的最终分配，包含兄弟外尺寸、父 padding/border 和 gap 的消耗；不能给 Row 中每段文字都使用完整父宽度作为最终预算。父依赖子自然宽、子又依赖父当前 frame 的环需显式检测。交叉轴先自然测量后 stretch，尊重明确尺寸与 min/max；有限 max 不等于确定 stretch 高度。

后布局纠偏只作为能力受限后端的局部适配：记录所属实例、输入版本、父约束签名和应用来源；同输入幂等，过期回调丢弃，不覆盖显式 width/maxWidth/opacity/visibility。布局协调器批量提交 dirty 祖先，设置收敛/重入保护；不无限注册回调或同步 `performLayout()`。达到上限输出可诊断原因，不通过永久裁剪、隐藏或假零尺寸掩盖问题。

### 11.2 协议 definition 全量替换与内部增量 props 分层

A2UI 1.0 `updateComponents` **对每个列出的 ID 全量替换组件 definition**，未列出的 ID 保留；不是整 Surface 清空，也不是同 ID 字段 patch。官方 `specification/v1_0/docs/a2ui_protocol.md` 明确该规则，`typescript/core/web_core/src/state/component-model.ts` 的 `applyUpdate` 直接替换 properties；Kuikly `runtime/A2UIComponentGraph.kt` 同样使用 `definitions[id] = definition`。省略旧 styles/weight/align 应移除旧 definition 字段，省略 `@metadata` 也会清除旧 metadata；需保留的必填或可选字段必须在新 definition 中重发。

内部投影操作可以是增量 props，但必须由新完整 definition 解析出完整有效快照，再 diff 出更新与 reset 集合；`A2UIAppliedState` 的 `previous + updates` 只属于内部已应用状态，不能使旧 wire 字段复活。不能将所有内部增量操作直接改成 replace，也不能继续仅靠缺键清除后端状态。`updateDataModel` 的数据更新另按原协议处理，不与组件 definition 替换混淆；回归分别断言事实模型、有效属性和实际几何。

reset 需覆盖尺寸/min/max、四边 margin/padding、weight 派生属性、对齐/定位、主题 border、visibility/opacity、文本行数及后布局标记。派生值删除后恢复当前主题/协议默认；无 fallback 才调用引擎的 auto/undefined/reset API，明确 weight 缺省与零值不等价。组件换父、模板重排、相同 ID 重建时同时清除旧父关系、gap 派生、测量缓存和回调。

结构与属性按一次候选更新一致提交，先校验再表达式求值/订阅；Compose 的拒绝策略需保证候选失败不污染已提交布局，DSL 的忽略策略需保证非法字段不产生订阅和 `@call` 副作用。缓存键包含 Surface + 模板实例作用域 + 组件 ID + 输入版本，不能只按共享模板 ID 复用尺寸。

### 11.3 异步资源和复合内容

Image 分别处理两轴都显式、仅宽、仅高、均缺省：用户轴不被加载回调覆盖，未指定轴才按资源比例、variant/主题与最终约束推导；fit 只影响盒内图像。当前 1dp 解码种子是实现细节，不是用户尺寸或完成验收的自然尺寸。图片分辨率的 px 到 dp/pt 换算和资源密度须逐平台确认，不能将所有回调整数统一当 dp 声称跨端一致。

URL/variant/字体/Markdown/输入错误变更均带版本失效；异步返回检查节点仍挂载且输入版本相同。父约束变化即使 URL 不变也要重算自动尺寸。Text 的 Markdown 段落/标题、不可断词、行高/行距/缩进、行数限制和字体缩放均纳入最终宽度测量；字体 token/variant 改变不能只更新绘制。

复合输入与选择控件测量标签、辅助/错误文案及可见内部行；Tabs 根据活动面板更新高度，Modal 内容采用独立 viewport。无法可靠 intrinsic 的 Chart/Table/自定义节点必须声明有限 viewport、默认尺寸或测量回调；明确能力失败，不将零尺寸当成功，也不强迫全部宿主新增公开 styles 字段。

### 11.4 List 内容、viewport 与虚拟化

官方参考 List 是普通内容容器，不声明默认 overflow 滚动；未解析孩子先过滤，不产生 marker、item 或 gap。Kuikly Scroller / Compose Lazy 是后端策略，须明确逻辑列表内容尺寸、宿主 viewport 与滚动轴三个合同。

有界 viewport 可以内部滚动，无界滚动轴不得分配无限 weight；有限交叉轴传播给 item 内容，父 Row/Column 分给 List 的 weight 作用于 List 业务外盒，不传给列表项。避免同轴嵌套滚动或无限测量；新增项、异步图片、方向切换后内容/viewport 均失效，滚动位置按稳定实例身份保留或明确重置。

DSL 当前“自动高度按列表宽度封顶”、Compose 当前“有界即 Lazy”的行为都要独立归类为策略差异，不当作官方要求。优先遵守明确 height/min/max 和宿主约束；是否保留自动封顶需独立决策并验证，不能把宽度倍数硬编码为跨端测量规范。虚拟化不应要求一次测量全部数据来得到精确总自然高度。

## 12. 代码落点、依赖顺序与完成门槛

以下均为本轮只读核对后的待实施任务，不是新增已完成记录。路径相对于 `KuiklyUI-A2UI`；同名 Kotlin 文件按完整目录区分。

| 优先级/模块 | 当前入口与缺口 | 后续完成门槛 |
| --- | --- | --- |
| P0 有效属性/来源 | `a2ui/.../components/A2UIStyleNormalization.kt`、`A2UIComponentSpecs.kt`，`adapter/A2UIProjectionProperties.kt`；已有过滤/末尾样式合并，但父布局与回调仍会改派生值 | 三类字段表、来源、缺省/零值一致；不开放 gap/flex/alignSelf；普通/模板结果相同 |
| P0 更新/reset | `a2ui/.../dsl/A2UIAppliedState.kt` 的 `mergeComponentProps`、`A2UIApplier.kt` 及 `adapter/A2UIProjectionPlan.kt` 仍有属性累加路径 | 完整快照和 reset 集合可表达删除；不破坏消息增量、绑定与自定义宿主合同；换父/重建不残留 |
| P0 Core 能力门槛 | 以实际解析的 Maven Core 或 source 模式为准，确认 `FlexNode` 与布局引擎是否消费 flex/basis/shrink、边框及 reset | 提供引擎实现证据与几何测试；源码路径配置存在不等于当前启用。当前无可用 sibling Core checkout，完整消费能力仍未确认 |
| P1 主/交叉轴 | `adapter/A2UIProjectionProperties.kt` 普通/模板 Row 仍默认 wrap；`dsl/A2UILayoutEffects.kt` 模拟 gap | 在已验证的 shrink/测量适配后迁移 nowrap；窄屏不拆栏、不重复 gap；无隐式增长；Column 默认宽度差异按第 10 节保留 |
| P1 Text 纠偏 | `dsl/A2UITextRenderer.kt` 的 Row 宽度预算仍主要取整个父内容宽，后布局会写 opacity=1；Row 标记与 Column 标记过滤不完全一致 | 使用最终分配预算，尊重显式 width/maxWidth/可见性，清理标记和回调；多 Text/模板/重布局收敛 |
| P1 Compose 实际路径 | `a2ui-compose/.../A2UIComposeLayout.kt` 走普通 Row/Column、weight 或 Lazy；`A2UIComposeFlex.kt` 有独立求解器与选择条件 | 不能仅以 solveFlex 单测通过验收。当前实际 Flex 构造项的 shrink 为 0、basis 取自然/固定值，`flexGrowth` 会按 justify:stretch 补增长，均需按本方案迁移；所有分支几何一致 |
| P1 包装盒/控件 | `dsl/A2UIViewFactory.kt`、各 Text/Input/Media renderer、`dsl/A2UIPropertyPipeline.kt`，Compose Style/组件 Entry | 外盒仅应用一次 weight/margin/border；主题 padding 不泄漏为公开能力；隐藏恢复、定位与裁剪一致 |
| P2 异步媒体 | `dsl/A2UIMediaRenderer.kt` 目前显式 height 防护较完整，但自动图片路径仍可回写 width/height/alignSelf | 四种显式轴组合、资源版本、密度与父约束变化通过；不覆盖用户宽度、不保留种子几何 |
| P2 List/Tabs/Modal | `views/A2UIScrollerView.kt`、Compose List 与复合组件 | viewport 和内容合同落地；动态结构/活动面板/方向/未解析项通过；无无限测量和同轴滚动死循环 |
| P3 全组件/诊断 | 共享模型、DSL、Compose、Android/iOS/OHOS/Web 实际渲染链 | 按第 13 节提交各端实际几何与失效记录；未支持能力标记，不用编译或 DOM 烟测替代布局验收 |

上述 `.../` 分别为 `src/commonMain/kotlin/com/tencent/kuikly/a2ui/` 和 `src/commonMain/kotlin/com/tencent/kuikly/a2ui/compose/`，实施时使用实际完整路径定位。

执行顺序：**P0 来源/reset 与引擎能力 → P1 统一分配/盒模型/纠偏 → P2 全组件动态测量 → P3 官方与各端验收**。Row nowrap 不能孤立先切换，否则原先由 wrap 掩盖的溢出会扩大；Compose 不能只更改纯函数、保留另一路默认 weight/justify 行为。

若 Core 不能表达参考模式的必要能力，优先 A2UI 局部适配或经独立评审的 Core 能力补充，不重写整个 Core/大型投影文件；建立明确能力矩阵（已消费 / 仅透传 / 需适配 / 不支持），并保留严格官方默认与 Kuikly 既定差异的验收边界。

## 13. 新增验收矩阵与交付证据

### 13.1 最低新增用例

| 组别 | 必测组合与判定 |
| --- | --- |
| 权重 | 缺省→正值→0→删除→重新添加；小数总和<1；多项/min-max 冻结；显式尺寸+权重；非直接父；不得把零与缺省尺寸默认判等 |
| 约束/Column 差异 | 确定宽/仅 maxWidth/无界；空容器；父硬约束与 min>max；官方 Column 原始 100% 与主题自然宽对照分开；无权重时间栏不得自动均分 |
| 对齐/间距 | 缺省与显式 start/stretch；删除 align/justify；justify:stretch 不补权重；自然/固定交叉轴；margin+主题 gap+padding+border；RTL 与小数舍入 |
| Text | 单 Text 与多 Text+固定兄弟；长中文、不可断词、Markdown；显式 width/maxWidth/minWidth:0；字体缩放/行数；隐藏和 opacity:0.4 经后布局仍正确 |
| 盒模型/定位 | Text display:contents 的实际文字盒；Card/Button/输入框包装盒；relative 不改变流占位；absolute 双边/明确尺寸/删除定位；overflow 与 transform 不误改主轴分配 |
| 动态/reset | 同 ID 完整 definition 中 styles 省略/空对象/删键、weight/align 省略均清旧字段并恢复默认；未列出的 ID 保留；动态 Text.text 通过数据更新触发测量；内部增量 props 另测 reset；模板重排/重建/换父、主题变化和过期回调 |
| 媒体 | 无尺寸、仅宽、仅高、双显式；加载成功/失败/换 URL/variant；窄父与密度；异步完成后祖先高度更新，用户轴不被覆盖 |
| List/复合 | 未解析项无空 item/gap；有界/无界、横纵/方向切换；滚动位置；无硬编码自动 height 覆盖；Tabs 面板、Modal viewport、控件错误行变化 |
| 字段/生成 | 20 组件严格三类映射、仅六容器 padding、仅 Text 文本字段；非法键无副作用；公开尺寸无百分比；fixed fixture 合法样式与 AI 生成消息完全省略 styles（含空对象）分别验证 |
| 稳定性/性能 | 重复相同布局无累计 margin 或尺寸漂移；限制纠偏 pass；多层嵌套和长列表不无限测量；纯颜色变化不触发布局，资源/字体几何变化正确传播 |

宽度至少包含窄/中/宽三档；普通树与模板实例都覆盖。几何验收记录 x/y/width/height、内容宽、换行数、gap、滚动 content/viewport，比例断言扣除 padding/border/margin/gap 后计算；日程保留自然时间栏（文字+16）、fixed58、右侧 weight、显式 weight:0 和非法 flexGrow 不覆盖合法权重的独立用例，不能把不同语义合并为一个“零增长”用例。

### 13.2 官方对照的两条轨道

1. **协议共同子集**：官方 Basic Catalog 身份、同一 1.0 消息与明确主题/字体/viewport；保留官方原始默认并记录 Column 全宽、Card/List 包装与默认间距等差异。不得给官方 Basic Catalog 强塞 Kuikly styles，也不靠修改 Catalog ID 绕过校验。
2. **Kuikly 扩展几何**：使用 Kuikly Catalog 的合法固定 fixture，通过明确的 Web 适配 Entry/测试样式映射比较尺寸、边距与定位；标记这是扩展对照，不声称原始官方 Catalog 原生支持 styles。日程自然宽主题覆盖须归此轨或单独标识，不能掩盖第 10.2 节差异。

使用真实浏览器，等待字体、资源和响应式更新完成；DOM 测试只证明属性/结构，截图只辅助诊断。记录业务布局盒而非一律 host，容差按字体引擎/密度/像素舍入明确设定；不能给大到掩盖均分、换行或错误主轴比例的容差。浏览器之外仍需 DSL 与 Compose 的真实后端几何，各端记录独立，不用 Android 单端成功代替全平台结论。

### 13.3 发布与验收记录

- 记录日期、代码/依赖版本、所用 Catalog 字节源、主题/字体/viewport、后端/设备、用例与实际结果；本轮文档补齐不新增“运行通过”记录。
- 三类 Catalog 校验、维护源/发布副本同源检查与客户端非法字段策略仍按 `A2UI_CATALOG_STYLES_SPEC.md` 执行。同一 Catalog ID 的字段收紧需协调客户端/服务端/固定资产产物；AI 生成继续完全省略 styles，不为补布局能力改变生成规则。
- Golden 与既有主题失败单列复现和处理，不为布局对齐盲目接受全部基线。编译、单元测试、浏览器几何、原生真机和性能分别列状态。
- 发布前必须完成 P0/P1 必要合同与目标后端验收；未完成的 Core 能力、官方默认差异、List 策略和平台缺口明确列出，不以“已透传属性”或历史日志宣布完整兼容。

## 14. 实施记录与发布门槛（2026-12-26）

本节记录本次代码实施及实际执行结果，优先于第 8/9/12 节的历史状态；**核心布局改造已提交，但全平台几何与发布验收尚未完成**。不把待执行矩阵或参考浏览器单端成功写成完整官方像素兼容。

### 14.1 已提交的代码阶段

| 阶段 | 提交 | 实施内容 |
| --- | --- | --- |
| 规划基线 | `64e53be` | 固定官方源码/包基线、精简样式合同和 P0～P3 执行门槛 |
| P0 快照/reset | `790ccc7` | 新增内部 `A2UIPropertyPatch`；完整重投影与局部 patch 分层；删除键进入 reset 集合，物化/已应用状态不复活旧值；尺寸 auto、margin/padding、定位、绑定 token、visibility/opacity reset |
| P1 DSL/外盒 | `9609d88` | 普通/模板 Row/Column 统一 nowrap、start/stretch；仅逻辑直接父解释 weight，保留零值来源；复合外盒承接 weight/显式尺寸/定位/margin，内盒保留主题；新增 A2UI 局部有限轴分配、收缩/min-max 冻结、自然与确定约束区分；Text 使用最终宽度，移除隐藏后写死 opacity=1 的旧纠偏 |
| P1 Compose | `e20966f` | ComposeLinear 全部进入同一 MeasurePolicy；weight 缺省/零/正、零 basis、小数 grow<1、缩放 shrink、min/max 冻结、absolute 排除和 physical relative 定位统一；每个 Measurable 最多一次最终 measure，intrinsic 不可用时明确能力失败；增加实际 MeasurePolicy 回归而非仅纯函数 |
| P2 DSL 动态测量（部分） | `bfca96b` | DSL 图片按显式轴、资源比例与父约束更新，版本/实例检查防旧闭包写入；取消 DSL List 宽度倍数封顶，增加内容/viewport 与分配阶段接口、方向/边框回归；Text 外部纠偏 next-tick 合批。List 阶段接口尚未接入实际属性/分配路径，Compose Image/Lazy 的 P2 改造不在此提交内 |

本次未改 Catalog Schema、公开 styles 或 AI 生成规则，也未替换整个 Kuikly Core。原生 border 除视觉属性外已同步到 `FlexNode`，内容预算只扣一次，不能再通过加 padding 模拟同一边框。

### 14.2 Core 能力核验与适配边界

核验本次解析的 `com.tencent.kuikly-open:core:2.30.0-2.1.21` sources 归档，不依赖未启用的 sibling source checkout：

| 能力 | 实际核验结果 | A2UI 处理 |
| --- | --- | --- |
| nowrap / 默认对齐 | `FlexStyle` 默认 nowrap、alignItems stretch、flex=0；`FlexNode` 消费方向和对齐 | 投影显式设置协议默认，删除字段可恢复 |
| 单值 flex | `LayoutImpl` 仅对 relative 且 flex>0 的子项按剩余空间/总 flex 分配 | 保留 wire 权重来源，在 A2UI 局部分配后将实际参与项的引擎 flex 置零，避免第二次增长 |
| shrink / basis | `FlexStyle` 没有独立 shrink/basis，不能靠透传字段获得 CSS 简写语义 | DSL 局部求解，Compose 单一 MeasurePolicy；不新增公开 styles 字段 |
| border | Core 支持 `setBorder` 与布局边框空间，但 `Attr.border` 只写视觉字符串 | PropertyPipeline 同步布局 border，媒体/文本/List 预算读 fallback |
| natural Text | 使用后端文字测量和最终分配宽度；DSL min-content 探针支持常见 Latin/CJK 断行 | 探针不是完整 Unicode line-break 实现；缺可靠 native measurement 时保留自然最小值并诊断，不声称所有字体/语言完全等同浏览器 |

保留第 10.2 节 Kuikly 日程自然 Column 与官方默认 width:100% 的显式差异。List 的 Scroller/Lazy 仍是 Kuikly 后端策略，不声称官方默认滚动；Tabs/Modal/Chart/Table 的既有专用视口与组件实现没有被本次完整重写，仍须按第 13 节执行动态几何验收。

### 14.3 本次实际验证

| 验证 | 结果与证据 |
| --- | --- |
| DSL 完整 Android 单元回归（补充包装盒测试前） | 640 项，638 通过、2 失败；历史运行日志 `build/layout-final-junit.log`。布局/reset/媒体/List/控件/重放专项通过，完整任务退出码为 1，不能记为全绿；后续专项运行会覆盖同目录 JUnit XML，不能将其混作当时全量结果 |
| 包装盒交付补充 | `6cc2208` 新增 `A2UIWrappedControlLayoutTest` 的 3 项真实 adapter 消息回归，连同既有 `A2UIWrapperRefreshTest` 的 3 项按精确类名执行，6 项全部通过、退出码 0；日志 `build/layout-wrapper-handoff.log`。覆盖普通外盒尺寸/权重 reset、空标签绑定、普通/模板一致性、重建清旧值及直接模板 CheckBox 删除外盒；尚不代表五类型/Modal 完整矩阵 |
| Compose 完整 Android 单元回归 | 201 项，0 失败；同一最终日志及 `a2ui-compose/build/test-results/testDebugUnitTest/` |
| Web 源码编译 | `settings.web.gradle.kts` 下 `:a2ui:compileKotlinJs`、`:a2ui-render-web:compileKotlinJs` 通过；修复 common Kotlin 使用 Java-only `putIfAbsent` 的问题 |
| iOS 源码编译 | `:a2ui:compileKotlinIosSimulatorArm64`、`:a2ui-compose:compileKotlinIosSimulatorArm64` 通过；未执行 iOS 设备/模拟器几何测试 |
| OHOS 源码编译 | 已尝试，依赖解析失败：当前 open Core/Chart 坐标无匹配 ohos_arm64 variant；另有既有 KSP/KBA 版本警告。未通过源码编译，不改 Maven 渠道或伪造 target 绕过 |
| 官方 React 真浏览器参考 | `@a2ui/react` / `web_core` 0.16.1、React 18.3.1、Vite 6.4.6、Playwright 1.56.1、Chromium 141.0.7390.37；320/600/960 三档，共 27 项，27 通过。真实 `MessageProcessor` + Basic Catalog + `A2uiSurface`，包含文字有效 span、权重、删除、justify 与官方 Column 全宽/自然主题差异 |
| 当前 SDK 与官方双端几何 | 未执行；官方报告明确 `official-reference-only`，不得将旧 dist 当作本次 DSL 运行产物 |
| Android 真机几何 | 新增普通/模板、自然/fixed58/零权重、1:2、更新/reset/透明度、border 矩阵。22061218C / Android 14 已尝试；先暴露测试宿主 Pager ID 与设备休眠问题，修正查询/等待并唤醒后单项仍超时，未通过。结果见 connected JUnit XML、`build/layout-android-device.log` 和 `build/layout-android-single.log`；没有降级断言或将超时标为通过 |
| Web npm 既有 Node 测试 | 4 项，3 通过、1 失败：未修改的 travel fixture 数量期望 64 与实际 69 不一致；不能将该测试记为全绿 |
| Git/静态检查 | 每阶段独立 commit；`git diff --check` 通过，编辑文件无新增 IDE 诊断；未 push |

官方参考的可重复入口是 `a2ui-render-web/npm/test/geometry/playwright.config.mjs`，通过 `A2UI_REFERENCE_NODE_MODULES` 指向已有、版本匹配的参考依赖目录，再运行 npm 的 `test:geometry:official`；缺依赖或版本不匹配明确失败，不依赖本机绝对路径。报告写入该 npm 目录的 `build/geometry/official-reference.json` 与 `playwright-report.json`，附包版本、源码指纹、浏览器版本、主题/字体、wire 输入与实际盒矩形。没有把机器生成的大型几何报告或构建缓存提交为源码。

### 14.4 未关闭的验收项

1. **Golden 漂移**：改造前 `77cbfb7` 在临时独立工作树复现 236 条漂移，本次为 247 条；其中新增线性标记、默认对齐/nowrap 和复合包装盒属于本次输出变化，不能把所有当前漂移都说成历史问题。需要逐案例审查后更新，不盲目接受基线。复现日志保留在 `build/layout-prechange-validation.log`，临时工作树已清理。
2. **主题对比度**：改造前与本次均复现 `button_primary_title/button_primary` light 对比度 2.792658162422104，低于测试门槛 4.5；本次未改主题颜色来掩盖失败。
3. **设备验收阻塞**：Android instrumentation 的宿主初始化/线程与清理超时需单独定位；当前不能声称新日程真机几何已验证。iOS/OHOS 几何、Compose 真机矩阵及长列表/字体性能矩阵也未完成。
4. **平台依赖与新产物**：OHOS 需要真实可用的 Core/Chart target 依赖；Web 需要用当前源码构建 SDK 再执行双端几何。不能用跨渠道取包或陈旧 npm 产物代替验证。
5. **合同边界**：DSL min-content 的 Unicode/可替换元素差异、无 intrinsic 的复合/自定义节点、触摸/无障碍隐藏语义和定位/溢出全矩阵仍需提交逐端证据。第 13 节完整矩阵是发布门槛，不因本次编译与单元测试成功自动勾选。
6. **Compose P1/P2 缺口**：显式 min:0 / 零 basis 下的 padding+border 外盒最低尺寸尚未独立求解；有限非确定父轴被 min 撑大后的 grow 与 DSL 保守 grow=0 不一致，官方共同子集 27 项没有覆盖该扩展组合；min>max 仍按现有 Compose standard 拒绝，跨端政策待统一。Compose Image 的取消/挂载交付机制是既有代码，不等于本次完成四轴/比例/密度/父约束合同；Lazy content/viewport、方向/稳定滚动位置与横轴 stretch/max 也尚未完整改造。不得把 DSL 媒体专项成绩记入 Compose。
7. **DSL List 接入缺口（补充只读核验）**：当前 `A2UIScrollerView.updateViewportConstraints` 与 `setAllocatedViewportHeight` 仅定义在 Scroller 文件；实际 `A2UIPropertyPipeline.applyScrollerProps` 没有调用前者，`A2UILayoutEffects.allocate` / 派生恢复没有调用后者。因此直接测试阶段入口通过不能证明生产路径能保护 weight:0 的已分配 viewport 或区分同值显式高度。后续接入时传入完整有效来源，恢复时清标记、分配时设置标记，并新增经真实 Applier/父 Column 分配的几何测试；不能只靠手工调用接口验收。
8. **媒体来源与 fallback**：当前 ratio 避免混用 raw resolution 单位，但绝对资源自然尺寸/density 未完成。若 native 旧请求通过当前 handler 且 payload 无 src/request token，renderer 的输入版本无法严格判断请求来源；需宿主返回源身份或取消合同。媒体/List 的 padding side/ALL fallback 也需与统一盒模型核对，不能用已有 border fallback 成绩替代。
9. **复合组件矩阵**：补充包装盒 6 项验证关闭普通/模板 TextField/CheckBox 的基础消息回归缺口；DateTimeInput/Slider/Button checks 五类型一致性、Modal 包装及实际原生控件盒几何仍待独立测试。交付样例未落盘/未执行前不计为测试通过。

结论：关键 P0/P1 及部分 DSL P2 代码已分步提交；P3 提供可重复官方参考、补充包装盒回归与尚未通过的设备测试。Compose P2、DSL List 实际阶段接入及上述能力/平台验收未完成，不能称完整实施或“全平台完整官方兼容”。后续以本节的真实结果继续执行。

### 14.5 Kuikly Page 首帧截断回归修复（2026-12-27）

本次针对 `androidAppForKuiklyPage` 的卡片城市竖排、折后价竖排、自定义浅绿区域及 Text/Modal/TextField/Slider/DateTimeInput 的右侧截断，不改 fixtures 或公开 styles。

- **挂载时序根因**：`A2UISurfaceDSLView.createFlexNode` 内立即 flush buffered messages 时，父容器尚未完成插入 Flex 树，surface 无真实内容宽，测量退回整个 page width；父 padding/Card 内边距下会产生过宽的初始派生尺寸。改为当前 Pager 完成真实布局和推帧后 flush，桥接实例身份检查避免销毁后执行。
- **错误二次布局根因**：此前 `setFrameToRenderView` 把每个首帧宽高写入 style，再执行不经过 A2UI 协调器的 `calculateLayout(null)` 并递归推帧，破坏父约束/文字最终预算，Core 与 A2UI 分配互相覆盖。普通 Kuikly Page 不再冻结 frame 或执行该路径；真实宽度改变后仅合批调用共享 Applier 重布局。Compose interop 显式设置 `externallyManagedLayout=true` 保留独立外部 frame 合同，不能以类型/尺寸猜测外部布局。
- **额外输入框根因**：真机矩阵发现 Card 下的原生多行输入框超出外盒约 2dp。Core TextArea 在双轴已分配时直接返回 layout border-box，而 Core 引擎将 measure 结果当内容盒再次加 padding/border。新增 `A2UITextAreaView` 仅适配该确定分配分支，扣除一次 inset；自然测量、原生控件类型、事件与校验合同保持不变。
- 首个修复提交为 `81649e9`，输入框修复与真机矩阵提交为 `0497e7a`；新增 `A2UIEmbeddedLayoutRegressionTest` 最终 9 项覆盖真实嵌入生命周期、父 padding 变化、原生测量最终原文及正式 assets 的首帧边界，均通过。并保留现有 wrapper/replay 专项。
- **实际真机验证**：22061218C / Android 14，在 `androidAppForKuiklyPage:connectedDebugAndroidTest` 精确运行 `A2UIEmbeddedClippingTest`，8 项全部通过、退出码 0：卡片深圳/北京横排、Text、Modal、TextField、Slider、DateTimeInput、自定义折后价、自定义 MyA2UIView。检查真实原生子视图的左右边界，不以 DOM/编译代替几何；首次矩阵 7 通过/1 失败暴露多行输入框问题，修复后完整重跑 8/8。
- 最新全量 DSL 652 项，650 通过，仍仅主题对比度与 247 条 Golden 漂移两项既有失败；Compose 201 项全部通过。日志 `build/layout-embedded-full.log`；Web 共享/renderer JS 编译与 iOS simulator 源码编译通过。IDE Android test 依赖索引有未解析提示，但实际 Android test 编译和真机运行通过，不据此改动测试依赖。
- 真机 XML 位于 `androidAppForKuiklyPage/build/outputs/androidTest-results/connected/`，9 项单测与跨端构建日志为 `build/layout-embedded-regression.log`、`build/layout-embedded-web.log`、`build/layout-embedded-ios.log`。本次成功是 Kuikly Page 嵌入路径，不将其记成此前独立 `androidAppForTest` Surface、Compose Owner 或全平台矩阵已通过。第 14.4 节其它缺口继续保留。

### 14.6 Compose Page 空白回归修复（2026-12-27）

代码提交 `63e7906`。`androidAppForComposePage` 的九个示例和六个复刻页面是宿主 Composition 内的纯 `A2UIComposeSurface`，没有使用 `A2UISurfaceDSLView`；因此本次不撤回第 14.5 节嵌入修复，也不改路由或改回 DSL。

实际设备复现发现两个叠加问题：

1. `A2UIComposeSurface` 外层 Box 默认不传递宿主 min constraints，`fillMaxWidth` 已分配的确定宽度被根组件看到为仅有限 max。无界高度下，线性 policy 优先尝试 intrinsic；Lazy/BoxWithConstraints 等无 intrinsic 能力的实际组件因“交叉轴非 min=max”检查报 `A2UI Compose cannot determine natural content height; provide explicit dimensions or a bounded viewport`，中断整页布局。
2. policy 没有直接实现四种 intrinsic，Compose 默认 intrinsic 会以模拟 Measurable 再执行完整 policy；多层 Column/Card/Text 反复触发 basis/auto-min/cross 的 native intrinsic。仅放宽有限交叉轴检查不足以修好空白；设备 Context 线程栈显示仍在 `TextStringRichNode.minIntrinsicHeight/maxIntrinsicWidth` 与 policy 嵌套求值中，10 秒仍没有产生“单步”按钮。不得把纯协议成功或控制栏存在当内容正常。

修复合同：

- Surface Box 显式 `propagateMinConstraints=true`，仅传播宿主真实分配，不将所有有限 max 伪装为确定尺寸。
- 无界主轴、明确交叉轴的非绝对普通流直接执行一次最终 measure，复用 Placeable 尺寸，不重复 auto-min 探针；没有 intrinsic 但有实际有限 viewport 的合法分支可回退到同一单次测量。仍需主轴重分配/绝对定位或双轴不确定的节点保留能力检查，不返回假零、不吞异常。
- Row/Column policy 显式实现四种 intrinsic，直接处理 gap/margin/min/max/权重与 absolute 排除；无界交叉 intrinsic 直接求子尺寸最大值，不调用完整 measure policy。24 层 Column 的四种查询总共只询问叶子 4 次，避免递归完整求解增长。

实际验证：

| 验证 | 本轮结果 |
| --- | --- |
| Compose 全量单元回归 | 207 项，0 失败；新增有限宽无界高、明确宽度零 intrinsic/单次 measure、自然宽不强填及 24 层 intrinsic 测试 |
| 实际九个示例业务内容 | 22061218C / Android 14，精确运行业务内容/重建、八页触摸更新/重建、天气页三个 instrumentation 用例，3/3 通过。八页逐个验证真实业务节点非零宽高并重建后仍可见；天气页验证 15° 与数据更新，不是仅判定控制栏 |
| Compose App 全部设备矩阵 | 18 项，16 通过、2 失败，日志 `build/layout-compose-final-device.log`。六个复刻页面包括 Table/Chart 已通过；残留为 accessibility `ACTION_CLICK` 激活“单步”失败、外部音频播放等待 Pause 失败，均不是页面内容空白证据，未降低断言或修改音频策略使矩阵全绿 |
| Kuikly Page 回归 | 本轮重跑 8 项首帧截断真机矩阵全部通过，日志 `build/layout-compose-kuikly-regression.log` |
| 跨平台源码 | Compose iOS Simulator Arm64 源码编译通过，未替代 iOS 真机几何验收 |

本轮最终单测日志 `build/layout-compose-final-unit.log`、业务内容设备日志 `build/layout-compose-business-device.log`；全量设备与专项运行会覆盖同目录 connected XML，分别以对应日志记录追溯。第 14.4 节的媒体/Lazy/全 CSS 能力缺口仍保留；本轮仅关闭纯 Compose 页面测量空白与实际路由可见性回归。

### 14.7 Live Invitation Builder 截断与更新闪动修复（2026-12-27）

修复提交 `4789a4e`。目标为 `androidAppForTest` 第 15 张正式示例卡片，维护资产 `src/main/assets/v1_0/a2ui_examples/live-invitation-builder.json` 保持不变，未修改 Catalog 或强塞 minWidth 样式。

根因及处理：

1. **预览超界**：编辑列和预览列均为 weight:1，但自动最小宽度把可以换行的 ChoicePicker 行按所有选项宽度之和计算，连同日期控件自然内容造成两列最小宽总和超过父宽。正式资产回归复现 main.width=375、preview.x=211、preview.width=204，右边界超出约 40dp。可换行行现在按最大项的最小内容宽计算，而不是不可换行的总和；nowrap 项维持原逻辑。日期标签也只使用图标后实际剩余宽度，不以整段 ISO 字符串撑宽控件。
2. **Z 和对齐**：Z 是 wire ISO 时间的 UTC 标记，不是多余的协议数据；旧日期控件把包括秒/时区的 parsed.time 原样显示。本次显示为 date + HH:mm，保留原始 ISO 的秒、fraction、Z/offset 用于绑定/Picker，既不删 wire 时区也不擅自转换到设备时区。内部行改为水平起始、垂直居中，与同组输入框一致；单行文字在窄列允许合法省略，不再靠水平居中或溢出显示。纯日期展示规则不变。
3. **闪动**：每次数据更新恢复派生尺寸后，协调器的 natural pass 和后续最多四次分配纠偏都调用宿主 `onLayoutView()`，向 native 发布中间 frame 与内容高度，外部 ScrollView 随之反复 requestLayout。重复相同输入单测捕获高度 1000→900 多次交替。新增 Host `measureLayout` / `commitLayout` 合同；独立 A2UIPager 中间 pass 只计算 Flex，协调器收敛后一次发布最终几何/高度。其他宿主默认实现保持原有行为，不撤回 Kuikly Page/Compose 既有布局修复。

验证证据：

- 新增 `A2UILiveInvitationLayoutTest` 4 项全部通过：初始与 name/date/location 更新的预览边界，图片完成与 320/375/480 三档 viewport，日期 HH:mm 展示/原始 ISO 精度及偏移保留/起始对齐，以及重复布局不报告中间高度。日志 `build/layout-live-invitation-unit.log`。
- 新增 `A2UILiveInvitationDeviceTest` 在 22061218C / Android 14 的真实 `androidAppForTest` 正式资产通过。验证 Core/native Card 宽度一致、输入后预览标题确为 Autumn Gala、先打开合法 Picker 再回写 ISO 日期、地点切换后预览确为 Location: garden；同时检查编辑后 Card 原生实例不重建及原生宽度不出现中间跳变。日期控件原文不含 Z；原生窄列单行省略是允许的展示策略。日志 `build/layout-live-invitation-device.log`，设备 XML 位于 `androidAppForTest/build/outputs/androidTest-results/connected/`。
- DSL 全量 656 项，654 通过；仍仅原有 247 条 Golden 漂移和主题对比度两项失败。Compose 全量 207 项全部通过；iOS 共享源码及 Web 共享/renderer JS 编译通过。日志 `build/layout-live-invitation-final.log`、`build/layout-live-invitation-web.log`，未把源码编译记为跨端真机几何。
- `androidAppForKuiklyPage` 原有 8 项截断真机回归重跑全部通过，日志 `build/layout-live-invitation-kuikly.log`。未改示例输出、吞异常或通过重新创建整个卡片掩盖中间布局。

本节关闭独立 Surface 该正式资产的边界与更新稳定性回归，不等同于第 14.4 节所有平台/媒体/Lazy 能力全部完成。

### 14.8 MyA2UIView 原生内滚文字越界修复（2026-12-27）

修复提交 `aad9c91`，仅修改 `androidAppForKuiklyPage` 的 `MyA2UIView` 原生绘制及新增设备测试，不改 Core、公开 overflow 合同、页面 Scroller 工厂或第 14.5 节首帧宽度策略。

- **实际根因**：正式 `02_my_view` 目录的 typed-binding 示例中，自定义组件为固定高度的 FrameLayout，内部含原生 ScrollView 和多段文字/编辑控件。设备层级显示 `MyA2UIView.clipChildren=false`、`clipBounds=null`，而外层 `KRRecyclerView` 已有正确的 viewport clipBounds。渲染层关闭 native ViewGroup 子裁剪后，原生内滚文字能够画到组件本地顶部以外；不是父尺寸分配错误，也不是外层 viewport 缺失。首次像素回归在组件上方 23px 区域检测到 5656 个不同像素，外层滚动的固定标题区保护测试通过。
- **修复**：在该原生组件的 `dispatchDraw` 使用 Canvas save → 本地 scrollX/scrollY + width/height 的 clipRect → super → finally restore，显式保护自有滚动内容边界。不能只在构造时设 clipChildren=true，因为渲染层后续可再关闭它；也不对全部 A2UISurface 强制 hidden，避免裁剪其它组件合法溢出或改变滚动手势。保持原生输入、同源绑定、内滚范围、外层滚动和实际组件尺寸不变。
- **真机证据**：新增 `A2UIMyViewScrollClippingTest`，22061218C / Android 14。内滚 60/120/180/60/0 多位置与反向回顶时，比较隐藏该组件前后的上方兄弟文字区域像素，越界差异为 0；确认 panel 实际 scrollY、组件宽度不变、原生编辑标题仍存在。外层上滚时比较固定 Page 标题区，滚动内容没有覆盖。两项均通过，不以 frame 在界内代替绘制裁剪验收。
- **相关回归**：两项滚动像素 + 原有八项首帧边界真机专项共 10 项全部通过，退出码 0，日志 `build/layout-my-view-scroll-targeted.log`。此前扩大到 13 项时，另外两项旧 `A2UICustomDSLScrollTest` 在“List 必须真正溢出”前置断言失败，未进入边界手势验证；不将它们记为通过，也没有修改无关 List fixture 或弱化断言。完整日志 `build/layout-my-view-scroll-final.log` 保留。

修复前/后两项复现日志分别为 `build/layout-my-view-scroll-repro.log`、`build/layout-my-view-scroll-fixed.log`；connected XML 位于 `androidAppForKuiklyPage/build/outputs/androidTest-results/connected/`，后续专项会覆盖先前 XML，应同时保留对应日志。本轮关闭该 App 原生组件内滚绘制越界，不宣称其它平台或所有自定义视图自动获得裁剪语义。

### 14.9 NativePage 自定义组件独立裁剪修复（2026-12-27）

修复提交 `a4ec9f5`。`androidAppForNativePage` 有独立的 `CustomComponentDemoActivity.kt` / `MyA2UIView` 实现，第 14.8 节的 KuiklyPage 修改不会自动覆盖它；本轮仅补齐该 App 的原生组件局部绘制裁剪和设备测试。

- **独立复现**：通过正式 `a2ui_custom_components/02_my_view` 入口加载 typed-binding 编辑组件。该页面外层是 Android 原生 ScrollView，而不是 KuiklyPage 的 KRRecyclerView。修复前两项像素测试中，外层滚动固定标题区保护通过，内滚测试失败：组件上方 `Rect(48, 457 - 1032, 480)` 检测到 5656 个差异像素。组件缺少独立绘制裁剪，使内部滚动文字能够越过自身边界；不能以另一 App 的验证替代这里的复现。
- **局部修复**：在 NativePage 自己的 `MyA2UIView.dispatchDraw` 中增加 Canvas save → 组件本地 scrollX/scrollY + width/height 的 clipRect → super → finally restore。保持原生编辑控件、绑定 token、模型更新、触摸拦截及组件尺寸不变；不更改 Core、全局 Surface 裁剪、父滚动容器或前轮布局宽度策略。
- **像素回归**：新增 `MyA2UIViewScrollClippingTest` 两项，验证内部滚动不覆盖上方组件、外层页面滚动不覆盖固定标题。内滚覆盖 60/120/180/60/0 多位置和反向回顶，比较正常绘制与临时隐藏目标组件后的上方区域像素，断言越界差异为 0，并确认真实 scrollY、组件宽度不变和原生编辑标题仍存在。比较区域必须非空且在 root 内，隐藏后的 visibility 会恢复，不用几何边界代替实际绘制验收。
- **真机结果**：22061218C / Android 14 上，两项新增像素测试和既有 `MyA2UIViewBindingTest.nativeInputsWriteFiveTypesAndMirrorModelChanges` 共 3 项全部通过。绑定回归覆盖 String、Number、Boolean、StringList、JSON 双向输入与模型镜像、无效 JSON 和 null 清除。connected XML 明确记录 `tests=3, failures=0, errors=0, skipped=0`，不将专项结果扩大为全平台或全量测试通过。

修复前/后日志分别为 `build/layout-native-my-view-repro.log`、`build/layout-native-my-view-fixed.log`；设备 XML 位于 `androidAppForNativePage/build/outputs/androidTest-results/connected/`。代码与测试、验证文档分别提交，不推送。
