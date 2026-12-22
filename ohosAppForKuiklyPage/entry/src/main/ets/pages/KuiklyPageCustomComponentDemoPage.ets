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

import { router, promptAction } from '@kit.ArkUI';
import { ComponentContent } from '@kit.ArkUI';
import { webview } from '@kit.ArkWeb';
import {
  KRAny,
  KuiklyRenderBaseView,
  KuiklyRenderCallback
} from '@kuikly-open/render';
import {
  registerA2UICatalogRenderView,
  unregisterA2UICatalogRenderView,
  notifyA2UICustomViewSizeChanged,
  getA2UICustomPropertyBindingToken,
  notifyA2UICustomPropertyChanged,
  A2UICustomViewSize
} from '@kuikly-a2ui-open/render';

/**
 * KuiklyPageCustomComponentDemoPage — custom render-view demo list page.
 *
 * Mirrors [CustomComponentDemoActivity] on Android. Registers two custom
 * render views globally through `registerA2UICatalogRenderView` on appear,
 * unregisters on disappear. Tapping an entry navigates to
 * `A2UIComponentTestPage` with `rootDir=a2ui_custom_components`.
 *
 * Registered views:
 *   - `A2UIWeb`      → simplified ohos `Web` component (setProp `source`
 *                      → loadUrl). Skips Android's disallow-intercept
 *                      gesture plumbing — sufficient for the demo card.
 *   - `MyA2UIView`   → display text, typed editor, or read-only mirror.
 *
 * The OHOS measurer receives constraints only, not instance props. It
 * supplies the default 200 vp height; mode changes request 560 vp for
 * editor or 300 vp for mirror through notifyA2UICustomViewSizeChanged.
 * Editing content scrolls within any explicit parent height constraint.
 * Custom-property feedback is connected in this KuiklyPage host only.
 */

class ComponentEntry {
  dir: string = '';
  name: string = '';
  desc: string = '';
  color: string = '';

  constructor(dir: string, name: string, desc: string, color: string) {
    this.dir = dir;
    this.name = name;
    this.desc = desc;
    this.color = color;
  }
}

class ComponentGroup {
  title: string = '';
  entries: ComponentEntry[] = [];

  constructor(title: string, entries: ComponentEntry[]) {
    this.title = title;
    this.entries = entries;
  }
}

const GROUPS: ComponentGroup[] = [
  new ComponentGroup('WebView 自定义组件', [
    new ComponentEntry(
      '01_web_view',
      'A2UIWeb → WebView',
      '自定义 WebView 组件，支持 source 属性加载网页。演示通过 registerA2UICatalogRenderView 注册自定义组件。',
      '#E91E63'
    )
  ]),
  new ComponentGroup('A2UI 1.0 多类型绑定', [
    new ComponentEntry(
      '02_my_view',
      'MyA2UIView → 编辑面板 / 只读镜像',
      'display 保留文本展示；editor 支持 string、number、boolean、stringList、JSON 编辑；mirror 只读展示。同路径绑定由本 KuiklyPage 支持用户修改回传。',
      '#6200EE'
    )
  ])
];

@Entry
@Component
struct KuiklyPageCustomComponentDemoPage {

  aboutToAppear(): void {
    registerA2UICatalogRenderView(
      'demo_custom_catalog_v1_0.json',
      'A2UIWeb',
      (): KuiklyRenderBaseView => new A2UIWebRenderView(),
      (cw, _ch): A2UICustomViewSize => ({ width: cw, height: 240 })
    );
    const writableProperties: Record<string, string> = {};
    writableProperties['text'] = 'string';
    writableProperties['count'] = 'number';
    writableProperties['enabled'] = 'boolean';
    writableProperties['labels'] = 'stringList';
    writableProperties['payload'] = 'json';
    registerA2UICatalogRenderView(
      'demo_custom_catalog_v1_0.json',
      'MyA2UIView',
      (): KuiklyRenderBaseView => new MyA2UIRenderView(),
      (cw, _ch): A2UICustomViewSize => ({ width: cw, height: 200 }),
      writableProperties
    );
  }

  aboutToDisappear(): void {
    unregisterA2UICatalogRenderView('demo_custom_catalog_v1_0.json', 'A2UIWeb');
    unregisterA2UICatalogRenderView('demo_custom_catalog_v1_0.json', 'MyA2UIView');
  }

  private openTest(entry: ComponentEntry): void {
    router.pushUrl({
      url: 'pages/A2UIComponentTestPage',
      params: {
        'componentDir': entry.dir,
        'componentName': entry.name,
        'rootDir': 'a2ui_custom_components',
        'titleSuffix': '自定义组件'
      }
    }).catch((): void => {
      promptAction.showToast({ message: `${entry.name} 暂未提供测试用例` });
    });
  }

  build() {
    Column() {
      // Header (purple bar — matches Android #6200EE)
      Column() {
        Row() {
          Text('←')
            .fontSize(20)
            .fontColor(Color.White)
            .padding({ right: 12 })
            .onClick(() => router.back())
          Text('自定义组件示例')
            .fontSize(20)
            .fontWeight(FontWeight.Bold)
            .fontColor(Color.White)
        }
        .width('100%')
        .alignItems(VerticalAlign.Center)

        Text('A2UI 1.0：注册 → 多类型属性 → 用户回传 → 只读镜像')
          .fontSize(12)
          .fontColor('#CE93D8')
          .margin({ top: 4 })

        Text('已注册 A2UIWeb / MyA2UIView；当前 KuiklyPage 支持属性回传')
          .fontSize(11)
          .fontColor('#4A148C')
          .backgroundColor('#EDE7F6')
          .padding({ left: 16, right: 16, top: 8, bottom: 8 })
          .margin({ top: 8, left: -24, right: -24 })
      }
      .width('100%')
      .padding({ left: 24, right: 24, top: 48, bottom: 0 })
      .backgroundColor('#6200EE')
      .alignItems(HorizontalAlign.Start)

      Scroll() {
        Column() {
          ForEach(GROUPS, (group: ComponentGroup) => {
            Text(group.title)
              .fontSize(13)
              .fontWeight(FontWeight.Bold)
              .fontColor('#555555')
              .margin({ top: 16, bottom: 6, left: 4 })

            ForEach(group.entries, (entry: ComponentEntry) => {
              Row() {
                Column()
                  .width(4)
                  .height(40)
                  .backgroundColor(entry.color)
                  .borderRadius(3)
                  .margin({ right: 12 })

                Column() {
                  Text(entry.name)
                    .fontSize(15)
                    .fontWeight(FontWeight.Bold)
                    .fontColor('#333333')
                  Text(entry.desc)
                    .fontSize(12)
                    .fontColor('#888888')
                    .margin({ top: 3 })
                }
                .layoutWeight(1)
                .alignItems(HorizontalAlign.Start)

                Text('›')
                  .fontSize(18)
                  .fontColor('#CCCCCC')
                  .padding({ left: 8 })
              }
              .width('100%')
              .padding({ left: 12, right: 12, top: 14, bottom: 14 })
              .backgroundColor(Color.White)
              .borderRadius(8)
              .margin({ top: 6 })
              .onClick(() => this.openTest(entry))
            }, (entry: ComponentEntry) => entry.dir)
          }, (group: ComponentGroup) => group.title)
        }
        .padding({ left: 12, right: 12, top: 8, bottom: 16 })
        .width('100%')
        .alignItems(HorizontalAlign.Start)
      }
      .layoutWeight(1)
      .align(Alignment.Top)
    }
    .width('100%')
    .height('100%')
    .backgroundColor('#F5F5F5')
  }
}

// ============================================================
// Custom render-view implementations (registered by aboutToAppear)
// ============================================================

/**
 * A2UIWeb — ohos Web-component-backed custom render view.
 *
 * Simplified from Android's `A2UIWebView` (Q3=γ): we skip the manual
 * disallow-intercept gesture plumbing because ohos Web already claims
 * vertical drags inside its own bounds; A2UI-tested JSON cases wrap us
 * in a Card with an explicit height so the flex engine does not need a
 * Shadow-computed intrinsic size.
 */
@Observed
export class A2UIWebRenderView extends KuiklyRenderBaseView {
  cssSource: string = '';

  call(_method: string, _params: KRAny, _callback: KuiklyRenderCallback | null): void {
    // No imperative methods exposed today.
  }

  setProp(propKey: string, propValue: KRAny | KuiklyRenderCallback): boolean {
    if (propKey === 'source') {
      this.cssSource = (propValue as string) ?? '';
      return true;
    }
    return super.setProp(propKey, propValue);
  }

  createArkUIView(): ComponentContent<KuiklyRenderBaseView> {
    const uiContext = this.getUIContext() as UIContext;
    return new ComponentContent<KuiklyRenderBaseView>(
      uiContext,
      wrapBuilder<[KuiklyRenderBaseView]>(createA2UIWebArkUI),
      this
    );
  }
}

@Component
struct A2UIWebArkUI {
  @ObjectLink renderView: A2UIWebRenderView;
  private controller: WebviewController = new webview.WebviewController();

  build() {
    Column() {
      if (this.renderView.cssSource.length > 0) {
        Web({
          src: this.renderView.cssSource,
          controller: this.controller
        })
          .width('100%')
          .height('100%')
          .domStorageAccess(true)
          .javaScriptAccess(true)
      } else {
        Text('A2UIWeb (no source)')
          .fontSize(14)
          .fontColor('#999999')
          .width('100%')
          .height('100%')
          .textAlign(TextAlign.Center)
      }
    }
    .width('100%')
    .height('100%')
  }
}

@Builder
function createA2UIWebArkUI(view: KuiklyRenderBaseView) {
  A2UIWebArkUI({ renderView: view as A2UIWebRenderView });
}

/** MyA2UIView — A2UI 1.0 typed editor and read-only mirror for KuiklyPage. */
@Observed
export class MyA2UIRenderView extends KuiklyRenderBaseView {
  cssMode: string = 'display';
  cssTitle: string = '';
  cssTextPreview: string = '';
  cssText: string = '';
  cssCount: number | null = null;
  cssEnabled: boolean | null = null;
  cssLabels: string[] = [];
  cssPayloadJson: string = 'null';
  cssTextColor: string | number = '#333333';
  countDraft: string = '';
  payloadDraft: string = '';
  status: string = '仅用户操作回传；模型更新不会触发回调。';
  private countDirty: boolean = false;
  private payloadDirty: boolean = false;
  private countDraftToken: string | undefined = undefined;
  private payloadDraftToken: string | undefined = undefined;
  private applyingModel: boolean = false;
  private bindingTokensJson: string = '{}';
  private propertyValueTypes: Map<string, string> = new Map<string, string>();
  private rawPayloadValue: string | undefined = undefined;

  call(method: string, _params: KRAny, _callback: KuiklyRenderCallback | null): void {
    if (method === 'reset') {
      this.resetPanel();
    }
  }

  clearBindingTokens(): void {
    this.bindingTokensJson = '{}';
    this.countDraftToken = undefined;
    this.payloadDraftToken = undefined;
  }

  private resetPanel(): void {
    this.applyingModel = true;
    try {
      this.clearBindingTokens();
      this.propertyValueTypes.clear();
      this.rawPayloadValue = undefined;
      this.cssMode = 'display';
      this.cssTitle = '';
      this.cssTextPreview = '';
      this.cssText = '';
      this.cssCount = null;
      this.cssEnabled = null;
      this.cssLabels = [];
      this.cssPayloadJson = 'null';
      this.cssTextColor = '#333333';
      this.countDraft = '';
      this.payloadDraft = '';
      this.countDirty = false;
      this.payloadDirty = false;
      this.status = '面板已重置，绑定令牌已清空。';
      this.updateArkUI();
      notifyA2UICustomViewSizeChanged(this, 0, this.modeHeight());
    } finally {
      this.applyingModel = false;
    }
  }

  modeHeight(): number {
    return this.cssMode === 'editor' ? 560 : this.cssMode === 'mirror' ? 300 : 200;
  }

  setProp(propKey: string, propValue: KRAny | KuiklyRenderCallback): boolean {
    this.applyingModel = true;
    try {
      const value: string = propValue === null || propValue === undefined ? '' : String(propValue);
      switch (propKey) {
        case '__a2uiBindingPagerId':
          return true;
        case '__a2uiPropertyValueTypes':
          this.mergePropertyValueTypes(value);
          break;
        case '__a2uiBindingTokens':
          this.replaceBindingTokens(value);
          break;
        case 'mode':
          this.cssMode = value === 'editor' || value === 'mirror' ? value : 'display';
          notifyA2UICustomViewSizeChanged(this, 0, this.modeHeight());
          break;
        case 'title':
          this.cssTitle = value;
          break;
        case 'textPreview':
          this.cssTextPreview = value;
          break;
        case 'text':
          this.cssText = value;
          break;
        case 'count': {
          const numeric: number = Number(value);
          this.cssCount = value.trim().length > 0 && Number.isFinite(numeric) ? numeric : null;
          if (!this.countDirty || this.cssCount === null) {
            this.countDraft = this.cssCount === null ? '' : String(this.cssCount);
            this.countDirty = false;
            this.countDraftToken = undefined;
          }
          break;
        }
        case 'enabled':
          this.cssEnabled = value === 'true' ? true : value === 'false' ? false : null;
          break;
        case 'labels':
          this.cssLabels = this.readLabels(value);
          break;
        case 'payload':
          this.rawPayloadValue = value;
          this.applyPayloadModel(value);
          break;
        case 'textColor': {
          const numeric: number = Number(value);
          this.cssTextColor = value.length === 0 ? '#333333' : Number.isFinite(numeric) ? numeric >>> 0 : value;
          break;
        }
        default:
          return super.setProp(propKey, propValue);
      }
      this.updateArkUI();
      return true;
    } finally {
      this.applyingModel = false;
    }
  }

  private applyPayloadModel(value: string): void {
    const valueType: string | undefined = this.propertyValueTypes.get('payload');
    this.cssPayloadJson = valueType === 'string' ? JSON.stringify(value) : valueType === 'null' ? 'null' : value;
    if (!this.payloadDirty || valueType === 'null') {
      this.payloadDraft = valueType === 'null' ? '' : this.cssPayloadJson;
      this.payloadDirty = false;
      this.payloadDraftToken = undefined;
    }
  }

  private mergePropertyValueTypes(value: string): void {
    try {
      const types: Record<string, string> = JSON.parse(value) as Record<string, string>;
      if (types === null || typeof types !== 'object' || Array.isArray(types)) {
        return;
      }
      Object.keys(types).forEach((property: string): void => {
        const valueType: string = types[property];
        if (valueType === 'string' || valueType === 'number' || valueType === 'boolean' ||
          valueType === 'array' || valueType === 'object' || valueType === 'null') {
          const previousType: string | undefined = this.propertyValueTypes.get(property);
          this.propertyValueTypes.set(property, valueType);
          if (property === 'payload' && previousType !== valueType && this.rawPayloadValue !== undefined) {
            this.applyPayloadModel(this.rawPayloadValue);
          }
        }
      });
    } catch (_) {
      return;
    }
  }

  private replaceBindingTokens(value: string): void {
    this.bindingTokensJson = '{}';
    try {
      const tokens: Record<string, string> = JSON.parse(value) as Record<string, string>;
      if (tokens !== null && typeof tokens === 'object' && !Array.isArray(tokens) &&
        Object.keys(tokens).every((key: string): boolean => typeof tokens[key] === 'string')) {
        this.bindingTokensJson = value;
      }
    } catch (_) {
      this.bindingTokensJson = '{}';
    }
  }

  private readLabels(value: string): string[] {
    if (value.length === 0) {
      return [];
    }
    try {
      const labels: string[] = JSON.parse(value) as string[];
      return Array.isArray(labels) && labels.every((label: string): boolean => typeof label === 'string') ? labels : [];
    } catch (_) {
      return [];
    }
  }

  private canEdit(): boolean {
    return this.cssMode === 'editor' && !this.applyingModel;
  }

  private reportUserChange(property: string, valueJson: string): void {
    if (!this.canEdit()) {
      return;
    }
    const token: string | undefined = property === 'count' ? this.countDraftToken :
      property === 'payload' ? this.payloadDraftToken : getA2UICustomPropertyBindingToken(this.bindingTokensJson, property);
    if (token === undefined) {
      this.status = `${property} 已本地修改；此属性没有可写绑定令牌。`;
    } else {
      const accepted: boolean = notifyA2UICustomPropertyChanged(this, property, valueJson, token);
      this.status = accepted ? `${property} 已回传，等待同路径镜像更新。` : `${property} 回传未被接受，请检查当前绑定。`;
    }
    this.updateArkUI();
  }

  changeText(value: string): void {
    if (!this.canEdit() || value === this.cssText) {
      return;
    }
    this.cssText = value;
    this.reportUserChange('text', JSON.stringify(value));
  }

  changeCountDraft(value: string): void {
    if (!this.canEdit() || value === this.countDraft) {
      return;
    }
    if (!this.countDirty) {
      this.countDraftToken = getA2UICustomPropertyBindingToken(this.bindingTokensJson, 'count');
    }
    this.countDraft = value;
    this.countDirty = true;
    this.status = 'number 草稿未提交；按键盘确认或点击应用数值。';
    this.updateArkUI();
  }

  applyCount(): void {
    if (!this.canEdit() || !this.countDirty) {
      return;
    }
    const value: number = Number(this.countDraft.trim());
    if (this.countDraft.trim().length === 0 || !Number.isFinite(value)) {
      this.status = 'number 无效：请输入有限数值，不能使用空值、NaN 或 Infinity。';
      this.updateArkUI();
      return;
    }
    this.countDirty = false;
    if (value === this.cssCount) {
      this.countDraftToken = undefined;
      this.status = 'number 与当前值相同，无需回传。';
      this.updateArkUI();
      return;
    }
    this.cssCount = value;
    this.reportUserChange('count', JSON.stringify(value));
    this.countDraftToken = undefined;
  }

  changeEnabled(value: boolean): void {
    if (!this.canEdit() || value === (this.cssEnabled === true)) {
      return;
    }
    this.cssEnabled = value;
    this.reportUserChange('enabled', JSON.stringify(value));
  }

  toggleLabel(label: string): void {
    if (!this.canEdit()) {
      return;
    }
    this.cssLabels = this.cssLabels.indexOf(label) >= 0 ?
      this.cssLabels.filter((entry: string): boolean => entry !== label) : this.cssLabels.concat([label]);
    this.reportUserChange('labels', JSON.stringify(this.cssLabels));
  }

  changePayloadDraft(value: string): void {
    if (!this.canEdit() || value === this.payloadDraft) {
      return;
    }
    if (!this.payloadDirty) {
      this.payloadDraftToken = getA2UICustomPropertyBindingToken(this.bindingTokensJson, 'payload');
    }
    this.payloadDraft = value;
    this.payloadDirty = true;
    this.status = 'JSON 草稿未提交；仅点击应用 JSON 后解析和回传。';
    this.updateArkUI();
  }

  applyPayload(): void {
    if (!this.canEdit() || !this.payloadDirty) {
      return;
    }
    const valueJson: string = this.payloadDraft.trim();
    try {
      JSON.parse(valueJson);
    } catch (_) {
      this.status = 'JSON 无效：请输入一个标准 JSON 值；不会回传无效草稿。';
      this.updateArkUI();
      return;
    }
    this.payloadDirty = false;
    if (valueJson === this.cssPayloadJson) {
      this.payloadDraftToken = undefined;
      this.status = 'JSON 与当前值相同，无需回传。';
      this.updateArkUI();
      return;
    }
    this.cssPayloadJson = valueJson;
    this.reportUserChange('payload', valueJson);
    this.payloadDraftToken = undefined;
  }

  createArkUIView(): ComponentContent<KuiklyRenderBaseView> {
    const uiContext = this.getUIContext() as UIContext;
    return new ComponentContent<KuiklyRenderBaseView>(
      uiContext,
      wrapBuilder<[KuiklyRenderBaseView]>(createMyA2UIArkUI),
      this
    );
  }
}

@Component
struct MyA2UIArkUI {
  @ObjectLink renderView: MyA2UIRenderView;
  private labelOptions: string[] = ['Kotlin', 'Native', 'A2UI'];

  aboutToDisappear(): void {
    this.renderView.clearBindingTokens();
  }

  @Builder
  valuePreview() {
    Column({ space: 6 }) {
      Text('当前值 / 同路径模型预览')
        .fontSize(13)
        .fontWeight(FontWeight.Bold)
      Text(`text (string): ${this.renderView.cssText}`)
        .fontSize(12)
        .fontColor(this.renderView.cssTextColor)
      Text(`count (number): ${this.renderView.cssCount === null ? 'null' : String(this.renderView.cssCount)}`)
        .fontSize(12)
      Text(`enabled (boolean): ${this.renderView.cssEnabled === null ? 'null' : String(this.renderView.cssEnabled)}`)
        .fontSize(12)
      Text(`labels (stringList): ${JSON.stringify(this.renderView.cssLabels)}`)
        .fontSize(12)
      Text(`payload (JSON): ${this.renderView.cssPayloadJson}`)
        .fontSize(12)
      Text(`textPreview (只读 DynamicString): ${this.renderView.cssTextPreview}`)
        .fontSize(12)
    }
    .width('100%')
    .padding(12)
    .backgroundColor(Color.White)
    .borderRadius(8)
    .alignItems(HorizontalAlign.Start)
  }

  @Builder
  editorControls() {
    Column({ space: 8 }) {
      Text('text · string：输入即回传')
        .fontSize(13)
      TextInput({ text: this.renderView.cssText, placeholder: '输入文本' })
        .width('100%')
        .onChange((value: string): void => this.renderView.changeText(value))

      Text('count · finite number：确认后回传')
        .fontSize(13)
      TextInput({ text: this.renderView.countDraft, placeholder: '有限数值，如 -2.5 或 1e3' })
        .width('100%')
        .onChange((value: string): void => this.renderView.changeCountDraft(value))
        .onSubmit((): void => this.renderView.applyCount())
      Button('应用数值')
        .fontSize(12)
        .backgroundColor('#6200EE')
        .onClick((): void => this.renderView.applyCount())

      Row({ space: 12 }) {
        Text('enabled · boolean')
          .fontSize(13)
          .layoutWeight(1)
        Toggle({ type: ToggleType.Switch, isOn: this.renderView.cssEnabled === true })
          .selectedColor('#6200EE')
          .onChange((value: boolean): void => this.renderView.changeEnabled(value))
      }
      .width('100%')

      Text('labels · stringList：可多选')
        .fontSize(13)
      Row({ space: 6 }) {
        ForEach(this.labelOptions, (label: string) => {
          Button(this.renderView.cssLabels.indexOf(label) >= 0 ? `${label} · 已选` : label)
            .fontSize(12)
            .layoutWeight(1)
            .fontColor(this.renderView.cssLabels.indexOf(label) >= 0 ? Color.White : '#6200EE')
            .backgroundColor(this.renderView.cssLabels.indexOf(label) >= 0 ? '#6200EE' : Color.White)
            .onClick((): void => this.renderView.toggleLabel(label))
        }, (label: string): string => label)
      }
      .width('100%')

      Text('payload · JSON：编辑草稿后明确应用')
        .fontSize(13)
      TextArea({ text: this.renderView.payloadDraft, placeholder: '{"source":"Native","tags":["A2UI"]}' })
        .width('100%')
        .height(100)
        .onChange((value: string): void => this.renderView.changePayloadDraft(value))
      Button('应用 JSON')
        .fontSize(12)
        .backgroundColor('#6200EE')
        .onClick((): void => this.renderView.applyPayload())
      Text('严格 JSON.parse 校验；直接回传 JSON 原文，保留大整数文本精度。')
        .fontSize(11)
        .fontColor('#555555')
    }
    .width('100%')
    .alignItems(HorizontalAlign.Start)
  }

  build() {
    Column() {
      if (this.renderView.cssMode === 'display') {
        Text(this.renderView.cssText)
          .fontSize(16)
          .fontColor(this.renderView.cssTextColor)
          .textAlign(TextAlign.Center)
      } else {
        Scroll() {
          Column({ space: 12 }) {
            Text(this.renderView.cssTitle.length > 0 ? this.renderView.cssTitle :
              this.renderView.cssMode === 'editor' ? 'A2UI 1.0 多类型编辑面板' : 'A2UI 1.0 只读镜像')
              .fontSize(16)
              .fontWeight(FontWeight.Bold)
              .fontColor(this.renderView.cssTextColor)
            Text(this.renderView.cssMode === 'editor' ?
              '此 KuiklyPage 支持用户修改回传；绑定同一路径的镜像会同步更新。' :
              'mirror 只读：观察同路径模型更新，不产生用户修改回传。')
              .fontSize(12)
              .fontColor('#555555')
            if (this.renderView.cssMode === 'editor') {
              this.editorControls()
            }
            this.valuePreview()
            if (this.renderView.cssMode === 'editor') {
              Text(this.renderView.status)
                .fontSize(12)
                .fontColor('#555555')
            }
          }
          .padding(12)
          .width('100%')
          .alignItems(HorizontalAlign.Start)
        }
        .width('100%')
        .height('100%')
        .align(Alignment.TopStart)
        .scrollBar(BarState.Auto)
      }
    }
    .width('100%')
    .height('100%')
    .backgroundColor('#E8F5E9')
    .justifyContent(this.renderView.cssMode === 'display' ? FlexAlign.Center : FlexAlign.Start)
    .alignItems(HorizontalAlign.Center)
  }
}

@Builder
function createMyA2UIArkUI(view: KuiklyRenderBaseView) {
  MyA2UIArkUI({ renderView: view as MyA2UIRenderView });
}
