/*
 * Tencent is pleased to support the open source community by making KuiklyUI-A2UI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import UIKit
import OpenKuiklyA2UIIOSRender
import WebKit

/// Custom Component Demo View Controller.
///
/// Demonstrates the A2UI custom component extension capability:
///  1. Registers two custom render views globally via `A2UISurfaceView.registerCustomRenderView`
///  2. Provides navigation to test cases for each custom component
///
/// The registered custom components are:
///  - A2UIWeb: A WKWebView component that supports a "source" property to load URLs
///  - MyA2UIView: A simple custom view that supports "text" and "textColor" properties
class CustomComponentDemoViewController: UIViewController, UITableViewDataSource, UITableViewDelegate {

    private static let rootDir = "a2ui_custom_components"
    private static let titleSuffix = "自定义组件"

    private let tableView = UITableView(frame: .zero, style: .insetGrouped)

    private struct ComponentInfo {
        let dir: String
        let name: String
        let description: String
        let icon: String
        let color: UIColor
    }

    private struct ComponentSection {
        let title: String
        let entries: [ComponentInfo]
    }

    private let sections: [ComponentSection] = [
        ComponentSection(title: "WebView 自定义组件", entries: [
            ComponentInfo(
                dir: "01_web_view",
                name: "A2UIWeb → WKWebView",
                description: "自定义 WebView 组件，支持 source 属性加载网页。演示通过 registerCustomRenderView 注册自定义组件。",
                icon: "🌐",
                color: UIColor(red: 0.91, green: 0.12, blue: 0.39, alpha: 1.0)
            )
        ]),
        ComponentSection(title: "双向绑定自定义组件", entries: [
            ComponentInfo(
                dir: "02_my_view",
                name: "MyA2UIView → 双向绑定面板",
                description: "保留文字样式展示，体验 A2UI 1.0 五种类型的双向编辑、同源预览与只读镜像。",
                icon: "🏷️",
                color: UIColor(red: 0.38, green: 0.0, blue: 0.93, alpha: 1.0)
            )
        ])
    ]

    override func viewDidLoad() {
        super.viewDidLoad()
        title = "自定义组件示例"
        view.backgroundColor = .systemGroupedBackground

        Self.install()

        setupTableView()
    }

    // MARK: - Custom Component Registration

    static func install() {
        A2UISurfaceView.registerCustomRenderView(viewName: "A2UIWeb", creator: { A2UIWebView() },
            measurer: { width, _ in A2UISurfaceView.A2UICustomViewSize(width: width, height: 240) })
        A2UISurfaceView.registerCustomRenderView(viewName: "MyA2UIView", creator: { MyA2UIView() },
            measurer: { width, _ in A2UISurfaceView.A2UICustomViewSize(width: width, height: 200) })
        // 1. A2UIWeb: A WKWebView component with "source" property.
        //    Measurer reports intrinsic size: width = parent cross-axis
        //    constraint, height = 240pt.
        A2UISurfaceView.registerCatalogRenderView(
            catalogId: "demo_custom_catalog_v1_0.json",
            componentType: "A2UIWeb",
            creator: { A2UIWebView() },
            measurer: { constraintWidth, _ in
                A2UISurfaceView.A2UICustomViewSize(width: constraintWidth, height: 240)
            }
        )

        // The legacy display is 200pt; editor/mirror fixtures override height to 560/300pt.
        A2UISurfaceView.registerCatalogRenderView(
            catalogId: "demo_custom_catalog_v1_0.json",
            componentType: "MyA2UIView",
            creator: { MyA2UIView() },
            measurer: { constraintWidth, _ in
                A2UISurfaceView.A2UICustomViewSize(width: constraintWidth, height: 200)
            },
            writableProperties: MyA2UIView.writableProperties
        )

        print("✅ [CustomComponent] All custom components registered: A2UIWeb, MyA2UIView")
    }

    // MARK: - Table View Setup

    private func setupTableView() {
        tableView.dataSource = self
        tableView.delegate = self
        tableView.register(ComponentCell.self, forCellReuseIdentifier: "ComponentCell")
        tableView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(tableView)

        NSLayoutConstraint.activate([
            tableView.topAnchor.constraint(equalTo: view.topAnchor),
            tableView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            tableView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            tableView.bottomAnchor.constraint(equalTo: view.bottomAnchor)
        ])

        // Header
        let headerView = UIView(frame: CGRect(x: 0, y: 0, width: view.bounds.width, height: 60))
        let headerLabel = UILabel()
        headerLabel.text = "✅ 已注册 2 个自定义组件\nA2UIWeb (WKWebView), MyA2UIView (双向绑定面板)"
        headerLabel.font = .systemFont(ofSize: 12)
        headerLabel.textColor = .secondaryLabel
        headerLabel.numberOfLines = 0
        headerLabel.translatesAutoresizingMaskIntoConstraints = false
        headerView.addSubview(headerLabel)
        NSLayoutConstraint.activate([
            headerLabel.leadingAnchor.constraint(equalTo: headerView.leadingAnchor, constant: 20),
            headerLabel.trailingAnchor.constraint(equalTo: headerView.trailingAnchor, constant: -20),
            headerLabel.bottomAnchor.constraint(equalTo: headerView.bottomAnchor, constant: -8)
        ])
        tableView.tableHeaderView = headerView
    }

    // MARK: - UITableViewDataSource

    func numberOfSections(in tableView: UITableView) -> Int { sections.count }

    func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
        return sections[section].entries.count
    }

    func tableView(_ tableView: UITableView, titleForHeaderInSection section: Int) -> String? {
        return sections[section].title
    }

    func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
        let cell = tableView.dequeueReusableCell(withIdentifier: "ComponentCell", for: indexPath) as! ComponentCell
        let entry = sections[indexPath.section].entries[indexPath.row]
        cell.configure(icon: entry.icon, name: entry.name, description: entry.description, color: entry.color)
        return cell
    }

    // MARK: - UITableViewDelegate

    func tableView(_ tableView: UITableView, heightForRowAt indexPath: IndexPath) -> CGFloat { 78 }

    func tableView(_ tableView: UITableView, didSelectRowAt indexPath: IndexPath) {
        tableView.deselectRow(at: indexPath, animated: true)
        let entry = sections[indexPath.section].entries[indexPath.row]
        if hasTestCases(for: entry.dir) {
            let vc = A2UIComponentTestViewController(
                componentDir: entry.dir,
                componentName: entry.name,
                rootDir: Self.rootDir,
                titleSuffix: Self.titleSuffix
            )
            navigationController?.pushViewController(vc, animated: true)
        } else {
            showToast(message: "\(entry.name) 暂未提供测试用例")
        }
    }

    // MARK: - Helpers

    private func hasTestCases(for dir: String) -> Bool {
        guard let resourcePath = Bundle.main.resourcePath else { return false }
        let dirPath = (resourcePath as NSString)
            .appendingPathComponent(Self.rootDir)
            .appending("/\(dir)")
        var isDir: ObjCBool = false
        let fm = FileManager.default
        guard fm.fileExists(atPath: dirPath, isDirectory: &isDir), isDir.boolValue else { return false }
        guard let files = try? fm.contentsOfDirectory(atPath: dirPath) else { return false }
        return files.contains { $0.hasSuffix(".json") }
    }

    private func showToast(message: String) {
        let toast = UILabel()
        toast.text = message
        toast.textColor = .white
        toast.backgroundColor = UIColor.black.withAlphaComponent(0.75)
        toast.font = .systemFont(ofSize: 13)
        toast.textAlignment = .center
        toast.numberOfLines = 0
        toast.layer.cornerRadius = 8
        toast.clipsToBounds = true
        toast.alpha = 0
        toast.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(toast)
        NSLayoutConstraint.activate([
            toast.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            toast.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor, constant: -40),
            toast.widthAnchor.constraint(lessThanOrEqualTo: view.widthAnchor, constant: -40),
            toast.heightAnchor.constraint(greaterThanOrEqualToConstant: 36)
        ])
        UIView.animate(withDuration: 0.2, animations: { toast.alpha = 1 }) { _ in
            UIView.animate(withDuration: 0.25, delay: 1.4, options: [], animations: {
                toast.alpha = 0
            }, completion: { _ in toast.removeFromSuperview() })
        }
    }
}

// MARK: - Custom Component Implementations

/// A2UIWeb: A custom WKWebView component for A2UI.
/// Supports the "source" property to load a URL.
///
/// This class implements `KuiklyRenderViewExportProtocol` by extending UIView
/// and embedding a WKWebView inside.
/// Intrinsic size (240pt height) is reported through the `measurer` registered
/// alongside this creator in `CustomComponentDemoViewController.install()` — A2UI now
/// relies on the Kuikly Module channel (`A2UIBridgeModule.calculateCustomViewSize`)
/// instead of the previous `+hrv_createShadow` path, so this class no longer
/// implements that selector.
@objc(A2UIWeb)
class A2UIWebView: UIView, KuiklyRenderViewExportProtocol {

    private let webView: WKWebView = {
        let config = WKWebViewConfiguration()
        let wv = WKWebView(frame: .zero, configuration: config)
        wv.translatesAutoresizingMaskIntoConstraints = false
        return wv
    }()

    override init(frame: CGRect) {
        super.init(frame: frame)
        addSubview(webView)
        NSLayoutConstraint.activate([
            webView.topAnchor.constraint(equalTo: topAnchor),
            webView.leadingAnchor.constraint(equalTo: leadingAnchor),
            webView.trailingAnchor.constraint(equalTo: trailingAnchor),
            webView.bottomAnchor.constraint(equalTo: bottomAnchor)
        ])
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    // KuiklyRenderViewExportProtocol - setProp
    @objc func hrv_setProp(withKey propKey: String, propValue: Any) {
        // Handle standard CSS properties (frame, backgroundColor, opacity, etc.)
        if css_setProp(withKey: propKey, value: propValue) {
            return
        }
        // Handle custom properties
        if propKey == "source", let url = propValue as? String, !url.isEmpty {
            if let requestURL = URL(string: url) {
                webView.load(URLRequest(url: requestURL))
            }
        }
    }

    // KuiklyRenderViewExportProtocol - resetProp
    @objc func hrv_resetPropWithKey(_ propKey: String) {
        if propKey == "source" {
            webView.load(URLRequest(url: URL(string: "about:blank")!))
        }
    }

    // KuiklyRenderViewExportProtocol - setShadow
    @objc func hrv_setShadow(_ shadow: Any) {
        // No shadow is attached by A2UI any more — intrinsic size is
        // reported through the measurer registered in
        // `A2UISurfaceView.registerCustomRenderView(...)`.
    }
}

/// A2UI 1.0 custom property binding panel, with the original display mode preserved.
@objc(MyA2UIView)
class MyA2UIView: UIView, KuiklyRenderViewExportProtocol, UITextViewDelegate {
    static let writableProperties = [
        "text": "string", "count": "number", "enabled": "boolean",
        "labels": "stringList", "payload": "json"
    ]

    private let label = UILabel()
    private let scrollView = UIScrollView()
    private let stack = UIStackView()
    private let titleLabel = UILabel()
    private let modeLabel = UILabel()
    private let textField = UITextField()
    private let numberField = UITextField()
    private let enabledSwitch = UISwitch()
    private let jsonView = UITextView()
    private let statusLabel = UILabel()
    private let previewLabel = UILabel()
    private var editorRows: [UIView] = []
    private var valueLabels: [String: UILabel] = [:]
    private var labelButtons: [UIButton] = []
    private let labelOptions = ["Kotlin", "Native", "A2UI"]
    private var values: [String: Any] = [:]
    private var payloadJson: String?
    private var mode = "display"
    private var tokensJson = "{}"
    private var owningPagerId: String?
    private var bindingNativeRef: Int32?
    private var propertyValueTypes: [String: String] = [:]
    private var rawPropertyValues: [String: Any] = [:]
    private var draftProperties = Set<String>()
    private var draftTokens: [String: String] = [:]
    private var isApplyingProps = false

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = UIColor(red: 232/255.0, green: 245/255.0, blue: 233/255.0, alpha: 1.0)
        clipsToBounds = true
        label.font = .systemFont(ofSize: 16)
        label.textAlignment = .center
        label.textColor = UIColor(red: 0.2, green: 0.2, blue: 0.2, alpha: 1.0)
        label.translatesAutoresizingMaskIntoConstraints = false
        addSubview(label)
        scrollView.translatesAutoresizingMaskIntoConstraints = false
        scrollView.keyboardDismissMode = .interactive
        addSubview(scrollView)
        stack.axis = .vertical
        stack.spacing = 10
        stack.translatesAutoresizingMaskIntoConstraints = false
        scrollView.addSubview(stack)
        NSLayoutConstraint.activate([
            label.topAnchor.constraint(equalTo: topAnchor),
            label.leadingAnchor.constraint(equalTo: leadingAnchor),
            label.trailingAnchor.constraint(equalTo: trailingAnchor),
            label.bottomAnchor.constraint(equalTo: bottomAnchor),
            scrollView.topAnchor.constraint(equalTo: topAnchor),
            scrollView.leadingAnchor.constraint(equalTo: leadingAnchor),
            scrollView.trailingAnchor.constraint(equalTo: trailingAnchor),
            scrollView.bottomAnchor.constraint(equalTo: bottomAnchor),
            stack.topAnchor.constraint(equalTo: scrollView.contentLayoutGuide.topAnchor, constant: 14),
            stack.leadingAnchor.constraint(equalTo: scrollView.contentLayoutGuide.leadingAnchor, constant: 14),
            stack.trailingAnchor.constraint(equalTo: scrollView.contentLayoutGuide.trailingAnchor, constant: -14),
            stack.bottomAnchor.constraint(equalTo: scrollView.contentLayoutGuide.bottomAnchor, constant: -14),
            stack.widthAnchor.constraint(equalTo: scrollView.frameLayoutGuide.widthAnchor, constant: -28)
        ])
        setupPanel()
        updateMode()
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override var intrinsicContentSize: CGSize {
        CGSize(width: UIView.noIntrinsicMetric, height: mode == "editor" ? 560 : mode == "mirror" ? 300 : 200)
    }

    private func setupPanel() {
        titleLabel.font = .systemFont(ofSize: 19, weight: .bold)
        titleLabel.numberOfLines = 0
        stack.addArrangedSubview(titleLabel)
        modeLabel.font = .systemFont(ofSize: 12, weight: .medium)
        modeLabel.textColor = .secondaryLabel
        modeLabel.numberOfLines = 0
        stack.addArrangedSubview(modeLabel)

        configureField(textField, placeholder: "输入文字，即时同步")
        textField.addTarget(self, action: #selector(textChanged), for: .editingChanged)
        addProperty("text", caption: "文字 · string", editor: textField)

        configureField(numberField, placeholder: "有限数字，如 3.5")
        numberField.keyboardType = .numbersAndPunctuation
        numberField.addTarget(self, action: #selector(numberDraftChanged), for: .editingChanged)
        let numberRow = UIStackView(arrangedSubviews: [
            button("−", action: #selector(decrement)), numberField,
            button("+", action: #selector(increment)), button("提交", action: #selector(applyNumber))
        ])
        numberRow.spacing = 8
        numberField.setContentHuggingPriority(.defaultLow, for: .horizontal)
        addProperty("count", caption: "计数 · number", editor: numberRow)

        enabledSwitch.addTarget(self, action: #selector(enabledChanged), for: .valueChanged)
        let switchRow = UIStackView(arrangedSubviews: [enabledSwitch, UIView()])
        addProperty("enabled", caption: "开关 · boolean", editor: switchRow)

        let labelsRow = UIStackView()
        labelsRow.spacing = 8
        labelsRow.distribution = .fillEqually
        for (index, option) in labelOptions.enumerated() {
            let choice = button(option, action: #selector(labelChanged(_:)))
            choice.tag = index
            labelsRow.addArrangedSubview(choice)
            labelButtons.append(choice)
        }
        addProperty("labels", caption: "多选标签 · stringList", editor: labelsRow)

        jsonView.font = .monospacedSystemFont(ofSize: 12, weight: .regular)
        jsonView.backgroundColor = .secondarySystemGroupedBackground
        jsonView.layer.cornerRadius = 8
        jsonView.autocorrectionType = .no
        jsonView.autocapitalizationType = .none
        jsonView.smartQuotesType = .no
        jsonView.smartDashesType = .no
        jsonView.delegate = self
        jsonView.heightAnchor.constraint(equalToConstant: 90).isActive = true
        let jsonRow = UIStackView(arrangedSubviews: [jsonView, button("应用 JSON", action: #selector(applyJSON))])
        jsonRow.axis = .vertical
        jsonRow.spacing = 6
        addProperty("payload", caption: "结构化数据 · JSON（含标量与 null）", editor: jsonRow)

        previewLabel.font = .monospacedSystemFont(ofSize: 12, weight: .medium)
        previewLabel.numberOfLines = 0
        stack.addArrangedSubview(previewLabel)
        statusLabel.font = .systemFont(ofSize: 12)
        statusLabel.numberOfLines = 0
        statusLabel.textColor = .secondaryLabel
        stack.addArrangedSubview(statusLabel)
        refreshPreview("textPreview")
    }

    private func configureField(_ field: UITextField, placeholder: String) {
        field.borderStyle = .roundedRect
        field.font = .systemFont(ofSize: 14)
        field.placeholder = placeholder
        field.autocorrectionType = .no
        field.autocapitalizationType = .none
        field.heightAnchor.constraint(greaterThanOrEqualToConstant: 36).isActive = true
    }

    private func button(_ title: String, action: Selector) -> UIButton {
        let result = UIButton(type: .system)
        result.setTitle(title, for: .normal)
        result.titleLabel?.font = .systemFont(ofSize: 13, weight: .semibold)
        result.backgroundColor = .secondarySystemGroupedBackground
        result.layer.cornerRadius = 8
        result.heightAnchor.constraint(greaterThanOrEqualToConstant: 34).isActive = true
        result.addTarget(self, action: action, for: .touchUpInside)
        return result
    }

    private func addProperty(_ property: String, caption: String, editor: UIView) {
        let section = UIStackView()
        section.axis = .vertical
        section.spacing = 5
        let heading = UILabel()
        heading.font = .systemFont(ofSize: 12, weight: .semibold)
        heading.numberOfLines = 0
        heading.text = caption
        section.addArrangedSubview(heading)
        section.addArrangedSubview(editor)
        editorRows.append(editor)
        let value = UILabel()
        value.font = .monospacedSystemFont(ofSize: 11, weight: .regular)
        value.textColor = .secondaryLabel
        value.numberOfLines = 0
        section.addArrangedSubview(value)
        valueLabels[property] = value
        stack.addArrangedSubview(section)
        refreshPreview(property)
    }

    private func updateMode() {
        label.isHidden = mode != "display"
        scrollView.isHidden = mode == "display"
        editorRows.forEach { $0.isHidden = mode != "editor" }
        modeLabel.text = mode == "editor" ? "A2UI 1.0 · 用户操作写回绑定路径" : "A2UI 1.0 · 只读镜像，观察同源刷新"
        titleLabel.text = values["title"] as? String ?? (mode == "editor" ? "双向绑定编辑器" : "同源数据镜像")
        statusLabel.text = mode == "editor" ? "文字、开关、多选即时同步；数字与 JSON 需提交。" : "镜像只接收模型更新，不回传事件。"
        invalidateIntrinsicContentSize()
    }

    @objc func hrv_setProp(withKey propKey: String, propValue: Any) {
        let wasApplyingProps = isApplyingProps
        isApplyingProps = true
        defer { isApplyingProps = wasApplyingProps }
        if propKey == "__a2uiBindingPagerId" {
            owningPagerId = (propValue as? String).flatMap { $0.isEmpty ? nil : $0 }
            return
        }
        if propKey == "__a2uiBindingNativeRef" {
            bindingNativeRef = (propValue as? String).flatMap { raw in
                guard let reference = Int32(raw), reference > 0, String(reference) == raw else { return nil }
                return reference
            }
            return
        }
        if propKey == "__a2uiPropertyValueTypes" {
            let types: [String: String]
            if let json = propValue as? String,
               let data = json.data(using: .utf8),
               let decoded = (try? JSONSerialization.jsonObject(with: data)) as? [String: String] {
                types = decoded
            } else if let decoded = propValue as? [String: String] {
                types = decoded
            } else {
                if propValue is NSNull {
                    propertyValueTypes.removeAll()
                    rawPropertyValues.removeAll()
                }
                return
            }
            let changed = types.keys.filter { propertyValueTypes[$0] != types[$0] && rawPropertyValues[$0] != nil }
            propertyValueTypes.merge(types) { _, next in next }
            for property in changed {
                if let rawValue = rawPropertyValues[property] {
                    hrv_setProp(withKey: property, propValue: rawValue)
                }
            }
            return
        }
        if propKey == A2UICustomPropertyBinding.bindingTokensProp {
            if let json = propValue as? String,
               let data = json.data(using: .utf8),
               (try? JSONSerialization.jsonObject(with: data)) is [String: String] {
                tokensJson = json
            } else {
                tokensJson = "{}"
                draftTokens.removeAll()
            }
            return
        }
        let wireValue = propValue
        rawPropertyValues[propKey] = wireValue
        guard let propValue = decodedPropValue(propKey, value: propValue) else {
            statusLabel.text = "\(propKey) 属性 JSON 解析失败，未应用。"
            return
        }
        if css_setProp(withKey: propKey, value: propValue) { return }
        let isNull = propValue is NSNull
        switch propKey {
        case "mode":
            let next = propValue as? String ?? "display"
            mode = ["editor", "mirror"].contains(next) ? next : "display"
            updateMode()
        case "textColor":
            if isNull {
                label.textColor = UIColor(red: 0.2, green: 0.2, blue: 0.2, alpha: 1.0)
            } else if let color = UIColor.fromCustomValue(propValue) {
                label.textColor = color
            }
        case "title":
            values[propKey] = isNull ? nil : propValue
            titleLabel.text = values["title"] as? String ?? (mode == "editor" ? "双向绑定编辑器" : "同源数据镜像")
        case "text", "count", "enabled", "labels", "payload", "textPreview":
            values[propKey] = isNull ? nil : propValue
            if propKey == "payload" {
                if isNull {
                    payloadJson = nil
                } else if let raw = wireValue as? String,
                          let type = propertyValueTypes[propKey], type != "string" {
                    payloadJson = raw
                } else {
                    payloadJson = jsonString(propValue)
                }
            }
            clearDraft(propKey)
            updateControl(propKey)
            refreshPreview(propKey)
        default:
            break
        }
    }

    @objc func hrv_resetPropWithKey(_ propKey: String) {
        if propKey == "__a2uiBindingPagerId" {
            owningPagerId = nil
        } else if propKey == "__a2uiBindingNativeRef" {
            bindingNativeRef = nil
        } else if propKey == "__a2uiPropertyValueTypes" {
            propertyValueTypes.removeAll()
            rawPropertyValues.removeAll()
        } else if propKey == A2UICustomPropertyBinding.bindingTokensProp {
            tokensJson = "{}"
            draftTokens.removeAll()
        } else {
            propertyValueTypes.removeValue(forKey: propKey)
            hrv_setProp(withKey: propKey, propValue: NSNull())
            rawPropertyValues.removeValue(forKey: propKey)
        }
    }

    @objc func hrv_prepareForeReuse() {
        owningPagerId = nil
        bindingNativeRef = nil
        tokensJson = "{}"
        propertyValueTypes.removeAll()
        draftTokens.removeAll()
        draftProperties.removeAll()
        values.removeAll()
        for key in ["text", "count", "enabled", "labels", "payload", "textPreview", "title", "textColor", "mode"] {
            hrv_resetPropWithKey(key)
        }
        rawPropertyValues.removeAll()
    }

    @objc func hrv_setShadow(_ shadow: Any) {}

    override func removeFromSuperview() {
        owningPagerId = nil
        bindingNativeRef = nil
        tokensJson = "{}"
        rawPropertyValues.removeAll()
        draftTokens.removeAll()
        draftProperties.removeAll()
        super.removeFromSuperview()
    }

    private func decodedPropValue(_ property: String, value: Any) -> Any? {
        guard let raw = value as? String, let type = propertyValueTypes[property] else { return value }
        switch type {
        case "string":
            return raw
        case "null":
            return NSNull()
        case "number", "boolean", "object", "array":
            guard let data = raw.data(using: .utf8) else { return nil }
            return try? JSONSerialization.jsonObject(with: data, options: [.fragmentsAllowed])
        default:
            return value
        }
    }

    private func updateControl(_ property: String) {
        switch property {
        case "text":
            let text = values[property] as? String ?? ""
            label.text = text
            if textField.text != text { textField.text = text }
        case "count":
            numberField.text = values[property].flatMap { jsonString($0) } ?? ""
        case "enabled":
            enabledSwitch.setOn((values[property] as? NSNumber)?.boolValue ?? false, animated: false)
        case "labels":
            let selected = values[property] as? [String] ?? []
            for (index, button) in labelButtons.enumerated() {
                button.isSelected = selected.contains(labelOptions[index])
                button.backgroundColor = button.isSelected ? tintColor.withAlphaComponent(0.18) : .secondarySystemGroupedBackground
                button.accessibilityValue = button.isSelected ? "已选择" : "未选择"
            }
        case "payload":
            jsonView.text = payloadJson ?? ""
        default:
            break
        }
    }

    private func jsonString(_ value: Any) -> String? {
        guard let data = try? JSONSerialization.data(withJSONObject: value, options: [.fragmentsAllowed, .sortedKeys]) else { return nil }
        return String(data: data, encoding: .utf8)
    }

    private func refreshPreview(_ property: String) {
        let json = property == "payload" ? (payloadJson ?? "null") : (jsonString(values[property] ?? NSNull()) ?? "null")
        if property == "textPreview" {
            previewLabel.text = "textPreview（同路径，只读）: \(json)"
        } else {
            valueLabels[property]?.text = "模型 \(property) = \(json)"
        }
    }

    private func userChanged(_ property: String, value: Any, rawJson: String? = nil) {
        guard !isApplyingProps, mode == "editor" else { return }
        let currentToken = A2UICustomPropertyBinding.bindingToken(tokensJson: tokensJson, property: property)
        let hasDraft = draftProperties.contains(property)
        let capturedToken = hasDraft ? draftTokens[property] : currentToken
        if hasDraft && capturedToken != currentToken {
            draftTokens.removeValue(forKey: property)
            statusLabel.text = "\(property) 绑定已改变，旧草稿未提交；请重新编辑。"
            return
        }
        defer { clearDraft(property) }
        values[property] = value is NSNull ? nil : value
        if property == "payload" {
            payloadJson = value is NSNull ? nil : (rawJson ?? jsonString(value))
        }
        if property != "text" {
            isApplyingProps = true
            updateControl(property)
            isApplyingProps = false
        }
        refreshPreview(property)
        guard let token = capturedToken else {
            statusLabel.text = "\(property) 无可写绑定；仅更新本地预览。"
            return
        }
        guard let pagerId = owningPagerId, !pagerId.isEmpty,
              let nativeRef = bindingNativeRef, nativeRef > 0,
              let valueJson = rawJson ?? jsonString(value) else {
            statusLabel.text = "原生绑定身份不可用，未发送 \(property)。"
            return
        }
        let sent = A2UICustomPropertyBinding.notify(
            pagerId: pagerId, nativeRef: nativeRef, property: property, valueJson: valueJson, token: token
        )
        statusLabel.text = sent ? "已提交 \(property) 原生绑定处理，请观察同源预览。" : "\(property) 修改未提交。"
    }

    @objc private func textChanged() {
        userChanged("text", value: textField.text ?? "")
    }

    private func captureDraft(_ property: String) {
        if draftProperties.contains(property), draftTokens[property] != nil { return }
        draftProperties.insert(property)
        draftTokens[property] = A2UICustomPropertyBinding.bindingToken(tokensJson: tokensJson, property: property)
    }

    private func clearDraft(_ property: String) {
        draftProperties.remove(property)
        draftTokens.removeValue(forKey: property)
    }

    @objc private func numberDraftChanged() {
        guard !isApplyingProps, mode == "editor" else { return }
        captureDraft("count")
        statusLabel.text = "数字草稿尚未提交。"
    }

    func textViewDidChange(_ textView: UITextView) {
        guard !isApplyingProps, mode == "editor", textView === jsonView else { return }
        captureDraft("payload")
        statusLabel.text = "JSON 草稿尚未提交。"
    }

    private func finiteNumber() -> Double? {
        guard let text = numberField.text?.trimmingCharacters(in: .whitespacesAndNewlines),
              let number = Double(text), number.isFinite else {
            statusLabel.text = "数字无效：请输入有限数字，不接受 NaN 或 Infinity。"
            return nil
        }
        return number
    }

    @objc private func applyNumber() {
        guard !isApplyingProps, mode == "editor", let number = finiteNumber() else { return }
        userChanged("count", value: number)
    }

    private func stepNumber(_ step: Double) {
        guard !isApplyingProps, mode == "editor" else { return }
        let base: Double
        if (numberField.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            base = (values["count"] as? NSNumber)?.doubleValue ?? 0
        } else {
            guard let number = finiteNumber() else { return }
            base = number
        }
        let next = base + step
        guard next.isFinite else {
            statusLabel.text = "数字超出有限范围，未发送。"
            return
        }
        userChanged("count", value: next)
    }

    @objc private func decrement() { stepNumber(-1) }
    @objc private func increment() { stepNumber(1) }

    @objc private func enabledChanged() {
        userChanged("enabled", value: enabledSwitch.isOn)
    }

    @objc private func labelChanged(_ sender: UIButton) {
        guard !isApplyingProps, mode == "editor", labelOptions.indices.contains(sender.tag) else { return }
        var selected = values["labels"] as? [String] ?? []
        let option = labelOptions[sender.tag]
        if selected.contains(option) { selected.removeAll { $0 == option } } else { selected.append(option) }
        userChanged("labels", value: selected)
    }

    @objc private func applyJSON() {
        guard !isApplyingProps, mode == "editor" else { return }
        do {
            let raw = jsonView.text ?? ""
            let data = Data(raw.utf8)
            let value = try JSONSerialization.jsonObject(with: data, options: [.fragmentsAllowed])
            guard jsonString(value) != nil else {
                statusLabel.text = "JSON 无效：值必须是标准 JSON。"
                return
            }
            userChanged("payload", value: value, rawJson: raw)
        } catch {
            statusLabel.text = "JSON 解析失败：\(error.localizedDescription)"
        }
    }
}

// MARK: - UIColor Hex Extension (for MyA2UIView)

private extension UIColor {
    static func fromCustomValue(_ value: Any) -> UIColor? {
        let argb: UInt32
        if let number = value as? NSNumber {
            argb = UInt32(truncatingIfNeeded: number.int64Value)
        } else if let string = value as? String {
            let text = string.trimmingCharacters(in: .whitespacesAndNewlines)
            if let decimal = Int64(text) {
                argb = UInt32(truncatingIfNeeded: decimal)
            } else if text.hasPrefix("#"),
                      text.count == 7 || text.count == 9,
                      let hex = UInt32(text.dropFirst(), radix: 16) {
                argb = text.count == 7 ? hex | 0xFF000000 : hex
            } else {
                return nil
            }
        } else {
            return nil
        }
        return UIColor(
            red: CGFloat((argb >> 16) & 0xFF) / 255.0,
            green: CGFloat((argb >> 8) & 0xFF) / 255.0,
            blue: CGFloat(argb & 0xFF) / 255.0,
            alpha: CGFloat((argb >> 24) & 0xFF) / 255.0
        )
    }
}
