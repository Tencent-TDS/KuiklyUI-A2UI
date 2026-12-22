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

import { router } from '@kit.ArkUI';
import { window } from '@kit.ArkUI';
import { common } from '@kit.AbilityKit';
import { promptAction } from '@kit.ArkUI';
import { resourceManager } from '@kit.LocalizationKit';
import { util } from '@kit.ArkTS';
import { A2UITheme } from '@kuikly-a2ui-open/render';

class DemoThemeOption {
  name: string;
  assetPath: string;
  number: number;

  constructor(name: string, assetPath: string, number: number) {
    this.name = name;
    this.assetPath = assetPath;
    this.number = number;
  }
}

class DemoThemeState {
  static readonly directory: string = 'v1_0/theme_config';
  static options: DemoThemeOption[] = [
    new DemoThemeOption('默认主题', 'v1_0/theme_config/default.json', 0)
  ];
  static selectedThemeIndex: number = 0;
  static colorMode: string = 'light';
  private static discovered: boolean = false;
  private static themeError: string = '';

  static initialize(resMgr: resourceManager.ResourceManager): void {
    A2UITheme.onError = (message: string): void => {
      DemoThemeState.themeError = message;
      DemoThemeState.showError(message);
    };
    if (DemoThemeState.discovered) return;
    try {
      const configured: DemoThemeOption[] = [];
      const files = resMgr.getRawFileListSync(DemoThemeState.directory);
      files.forEach((file: string): void => {
        const match = /^tokens([0-9]+)\.json$/.exec(file);
        if (match !== null) {
          const number = Number(match[1]);
          if (Number.isSafeInteger(number)) {
            configured.push(new DemoThemeOption(`主题${number}`, `${DemoThemeState.directory}/${file}`, number));
          }
        }
      });
      configured.sort((left: DemoThemeOption, right: DemoThemeOption): number =>
        left.number - right.number || left.assetPath.localeCompare(right.assetPath));
      DemoThemeState.options = [DemoThemeState.options[0]].concat(configured);
      DemoThemeState.discovered = true;
    } catch (error) {
      DemoThemeState.showError(`无法发现主题资源：${error}`);
    }
  }

  static selectTheme(index: number, resMgr: resourceManager.ResourceManager): boolean {
    if (index < 0 || index >= DemoThemeState.options.length) return false;
    if (index === DemoThemeState.selectedThemeIndex) return true;
    DemoThemeState.themeError = '';
    try {
      const bytes = resMgr.getRawFileContentSync(DemoThemeState.options[index].assetPath);
      const tokens = util.TextDecoder.create('utf-8').decodeToString(bytes);
      A2UITheme.setDefaultTheme(tokens);
      if (DemoThemeState.themeError.length > 0) return false;
      DemoThemeState.selectedThemeIndex = index;
      return true;
    } catch (error) {
      DemoThemeState.showError(`无法读取主题资源：${error}`);
      return false;
    }
  }

  static selectColorMode(mode: string): boolean {
    DemoThemeState.themeError = '';
    try {
      A2UITheme.setColorMode(mode);
      if (DemoThemeState.themeError.length > 0) return false;
      DemoThemeState.colorMode = mode;
      return true;
    } catch (error) {
      DemoThemeState.showError(`无法切换日夜模式：${error}`);
      return false;
    }
  }

  private static showError(message: string): void {
    console.error(`[A2UIDemoTheme] ${message}`);
    try {
      promptAction.showToast({ message: `主题应用失败：${message}`, duration: 3000 });
    } catch (error) {
      console.error(`[A2UIDemoTheme] Unable to show error: ${error}`);
    }
  }
}

/**
 * Parameters for a demo entry item.
 */
class DemoEntryParams {
  title: string = '';
  description: string = '';
  iconText: string = '';
  color: string = '';
  onClick: () => void = () => {};

  constructor(title: string, description: string, iconText: string, color: string, onClick: () => void) {
    this.title = title;
    this.description = description;
    this.iconText = iconText;
    this.color = color;
    this.onClick = onClick;
  }
}

/**
 * A2UI Kuikly Page Demo entry.
 *
 * Structure mirrors `androidAppForKuiklyPage/A2UIDemoActivity` exactly:
 *   Group 1 — Kuikly 页面接入示例：
 *     卡片场景接入示例 / 自定义函数示例 / 自定义组件示例 /
 *     自定义 Icon 图片 / Compose 页面接入示例
 *   Group 2 — 组件展示：
 *     组件展示
 *
 * All demos here integrate A2UI on the *Kuikly Page* path: the host page
 * is a Kuikly Pager (rendered via KuiklyRenderView), and A2UI content is
 * embedded inside it via `A2UISurface { … }` DSL. Native View-only demos
 * live in the sibling `ohosAppForNativePage`.
 *
 * The five target pages are currently placeholders — actual KuiklyRenderView
 * wiring will land once the ohos Kuikly Render bridge (Phase 1) is finished.
 */
@Entry
@Component
struct Index {
  @State statusBarHeightVp: number = 0;
  @State themeOptions: DemoThemeOption[] = DemoThemeState.options;
  @State themeIndex: number = DemoThemeState.selectedThemeIndex;
  @State colorMode: string = DemoThemeState.colorMode;

  aboutToAppear(): void {
    this.resolveStatusBarHeight();
    this.refreshThemeState();
  }

  onPageShow(): void {
    this.refreshThemeState();
  }

  private refreshThemeState(): void {
    const ctx = getContext(this) as common.UIAbilityContext;
    DemoThemeState.initialize(ctx.resourceManager);
    this.themeOptions = DemoThemeState.options;
    this.themeIndex = DemoThemeState.selectedThemeIndex;
    this.colorMode = DemoThemeState.colorMode;
  }

  @Builder
  ThemeMenu() {
    Menu() {
      ForEach(this.themeOptions, (option: DemoThemeOption, index: number) => {
        MenuItem({ content: option.name + (index === this.themeIndex ? '（已选）' : '') })
          .onClick(() => {
            const ctx = getContext(this) as common.UIAbilityContext;
            if (DemoThemeState.selectTheme(index, ctx.resourceManager)) {
              this.themeIndex = DemoThemeState.selectedThemeIndex;
            }
          })
      }, (option: DemoThemeOption): string => option.assetPath)
    }
  }

  @Builder
  ColorModeMenu() {
    Menu() {
      MenuItem({ content: '日间' + (this.colorMode === 'light' ? '（已选）' : '') })
        .onClick(() => {
          if (DemoThemeState.selectColorMode('light')) this.colorMode = DemoThemeState.colorMode;
        })
      MenuItem({ content: '夜间' + (this.colorMode === 'dark' ? '（已选）' : '') })
        .onClick(() => {
          if (DemoThemeState.selectColorMode('dark')) this.colorMode = DemoThemeState.colorMode;
        })
    }
  }

  /**
   * Query the system status-bar height via the current window's avoid-area,
   * then convert the returned px value to vp so it can be plugged into ArkUI
   * padding directly. Falls back silently to 0 on any failure so the page
   * still renders (worst case the title text hugs the status bar again, but
   * background colour still expands via `expandSafeArea`).
   */
  private resolveStatusBarHeight(): void {
    try {
      const ctx = getContext(this) as common.UIAbilityContext;
      window.getLastWindow(ctx).then((win: window.Window) => {
        const area = win.getWindowAvoidArea(window.AvoidAreaType.TYPE_SYSTEM);
        const topPx = area.topRect.height;
        // px → vp
        this.statusBarHeightVp = px2vp(topPx);
      }).catch((): void => {
        // ignore
      });
    } catch (_e) {
      // ignore
    }
  }

  build() {
    Column() {
      // Title bar — background expands into the top safe area, while inner
      // content (title text) is pushed below the status bar via top padding.
      // This mirrors Android's tinted status bar look without overlapping.
      Row() {
        Text('A2UI · Kuikly Page')
          .fontSize(20)
          .fontWeight(FontWeight.Bold)
          .fontColor(Color.White)
          .layoutWeight(1)
          .maxLines(1)
          .textOverflow({ overflow: TextOverflow.Ellipsis })
        Text(this.themeOptions[this.themeIndex].name + ' ▾')
          .fontSize(12)
          .fontColor(Color.White)
          .height(36)
          .padding({ left: 8, right: 8 })
          .backgroundColor('#20FFFFFF')
          .borderRadius(6)
          .margin({ left: 8, right: 8 })
          .accessibilityText('主题选择：' + this.themeOptions[this.themeIndex].name)
          .bindMenu(this.ThemeMenu)
        Text((this.colorMode === 'dark' ? '夜间' : '日间') + ' ▾')
          .fontSize(12)
          .fontColor(Color.White)
          .height(36)
          .padding({ left: 8, right: 8 })
          .backgroundColor('#20FFFFFF')
          .borderRadius(6)
          .margin({ right: 16 })
          .accessibilityText('日夜模式选择：' + (this.colorMode === 'dark' ? '夜间' : '日间'))
          .bindMenu(this.ColorModeMenu)
      }
      .width('100%')
      .height(56 + this.statusBarHeightVp)
      .backgroundColor('#3F51B5')
      .padding({ left: 16, top: this.statusBarHeightVp })
      .alignItems(VerticalAlign.Center)
      .expandSafeArea([SafeAreaType.SYSTEM], [SafeAreaEdge.TOP])

      Scroll() {
        Column() {
          // ===== Group 1: Kuikly 页面接入示例 =====
          this.SectionHeader('Kuikly 页面接入示例')

          this.DemoEntry(new DemoEntryParams(
            '卡片场景接入示例',
            '在 Kuikly DSL 页面里嵌入 A2UISurface：单 Pager、单 FlexNode 树，点击按钮追加 A2UI 卡片',
            '🧬',
            '#3F51B5',
            () => { router.pushUrl({ url: 'pages/KuiklyPageCardDemoPage' }); }
          ))

          this.DemoEntry(new DemoEntryParams(
            '内置 Table 表格',
            '字符串单元格、固定表头、横纵滚动与通用 action，无需业务注册',
            'Table',
            '#5470C6',
            () => { router.pushUrl({ url: 'pages/KuiklyPageCardDemoPage', params: { pageName: 'A2UITableDemo' } }); }
          ))

          this.DemoEntry(new DemoEntryParams(
            '自定义函数示例',
            '注册 string/boolean/number/void 返回类型的自定义函数，验证表达式求值、check 条件、action 触发',
            '⚡',
            '#00897B',
            () => { router.pushUrl({ url: 'pages/KuiklyPageCustomFunctionDemoPage' }); }
          ))

          this.DemoEntry(new DemoEntryParams(
            '自定义组件示例',
            '注册 A2UIWeb (WebView) 和 MyA2UIView (简单视图) 自定义组件，覆盖 setProp/Shadow 完整链路',
            '🧩',
            '#6200EE',
            () => { router.pushUrl({ url: 'pages/KuiklyPageCustomComponentDemoPage' }); }
          ))

          this.DemoEntry(new DemoEntryParams(
            'Kuikly DSL 自定义组件与双向绑定',
            '公共 Kotlin 自定义组件：五类型编辑、同源镜像、标准控件联动、模板作用域及绑定切换',
            'DSL',
            '#4F46E5',
            () => { router.pushUrl({ url: 'pages/KuiklyPageCardDemoPage', params: { pageName: 'A2UICustomDSL' } }); }
          ))

          this.DemoEntry(new DemoEntryParams(
            '自定义 Icon 图片',
            '通过 A2UIIconRegistry 注册业务侧 Icon 图片，替换协议内建的 emoji / unicode 字形',
            '🖼️',
            '#D81B60',
            () => { router.pushUrl({ url: 'pages/KuiklyPageCustomIconDemoPage' }); }
          ))

          this.DemoEntry(new DemoEntryParams(
            'Compose 页面接入示例',
            '在 Kuikly Compose 页面（:compose 模块）里承载 A2UI，展示 Compose 世界的 A2UI 集成',
            '🧵',
            '#009688',
            () => { router.pushUrl({ url: 'pages/KuiklyPageComposeDemoPage' }); }
          ))

          // ===== Group 2: 组件展示 =====
          this.SectionHeader('组件展示')

          this.DemoEntry(new DemoEntryParams(
            '组件展示',
            '展示 A2UI v1.0 协议语义化组件：Text、Row、Column、Card 等 18 个组件',
            '🔧',
            '#F39C12',
            () => { router.pushUrl({ url: 'pages/KuiklyPageComponentDemoPage' }); }
          ))
        }
        .padding({ left: 16, right: 16, top: 8, bottom: 16 })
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

  @Builder
  SectionHeader(title: string) {
    Text(title)
      .fontSize(13)
      .fontWeight(FontWeight.Bold)
      .fontColor('#555555')
      .margin({ top: 16, bottom: 8 })
  }

  @Builder
  DemoEntry(params: DemoEntryParams) {
    Row() {
      Text(params.iconText)
        .fontSize(28)
        .textAlign(TextAlign.Center)
        .width(48)
        .height(48)
        .borderRadius(24)
        .backgroundColor(params.color)
        .opacity(0.8)

      Column() {
        Text(params.title)
          .fontSize(17)
          .fontWeight(FontWeight.Bold)
          .fontColor('#333333')
        Text(params.description)
          .fontSize(13)
          .fontColor('#888888')
          .margin({ top: 4 })
      }
      .layoutWeight(1)
      .alignItems(HorizontalAlign.Start)
      .margin({ left: 12 })

      Text('›')
        .fontSize(24)
        .fontColor('#CCCCCC')
    }
    .width('100%')
    .padding(16)
    .backgroundColor(Color.White)
    .borderRadius(12)
    .shadow({ radius: 4, color: '#1A000000', offsetY: 2 })
    .margin({ bottom: 12 })
    .onClick(params.onClick)
  }
}
