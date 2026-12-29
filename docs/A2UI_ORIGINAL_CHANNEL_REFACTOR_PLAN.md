# A2UI 三端复用 Kuikly 原自定义通道实施方案

## 目标与约束

- Android、iOS、OHOS 的组件和 Module 工厂优先完全复用 Kuikly 原通道。
- A2UI 提供薄封装，业务在原自定义注册 callback、export 或 delegate 工厂 map 位置统一调用，不 wrap 或替换原容器、delegate、NativeManager。
- 注册名称唯一、工厂稳定由业务保证；不引入同名替换隔离、工厂源追踪或跨层差量恢复。
- A2UI 保存可共享的工厂定义，业务在各原注册通道登记，不新增 SDK 全局工厂；不共享页面 View/Module 对象，保留原初始化、实例缓存和销毁协议。
- 工厂注册与 A2UI 协议名单、catalog、函数、RPC、KMP 页面路由分开处理。

## Android

- A2UI 注册封装接收原 IKuiklyRenderExport，调用 renderViewExport、moduleExport；需要 Shadow 时配套登记。
- 业务原 export 注册入口调用封装，原 delegate/manager 不变。
- Native Surface 自己的 export 同样调用封装。
- Activity 跟踪、KMP 注册和事件处理保留在 A2UI 内，不与 SDK 全局工厂绑定。
- 移除 A2UI 对新增 KuiklyRenderExtensionRegistry 的依赖，回退 SDK 全局工厂 fallback。

## iOS

- 标准自定义组件优先按 Objective-C 导出类名直接创建，viewName 与运行时类名匹配。
- A2UIBridgeModule 使用原 Class/TDF Module 创建路径，并正确保留链接符号。
- 确实需要 creator 闭包时，在 A2UI 内提供遵循原 View/Shadow 协议的适配组件；使用固定可解析类名，实际业务名称通过属性传递。
- catalog 的逻辑名称与实际 native View 名称分离，不要求生成 catalog 名称成为 Objective-C 类。
- 适配组件负责属性、事件、测量、复用/销毁；不 wrap 业务 delegate。
- KMP 注册快照在 A2UI 的明确准备入口同步，不依赖 SDK factory Registry；不能延迟到首次懒创建 Module 才准备页面路由。
- 回退仅服务新增 factory fallback 的 SDK 改动；retag、Shadow contextParam 等独立修复单独保留审查。

## OHOS

- A2UI 封装原 registerViewCreator/V2、registerModuleCreator，或填充原 delegate 工厂 map。
- Module 通过原 init(instanceId) 获得所属 controller，onDestroy 清理所拥有资源。
- 原 NativeManager.loadNative 的业务实现可在加载成功后调用 A2UI 的明确准备入口；不替换 Manager。
- 移除新增 registerExtension* API、C++ extension kind/名称表以及 SDK 生命周期 Registry。
- A2UI 自己处理名单同步、实例回调和 Surface 清理，不将工厂通道视为通用 Native API 的替代。

## Kuikly 回退边界

- 逐项检查当前 diff，只回退本次方案不再使用的 SDK 全局扩展/fallback/生命周期注入代码，不整仓 reset，不修改用户活跃 settings。
- 保留 iOS KSP triggerRegisterPages 与 BridgeManager 全局初始化解耦修复；它是多入口页面注册的独立问题。
- 保留与工厂无关的明确修复，避免按文件整体覆盖。
- 删除仅针对已撤扩展 API 的新增测试，迁移 A2UI 测试到原通道契约。

## 验证与交付

- 三端注册封装及原容器接入回归，覆盖独立实例创建/销毁。
- iOS 覆盖标准类、闭包适配、catalog native 名称映射和测量。
- 执行可用的 Android、iOS、OHOS 编译；明确区分单元回归、源码编译、完整应用构建和设备验收。
- 更新已有接入指南，移除新增 SDK Registry、wrap、专属 Manager 依赖。
- 已有 OHOS 通用 Native/KSP provider 未落盘的缺口单独列出，不用伪声明或桩函数声称全链通过。

## 实施与验收状态（2026-12-29）

三端工厂接入已迁移到原自定义通道；旧 SDK Extension Registry/provider 测试已迁移，七份已有接入/设计指南已同步。纯 Compose 不接入旧 renderer，其 iOS 宿主保持原状。

| 范围 | 本轮结果 | 边界 |
| --- | --- | --- |
| Android renderer | `testDebugUnitTest` 26/26，通过 `assembleDebug` | 包含 11 个原 export 通道及独立 install 清理回归，未执行 Android 设备验收 |
| Android 正式入口 | KuiklyPage、BothPages 的 `compileDebugKotlin` 通过 | 继续使用原业务 delegate、加载与生命周期 |
| KMP iOS actual | `:a2ui:compileKotlinIosSimulatorArm64` 通过 | 不代表全部 KMP target 验收 |
| iOS 正式 App 与 XCTest | KuiklyPage 的 Pods 刷新、真实编译、arm64 模拟器 XCTest 27/27 通过 | 覆盖 Class/TDF Module、闭包适配、Shadow/测量、属性/事件/方法、子 View、复用/销毁和 catalog hosting；未做真机验收 |
| OHOS renderer/App | `a2ui_render:assembleHar`、KuiklyPage `entry:assembleHap` 通过 | 使用现有 SDK/业务原生产物，HAP 未签名；不能证明重新构建原 SDK 后的协议/RPC 全链运行 |
| 脚本与资源 | Node 回归 63/63，资源 manifest 回归 11/11 通过 | Node transport fixture 不等于 native API 实现 |
| Kuikly 回退 | 三个 `core-render-*` 相对 HEAD 无差异 | 保留独立 iOS KSP 页面注册修复及其测试配置，不做整仓回退 |

### OHOS 尚未闭环的独立缺口

`A2UINativeTransport.ets` 仍使用 `hasNativeExtension`、`invokeNativeExtension`、`invokeNativeExtensionAsync` 等通用 native-extension API，而回退后的原 `core-render-ohos` 没有这些实现。因此工厂 map 注册已简化、HAR/HAP 可编译，不代表协议名单初始化、RPC、实例回调在原 SDK 上可运行；现有 native 产物也不能替代源码闭环证据。当前缺能力时明确失败，未添加假实现、第二份 KMP 共享库或恢复全局工厂兜底。该 transport 与业务 KMP provider 的原通道迁移仍须独立完成，不能以懒创建 Module 替代创建前准备。

### OHOS 初始化返回值核验

原 `core-render-ohos/src/main/cpp/libohos_render/core/KRRenderCore.cpp` 的 `com_tencent_kuikly_SetCallKotlin` 仅保存回调并固定返回 `0`；KMP `initKuikly()` 与 NAPI 原样透传，没有失败状态契约。因此不能把 `0` 当失败，也不能用正数/非零作为成功条件。当前 loader 保持正常返回后调用 `onNativeLoadReady()` 的顺序；准备完成由 transport 能力校验和注册快照同步确认，失败异常必须传播，不允许捕获后仍宣布 ready。此核验没有补齐上述原 SDK 的通用协议缺口。

### iOS 适配与本地构建说明

`A2UICustomRenderView` 通过原 View 协议同步根视图，转发属性、方法、事件、可选 Shadow 和子 View 插入；测量继续走现有 `A2UIBridgeModule` measurer 通道。销毁时释放业务回调，按原 `hrv_removeFromSuperview` 清理 CSS wrapper，复用时不保留上个 catalog 的内容/属性/Shadow。

两个 renderer podspec 的源码通配已收录新增 `.h/.mm`。本地 Kuikly podspec 默认版本为 `2.0.0`，与 A2UI 的 `2.30.0` 依赖不一致；本轮通过既有 `KUIKLY_VERSION=2.30.0 pod install --no-repo-update` 参数对齐源码版本，未修改 SDK podspec 或放宽依赖。使用单个 arm64 模拟器目标完成实际构建与测试。
