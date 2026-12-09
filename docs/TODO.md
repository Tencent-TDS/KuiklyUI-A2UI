# 待办事项

## Icon 契约与实现一致性（本次不修改）

- [ ] 复核 Kuikly catalog 放宽 `Icon.name` 的范围。官方字符串名称有枚举；Kuikly 当前移除了枚举。区分“替换官方图标资源”和“新增业务名称”，前者不必扩展官方契约，后者应明确业务注册和未知名称行为。
- [ ] 复核 `Icon.size`。`scripts/validate_v1_0_catalogs.py` 已声明非负数值 size，但当前共享渲染链路未发现将其映射为宽高/字号的专门实现。决定删除未落实声明，或明确语义并补齐创建、增量更新和模板实例化处理。
- [ ] 若保留 size，明确与 `styles.width/height`、文字模式字号及图片模式尺寸的优先级，补充三端回归。
- [ ] 复核全局图标图片注册开关及官方/Kuikly catalog 的资源替换边界。本次不调整 Icon catalog、注册 API 或渲染行为。

## Chart 后续能力

- [x] 确认公开仓库 Chart 1.4.0 发布产物：Android/iOS 使用 `1.4.0-2.1.21`，OHOS 使用 `1.4.0-2.0.21-KBA-010`，仓库为 `https://mirrors.tencent.com/repository/maven/kuikly-open/`。隔离 MavenLocal 验证了 Android 全量单测、iOS ARM64/Simulator ARM64 framework 链接和 OHOS ARM64 shared library 编译链接。
- [ ] 验证真机绘制、点击命中区域、release 包及原生链接产物的体积增量。已完成公开产物的 Android 真实 Core 生命周期/action 回归、iOS 两个 ARM64 target 和 OHOS ARM64 链接，Core 仍为 2.30.0；链接通过不等于设备视觉验收。
- [ ] 定义稳定的选点结果绑定与原始数据 ID 映射，避免图例过滤后的底层索引被误认为原始索引。
- [x] 支持雷达图：维度与系列对象、顶层绑定、动态数据与维度更新、清空、图例和标准点击 action 已实现并验证。
- [ ] 评估视口控制、选择双向绑定和本地下钻，只有完成实现和验证后才加入 catalog。
- 专业股票及高级图表不支持，不列为后续能力待办。
- [ ] 明确同一 Kuikly catalog ID 增加成员时的客户端能力版本策略。

## Chart 动画

- [x] 接入七类图表的 `options.animation`：默认开启入场及数据更新重播，可显式关闭；仅 auto/none、非负有界时长、四种缓动。复用公开 1.4.0 动画 API，不新增基础渲染分支或客户端帧泵。
- [x] 响应式完整列表替换、重复数据不重播、先卸载再发布重建数据、首次空数据等待、清空取消和重新填充入场；增加七类演示的动画开关、数据更新和清空按钮。
- [x] 2026-12-07 直接修改 `KuiklyChart_etk` 的动画首帧源码：初始进度 0、start 同步输出 0、图表启动延后到依赖收集结束，并保护取消/重播/销毁重入。
- [x] 直接修改上游直角图交互取消：ChartAnimator.finish 停止调度并落到最终进度；触摸和视口交互取消复用，卸载保持静默 dispose。
- [x] 2026-12-07 上游发布 1.4.1 并升级 SDK：Android/iOS 使用 `1.4.1-2.1.21`，OHOS 使用 `1.4.1-2.0.21-KBA-010`。公开 source JAR 已确认包含首帧、交互 finish 和帧泵修复；不再依赖临时本机产物。设备首帧和触摸命中仍需验收。
- [x] 修复 `/radar` 对象更新使用内部 keys 而非写入 path 导致绑定漏刷；Demo 更新只写五维系列、清空保留维度，动画开关不写数据。补充同实例雷达 Canvas/重播回归。
- [ ] 上游将雷达维度纳入动画变化检测；目前只有系列变化保证按配置重播，单独维度变化不作重播承诺。
- [ ] 验证三端动画首帧、连续流式更新、播放中点击/尺寸变化、离屏/后台和系统减弱动态效果。已通过三端 SDK 编译链接和真实 Core 帧调度/卸载测试，不等于真机视觉与交互验收。

## Table 首版与后续

- [x] 保存 `A2UI_TABLE_DESIGN.md`，以 harness Table leaf 为单写源合入现有 Kuikly catalog，官方和 Icon 定义不变。
- [x] AI 生成友好：只要求列 title 与字符串矩阵，width/align/type/行高均可省略；恢复可选 type 默认整列 text左/number右/boolean中对齐，显式align优先。
- [x] 自动列均分实际父宽且至少80，表宽不足时全列均分余量；默认行高44，短表按内容收缩，长表限高320滚动，可通过 minColumnWidth/maxHeight 覆盖，显式styles.height保留固定模式。
- [x] 删除行选择、rowKey/selectedRowKeys、列key/field、selectionMode/selectedRowColor；保留展示 options/styles/weight、顶层绑定、标准 action、统一列宽、表头、横纵滚动与按位置复用。
- [x] Demo 构造短表、窄表、指定宽度不足父宽、长表四例；241 个 SDK 测试、46 个契约/生成包装/架构测试、70 个严格 schema 用例及7个物化测试通过。Android Demo、iOS ARM64/Simulator ARM64 Demo框架、OHOS SDK共享库通过。
- [ ] 补齐 OHOS Demo 构建依赖：当前离线缺少 `core-ksp:2.30.0-2.0.21-ohos`，Demo 尚未链接；SDK OHOS 链接已通过。
- [ ] 修正 harness 已有独立 stream 测试的非法 fixture：函数专属 catalog 直接使用 Text 而无组件 catalog override；当前失败未通过放宽门禁或重置基线消除。
- [ ] 真机验收三端嵌套滚动手势、命中区域、字体缩放、长文本截断、尺寸变化及大输入成本；iOS Swift/OHOS ArkTS 宿主尚未做完整应用构建。
- 排序、分页、冻结列、合并、编辑、富模板及二维虚拟化不属于首版，新增前单独设计并验证。
