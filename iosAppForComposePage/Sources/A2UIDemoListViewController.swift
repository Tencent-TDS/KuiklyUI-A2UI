import UIKit

class A2UIDemoListViewController: A2UIDemoBaseListViewController {
    override var listTitle: String { "A2UI - Compose Page" }
    override var headerSubtitle: String { "A2UI 嵌入 Compose DSL 页面" }
    override var sections: [A2UIDemoSection] {
        [
            A2UIDemoSection(title: "Compose 页面接入示例", entries: [
                A2UIDemoEntry(title: "卡片场景接入示例",
                    description: "在 Compose DSL 页面里嵌入 A2UIComposeSurface，点击按钮追加 A2UI 卡片",
                    icon: "🃏", color: UIColor(red: 1.0, green: 0.42, blue: 0.42, alpha: 1.0),
                    build: { A2UISurfaceComposeDemoViewController() }),
                A2UIDemoEntry(title: "内置 Table 表格",
                    description: "字符串单元格、固定表头、横纵滚动与通用 action，无需业务注册",
                    icon: "Table", color: UIColor(red: 0.33, green: 0.44, blue: 0.78, alpha: 1.0),
                    build: { A2UISurfaceComposeDemoViewController(pageName: "A2UIComposeTableDemo") }),
                A2UIDemoEntry(title: "自定义函数示例",
                    description: "注册 string/boolean/number/void 返回类型的自定义函数，验证表达式求值、check 条件、action 触发",
                    icon: "⚡", color: UIColor(red: 0.0, green: 0.54, blue: 0.48, alpha: 1.0),
                    build: { CustomFunctionComposeDemoViewController() }),
                A2UIDemoEntry(title: "自定义组件示例",
                    description: "Compose DSL 注册自定义组件，覆盖属性更新、slot 与双向数据绑定",
                    icon: "🧩", color: UIColor(red: 0.38, green: 0.0, blue: 0.93, alpha: 1.0),
                    build: { CustomComponentComposeDemoViewController() }),
                A2UIDemoEntry(title: "Compose DSL 自定义组件与双向绑定",
                    description: "公共 Kotlin 自定义组件：五类型编辑、同源镜像、标准控件联动、模板作用域及绑定切换",
                    icon: "DSL", color: UIColor(red: 0.31, green: 0.27, blue: 0.90, alpha: 1.0),
                    build: { A2UISurfaceComposeDemoViewController(pageName: "A2UIComposeCustomDSL") }),
                A2UIDemoEntry(title: "自定义 Icon 图片",
                    description: "通过 Compose Image 注册业务侧 Icon 图片，替换协议内建字形",
                    icon: "🎯", color: UIColor(red: 0.85, green: 0.11, blue: 0.38, alpha: 1.0),
                    build: { CustomIconComposeDemoViewController() }),
                A2UIDemoEntry(title: "Compose 页面接入示例",
                    description: "全部九个 Compose 集成示例：组件、绑定、主题、协议、多实例与生命周期",
                    icon: "🎨", color: UIColor(red: 0.34, green: 0.63, blue: 0.32, alpha: 1.0),
                    build: { ComposeDemoListViewController() }),
            ]),
            A2UIDemoSection(title: "组件展示", entries: [
                A2UIDemoEntry(title: "组件展示",
                    description: "展示 A2UI v1.0 协议语义化组件：Text、Row、Column、Card 等 18 个组件",
                    icon: "🔧", color: UIColor(red: 0.95, green: 0.61, blue: 0.07, alpha: 1.0),
                    build: { ComponentDemoViewController { dir, name, rootDir in
                        A2UIComponentTestComposePageViewController(componentDir: dir, componentName: name, rootDir: rootDir)
                    } }),
            ]),
        ]
    }
}
