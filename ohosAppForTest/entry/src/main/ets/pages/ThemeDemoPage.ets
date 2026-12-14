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

/**
 * Theme entry data.
 */
interface ThemeEntry {
  dir: string;
  name: string;
  description: string;
  color: string;
}

/**
 * Theme group data.
 */
interface ThemeGroup {
  title: string;
  entries: ThemeEntry[];
}

/**
 * Router params for ComponentTestPage navigation.
 */
class ThemeTestParams {
  componentDir: string = '';
  componentName: string = '';
  rootDir: string = '';
  titleSuffix: string = '';

  constructor(componentDir: string, componentName: string, rootDir: string, titleSuffix: string) {
    this.componentDir = componentDir;
    this.componentName = componentName;
    this.rootDir = rootDir;
    this.titleSuffix = titleSuffix;
  }
}

/**
 * Theme Demo Page.
 * Displays the A2UI v0.9 protocol theme capabilities defined in `client setTheme`,
 * grouped by category. Selecting a capability opens ComponentTestPage
 * with the corresponding asset directory under `rawfile/a2ui_theme_tests/<capabilityDir>/`.
 *
 * The 8 capability groups:
 *  1. 客户端品牌角色 basic                          -> 01_primary_color_basic
 *  2. Agent identity: iconUrl / agentDisplayName  -> 02_agent_identity
 *  3. Full theme + additionalProperties extras    -> 03_theme_all_fields
 *  4. Invalid 客户端品牌角色 fallback               -> 04_invalid_color_fallback
 *  5. Default theme (createSurface without theme) -> 05_default_no_theme
 *  6. Extreme colors (black / white 客户端品牌角色) -> 06_extreme_colors
 *  7. Button variant isolation (regression)       -> 07_button_variant_isolation
 *  8. Agent identity edge cases                   -> 08_agent_identity_edge
 */
@Entry
@Component
struct ThemeDemoPage {
  private groups: ThemeGroup[] = [
    {
      title: '主题色渲染（客户端品牌角色）',
      entries: [
        { dir: '01_primary_color_basic', name: '客户端品牌角色 品牌角色与组件角色独立', description: '客户端 setTheme 仅覆盖品牌角色；Slider / CheckBox 跟随品牌，Button / Tabs / ChoicePicker 保持独立组件角色', color: '#E91E63' }
      ]
    },
    {
      title: '身份归因（Identity & Attribution）',
      entries: [
        { dir: '02_agent_identity', name: 'iconUrl + agentDisplayName', description: '身份信息由 Data Model 镜像展示，视觉主题由客户端实例 API 设置', color: '#6C5CE7' }
      ]
    },
    {
      title: '完整主题（All Fields）',
      entries: [
        { dir: '03_theme_all_fields', name: '客户端品牌主题 + 身份与非视觉扩展', description: '身份与非视觉扩展保留在 JSON；品牌主题由客户端 setTheme 设置', color: '#F39C12' }
      ]
    },
    {
      title: '非法 token（Invalid Tokens）',
      entries: [
        { dir: '04_invalid_color_fallback', name: '客户端非法主题配置应被拒绝', description: '本地主题配置测试连字符 / 数字开头 / 点号 / 大写 / 空格 / 空串拒绝；第七项为已知色值正向对照，JSON 全部有效', color: '#E74C3C' }
      ]
    },
    {
      title: '默认主题（Default）',
      entries: [
        { dir: '05_default_no_theme', name: '客户端默认主题（无实例覆盖）', description: '不调用客户端覆盖接口，Button 与 Slider 分别使用默认组件与品牌角色', color: '#00BFFF' }
      ]
    },
    {
      title: '极端色（Extreme Colors）',
      entries: [
        { dir: '06_extreme_colors', name: 'Slider 品牌角色深浅色可读性', description: '仅观察 Slider 品牌进度与轨道的深浅色对比；按钮保持独立组件 token，深色值不等于纯黑', color: '#000000' }
      ]
    },
    {
      title: 'Button variant 隔离（Regression）',
      entries: [
        { dir: '07_button_variant_isolation', name: '各 Button variant 不受品牌单主色染色', description: '品牌角色修改不染色任何 Button variant；primary / default / borderless 各自继承独立背景和标题 token', color: '#E91E63' }
      ]
    },
    {
      title: 'Agent 身份边界（Identity Edge）',
      entries: [
        { dir: '08_agent_identity_edge', name: '超长名称 / emoji / data URI', description: 'agentDisplayName 超长中英混排 + emoji，iconUrl 使用 data:image/png;base64,... 内联图片', color: '#009688' }
      ]
    }
  ];

  build() {
    Column() {
      // Header (magenta bar to distinguish from DataBindingDemo's blue)
      Column() {
        Row() {
          Text('←')
            .fontSize(20)
            .fontColor(Color.White)
            .onClick(() => router.back())
            .padding({ right: 12 })
          Text('主题测试')
            .fontSize(20)
            .fontWeight(FontWeight.Bold)
            .fontColor(Color.White)
        }
        .alignItems(VerticalAlign.Center)

        Text('客户端主题实例接口：配置、拒绝行为与角色隔离（JSON 不设置主题色）')
          .fontSize(12)
          .fontColor('#FFE0EC')
          .margin({ top: 4 })
      }
      .width('100%')
      .backgroundColor('#E91E63')
      .padding({ left: 24, top: 48, right: 24, bottom: 16 })
      .alignItems(HorizontalAlign.Start)

      // Scrollable list
      Scroll() {
        Column() {
          ForEach(this.groups, (group: ThemeGroup) => {
            // Section header
            Text(group.title)
              .fontSize(13)
              .fontWeight(FontWeight.Bold)
              .fontColor('#555555')
              .margin({ top: 16, bottom: 6 })

            ForEach(group.entries, (entry: ThemeEntry) => {
              Row() {
                // Color indicator
                Column()
                  .width(4)
                  .height(40)
                  .borderRadius(3)
                  .backgroundColor(entry.color)
                  .margin({ right: 12 })

                // Text column
                Column() {
                  Text(entry.name)
                    .fontSize(15)
                    .fontWeight(FontWeight.Bold)
                    .fontColor('#333333')
                  Text(entry.description)
                    .fontSize(12)
                    .fontColor('#888888')
                    .margin({ top: 3 })
                }
                .layoutWeight(1)
                .alignItems(HorizontalAlign.Start)

                // Arrow
                Text('›')
                  .fontSize(18)
                  .fontColor('#CCCCCC')
                  .padding({ left: 8 })
              }
              .width('100%')
              .padding({ left: 12, top: 14, right: 12, bottom: 14 })
              .backgroundColor(Color.White)
              .borderRadius(8)
              .shadow({ radius: 2, color: '#1A000000', offsetY: 1 })
              .margin({ top: 6 })
              .onClick(() => {
                router.pushUrl({
                  url: 'pages/ComponentTestPage',
                  params: new ThemeTestParams(entry.dir, entry.name, 'v0_9/a2ui_theme_tests', '主题')
                });
              })
            }, (entry: ThemeEntry) => entry.dir)
          }, (group: ThemeGroup) => group.title)
        }
        .padding({ left: 12, top: 8, right: 12, bottom: 16 })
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
