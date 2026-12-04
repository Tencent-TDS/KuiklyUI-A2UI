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
