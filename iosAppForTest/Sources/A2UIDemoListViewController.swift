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

/// Main list view controller for **iosAppForTest**.
///
/// Mirrors `androidAppForTest/A2UIDemoActivity` — the A2UI protocol
/// sandbox for A2UI 1.0 databinding, function tests, and regression samples.
/// All entries route to concrete VCs already migrated to
/// `iosAppForTest/Sources`.
class A2UIDemoListViewController: A2UIDemoBaseListViewController {

    override var listTitle: String { "A2UI Test" }
    override var headerSubtitle: String { "A2UI 1.0 / 数据绑定 / 函数 / 回归样本" }
    override var listRowHeight: CGFloat { 72 }
    override var cellDescriptionLines: Int { 1 }

    override var sections: [A2UIDemoSection] {
        [
            A2UIDemoSection(title: "A2UI 1.0 测试", entries: [
                A2UIDemoEntry(
                    title: "函数测试",
                    description: "按分类浏览全部 14 个内建函数测试",
                    icon: "ƒ",
                    color: .systemBlue,
                    build: { FunctionDemoViewController() }
                ),
                A2UIDemoEntry(
                    title: "数据绑定测试",
                    description: "按分类浏览全部 12 项数据绑定能力测试",
                    icon: "↔",
                    color: .systemGreen,
                    build: { DataBindingDemoViewController() }
                ),
                A2UIDemoEntry(
                    title: "A2UI 1.0",
                    description: "独立的 1.0 严格模式样本目录，不混入旧版语料",
                    icon: "1.0",
                    color: .systemOrange,
                    build: { A2UIAssetBrowserViewController(directory: "v1_0") }
                )
            ])
        ]
    }
}
