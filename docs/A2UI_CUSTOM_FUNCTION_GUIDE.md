# A2UI 自定义函数使用指南

> KuiklyUI-A2UI 仅支持 A2UI 1.0。所有消息使用 `"version": "1.0"`；本文不提供旧协议或 name-only 注册示例。

## Compose Page 分流

纯 Kuikly Compose 页面使用独立 `a2ui-compose`，见 [Compose Page 接入指南](A2UI_INTEGRATION_COMPOSE_PAGE.md)。共享函数 descriptor/registry 与 RPC 语义保持不变；本地调用配置 `controller.runtime.invokeLocalFunction`，远程调用接入其 runtime RPC 通道。下文 `A2UISurfaceView` 与平台桥接示例属于旧 DSL/native，不是 Compose API；纯 Compose 页面不需要安装旧 A2UI renderer。

## 当前 1.0 接入：能力注册与精确实现

客户端不加载或解析 Catalog JSON，不执行运行时 schema、属性或参数契约校验，不生成或打包 bundled schema。根 `catalogs/` 是服务端生成和离线严格测试材料，不是客户端资源；客户端只维护实例能力成员名与精确函数实现。这替代此前 JSON-only 客户端方案。

1. 加载消息流前，在原生侧调用一次 `registerCatalogFunctionImplementation(catalogId, name, returnType, invokeMode = sync, handler)`。精确注册自动建立对应 catalog ID/函数名能力映射，无需逐个 `A2UISurfaceView` 重复注册成员名。接口不接受 schema；`returnType` 仅本地 native 返回值解码元数据，不是 1.0 wire 字段，也不用于 args/返回值契约校验。handler 接收已解析参数，平台类型沿用各端桥接。
2. 仅在独立能力配置或测试需要时，显式使用实例的 `capability/A2UICapabilityRegistry.register(catalogId = "demo_custom_catalog_v1_0.json", components = emptySet(), functions = setOf("getGreeting", "formatPhone"))`；这里仅示范实际可用的函数子集，不表示合并目录没有组件或其他函数，也不替代 handler 或远端路由注册。
3. surface 仍使用基础默认 ID，自定义函数逐次写自身 `catalogId: "demo_custom_catalog_v1_0.json"`。精确查找使用 `(catalogId, name)`，显式无效 ID 不回退，不搜索任意同名实现，也不继承组件 `@catalogId`。
4. 无本地 handler 的远端能力使用显式 `registerCatalogFunction` 注册，执行描述的 `hasLocalImplementation = false`，不靠仅加入名字集合自动路由，也不加载 schema-only 文档。本地调用权限、可信用户激活、异步完成/错误和 RPC 关联仍保持，不从 Catalog JSON 加载或由 wire 字段提升权限。

## JSON 协议格式

### 属性表达式

```json
{
  "version": "1.0",
  "createSurface": {
    "surfaceId": "greeting-surface",
    "catalogId": "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json",
    "dataModel": { "userName": "Kuikly" },
    "components": [
      {
        "id": "root",
        "component": "Text",
        "text": {
          "@call": "getGreeting",
          "catalogId": "demo_custom_catalog_v1_0.json",
          "args": { "name": { "@path": "/userName" } }
        }
      }
    ]
  }
}
```

| 字段 | 说明 |
|---|---|
| `@call` | 必填字符串函数名，不是 `{name, args}` 对象 |
| `catalogId` | 函数对象同层可选目录 ID；缺省使用 surface 默认，不继承组件覆盖 |
| `args` | 参数格式和必填项由当前 catalog 的函数定义决定；参数值可按类型使用字面量、DataBinding 或嵌套 FunctionCall |
| `@path` | DataBinding 的唯一字段，读取数据模型；ChildList 的 `path` 不属于 DataBinding |

函数表达式不携带 `returnType`、`invokeMode`、`allowedCallers`、`requiresUserActivation` 等注册元数据。`formatString` 插值沿用外层 catalog，不能用 `${...}` 调用另一个 catalog 中的函数；合并 Demo 目录未声明 `formatString`，不能把它指向该目录。跨目录计算使用带显式 `catalogId` 的直接或嵌套函数表达式。模板下标为 `{"@call":"@index"}`，可附 `args.offset`，仅模板项上下文可用。

### Action 调用

以下是组件声明片段，不是 RPC envelope：

```json
{
  "id": "log-button",
  "component": "Button",
  "child": "log-label",
  "action": {
    "functionCall": {
      "@call": "logEvent",
      "catalogId": "demo_custom_catalog_v1_0.json",
      "args": { "event": "button_click", "data": "demo" }
    }
  }
}
```

业务树需提供 `log-label`。`action` 为 `event` 与 `functionCall` 二选一，不能把 `callAgentFunction` 直接放在 action 中。函数执行仍受宿主精确注册与本地策略约束；事件点击回传则是 `{"version":"1.0","action":{...}}`，详见 [1.0 报文指南](A2UI_V10_MIGRATION.md)。

### 校验条件

Checkable 组件使用 `@checks`，每条规则的 `condition` 必填且只能是 DataBinding 或 FunctionCall；可选 `message` 为静态字符串。

```json
{
  "id": "email-input",
  "component": "TextField",
  "label": "Email",
  "value": { "@path": "/email" },
  "@checks": [
    {
      "condition": { "@call": "required", "args": { "value": { "@path": "/email" } } },
      "message": "Email is required"
    }
  ]
}
```

此片段使用 basic surface 默认目录。协议允许 condition 返回 Boolean 或结构化校验结果，Boolean 会按校验结果转换；本项目自定义 catalog 的 `isVip` 返回 Boolean，不应宣称它实现了 `ValidationResult` 契约，业务校验优先使用 catalog 声明的校验函数。路径/嵌套表达式解析、循环/深度保护、失败 check 不放行与生命周期清理继续保留；schema 默认值与参数合法性由服务端生成和离线测试保证，不在客户端补验。

## 平台注册

### Android

```kotlin
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView

A2UISurfaceView.registerCatalogFunctionImplementation(
    catalogId = "demo_custom_catalog_v1_0.json",
    name = "getGreeting",
    returnType = A2UISurfaceView.RETURN_TYPE_STRING
) { args ->
    val name = args.optString("name", "World")
    "Hello, $name!"
}
```

handler 参数是 `JSONObject`；注销使用 `unregisterCatalogFunction(name, catalogId)`。同步表达式应快速返回，不阻塞渲染。异步完成能力与执行线程以当前平台实现为准，不用旧的“仅 void 可异步”约定推导新接口行为。

### iOS

```swift
A2UISurfaceView.registerCatalogFunctionImplementation(
    catalogId: "demo_custom_catalog_v1_0.json",
    name: "getGreeting",
    returnType: A2UISurfaceView.returnTypeString
) { args in
    let name = args["name"] as? String ?? "World"
    return "Hello, \(name)!"
}
```

handler 参数是 `[String: Any]`，数值按当前桥接类型处理；注销使用 `unregisterCatalogFunction(name:catalogId:)`。注册码、native 结果解码与 wire schema 是不同职责。

### HarmonyOS

```typescript
import { registerA2UICatalogFunctionImplementation } from '@kuikly-a2ui-open/render';

registerA2UICatalogFunctionImplementation(
  'demo_custom_catalog_v1_0.json',
  'getGreeting',
  'string',
  'sync',
  (args) => {
    const name = (args['name'] as string) ?? 'World';
    return `Hello, ${name}!`;
  }
);
```

使用当前 SDK 导出的精确接口，不以旧全局注册代替 catalog 实现。平台实际参数、回调和权限行为应以源码与真实验收为准；文档 JSON 合规不证明三端异步端到端已验收。

## 服务端 Catalog 与离线校验

离线契约参考 [`catalogs/demo_custom_catalog_v1_0.json`](../catalogs/demo_custom_catalog_v1_0.json)，合并声明两个组件 `A2UIWeb`、`MyA2UIView` 与七个函数 `getGreeting`、`formatPhone`、`isVip`、`calculateDiscount`、`logEvent`、`buildSummary`、`fetchUser`。它不包含 basic 组件或函数，不能作为含有 `Text`/`Column` 的 surface 基础目录。

现行 catalog 完整物化并声明 `protocolVersion: "1.0"`、精确 `catalogId: "demo_custom_catalog_v1_0.json"`、函数 `properties.@call` 常量及参数 schema；`returnType` 是函数定义级元数据，不是 `properties.returnType` wire 属性。叶子 `$defs` 保留，`$defs.anyComponent` 与 `$defs.anyFunction` 均是覆盖各自全部成员的本地 `oneOf`，不再有空联合。它不使用 `extends`，不跨 catalog `$ref`，不合入 Basic Catalog，也不扩大服务端与 Web 的默认授权。

`python3 scripts/validate_v1_0_catalogs.py --check --self-test` 用于严格正负校验，只物化根目录 JSON，不再生成 Kotlin Catalog 或平台 `a2ui_catalogs` 资源。核心 `getRendererCapabilities()` 无参数、无 `includeInline`，当前握手只导出 `1.0.supportedCatalogIds`；成员名保存在本地能力映射，不携带 Catalog 文档。

## RPC、生命周期与排查

RPC 调用采用 `functionCallId` 与嵌套 `callFunction`；响应用同一 ID 与恰好一个 `value` / `error`，不发送 `requestId` / `result` / native timeout 字段。见 [RPC 宿主指南](RPC_HOST_INTEGRATION.md)。

空结果或未调用时依次检查：注册是否早于 `writeStream`、函数 `catalogId` 与名称是否精确一致、数据绑定是否使用 `@path`、native returnType 是否与真实返回值匹配、本地权限与可信激活是否满足。不要通过放宽 schema、未知 ID 回退或 name-only 全局搜索“修复”。销毁 surface 时清理关联调用、订阅与缓存；宿主全局实现注销需独立管理，避免影响仍在使用该能力的其他页面。

## 参考源码

- [Android A2UISurfaceView](../a2ui-render-android/src/main/java/com/tencent/kuikly/a2ui/render/android/A2UISurfaceView.kt)
- [iOS A2UISurfaceView](../a2ui-render-ios/Sources/A2UISurfaceView.swift)
- [HarmonyOS 自定义函数 Demo](../ohosAppForNativePage/entry/src/main/ets/pages/CustomFunctionDemoPage.ets)
- [Catalog 能力映射设计](A2UI_CATALOG_RUNTIME_DESIGN.md)

旧版协议、旧 `extends` catalog 与 name-only 平台示例已从本文移除；源码示例与历史验收记录不构成额外协议版本支持承诺。
