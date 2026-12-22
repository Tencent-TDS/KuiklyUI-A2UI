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
 * A2UI BothPages Demo entry.
 *
 * Structure mirrors `androidAppForBothPages/A2UIDemoActivity` exactly:
 * a single ungrouped list of two entries so users can compare the two
 * integration paths side by side without switching apps.
 *
 *   1. Kuikly 页面接入示例 → `KuiklyPageCardDemoPage`
 *      (Kuikly Pager hosts one A2UI weather card via the DSL surface)
 *   2. Native 页面接入示例 → `NativeCardDemoPage`
 *      (Plain ArkUI page hosts one A2UISurfaceView with the same card)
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
      // Mirrors Android's tinted status-bar look (#7B1FA2 from A2UIDemoActivity).
      Row() {
        Text('A2UI · Both Pages')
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
      .backgroundColor('#7B1FA2')
      .padding({ left: 16, top: this.statusBarHeightVp })
      .alignItems(VerticalAlign.Center)
      .expandSafeArea([SafeAreaType.SYSTEM], [SafeAreaEdge.TOP])

      Scroll() {
        Column() {
          // No section headers on this app — the whole point of Both Pages
          // is a flat side-by-side comparison of the two integration paths.

          this.DemoEntry(new DemoEntryParams(
            'Kuikly 页面接入示例',
            'Kuikly Page（KuiklyRenderView + @Page）承载一张 A2UI v1.0 天气卡片',
            '🧬',
            '#3F51B5',
            () => { router.pushUrl({ url: 'pages/KuiklyPageCardDemoPage' }); }
          ))

          this.DemoEntry(new DemoEntryParams(
            'Native 页面接入示例',
            'Native ArkUI 页面 + A2UISurfaceView 直接承载一张 A2UI v1.0 天气卡片',
            '🧱',
            '#455A64',
            () => { router.pushUrl({ url: 'pages/NativeCardDemoPage' }); }
          ))
        }
        .padding({ left: 16, right: 16, top: 16, bottom: 16 })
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
  DemoEntry(params: DemoEntryParams) {
    Row() {
      Text(params.iconText)
        .fontSize(28)
        .textAlign(TextAlign.Center)
        .width(48)
        .height(48)
        .borderRadius(24)
        .backgroundColor(params.color)
        .opacity(0.4)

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
