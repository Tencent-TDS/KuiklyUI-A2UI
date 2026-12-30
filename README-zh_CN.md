# KuiklyUI-A2UI

<p align="center">

[![Platform](https://img.shields.io/badge/Platform-Android%20%7C%20iOS%20%7C%20HarmonyOS-brightgreen)](https://github.com/Tencent-TDS/KuiklyUI-A2UI)
[![PRs Welcome](https://img.shields.io/badge/PRs-welcome-brightgreen.svg)](https://github.com/Tencent-TDS/KuiklyUI-A2UI/pulls)

</p>

[English](./README.md) | 简体中文 | [官网](https://framework.tds.qq.com/)

## 项目介绍

随着 AI 大模型的广泛使用，应用侧各种聊天对话场景里展示的内容都由大模型生成。为了将大模型生成的静态文本替换为更图形化和可交互的 UI 界面，[A2UI 协议](https://a2ui.org/) 让服务端大模型生成一段结构化 JSON，动态描述 UI 卡片，然后客户端根据 JSON 描述的 UI 树结构来渲染卡片界面。

**Kuikly A2UI 使用 Kuikly 本身优秀并经过验证的渲染能力和性能，实现了 A2UI 协议在 Android、iOS、HarmonyOS 三端的原生渲染体验，并扩展了 UI 表现效果和自定义组件等方面的能力。**

Kuikly A2UI 核心 SDK 提供了从 JSON 流到渲染 UI 卡片的能力，以及操作 UI 卡片产生 Action 回调给业务的能力。业务接入后可连接服务端 AI 智能体、业务客户端和 Kuikly A2UI SDK 三者。服务端 AI 智能体生成 JSON 流给到业务客户端，进而给到 Kuikly A2UI SDK 渲染 UI 卡片；用户操作 UI 卡片，产生 Action 回调给业务客户端，业务客户端根据 Action 类型，判断出本地处理 Action，还是传给服务端 AI 智能体；服务端 AI 智能体收到 Action 可以进一步生成新的 JSON 流给客户端渲染新的 UI 卡片。

Kuikly A2UI 核心 SDK 内部直接对接 Kuikly DSL 组件树，将服务端下发的 JSON 协议转换为 Kuikly Core 管理的原生视图树，实现真正的“服务端驱动 UI”能力。内部整个流程即： 协议 → 内部消息 → DSL 操作 → 原生视图。

<div style="display: inline-block; text-align: center; margin-left: 20px;">
  <img src="docs/a2ui_and_llm.png" alt="Kuikly A2UI Architecture" width="800">
</div>

**KuiklyUI-A2UI** 是 Kuikly A2UI 核心 SDK 的实现工程，旨在提供一套跨端、易用、灵活的面向用户和 AI 智能体交互的 UI 开发框架。目前已支持平台：

- [X] Android
- [X] iOS
- [X] HarmonyOS

> **名词约定**：本文中“**A2UI**”一律指 Google 开源的 [A2UI 协议](https://a2ui.org/)；“**KuiklyUI-A2UI**”或“本工程”指当前仓库（即对 A2UI 协议的 Kuikly 实现）。

### 核心特性

- **服务端驱动**：UI 结构和样式完全由 JSON 消息流描述，无需客户端发版即可更新界面
- **原生渲染**：直接对接 Kuikly DSL 组件树，复用 Kuikly Core 的原生渲染引擎，性能与原生一致
- **流式解析**：支持 JSON 流式传输和增量解析，适配 AI 大模型流式输出场景
- **自动布局**：复用 Kuikly Core 内置的 FlexBox 布局引擎，无需额外布局计算逻辑
- **Action 机制**：完整的用户交互事件处理链路，支持服务端事件和本地函数调用
- **多种页面接入模式**：既能以原生 View（`A2UISurfaceView`）嵌入 Activity/UIViewController/ArkTS 页，也能以 DSL 组件（`A2UISurface { }`）嵌入 Kuikly Pager，同一 App 内可同时共存
- **自定义函数扩展**：客户端注册的业务函数可在 JSON 协议的属性绑定和 Action 中调用（[使用指南](docs/A2UI_CUSTOM_FUNCTION_GUIDE.md)）
- **自定义组件扩展**：支持业务注册共享 Kuikly DSL 组件，复用标准数据绑定和 Action，无需另写平台业务 View；也保留原生组件（WebView、地图等）的精确注册与测量（[使用指南](docs/A2UI_CUSTOM_COMPONENT_GUIDE.md)）
- **自定义 Icon 图片扩展**：客户端可用业务图片替换默认字符渲染，服务端 JSON 无需改动（[使用指南](docs/A2UI_CUSTOM_ICON_GUIDE.md)）
- **内容自适应高度**：容器高度由内容布局自动决定（WRAP_CONTENT 模式）
- **跨平台**：基于 Kotlin Multiplatform，一套核心逻辑同时支持 Android、iOS、HarmonyOS

### 两类组件

一个 A2UI Surface 里可以**同时**使用两类组件，各取所长：

| 组件体系 | 用途 | 例子 |
|---|---|---|
| **A2UI 协议标准组件（含 Kuikly `styles` 扩展）** | AI 生成、跨平台标准协议 | `Text` / `Image` / `Button` / `Card` / `Column` / `Row` / `Tabs` / ... |
| **业务自定义组件** | WebView / 地图 / 图表等平台特有能力 | `A2UIWeb` / `A2UIChart` / `A2UIMap` |

标准组件用 A2UI 1.0 协议规范描述业务语义（`component` / `text` / `align` / `justify` / `action` 等），并通过可选的 `styles` 字段暴露 Kuikly 原生表现层能力。**KuiklyUI-A2UI 仅支持 A2UI 1.0**：每条 envelope 必须携带 `"version": "1.0"`，不支持混合版本消息流、`KR*` 原生组件/属性直接 JSON 或 renderer IR JSON。组件要求精确 `(catalogId, component)` 身份；内部 `KR*` 渲染名称和 Kuikly Core 保持不变。Agent 下发契约见 [1.0 报文指南](docs/A2UI_V10_MIGRATION.md)。业务自定义组件保留精确注册的共享 DSL 或平台原生实现，布局与测量详见[自定义组件指南](docs/A2UI_CUSTOM_COMPONENT_GUIDE.md)。

---

## 协议扩展：`styles` 字段

Kuikly A2UI 1.0 协议 catalog 位于 [`catalogs/kuikly_a2ui_catalog_v1_0.json`](catalogs/kuikly_a2ui_catalog_v1_0.json)。它物化官方 1.0 basic catalog，追加**可选**的 `styles` 属性包与 SDK 内置组件。使用这些扩展的 surface 应指定 `"catalogId": "kuikly_a2ui_catalog_v1_0.json"`；仅使用官方基础组件的报文使用受支持的官方 1.0 basic catalog ID。Catalog JSON 仅用于服务端生成与离线校验，不由客户端运行时加载。

下方 `styles` 示例属于**宿主控制的固定卡片**，不是 AI 生成报文。固定卡片颜色使用客户端解析的 snake_case token；AI 生成消息须完全省略 `styles`。详见[主题指南](theme/a2ui-theme.md)。

`styles` 分为三类：

| Schema 片段 | 适用组件 | 说明 |
|-------------|---------|------|
| `KuiklyCommonStyles` | `Image`、`Icon`、`Video`、`AudioPlayer`、`Divider`、`Button`、`TextField`、`CheckBox`、`ChoicePicker`、`Slider`、`DateTimeInput`、`Chart`、`Table` | 26 个公共字段：尺寸/Margin/背景/边框/透明度/阴影/变换/定位 |
| `KuiklyTextStyles` | 仅 `Text` | 全部 26 个公共字段 + 13 个文本专属字段，共 39 个 |
| `KuiklyContainerStyles` | 仅 `Row`、`Column`、`Card`、`List`、`Tabs`、`Modal` | 全部 26 个公共字段 + 5 个内边距字段，共 31 个 |

文本和容器定义通过 `allOf` + `$ref` 包括公共定义，报文中的 `styles` 仍为扁平对象。公共定义保持开放以便复用；直接引用公共定义的组件以及两类组合定义在最终对象层使用 `unevaluatedProperties: false` 闭合，拒绝未知、已删除或不属于该组件的字段。

> **说明**：与 A2UI 协议层字段（`id` / `action` / `@accessibility`）有语义重叠的字段被有意排除在 `styles` 之外，避免歧义。

### `KuiklyCommonStyles` 典型字段

以下按功能分组给出典型字段清单。**完整定义**（含 `oneOf` 结构体形式、pattern、枚举、默认值）请以 [`catalogs/kuikly_a2ui_catalog_v1_0.json`](catalogs/kuikly_a2ui_catalog_v1_0.json) 为准。

| 分组 | 典型字段 | 用途 |
|------|---------|------|
| **尺寸** | `width` / `height` / `minWidth` / `minHeight` / `maxWidth` / `maxHeight` | 显式尺寸约束（dp/pt） |
| **Margin** | `margin` / `marginTop` / `marginBottom` / `marginLeft` / `marginRight` | 外边距 |
| **背景与渐变** | `backgroundColor` / `backgroundLinearGradient` | 颜色 token 或结构化线性渐变（`direction` + 使用 token 的 `colorStops[]`） |
| **边框** | `border` / `borderRadius` | `border` 严格使用 `width style color_token` 字符串，或必填 `width`、`style`、`color` 的对象（线型为 `solid\|dotted\|dashed`）；圆角保持独立 |
| **不透明与可见性** | `opacity` / `visibility` / `overflow` / `zIndex` | 全屏叠加/裁剪场景常用 |
| **阴影** | `boxShadow` | 结构化：`offsetX` / `offsetY` / `radius` / `color` / `fill`（`fill:true` = 内阴影） |
| **变换** | `transform` | 结构化：`rotate` / `scale` / `translate` / `anchor` / `skew` / `rotateXY`，其中 translate 是相对自身 frame 的比例 |
| **绝对定位** | `positionType` / `top` / `left` / `bottom` / `right` | `positionType: absolute` 时相对最近的定位祖先偏移 |

### `KuiklyContainerStyles` 专属字段（仅容器）

仅 `Row`、`Column`、`Card`、`List`、`Tabs`、`Modal` 接受 `padding` / `paddingTop` / `paddingBottom` / `paddingLeft` / `paddingRight`。`Text`、`Button`、`TextField`、`Table` 等公共样式组件不接受这些字段。宿主内部 Kuikly 布局属性和 Button 主题内边距仍是实现细节，不属于公开 `styles` 字段。

### 删除字段的迁移

- 从全部 `styles` 删除 `flex`、`flexGrow`、`flexShrink`、`flexBasis`、`alignSelf`。协议层 `weight` 仍为顶层属性，仅对 `Row` / `Column` 的直接子组件有意义；不能机械替代全部已删除字段。
- 内边距仅移到上述六类容器，不改变子组件身份或协议动作。
- 将 `borderWidth` / `borderStyle` / `borderColor` 替换为 `border`，例如 `"1 solid button_gray_border"` 或 `{ "width": 1, "style": "solid", "color": "button_gray_border" }`。显式补齐三个值，不臆造历史配置的缺失值；宽度非负，字符串使用单个空格分隔，对象禁止额外字段。

完整迁移契约见[样式规范](docs/A2UI_CATALOG_STYLES_SPEC.md)。Catalog 校验拒绝无效字段；Compose 默认标准 registry Entry（含 opt-in Audio/Table/Chart）在表达式求值前拒绝不支持的键，自定义 catalog 与显式 override 保留宿主定义的合同和校验。DSL/native 在值求解与绑定订阅之前过滤忽略无效标准样式。运行时忽略无效字段不代表该字段符合 Catalog。公开 `styles.width` / `height` 必须为数字，`"100%"` 仅是内部 modifier 能力，不是 wire 值。

### `KuiklyTextStyles` 专属字段（仅 Text）

| 分组 | 典型字段 | 说明 |
|------|---------|------|
| **字体** | `fontSize` / `color` / `fontWeight` / `fontStyle` / `fontFamily` | `fontWeight` 支持 `normal\|light\|medium\|semibold\|bold` 或 300-900 |
| **对齐** | `textAlign` | `left\|center\|right` |
| **装饰** | `textDecoration` | `none\|underline\|line-through` |
| **行距/字距** | `lineHeight` / `lineSpacing` / `letterSpacing` / `firstLineHeadIndent` | 精细排版 |
| **多行** | `numberOfLines` | 最大行数（超过省略号） |
| **文字阴影** | `textShadow` | `{ offsetX, offsetY, radius, color }` |

### 示例：一段用了 `styles` 的天气卡片

下发该更新前，先以 `"version": "1.0"` 创建 `weather-card`，并指定
`"catalogId": "kuikly_a2ui_catalog_v1_0.json"`。

```json
{
  "version": "1.0",
  "updateComponents": {
    "surfaceId": "weather-card",
    "components": [
      {
        "id": "root", "component": "Card", "child": "outer",
        "styles": {
          "padding": 10,
          "backgroundLinearGradient": {
            "direction": "to-bottom",
            "colorStops": [
              { "color": "brand_primary", "stop": 0.0 },
              { "color": "text_primary", "stop": 1.0 }
            ]
          }
        }
      },
      { "id": "outer", "component": "Column", "align": "stretch", "children": ["title", "temp"] },
      {
        "id": "title", "component": "Text", "text": "深圳 · 今日天气",
        "styles": {
          "color": "text_primary", "fontSize": 15, "fontWeight": "medium",
          "letterSpacing": 1, "textAlign": "center"
        }
      },
      {
        "id": "temp", "component": "Text", "text": "27°",
        "styles": {
          "color": "text_primary", "fontSize": 84, "fontWeight": "light",
          "textShadow": { "offsetX": 0, "offsetY": 2, "radius": 12, "color": "text_tertiary" }
        }
      }
    ]
  }
}
```

---

## 目录结构

```
KuiklyUI-A2UI/                             # 工程根目录（本仓库）
├── a2ui/                                  # 核心跨平台模块 (Kotlin Multiplatform)
│   └── src/commonMain/kotlin/com/tencent/kuikly/a2ui/
│       ├── adapter/                       # 协议适配器
│       │   ├── A2UIProtocolAdapter.kt        # 核心协议适配（数据绑定、组件映射）
│       │   └── A2UIComponentMapper.kt        # A2UI 1.0 组件 + Kuikly styles 映射
│       ├── bridge/                        # Native ↔ Kotlin 桥接
│       ├── dsl/                           # Kuikly DSL 对接层（核心）
│       │   ├── A2UIPager.kt                  # Kuikly Pager 容器（内容自适应高度）
│       │   ├── A2UIDSLBridge.kt              # DSL 桥接
│       │   ├── A2UIApplier.kt                # 组件树操作
│       │   └── embed/
│       │       ├── A2UISurface.kt            # DSL 组件（用于 Kuikly 页面嵌入）
│       │       └── A2UISurfaceDSLView.kt     # DSL 组件对应的 View
│       ├── parser/                        # JSON 流式解析器
│       └── protocol/                      # 协议数据模型
│
├── a2ui-compose/                          # 纯 Kuikly Compose renderer（controller / registry / surface）
├── a2ui-render-android/                   # Android 渲染模块（A2UISurfaceView）
├── a2ui-render-ios/                       # iOS 渲染模块（A2UISurfaceView）
├── a2ui-render-ohos/                      # HarmonyOS 渲染模块（A2UISurfaceView）
│
├── catalogs/                              # 协议 catalog
│   └── kuikly_a2ui_catalog_v1_0.json           # 1.0 + Kuikly styles 扩展的完整 schema
│
├── demo/                                  # 业务 KMP 示例模块（@Page 页面样例）
│
├── androidAppForNativePage/               # Android Native 页接入示例
├── androidAppForKuiklyPage/               # Android Kuikly DSL 页接入示例
├── androidAppForComposePage/              # Android 纯 Compose 页接入示例
├── androidAppForBothPages/                # Android 两种页面同时接入示例
├── androidAppForTest/                     # Android 协议 & 功能测试 App
├── iosAppForNativePage/                   # iOS Native 页接入示例
├── iosAppForKuiklyPage/                   # iOS Kuikly DSL 页接入示例
├── iosAppForComposePage/                  # iOS 纯 Compose 页接入示例
├── iosAppForBothPages/                    # iOS 两种页面同时接入示例
├── iosAppForTest/                         # iOS 协议 & 功能测试 App
├── ohosAppForNativePage/                  # HarmonyOS Native 页接入示例
├── ohosAppForKuiklyPage/                  # HarmonyOS Kuikly 页接入示例
├── ohosAppForBothPages/                   # HarmonyOS 两种页面同时接入示例
├── ohosAppForTest/                        # HarmonyOS 协议 & 功能测试 App
│
├── buildSrc/                              # Gradle plugin & 常量（版本号等）
├── scripts/                               # 工程脚手架脚本（含 link-kuikly.sh）
├── publish/                               # 发版脚本、兼容性 patch 配置
├── gradle.properties                      # 工程全局配置（kuikly.useSource / kuikly.version / kuikly.projectDir 等）
├── local.properties.example               # 每台机器可覆盖的本地配置模板
├── settings.gradle.kts                    # 2.1.21 主线 settings
├── settings.2.0.ohos.gradle.kts           # HarmonyOS 2.0 兼容 settings
├── build.2.1.21.gradle.kts / build.2.0.ohos.gradle.kts   # 双 buildfile
└── 2.0_a2ui_ohos_build{,_release}.sh      # HarmonyOS 构建脚本
```

> **依赖模式**：默认走 **Maven / Pod / OHPM 产物依赖**（`kuikly.useSource=false`，open Kuikly `2.31.0`，internal `2.31.0-beta`），**无需本地 KuiklyUI 源码**；需要和 Kuikly 一起源码联调时再把 `kuikly.useSource` 置为 `true` 并指定 `kuikly.projectDir`。详见 [`SETUP-zh_CN.md`](SETUP-zh_CN.md) 和 [升级 Kuikly 完整清单](SETUP-zh_CN.md#31-升级-kuikly-版本一次改完清单)。

---

## 架构概览

A2UI 由共享 `a2ui` 会话处理协议、模型、求值、绑定与 RPC，再选择独立渲染后端：旧 DSL/native 经 Adapter/Applier 操作 Kuikly Flex 树；纯 Compose 经 `a2ui-compose` 的 controller/registry/surface 进入宿主 Composition，不创建旧 DSL 子树。两条后端共享协议语义，但不共享可变 session 或布局树。

```text
A2UI JSON → a2ui 共享运行时
             ├─ DSL/native：Adapter → Applier → Kuikly Flex/View
             └─ Compose：A2UIComposeController → A2UIComposeSurface → Kuikly Compose
```

以下详细图为 **旧 DSL/native 路径**，不是 Compose 渲染链：

```
┌─────────────────────────────────────────────────────────┐
│                    Server / AI Model                      │
│              (生成 JSON 消息流)                            │
└────────────────────────┬────────────────────────────────┘
                         │ JSON Stream
                         ▼
┌─────────────────────────────────────────────────────────┐
│              A2UI Core (Kotlin Multiplatform)             │
│                                                          │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────┐  │
│  │ StreamParser  │→ │  DSLBridge   │→ │ProtocolAdapter│  │
│  │ (流式解析)    │  │ (消息路由)    │  │(协议适配/映射) │  │
│  └──────────────┘  └──────────────┘  └──────────────┘  │
│                              │                           │
│                              ▼                           │
│  ┌──────────────────────────────────────────────────┐   │
│  │              A2UIApplier (组件树操作)               │   │
│  │  createComponent / updateComponent / removeComponent │ │
│  └──────────────────────────┬───────────────────────┘   │
│                              │                           │
│                              ▼                           │
│  ┌──────────────────────────────────────────────────┐   │
│  │  A2UIPager  或  嵌入宿主 Kuikly Pager 的 Flex 树     │   │
│  │  ┌─────────────────────────────────────────────┐ │   │
│  │  │     Kuikly DSL Component Tree               │ │   │
│  │  └─────────────────────────────────────────────┘ │   │
│  └──────────────────────────┬───────────────────────┘   │
│                              │                           │
│  ┌──────────────────────────────────────────────────┐   │
│  │           Kuikly Core (自动布局 + 渲染)             │   │
│  │  • FlexNode 布局计算   • RenderView 创建             │   │
│  │  • 文本测量           • 组件生命周期管理              │   │
│  └──────────────────────────┬───────────────────────┘   │
└─────────────────────────────┼───────────────────────────┘
                              │ NativeBridge
                              ▼
┌─────────────────────────────────────────────────────────┐
│            Platform Render Layer (原生渲染层)              │
│                                                          │
│  Android: A2UISurfaceView / A2UISurface { }             │
│  iOS:     A2UISurfaceView / A2UISurface { }             │
│  HarmonyOS: A2UISurfaceView / A2UISurface { }           │
└─────────────────────────────────────────────────────────┘
```

### 核心设计决策（旧 DSL/native 路径）

Compose 使用 Kuikly Compose 测量、文本和 Canvas，由 `A2UIComposeController` 发布状态；共享会话保证数据绑定与协议事务，但不复用下表中的 Flex 布局链。

| 设计点 | 说明 |
|--------|------|
| **布局计算** | 完全由 Kuikly Core 的 FlexNode 引擎处理，A2UI 不做任何手动布局 |
| **文本测量** | 复用 RichTextView 内置的 TextShadow，无需手动 MeasureFunction |
| **容器高度** | 内容驱动（WRAP_CONTENT），宽度由外部约束，高度由 Flex 引擎回报 |
| **渲染管线** | 通过 Kuikly Core 标准 NativeBridge 发送渲染指令，与 Kuikly DSL 页面共享同一套渲染层 |
| **数据绑定** | 由 A2UIProtocolAdapter 内置处理 `@path` 引用和字符串 `@call` 绑定 |
| **协议扩展** | 可选 `styles` 定义在物化 Kuikly 1.0 catalog 中，扩展报文使用该 catalog ID |

---

## 三种页面接入模式

A2UI 支持 Native、Kuikly DSL、Kuikly Compose 三个独立入口；Both Pages 是 Native 与 DSL 的组合场景，不是第四个 renderer：

| 接入模式 | 宿主形态 | 何时选 | 文档 |
|---------|---------|--------|------|
| **Native 页面接入** | 原生 `Activity` / `UIViewController` / ArkTS `@Entry` | 宿主是纯原生页 | [A2UI_INTEGRATION_NATIVE_PAGE.md](docs/A2UI_INTEGRATION_NATIVE_PAGE.md) |
| **Kuikly 页面接入** | Kuikly Pager（`@Page` 注解 + DSL）| 宿主页本身是 Kuikly DSL 页，希望在 DSL 里嵌入 A2UI 子树，共享一颗 Flex 布局树 | [A2UI_INTEGRATION_KUIKLY_PAGE.md](docs/A2UI_INTEGRATION_KUIKLY_PAGE.md) |
| **Compose 页面接入** | Kuikly `ComposeContainer` + `@Page` | 在现有 Composition 中渲染 `A2UIComposeSurface`，依赖 `a2ui-compose` | [A2UI_INTEGRATION_COMPOSE_PAGE.md](docs/A2UI_INTEGRATION_COMPOSE_PAGE.md) |
| **同一 App 同时接入两种页面** | 一部分是原生页、一部分是 Kuikly DSL 页 | 增量迁移、混合 UI 栈 | [A2UI_INTEGRATION_BOTH_PAGES.md](docs/A2UI_INTEGRATION_BOTH_PAGES.md) |

### 最小 Hello World

**Native 页接入**（Android 示例）：

```kotlin
val surface = A2UISurfaceView(this)
surface.init("{}")
surface.setListener(myListener)

surface.writeStream("""{"version":"1.0","createSurface":{"surfaceId":"hi","catalogId":"kuikly_a2ui_catalog_v1_0.json"}}""")
surface.writeStream("""{"version":"1.0","updateComponents":{"surfaceId":"hi","components":[
    {"id":"root","component":"Text","text":"Hello A2UI!",
     "styles":{"fontSize":20,"color":"text_primary"}}
]}}""")
surface.finishStream()
```

**Kuikly 页接入**（Kotlin DSL 示例）：

```kotlin
@Page("MyKuiklyPage")
class MyKuiklyPage : Pager() {
    private var surface: A2UISurfaceDSLView? = null
    override fun body() = ViewBuilder {
        A2UISurface {
            surface = this
            attr { flex(1f) }
            event { action { _, _, actionJson -> /* … */ } }
        }
    }
    fun onChunk(chunk: String) { surface?.writeStream(chunk) }
    fun onDone() { surface?.finishStream() }
}
```

iOS / HarmonyOS 的 API 语义与 Android **完全一致**（`initSurface` / `writeStream` / `finishStream`）。详细步骤见对应接入文档。

---

## 接入文档

> **依赖写法约定**：下方接入指南中的依赖代码块默认按**产物版本（已发布坐标）模式**书写——这是下游业务从 Maven / CocoaPods trunk / ohpm registry 消费 A2UI 的推荐路径。每个依赖小节会额外并列一个**源码 / `:path` 模式**的代码块，那是**仅本仓库内示例工程使用**的写法（由 `a2ui.useSource` / `kuikly.useSource` 开关切换），下游业务请忽略。开关详见 [`SETUP-zh_CN.md`](SETUP-zh_CN.md)。

### 接入指南

| 文档 | 说明 |
|------|------|
| [Native 页面接入指南](docs/A2UI_INTEGRATION_NATIVE_PAGE.md) | 宿主是原生 `Activity`/`UIViewController`/ArkTS 页时的接入流程（三端） |
| [Kuikly 页面接入指南](docs/A2UI_INTEGRATION_KUIKLY_PAGE.md) | 宿主是 Kuikly Pager（DSL 页）时的接入流程（三端） |
| [Compose Page 接入指南](docs/A2UI_INTEGRATION_COMPOSE_PAGE.md) | 纯 Kuikly Compose 的依赖、最小页面、Android/iOS 挂载、绑定与发布 |
| [两种页面同时接入指南](docs/A2UI_INTEGRATION_BOTH_PAGES.md) | 一个 App 内两种页面共存时的依赖合并与平台陷阱 |

### 自定义扩展

| 文档 | 说明 |
|------|------|
| [自定义函数使用指南](docs/A2UI_CUSTOM_FUNCTION_GUIDE.md) | 自定义函数的 JSON 协议格式、三端注册 API、完整示例 |
| [自定义组件使用指南](docs/A2UI_CUSTOM_COMPONENT_GUIDE.md) | 共享 Kuikly DSL 扩展、三端原生注册与测量、标准绑定/动作、Demo 参考 |
| [DSL 自定义组件方案比较](docs/A2UI_DSL_CUSTOM_COMPONENT_OPTIONS.md) | Kuikly DSL 与两种 Compose 路线的依赖、流程、复杂度及本次支持范围 |
| [组件与函数扩展规范](docs/A2UI_EXTENSION_SPEC.md) | 精确实现身份、注册冲突、生命周期和 SDK 内部 writer 契约 |
| [自定义属性绑定设计](docs/A2UI_CUSTOM_PROPERTY_BINDING_DESIGN.md) | 原生与共享 DSL 输入通道；区分标准 `@path` 与 SDK 内部绑定状态 |
| [自定义 Icon 图片使用指南](docs/A2UI_CUSTOM_ICON_GUIDE.md) | Icon 图片资源约定、三端注册 API、Fallback 策略 |

### 底层实现

| 文档 | 说明 |
|------|------|
| [实现设计文档](docs/A2UI_KUIKLY_IMPLEMENTATION_DESIGN.md) | A2UI 核心架构、实现细节、扩展指引 |
| [协议 Catalog（Schema）](catalogs/kuikly_a2ui_catalog_v1_0.json) | 1.0 + Kuikly `styles` 扩展的完整 JSON Schema |

---

## Demo 体验

### 运行效果

Android / iOS / HarmonyOS 三端 Demo 已内置：

- **卡片接入示例**：加载 JSON 字符串生成 A2UI 卡片，以及通过点击添加按钮模拟卡片动态生成的过程。有机票状态卡片、日程安排卡片、天气卡片、商品卡片等。

<div style="display: inline-block; text-align: center; margin-left: 30px;">
  <img src="docs/a2ui_demo.gif" alt="Kuikly A2UI demo" width="200">
</div>

- **组件展示**：按照 A2UI 协议 1.0 定义，18 个标准组件全覆盖（Text / Image / Button / Card / Column / Row / List / Tabs / Slider / CheckBox / ChoicePicker / DateTimeInput / TextField / Video / AudioPlayer / Modal / Divider / Icon）。所有消息均使用 `"version": "1.0"`，详见 [1.0 报文指南](docs/A2UI_V10_MIGRATION.md)。

<div style="display: inline-block; text-align: center; margin-left: 30px;">
  <img src="docs/a2ui_demo2.gif" alt="Kuikly A2UI component" width="200">
</div>

- **自定义组件示例**：展示了自定义 Web 组件和自定义简单 View 组件的示例。
- **自定义函数示例**：展示了 A2UI JSON 串里调用自定义函数的多个示例。
- **自定义 Icon 图片示例**：展示了 App 如果使用自定义 Icon 图片替换所有 Icon 组件默认图标的示例。

### 快速体验

<div style="display: inline-block; text-align: center; margin-left: 30px;">
  <img src="docs/a2ui_demo_apk.png" alt="Kuikly A2UI demo apk" width="200">
</div>

安卓手机扫码快速体验。iPhone 和鸿蒙手机请按下面步骤编译 Demo APP 体验。

### 编译 Demo

仓库提供 Android / iOS / HarmonyOS 的 Native、Kuikly DSL、Both 和协议测试工程，另有 Android / iOS 专用 Compose App；当前没有 OHOS Compose App，不能将 KMP target 配置等同完整平台应用验收。

**先决条件**：**无需** clone KuiklyUI 源码。Android / iOS / HarmonyOS 三端默认都从已发布的 **Maven / CocoaPods trunk / ohpm registry** 消费 Kuikly（当前 open 默认基础版本为 `2.31.0`，internal 为 `2.31.0-beta`），`./gradlew` / `bash setup.sh` / `./2.0_a2ui_ohos_build.sh` 执行时会自动拉取对应产物。只有在想和 KuiklyUI 一起源码联调时才需要 clone KuiklyUI 并在 `local.properties` 中设 `kuikly.useSource=true` + `kuikly.projectDir=…`，具体步骤见 [`SETUP-zh_CN.md`](SETUP-zh_CN.md)。

然后按平台运行任意 demo：

```bash
# Android：任选一个示例工程
./gradlew :androidAppForNativePage:installDebug
./gradlew :androidAppForKuiklyPage:installDebug
./gradlew :androidAppForComposePage:installDebug
./gradlew :androidAppForBothPages:installDebug
./gradlew :androidAppForTest:installDebug

# iOS：任选一个示例工程
(cd iosAppForNativePage && bash setup.sh && open A2UIDemoApp.xcworkspace)
(cd iosAppForKuiklyPage && bash setup.sh && open A2UIDemoApp.xcworkspace)
(cd iosAppForComposePage && bash setup.sh && open A2UIComposeApp.xcworkspace)
(cd iosAppForBothPages && bash setup.sh && open A2UIDemoApp.xcworkspace)
(cd iosAppForTest && bash setup.sh && open A2UIDemoApp.xcworkspace)

# HarmonyOS：先在【本工程根目录】执行构建脚本，产出 libshared.so 到各 ohosAppFor* 模块
./2.0_a2ui_ohos_build.sh          # Debug 构建
./2.0_a2ui_ohos_build_release.sh  # Release 构建
# 然后用 DevEco Studio 打开对应目录并运行：
# ohosAppForNativePage / ohosAppForKuiklyPage / ohosAppForBothPages / ohosAppForTest
```

---

## 核心模块说明

### a2ui-compose（纯 Kuikly Compose renderer）

- `A2UIComposeRegistry` 注册标准/业务 Composable，Table/Chart 显式安装。
- `A2UIComposeController` 拥有共享语义运行时和 Compose State，消息逐条提交。
- `A2UIComposeSurface` 渲染当前 Composition 的子树，不创建旧 DSL Surface。
- 自定义组件通过 scope children/slot 和 `writeProperty()` 双向绑定；宿主在 Context 调用、销毁时 `close()`。

完整接入见 [Compose Page 指南](docs/A2UI_INTEGRATION_COMPOSE_PAGE.md)，Maven 发布见 [publish/README.md](publish/README.md)。

### A2UIBridgeManager（入口管理器）

Kotlin Common 层的旧 DSL/native 入口，管理对应 A2UI 实例生命周期；纯 Compose 使用独立 controller，不经过此管理器：

| 方法 | 说明 |
|------|------|
| `callKotlinMethod(INIT, ...)` | 创建实例，初始化 DSL 桥接和 Pager |
| `callKotlinMethod(WRITE_STREAM, ...)` | 写入 JSON 消息流 |
| `callKotlinMethod(FINISH_STREAM, ...)` | 标记流结束，触发最终布局 |
| `callKotlinMethod(SET_SURFACE_SIZE, ...)` | 设置容器宽高约束 |
| `callKotlinMethod(VIEW_CLICK, ...)` | 处理用户点击事件 |
| `callKotlinMethod(DESTROY, ...)` | 销毁实例，释放资源 |

### A2UIDSLBridge（DSL 桥接层）

连接 StreamParser 和 Applier，负责：

- 创建和管理 A2UIPager（Kuikly Pager 容器）
- 将解析出的 JSON 消息路由到 A2UIApplier
- 管理 A2UIProtocolAdapter（协议适配）
- 处理内容高度变化回报

### A2UIApplier（组件树操作）

将 JSON 协议操作翻译为 Kuikly DSL 组件树操作：

- `createComponent()` — 创建 DSL 组件并插入树
- `updateComponent()` — 更新组件属性（通过 `attr {}` DSL）
- `removeComponent()` — 从树中移除组件
- `performLayout()` — 触发布局计算并回报内容高度

### A2UIPager（Kuikly Pager 容器）

继承 Kuikly `Pager`，作为 A2UI 组件树的根容器：

- 宽度由外部容器约束（`setSurfaceWidth()`）
- 高度由内容自动决定（`flexNode.styleHeight = Float.NaN`）
- 布局完成后通过 `onContentHeightChanged` 回报实际内容高度
- 维护 tag → view 映射表，支持按 tag 查找组件

### A2UIProtocolAdapter（协议适配器）

处理 A2UI 1.0 + Kuikly `styles` 扩展协议：

- **数据绑定**：解析 `{"@path": "/xxx"}` 和字符串 `@call` 表达式，在 `updateDataModel` 时重新评估
- **组件映射**：将 1.0 标准组件（Text/Image/Button …）映射为 Kuikly 组件
- **`styles` 应用**：按组件过滤 `KuiklyCommonStyles` / `KuiklyTextStyles` / `KuiklyContainerStyles`，先过滤再求值和订阅绑定，将合法字段转换为 Kuikly 原生属性；不支持的字段忽略
- **Action 注册**：收集组件的 action 属性，建立 tag → action 映射

---

## 线程模型

| 线程 | 职责 |
|------|------|
| **Main Thread** | UI 渲染、View 创建/更新、用户交互事件 |
| **Context Queue** | Kotlin 逻辑执行、JSON 解析、DSL 组件树操作、布局计算 |

- 旧 facade 的 `writeStream` / `finishStream` 将任务调度到 Context Queue；纯 Compose controller 的公开方法须由宿主在所属 Context 调用，`dispatch` 只用于异步完成，不自动使所有方法线程安全
- Kuikly Core 在 Context Queue 完成布局计算后，通过 `FLUSH_UI_TASKS` 批量提交渲染指令到 Main Thread
- 用户点击等交互事件在 Main Thread 触发，通过桥接回调到 Context Queue 处理
- 所有 DSL 组件树操作（`attr {}`、`addChild`）必须在 Context Queue 执行

---

## 版本信息

- **语义版本**：`1.0.0`（用于 iOS pod、HarmonyOS ohpm、README 显示）
- **Android/KMP Maven 坐标**：`1.0.0-2.1.21`（默认，Kotlin `2.1.21`），HarmonyOS 兼容构建为 `1.0.0-2.0.21-ohos`。这是为对齐 KuiklyUI Core 的坐标规则；两种版本号都由 [`buildSrc/src/main/java/A2uiVersion.kt`](buildSrc/src/main/java/A2uiVersion.kt) 生成
- **依赖 KuiklyUI Core 版本**：2.1.21 主线（HarmonyOS 2.0 兼容构建使用 2.0.21-KBA-010，见 `settings.2.0.ohos.gradle.kts`）
- **最低 Android SDK**：API 21 (Android 5.0)
- **最低 iOS 版本**：15.0
- **HarmonyOS**：API 12 及以上（DevEco Studio 4.1+）
- **Kotlin 版本**：2.1.21
- **Gradle 版本**：7.6.3（HarmonyOS 2.0 兼容构建下切至 8.0，由 `publish/FileReplacer` 临时打补丁）
- **JDK 要求**：17。JVM 字节码目标固定为 1.8，但不表示 Gradle / Compose 构建可使用 JDK 8。

> 依赖策略与版本覆盖方式详见 [`SETUP-zh_CN.md`](SETUP-zh_CN.md)。

---

## License

KuiklyUI-A2UI License. See [LICENSE](LICENSE) for details.

本工程 demo 中的部分示例 JSON 资源派生自 Google LLC 的 A2UI 项目（Apache License 2.0），相关归属与文件清单见 [THIRD_PARTY_LICENSES](THIRD_PARTY_LICENSES)。
