import UIKit
import OpenKuiklyIOSRender

class ComposePageDemoViewController: UIViewController {
    static let composePages = Array(ComposePageRoutes.demos.dropFirst())
    let pageName: String
    private var delegator: KuiklyRenderViewControllerBaseDelegator?
    private let container = UIView()

    init(pageName: String = "A2UIComposeWeatherDemo") {
        guard let resolved = ComposePageRoutes.resolve(pageName) else { preconditionFailure("Unknown Compose page: \(pageName)") }
        self.pageName = resolved
        super.init(nibName: nil, bundle: nil)
    }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func viewDidLoad() {
        super.viewDidLoad()
        A2UIComposeRenderViewSupport.prepare(pageName: pageName)
        title = ComposePageRoutes.demos.first { $0.0 == pageName }?.1 ?? "A2UI in Compose Page"
        view.backgroundColor = UIColor(red: 245/255.0, green: 245/255.0, blue: 245/255.0, alpha: 1.0)
        container.translatesAutoresizingMaskIntoConstraints = false
        container.backgroundColor = UIColor(white: 0.96, alpha: 1.0)
        view.addSubview(container)
        NSLayoutConstraint.activate([
            container.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
            container.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            container.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            container.bottomAnchor.constraint(equalTo: view.bottomAnchor),
        ])
        let d = KuiklyRenderViewControllerBaseDelegator(pageName: pageName, pageData: [:])
        d.delegate = self
        delegator = d
        d.viewDidLoad(with: container)
    }
    override func viewDidLayoutSubviews() { super.viewDidLayoutSubviews(); delegator?.viewDidLayoutSubviews() }
    override func viewWillAppear(_ animated: Bool) { super.viewWillAppear(animated); delegator?.viewWillAppear() }
    override func viewDidAppear(_ animated: Bool) { super.viewDidAppear(animated); delegator?.viewDidAppear() }
    override func viewWillDisappear(_ animated: Bool) { super.viewWillDisappear(animated); delegator?.viewWillDisappear() }
    override func viewDidDisappear(_ animated: Bool) { super.viewDidDisappear(animated); delegator?.viewDidDisappear() }
}

extension ComposePageDemoViewController: KuiklyRenderViewControllerBaseDelegatorDelegate {
    func fetchContextCode(withPageName pageName: String, resultCallback callback: @escaping KuiklyContextCodeCallback) {
        callback("A2UIDemo", nil)
    }
    func createLoadingView() -> UIView { let view = UIView(); view.backgroundColor = .white; return view }
    func createErrorView() -> UIView { let view = UIView(); view.backgroundColor = .white; return view }
}

final class A2UISurfaceComposeDemoViewController: ComposePageDemoViewController {
    override init(pageName: String = "A2UIComposeSurfaceDemo") { super.init(pageName: pageName) }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }
    override func viewDidLoad() {
        super.viewDidLoad()
        title = ["A2UIComposeSurfaceDemo": "A2UI in Compose Page", "A2UIComposeChartDemo": "A2UIChart",
                 "A2UIComposeTableDemo": "A2UITable", "A2UIComposeRpcDemo": "RPC 演示",
                 "A2UIComposeCustomDSL": "Compose DSL 自定义组件与双向绑定"][pageName] ?? "Compose Page"
    }
}

final class ComposeDemoListViewController: UITableViewController {
    init() { super.init(style: .insetGrouped) }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }
    override func viewDidLoad() { super.viewDidLoad(); title = "Compose 页面接入示例" }
    override func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int { ComposePageRoutes.demos.count }
    override func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
        let cell = UITableViewCell(style: .subtitle, reuseIdentifier: nil)
        let page = ComposePageRoutes.demos[indexPath.row]
        cell.textLabel?.text = page.1
        cell.detailTextLabel?.text = page.0
        cell.accessoryType = .disclosureIndicator
        return cell
    }
    override func tableView(_ tableView: UITableView, didSelectRowAt indexPath: IndexPath) {
        tableView.deselectRow(at: indexPath, animated: true)
        navigationController?.pushViewController(ComposePageDemoViewController(pageName: ComposePageRoutes.demos[indexPath.row].0), animated: true)
    }
}
