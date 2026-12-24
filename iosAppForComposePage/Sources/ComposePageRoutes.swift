import Foundation

enum ComposePageRoutes {
    static let replicas = [
        "A2UISurfaceDemo": "A2UIComposeSurfaceDemo",
        "A2UICaseList": "A2UIComposeCaseList",
        "A2UIChartDemo": "A2UIComposeChartDemo",
        "A2UITableDemo": "A2UIComposeTableDemo",
        "A2UIRpcDemo": "A2UIComposeRpcDemo",
        "A2UICustomDSL": "A2UIComposeCustomDSL",
    ]
    static let demos = [
        ("A2UIComposeWeatherDemo", "Compose 天气卡片接入"),
        ("A2UIComposeComponents", "纯 Compose 基础组件"),
        ("A2UIComposeCards", "纯 Compose 多卡片"),
        ("A2UIComposeBinding", "纯 Compose 绑定与输入"),
        ("A2UIComposeCustom", "纯 Compose 自定义组件 / slot"),
        ("A2UIComposeList", "纯 Compose 模板列表"),
        ("A2UIComposeTheme", "纯 Compose 主题 / Local"),
        ("A2UIComposeProtocol", "纯 Compose 协议 / RPC"),
        ("A2UIComposeCoexistence", "纯 Compose 多实例生命周期"),
    ]

    static func resolve(_ page: String) -> String? {
        if let replica = replicas[page] { return replica }
        return replicas.values.contains(page) || demos.contains { $0.0 == page } ? page : nil
    }
}
