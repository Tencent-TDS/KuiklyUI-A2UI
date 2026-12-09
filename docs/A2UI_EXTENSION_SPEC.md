# KuiklyUI-A2UI 组件与函数扩展规范

## 1. 能力归属

- 官方 A2UI catalog 原样保留，不增加 Kuikly 属性、组件或函数。
- `catalogs/kuikly_a2ui_catalog_v1_0.json` 是 KuiklyUI-A2UI SDK 的完整能力契约：包含官方基础组件和函数、带 Kuikly `styles` 等属性的组件变体、Chart 等内置扩展组件，以及内置扩展函数。
- 不增加 `kuikly_a2ui_catalog_ex_v1_0.json`。一个 Kuikly catalog 不意味着实现集中到一个文件。
- 通用、体积可控、无业务依赖且跨端可用的能力由 SDK 内置。业务专属能力由宿主通过 SDK 注册接口安装，并使用业务自己的 catalog ID。
- 业务使用内置能力时不需要额外注册；SDK 在初始化阶段完成安装。
- 内置 Chart 支持饼、环形、折线、面积、柱状、散点和雷达七种图表，默认启用入场动画和数据更新重播；可通过 `options.animation.enabled=false` 关闭全部动画，或 `animateDataChange=false` 仅关闭数据更新重播。专业股票及高级图表不支持；支持范围、动画限制和数据契约见 `A2UI_CHART_DESIGN.md`。
- 内置 Table 采用共享 Core 文本及 Scroller：列 `title` 必填，`width/align/type` 可选，行采用二维字符串数组。未指定宽度按父容器实际可用宽均分且自动列至少80；表宽不足时全列均分余量；未指定对齐按 text/number/boolean 默认左/右/中对齐。默认行高44，内容不足320时收缩，否则表体滚动，`minColumnWidth/maxHeight` 可选覆盖。保留表头、展示配置、顶层绑定和标准 action；无行选择、选择回写、行对象或 `key/field`。首版无排序、分页、编辑、富模板和虚拟化，详见 `A2UI_TABLE_DESIGN.md`。

## 2. 契约与身份

- catalog 遵循 A2UI 1.0 格式，显式声明 `protocolVersion: "1.0"`，维护组件、函数及其联合定义。
- 使用 Kuikly catalog 作为 surface 默认值时，基础组件变体、Chart 和 Table 无需逐项指定 `@catalogId`。
- 使用官方 catalog 作为默认值时，Kuikly 组件通过组件级 `@catalogId` 选择 Kuikly catalog。
- 组件和函数按 `(catalogId, name)` 精确寻址，不跨 catalog 回退。函数遵循自己的 `catalogId` 或 surface 默认值，不继承组件的 catalog。
- catalog 只用于服务端生成和离线严格校验。客户端只维护能力名和实现映射，不加载 catalog JSON，不打包 schema，不执行运行时 schema 校验。
- 注册能力名不等于完成实现。只宣告实际安装且可执行的能力，不借助任意消息元数据获取新能力。
- 同名基础变体复用基础渲染实现，官方契约与增强契约保持独立。

## 3. 内置实现隔离

- 内置扩展放在独立的 `extensions/` 区域，基础层只依赖通用实现接入接口，不导入具体扩展库类型。
- 扩展描述只包含能力身份、视图创建、类型保留的属性应用、默认布局和生命周期；不包含 JSON schema。
- 结构化对象和数组直接进入共享 Kotlin 实现，不通过 `toString()` 模拟 JSON。
- 布局、数据依赖跟踪、消息生命周期、action、函数权限及可信用户激活复用基础链路。
- 不向基础 mapper、基础组件名单或函数求值分支逐项加入扩展特判。
- 第三方产物以 `implementation` 依赖。第三方类型不泄漏到基础协议模型和公开 SDK API。
- 剥离扩展应只涉及其实现、依赖、安装清单、catalog 条目和专属用例；不要求重写基础组件。

## 4. 安装、冲突和函数

- SDK 在能力协商及首批消息处理之前安装内置扩展。安装必须幂等，避免重复事件绑定。
- 内置成员不允许业务静默覆盖；业务使用自己的 catalog ID。外部注册 API 保持原有用途。
- 内置扩展函数独立实现，登记准确的返回类型、允许调用方和用户激活要求，复用既有函数分派与权限保护。
- 本地 catalog 函数遵守当前同步执行接口；异步业务访问使用既有 agent RPC，不为 Chart 新增网络逻辑。
- 新增扩展函数以实际需求为依据，不为完善清单而添加无用途函数。

## 5. 维护与验收

- Android/iOS 与 OHOS 两套构建配置同步维护。
- SDK 能力清单与 catalog 定义、实现安装保持一致；官方 catalog 不因增强实现而改变。
- 回归覆盖身份隔离、增量更新、属性清空、生命周期、事件与布局。新增能力不得通过重置 Golden 基线消除回归。
- 同一 catalog ID 的能力演进需考虑客户端版本；当前安装能力应真实反映当前 SDK，不擅自升级发布版本。
- Icon 名称与顶层 size 的历史问题仅登记在 `TODO.md`，不在 Chart 工作中修改。
