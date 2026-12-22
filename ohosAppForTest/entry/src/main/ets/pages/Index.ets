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
 * A2UI Test Demo entry.
 *
 * A2UI 1.0 protocol tests:
 *   14 catalog functions / 12 data-binding capabilities / regression assets.
 *
 * This app intentionally does not register any A2UI icons — icon protocol
 * samples here render the built-in emoji glyphs as fallback, which is the
 * intended "unregistered" state for testing. Native-integration demos
 * (Native Card / CustomFunction / CustomComponent / CustomIcon / Component
 * showcase) live in the sibling *ohosAppForNativePage* and are explicitly
 * out of scope for this test app.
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
   * still renders.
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
      Row() {
        Text('A2UI Test')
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
      .backgroundColor('#37474F')
      .padding({ left: 16, top: this.statusBarHeightVp })
      .alignItems(VerticalAlign.Center)
      .expandSafeArea([SafeAreaType.SYSTEM], [SafeAreaEdge.TOP])

      Scroll() {
        Column() {
          this.SectionHeader('A2UI 1.0 协议测试')
          this.DemoEntry(new DemoEntryParams(
            '函数测试',
            'A2UI 1.0 catalog 内建 14 个函数，按校验、格式化、副作用与逻辑分类',
            '14',
            '#00B894',
            () => { router.pushUrl({ url: 'pages/FunctionDemoPage' }); }
          ))
          this.DemoEntry(new DemoEntryParams(
            '数据绑定测试',
            'A2UI 1.0 的 12 项绑定能力，覆盖路径、模板、回写、函数与事件上下文',
            '12',
            '#0984E3',
            () => { router.pushUrl({ url: 'pages/DataBindingDemoPage' }); }
          ))
          this.DemoEntry(new DemoEntryParams(
            'A2UI 1.0 回归样本',
            '仅运行 v1_0 目录，所有消息 version 必须为 1.0',
            '1.0',
            '#F39C12',
            () => { router.pushUrl({ url: 'pages/AssetBrowserPage', params: { directory: 'v1_0' } }); }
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
