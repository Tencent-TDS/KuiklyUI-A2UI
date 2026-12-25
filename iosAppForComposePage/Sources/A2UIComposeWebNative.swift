import UIKit
import WebKit
import OpenKuiklyIOSRender

@objc(A2UIComposeWebNative)
final class A2UIComposeWebNative: UIView, KuiklyRenderViewExportProtocol {
    private let webView = WKWebView(frame: .zero)
    private var source: String?

    override init(frame: CGRect) {
        super.init(frame: frame)
        webView.translatesAutoresizingMaskIntoConstraints = false
        addSubview(webView)
        NSLayoutConstraint.activate([
            webView.topAnchor.constraint(equalTo: topAnchor), webView.bottomAnchor.constraint(equalTo: bottomAnchor),
            webView.leadingAnchor.constraint(equalTo: leadingAnchor), webView.trailingAnchor.constraint(equalTo: trailingAnchor),
        ])
    }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }
    @objc func hrv_setProp(withKey propKey: String, propValue: Any) {
        if css_setProp(withKey: propKey, value: propValue) { return }
        guard propKey == "source", let value = propValue as? String, value != source else { return }
        source = value
        guard let url = URL(string: value), ["https", "http"].contains(url.scheme?.lowercased() ?? ""), url.host != nil else {
            webView.loadHTMLString("", baseURL: nil)
            return
        }
        webView.load(URLRequest(url: url))
    }
    @objc func hrv_resetPropWithKey(_ propKey: String) {
        if propKey == "source" { source = nil; webView.stopLoading(); webView.loadHTMLString("", baseURL: nil) }
    }
    @objc func hrv_setShadow(_ shadow: Any) {}
    deinit { webView.stopLoading() }
}
