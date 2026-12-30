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

import { router } from '@kit.ArkUI';
import { KRNativeRenderController, Kuikly } from '@kuikly-open/render';
import { DemoDelegate, demoNativeManager } from '../entryability/A2UIDemoAbility';

/**
 * KuiklyPageCardDemoPage — the DSL / Compose-embedding integration path.
 *
 * Mirrors [A2UISurfaceDSLDemoActivity] on Android and the iOS
 * `A2UISurfaceDSLDemoViewController`. The host is a Kuikly Page
 * (a hand-written Pager on the KMP side declared as
 * `@Page("A2UISurfaceDemo")` in :demo) whose Flex tree drops an
 * `A2UISurface { ... }` DSL block directly among its siblings.

 */
@Entry
@Component
struct KuiklyPageCardDemoPage {
  @State ready: boolean = true;
  private controller: KRNativeRenderController | null = null;
  private pageName: string = 'A2UISurfaceDemo';

  aboutToAppear(): void {
    const params = router.getParams() as Record<string, string>;
    if (params && (params.pageName === 'A2UITableDemo' || params.pageName === 'A2UICustomDSL')) {
      this.pageName = params.pageName;
    }
  }

  private delegate = new DemoDelegate();

  onBackPress(): boolean | void {
    // Forward hardware back to the Kuikly Pager first; if it doesn't
    // consume, let the router pop as usual. This mirrors what the top
    // level ohosApp Index.ets does.
    const consumed = this.controller?.onBackPress();
    return consumed === true;
  }

  aboutToDisappear(): void {
    this.controller = null;
  }

  build() {
    Column() {
      // Header (deep purple — mirrors Android #6200EE for this path)
      Row() {
        Text('←')
          .fontSize(20)
          .fontColor(Color.White)
          .padding({ right: 12 })
          .onClick(() => router.back())
        Text('[DSL] A2UI in Kuikly Page')
          .fontSize(18)
          .fontWeight(FontWeight.Bold)
          .fontColor(Color.White)
      }
      .width('100%')
      .padding({ left: 16, right: 16, top: 48, bottom: 12 })
      .backgroundColor('#6200EE')
      .alignItems(VerticalAlign.Center)

      // Kuikly Pager hosting the KMP `A2UISurfaceDemo` page. The embedded
      // `A2UISurface { }` block inside that Pager renders its A2UI content
      // via KMP's `A2UISurfaceDSLView`, which lives directly in the Flex
      // tree — no wrapper native view, no inner Pager.
      Stack() {
        if (this.ready) {
          Kuikly({
            pageName: this.pageName,
            pageData: {},
            delegate: this.delegate,
            nativeManager: demoNativeManager,
            onControllerReadyCallback: (controller: KRNativeRenderController): void => {
              this.controller = controller;
            }
          })
        }
      }
      .layoutWeight(1)
      .width('100%')
    }
    .width('100%')
    .height('100%')
    .backgroundColor('#F5F5F5')
  }
}
