# A2UI 自定义组件使用指南

> KuiklyUI-A2UI 仅支持 A2UI 1.0。所有消息使用 `"version": "1.0"`；自定义组件必须在对应 catalog 下精确注册，不因未知组件名自动启用。

## 当前 1.0 接入：能力注册与精确实现

客户端只维护 `catalogId → 组件名/函数名集合` 与精确原生实现，不加载或解析 Catalog JSON，不运行 schema/属性/参数契约校验，也不打包 bundled schema。根 `catalogs/` 仅供服务端生成与离线严格测试；自定义属性必须在该侧满足契约，不是无限制 wire 字段。此设计替代旧 JSON-only 客户端加载方案。

1. 在加载消息流前，在原生侧调用一次 `registerCatalogRenderView`，精确绑定 `(catalogId, componentName)` 的 creator 和可选 measurer。该注册自动建立对应 catalog ID/组件名能力映射，无需逐个 `A2UISurfaceView` 重复注册成员名；不传 schema，不读取 Catalog 文件。creator/measurer 类型和逻辑尺寸单位沿用平台实现。
2. 仅在独立能力配置或测试需要时，显式使用实例的 `capability/A2UICapabilityRegistry.register(catalogId, components = setOf("A2UIWeb", "MyA2UIView"), functions = emptySet())`；名字集合不替代原生 creator/measurer 注册。
3. surface 默认使用 basic catalog，自定义组件逐项写 `@catalogId`。不要将仅自定义组件的 catalog 当成含有 `Text`/`Column` 的基础目录。
4. 核心 `getRendererCapabilities()` 无参数、无 `includeInline`，当前握手导出 `1.0.supportedCatalogIds`，成员名保存在本地能力映射，不发送文档。没有精确注册的组件不能因“未知名称”自动成为可用自定义能力；不同 catalog 同名组件不串用，显式无效 ID 不回退。

尺寸仍走 `A2UIBridgeModule.calculateCustomViewSize` 与可信原生 resize 通道；消息流解析、树构建/循环保护、流式引用等待、挂载/删除与生命周期清理保持，删除 schema 校验不意味着删除运行安全保护。

## JSON 消息示例

```json
{
  "version": "1.0",
  "createSurface": {
    "surfaceId": "custom-component-demo",
    "catalogId": "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json",
    "components": [
      { "id": "root", "component": "Column", "children": ["title", "web", "simple"] },
      { "id": "title", "component": "Text", "text": "Custom components" },
      {
        "id": "web",
        "component": "A2UIWeb",
        "@catalogId": "custom_components_catalog_v1_0.json",
        "source": "https://example.com/"
      },
      {
        "id": "simple",
        "component": "MyA2UIView",
        "@catalogId": "custom_components_catalog_v1_0.json",
        "text": "Hello from MyA2UIView"
      }
    ]
  }
}
```

`createSurface` 隐式创建不可修改的 Surface 容器，child 固定为 root；业务树不得下发 `component: "Surface"`。上例中 Column/Text 使用 surface 默认 basic 目录，自定义组件使用自己的覆盖，不混淆目录身份。

现有 [`custom_components_catalog_v1_0.json`](../catalogs/custom_components_catalog_v1_0.json) 仅声明 `A2UIWeb` 与 `MyA2UIView`。`source` / `text` 引用官方 `DynamicString`，允许字面字符串、`{"@path":"…"}` 或 `@call`。动态展示不自动授予用户写回权限；输入属性还需要原生精确注册的 `writableProperties`。不要继续下发旧顶层 `textColor`、任意 `width/height` 或未声明业务属性；固定卡片的可选 styles 与主题 token 按该目录的现行定义处理，AI 生成消息须省略 styles。

组件通用字段使用 `@accessibility` / `@metadata` / `@catalogId`。accessibility 只含 `label`、`description`、`live`、`hidden`，metadata 扩展放在 `extensions` 中；只有 catalog 声明为 Checkable 的组件支持 `@checks`，规则必须有 `condition`。详见 [1.0 报文指南](A2UI_V10_MIGRATION.md)。

## 原生实现与属性传递

业务实现需要：

- creator 创建平台原生 RenderView；
- RenderView 的属性处理方法接收已投影的属性并更新原生 UI；
- 可选 measurer 返回 intrinsic size，供 Kuikly FlexBox 计算；
- 若内容异步改变尺寸，通过可信 native resize 通道通知二次布局。

契约合法性由服务端生成与离线验证保证，不在客户端动态加载 schema。WebView 的地址、安全配置与业务访问权限仍由宿主独立检查，不因组件已注册而信任服务端任意 URL。

## 平台精确注册

### Android

下列示例假定业务已实现 `A2UIWebView` 并符合当前 Kuikly RenderView 接口：

```kotlin
import android.util.SizeF
import com.tencent.kuikly.a2ui.render.android.A2UIAndroidCustomViewRegistry
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView

A2UISurfaceView.registerCatalogRenderView(
    catalogId = "custom_components_catalog_v1_0.json",
    componentType = "A2UIWeb",
    creator = { context -> A2UIWebView(context) },
    measurer = A2UIAndroidCustomViewRegistry.A2UICustomViewMeasurer { cw, _ ->
        SizeF(cw, 240f)
    }
)
```

注销使用 `unregisterCatalogRenderView(catalogId, componentType)`。measurer 输入输出为逻辑 dp，不能再次乘 `displayMetrics.density`；native render handler 自行进行 dp→px 转换。

### iOS

下列示例假定业务已实现符合当前 Kuikly RenderView 接口的 `A2UIWebView`：

```swift
A2UISurfaceView.registerCatalogRenderView(
    catalogId: "custom_components_catalog_v1_0.json",
    componentType: "A2UIWeb",
    creator: { A2UIWebView() },
    measurer: { constraintWidth, _ in
        A2UISurfaceView.A2UICustomViewSize(width: constraintWidth, height: 240)
    }
)
```

注销使用 `unregisterCatalogRenderView(catalogId:componentType:)`。measurer 输入输出为逻辑 pt，在 Kuikly Context Queue 执行，不直接访问 UIKit，不执行网络或文件 I/O。

### HarmonyOS

下列示例假定业务已实现 `A2UIWebRenderView`：

```typescript
import { registerA2UICatalogRenderView, A2UICustomViewSize } from '@kuikly-a2ui-open/render';
import { KuiklyRenderBaseView } from '@kuikly-open/render';

registerA2UICatalogRenderView(
  'custom_components_catalog_v1_0.json',
  'A2UIWeb',
  (): KuiklyRenderBaseView => new A2UIWebRenderView(),
  (cw, _ch): A2UICustomViewSize => ({ width: cw, height: 240 })
);
```

使用 SDK 当前导出的精确 catalog 接口。输入输出为逻辑 vp，不自行乘 density/scale。自定义组件 intrinsic size 使用标准 Module 通道，不需要业务增加跨 `.so` C++ Shadow 注册。

## 尺寸与生命周期

三端自定义组件在 KMP 层通过 `A2UIBridgeModule.calculateCustomViewSize` 同步求内在尺寸，不需要为 A2UI 自定义组件另建 Kuikly Shadow。measurer 必须快速返回，内容异步就绪前可给占位尺寸，之后用 `A2UIBridgeManager.notifyCustomViewResize` 或当前平台 `notifyA2UICustomViewSizeChanged` 通知重排。

尺寸优先级沿用实现：明确 DSL 宽高约束高于可信 native resize，其次是 measurer，未提供有效尺寸则使用父约束 fallback（通常父 cross-axis 宽与零高）。这不意味着 wire 可以绕过当前 catalog 任意增加 width/height。

空白或零尺寸时依次排查：

1. 注册是否早于 `writeStream`，catalog ID 与组件名是否精确一致；
2. creator 与 RenderView 属性处理是否正确，业务 URL/内容是否有效；
3. measurer 是否注册并返回有效逻辑尺寸，是否错误地重复乘 density/scale；
4. 父容器约束与 FlexBox 布局是否成立，是否被显式 DSL 零尺寸覆盖；
5. 异步内容尺寸变化是否通过 native resize 通道通知；
6. surface 删除/重建后是否仍误用旧 nativeRef 或回调。

全局原生实现与 surface 实例能力配置是不同生命周期；注销精确实现需避免影响仍使用该能力的其他页面。不同 catalog 可使用相同业务组件名，但不能因此互相串用。

## 服务端 Catalog 与验证边界

离线契约参考 [`catalogs/custom_components_catalog_v1_0.json`](../catalogs/custom_components_catalog_v1_0.json)。它是 components-only leaf，包含完整 `anyComponent` 联合与空 `anyFunction: {"not":{}}`；不通过 `extends` 自动继承基础目录。业务扩展须在目录中声明属性、组合约束和精确 ID，再与客户端实现保持一致。

`python3 scripts/validate_v1_0_catalogs.py --check --self-test` 用于严格校验现有离线材料，不生成 Kotlin Catalog 或平台 `a2ui_catalogs` 资源。Catalog 合规不证明真机视觉、测量、点击和异步 resize 已验收，平台能力以源码和实际验证为准。

## 参考源码与接入

- [Android A2UISurfaceView](../a2ui-render-android/src/main/java/com/tencent/kuikly/a2ui/render/android/A2UISurfaceView.kt)
- [iOS A2UISurfaceView](../a2ui-render-ios/Sources/A2UISurfaceView.swift)
- [HarmonyOS 自定义组件 Demo](../ohosAppForNativePage/entry/src/main/ets/pages/CustomComponentDemoPage.ets)
- [Native 页面接入](A2UI_INTEGRATION_NATIVE_PAGE.md) / [Kuikly 页面接入](A2UI_INTEGRATION_KUIKLY_PAGE.md)
- [Catalog 能力映射设计](A2UI_CATALOG_RUNTIME_DESIGN.md)

旧版协议、旧 `extends` catalog、未知组件自动识别和 name-only 注册示例已从本文移除；历史示例不构成额外协议版本支持承诺。
