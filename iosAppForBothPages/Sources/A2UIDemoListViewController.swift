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

/// Main list view controller for **iosAppForBothPages**.
///
/// Mirrors the three integration entries in androidAppForBothPages.
class A2UIDemoListViewController: A2UIDemoBaseListViewController {

    override var listTitle: String { "A2UI - Both Pages" }
    override var headerSubtitle: String { "" }

    override var sections: [A2UIDemoSection] {
        [
            A2UIDemoSection(title: "A2UI 集成路径对比", entries: [
                A2UIDemoEntry(
                    title: "Kuikly 页面接入示例",
                    description: "Kuikly Page（KuiklyBaseView + @Page）承载一张 A2UI v1.0 天气卡片",
                    icon: "🌐",
                    color: UIColor(red: 0.13, green: 0.59, blue: 0.95, alpha: 1.0),
                    build: { KuiklyPageCardViewController() }
                ),
                A2UIDemoEntry(
                    title: "Native 页面接入示例",
                    description: "Native Activity + A2UISurfaceView 直接承载一张 A2UI v1.0 天气卡片",
                    icon: "📱",
                    color: UIColor(red: 0.27, green: 0.35, blue: 0.39, alpha: 1.0),
                    build: { NativePageCardViewController() }
                ),
                A2UIDemoEntry(
                    title: "纯 Kuikly Compose 接入示例",
                    description: "独立 Compose controller，可与 DSL/native 页面往返对照",
                    icon: "C",
                    color: UIColor(red: 0.0, green: 0.47, blue: 0.42, alpha: 1.0),
                    build: { KuiklyPageCardViewController(pageName: "A2UIComposeCoexistence", pageTitle: "纯 Kuikly Compose 接入示例") }
                )
            ])
        ]
    }
}
