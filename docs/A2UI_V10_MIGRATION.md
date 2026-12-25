# A2UI 1.0 报文接入指南（Agent 下发侧）

> KuiklyUI-A2UI **仅支持 A2UI 1.0**。每条消息必须携带 `"version": "1.0"`；不支持缺失版本、其他版本或混合版本消息流。本文保留原有文件名，作为业务 Agent / 后端的现行报文速查，不提供旧版兼容示例。
>
> 协议依据：`ka2ui-harness/contracts/protocol/specification/v1_0/json/` 和 `ka2ui-harness/contracts/protocol/catalogs/basic/v1/catalog.json`。平台注册、权限与生命周期边界见 [Catalog 运行时设计](A2UI_CATALOG_RUNTIME_DESIGN.md)。

## 渲染入口选择

报文规则由共享 `a2ui` 会话处理，Native、Kuikly DSL 和纯 Kuikly Compose 共用协议语义、各自布局；不会共享可变 controller/session。纯 Compose 额外依赖 `a2ui-compose`，宿主接入见 [Compose Page 指南](A2UI_INTEGRATION_COMPOSE_PAGE.md)；[Native](A2UI_INTEGRATION_NATIVE_PAGE.md) / [Kuikly DSL](A2UI_INTEGRATION_KUIKLY_PAGE.md) 不因新增renderer强制引入Compose。

## 1. 消息与 surface 生命周期

每条 envelope 只包含 `version` 和一个对应方向的消息字段。Agent→Renderer 支持 `createSurface`、`updateComponents`、`updateDataModel`、`deleteSurface`、`callRendererFunction`、`agentFunctionResponse`；Renderer→Agent 支持 `action`、`callAgentFunction`、`rendererFunctionResponse`、`error`。

必须先创建 surface，再更新或删除。`surfaceId` 在 renderer 生命周期内须全局唯一；同一 ID 未删除前不得重复创建。系统隐式创建不可修改的 `Surface` 容器，其 `child` 固定为 `root`；业务组件树需提供 `id: "root"`，不得下发 `component: "Surface"`。

```json
{
  "version": "1.0",
  "createSurface": {
    "surfaceId": "s1",
    "catalogId": "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json",
    "dataModel": { "user": { "name": "Alice" } },
    "components": [
      { "id": "root", "component": "Text", "text": { "@path": "/user/name" } }
    ]
  }
}
```

`createSurface` 允许的字段为 `surfaceId`（必填）、`catalogId`、`sendDataModel`、`components`、`dataModel`、`metadata`。初始 `dataModel` 是对象，并先于内联组件求值。`sendDataModel` 仍是可选 Boolean，与内联初始数据用途不同，不是被删除或必须替换的字段。主题由宿主处理，不下发 `theme`、`defaultCatalogId`、`initialDataModel` 或 `catalogs`。

## 2. 动态值与模板下标

| 用途 | 1.0 表达式 |
|---|---|
| 数据绑定 | `{"@path":"/user/name"}` |
| 函数调用 | `{"@call":"formatNumber","args":{"value":42}}` |
| 指定函数 catalog | `{"@call":"getGreeting","catalogId":"demo_custom_catalog_v1_0.json","args":{"name":{"@path":"/user/name"}}}` |
| 当前模板项的零基下标 | `{"@call":"@index"}` |
| 一基模板下标 | `{"@call":"@index","args":{"offset":1}}` |

`@call` 的值必须是**字符串函数名**；`args` 和可选 `catalogId` 是同层字段。`@index` 是只在动态列表模板项上下文中可用的系统函数，不是独立的 `@index` 对象字段。DataBinding 只有 `@path`，不可混入其他属性。

动态 children 模板保持 `{"componentId":"row-template","path":"/items"}`，这里的 `path` 是 ChildList 字段，不改成 `@path`。模板项内 DataBinding 可用项作用域相对路径；普通字段使用 JSON Pointer 绝对路径。

## 3. 组件级字段：accessibility、checks、metadata

`@accessibility` 的允许字段为 `label`、`description`、`live`、`hidden`：label/description 是 DynamicString，hidden 是 DynamicBoolean，live 为 `off` / `polite` / `assertive`。不要用未加前缀的 `accessibility` 作为协议别名。

只有 catalog 声明为 Checkable 的组件可带 `@checks`。每个 check 必须包含 `condition`，其值是 DataBinding 或 FunctionCall；`message` 是可选静态字符串。condition 可返回 Boolean 或结构化校验结果，Boolean 按校验结果转换；具体行为遵循函数契约与运行时实现。

```json
{
  "id": "email",
  "component": "TextField",
  "label": "Email",
  "value": { "@path": "/email" },
  "@checks": [
    {
      "condition": { "@call": "required", "args": { "value": { "@path": "/email" } } },
      "message": "Email is required"
    }
  ],
  "@accessibility": { "label": "Email", "live": "polite" },
  "@metadata": { "extensions": { "source": "llm_reply" } }
}
```

组件 `@metadata` 与 surface `metadata` 的扩展内容放在 `extensions` 中。扩展 key 必须满足 Unicode 标识符规则，`a2ui_` 前缀保留给官方扩展。`@path` / `@call` 不是可任意混入组件根对象的字段；字段是否允许取决于协议类型与当前 catalog，不是只检查一个通用保留 key 白名单。

## 4. 数据模型更新

```json
{
  "version": "1.0",
  "updateDataModel": { "surfaceId": "s1", "path": "/user/name", "value": "Bob" }
}
```

`surfaceId` 与 `value` 必填；`path` 可选，省略或设为 `/` 表示整个模型。显式 `value: null` 删除目标键值，不能以省略 `value` 代替。批量更新可发送多条 envelope。

## 5. Action 声明与点击回传

组件 `action` 是 `event` 或 `functionCall` 二选一：

```json
{
  "id": "submit",
  "component": "Button",
  "child": "submit-label",
  "action": {
    "event": { "name": "submit", "userMessage": "Submit form", "context": { "name": { "@path": "/user/name" } } }
  }
}
```

点击事件由 SDK 转为 `{"version":"1.0","action":{...}}`，包含 `name`、`surfaceId`、`sourceComponentId`、`timestamp`、`context`，以及可选解析后的 `userMessage`。宿主读取 `message.action`，不是顶层 `event`；整数 native tag 不等于协议组件 ID。

本地函数声明为 `{"functionCall":{"@call":"openUrl","args":{"url":"https://example.com/"}}}`，执行受精确能力注册、本地权限与可信用户激活约束。组件 `action` 不支持直接放 `callAgentFunction` 或 `timeoutMs`；远端执行需宿主明确注册及路由。

## 6. 双向 RPC

### Agent→Renderer 调用

```json
{
  "version": "1.0",
  "callRendererFunction": {
    "surfaceId": "s1",
    "functionCallId": "r-1",
    "callFunction": {
      "@call": "getGreeting",
      "catalogId": "demo_custom_catalog_v1_0.json",
      "args": { "name": "Alice" }
    }
  }
}
```

`functionCallId` 与 `callFunction` 必填，且此方向 `callFunction.catalogId` 必填。`surfaceId` 可选；省略时在无 surface、空数据模型的根上下文执行。函数名与参数必须由对应 catalog 声明，示例需匹配客户端已注册的能力。

成功回复：

```json
{"version":"1.0","rendererFunctionResponse":{"functionCallId":"r-1","value":"Hello, Alice!"}}
```

失败回复：

```json
{"version":"1.0","rendererFunctionResponse":{"functionCallId":"r-1","error":{"code":"UNKNOWN_FUNCTION","message":"No matching implementation"}}}
```

### Renderer→Agent 调用与回复

```json
{"version":"1.0","callAgentFunction":{"surfaceId":"s1","functionCallId":"a-1","callFunction":{"@call":"fetchUser","catalogId":"example.com:agent_functions","args":{"id":42}}}}
```

```json
{"version":"1.0","agentFunctionResponse":{"functionCallId":"a-1","value":{"name":"Alice"}}}
```

`callAgentFunction` 的 `surfaceId`、`functionCallId`、`callFunction` 必填。Agent 必须原样复制关联 ID。两种 FunctionResponse 都只有 `functionCallId` 和恰好一个 `value` / `error`；error 只含必填字符串 `code` / `message`。不得下发 `requestId`、`result`、响应 `surfaceId`、`details`、`timeoutMs` 等未声明 wire 字段。超时配置与 native API 参数属于宿主实现，不是协议扩展。

## 7. 多 Catalog 与客户端边界

- surface 默认目录用 `createSurface.catalogId`；组件覆盖用 `@catalogId`；函数覆盖用函数对象同层 `catalogId`，不是 `@call.catalogId`。
- 组件查找为组件 `@catalogId` → surface 默认；函数查找为函数 `catalogId` → surface 默认。使用精确 `(catalogId, name)`，显式无效 ID 不回退，不做 name-only global fallback；函数不继承组件覆盖。
- Kuikly `styles`、`Chart`、`Table` 使用 [`kuikly_a2ui_catalog_v1_0.json`](../catalogs/kuikly_a2ui_catalog_v1_0.json)；仅自定义组件/函数的 catalog 不能冒充含标准组件的 basic 目录。
- 客户端仅维护能力 ID/成员名映射和精确实现。原生组件用 `registerCatalogRenderView`，函数用 `registerCatalogFunctionImplementation`；不加载 Catalog JSON、不执行运行时 schema/属性/参数契约校验、不生成 bundled schema。
- 核心 `getRendererCapabilities()` 无参数，只导出 `1.0.supportedCatalogIds`，不发送 `inlineCatalogs` 或 Catalog 文档。根 `catalogs/` 仅供服务端生成与离线严格校验。
- 流解析、树构建/循环保护、生命周期、可信激活、本地权限及 RPC 关联仍由客户端负责，不能把 wire 元数据当成授权凭据。

## 8. 下发检查清单

- [ ] 所有 envelope 使用 `"version": "1.0"`，且只有一个合法消息字段。
- [ ] 先创建 surface，再更新/删除，组件树包含 `root`。
- [ ] DataBinding 用 `@path`；FunctionCall 用字符串 `@call` 与同层 `args/catalogId`。
- [ ] 模板下标用 `{"@call":"@index"}`；ChildList 保留 `path/componentId`。
- [ ] `@checks` 用 `condition`，`@accessibility` 与 metadata 满足各自字段约束。
- [ ] `updateDataModel.value` 必填，删除用显式 null。
- [ ] RPC 用 `functionCallId/callFunction`；响应用 `value` 或 `error`，不混入 native 参数。
- [ ] 扩展组件/函数的 catalog ID 与客户端精确注册一致。

## 9. 参考样本

1.0 真机样本目录为 [`androidAppForTest/src/main/assets/v1_0/a2ui_v10_tests/`](../androidAppForTest/src/main/assets/v1_0/a2ui_v10_tests/)；平台接入见 [Native 页面指南](A2UI_INTEGRATION_NATIVE_PAGE.md)、[Kuikly 页面指南](A2UI_INTEGRATION_KUIKLY_PAGE.md)、[RPC 宿主指南](RPC_HOST_INTEGRATION.md)。历史实施记录不构成当前协议兼容承诺。
