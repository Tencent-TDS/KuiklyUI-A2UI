/*
 * Tencent is pleased to support the open source community by making KuiklyUI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * Licensed under the License of KuiklyUI;
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://github.com/Tencent-TDS/KuiklyUI-A2UI/blob/main/LICENSE
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import UIKit
import OpenKuiklyIOSRender
import OpenKuiklyA2UIIOSRender

final class ComposePageDemoViewController: UIViewController {

    static let composePages = [
        ("A2UIComposeComponents", "纯 Compose 基础组件"),
        ("A2UIComposeCards", "纯 Compose 多卡片"),
        ("A2UIComposeBinding", "纯 Compose 绑定与输入"),
        ("A2UIComposeCustom", "纯 Compose 自定义组件 / slot"),
        ("A2UIComposeList", "纯 Compose 模板列表"),
        ("A2UIComposeTheme", "纯 Compose 主题 / Local"),
        ("A2UIComposeProtocol", "纯 Compose 协议 / RPC"),
        ("A2UIComposeCoexistence", "纯 Compose 多实例生命周期")
    ]

    private let pageName: String
    private var delegator: KuiklyRenderViewControllerBaseDelegator?
    private let container = UIView()

    init(pageName: String = "ComposeSampleWithA2UI") {
        self.pageName = Self.composePages.contains { $0.0 == pageName } ? pageName : "ComposeSampleWithA2UI"
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) {
        pageName = "ComposeSampleWithA2UI"
        super.init(coder: coder)
    }

    // MARK: - Lifecycle

    override func viewDidLoad() {
        super.viewDidLoad()
        // KMP-registry fan-out + @Page warm-up in one shot. See
        // `A2UIKuiklyRenderViewSupport` KDoc for the full rationale
        // behind the two-argument overload.
        A2UIKuiklyRenderViewSupport.prepareForKuiklyPageHosting(
            pageName: pageName,
            frameworkName: "A2UIDemo"
        )

        title = Self.composePages.first { $0.0 == pageName }?.1 ?? "[Compose] A2UI in Kuikly Page"
        view.backgroundColor = UIColor(red: 245/255.0, green: 245/255.0, blue: 245/255.0, alpha: 1.0)

        setupContainer()
        setupDelegator()
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        delegator?.viewDidLayoutSubviews()
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        delegator?.viewWillAppear()
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        delegator?.viewDidAppear()
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        delegator?.viewWillDisappear()
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        delegator?.viewDidDisappear()
    }

    // MARK: - Setup

    private func setupContainer() {
        container.translatesAutoresizingMaskIntoConstraints = false
        container.backgroundColor = UIColor(white: 0.96, alpha: 1.0)
        view.addSubview(container)
        NSLayoutConstraint.activate([
            container.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
            container.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            container.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            container.bottomAnchor.constraint(equalTo: view.bottomAnchor),
        ])
    }

    private func setupDelegator() {
        let d = KuiklyRenderViewControllerBaseDelegator(
            pageName: pageName,
            pageData: [:]
        )
        d.delegate = self
        delegator = d
        d.viewDidLoad(with: container)
    }
}

// MARK: - KuiklyRenderViewControllerBaseDelegatorDelegate

extension ComposePageDemoViewController: KuiklyRenderViewControllerBaseDelegatorDelegate {

    /// The Compose page lives in the same `:demo` module, so the
    /// framework name is the same as the DSL variant.
    func fetchContextCode(withPageName pageName: String,
                          resultCallback callback: @escaping KuiklyContextCodeCallback) {
        callback("A2UIDemo", nil)
    }

    func createLoadingView() -> UIView {
        let v = UIView()
        v.backgroundColor = .white
        return v
    }

    func createErrorView() -> UIView {
        let v = UIView()
        v.backgroundColor = .white
        return v
    }
}
