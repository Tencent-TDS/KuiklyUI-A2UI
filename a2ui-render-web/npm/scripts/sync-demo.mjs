import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';
import { chartExamples } from '../demo/chart-examples.js';
import { tableExamples } from '../demo/table-examples.js';

const pkg = fileURLToPath(new URL('../', import.meta.url));
const source = resolve(pkg, '../../androidAppForTest/src/main/assets/v1_0');
const selected = [
  ['coffee-order', '咖啡订单', '订单明细、模板列表、金额汇总与购买操作'],
  ['login-form', '登录表单', '输入框、双向绑定、校验与提交事件'],
  ['contact-card', '联系人', '头像、信息分组与联系操作'],
  ['product-card', '商品展示', '商品图、评分、价格与购物车操作'],
  ['chat-message', '聊天消息', '消息列表模板、头像与时间格式化'],
  ['travel-plan', '重庆三日游', '旅行封面、三日标签、横向景点列表与地图导航', 'a2ui_pages'],
  ['agenda', '今日日程', '日期、日程摘要和按时间排列的列表，展示模板相对路径绑定', 'a2ui_pages'],
  ['team-building-vote', '团建目的地投票', '单选投票、规则查看、实时票数和占比分布（本地演示）', 'a2ui_pages'],
  ['todo-task', '待办任务', '浅色与深色主题、完成状态、截止日期与保存事件（本地演示）', 'a2ui_pages'],
  ['contact-form', '填写联系信息', '姓名邮箱必填校验、备注选填与提交事件', 'a2ui_pages'],
  ['shenzhen-weather', '深圳天气', '当前天气与三段分时预报，展示主题色、等宽布局和数组路径绑定', 'a2ui_pages'],
  ['yangtaishan-hiking', '阳台山登山攻略', '登山指标、海拔面积图、路线分段表与攻略和收藏事件', 'a2ui_pages'],
];
const examples = selected.map(([id, label, summary, directory = 'a2ui_examples']) => {
  const fixture = JSON.parse(readFileSync(resolve(source, directory, id + '.json'), 'utf8'));
  if (!Array.isArray(fixture.messages) || fixture.messages.some((message) => message.version !== '1.0')) throw new Error(`Invalid A2UI 1.0 fixture: ${id}`);
  return { id, label, summary, source: `androidAppForTest/src/main/assets/v1_0/${directory}/${id}.json`, ...fixture };
});
examples.push(...chartExamples);
examples.push(...tableExamples);
mkdirSync(resolve(pkg, 'demo/generated'), { recursive: true });
writeFileSync(resolve(pkg, 'demo/generated/examples.json'), JSON.stringify(examples, null, 2) + '\n');
console.log(`Synced ${examples.length} A2UI card fixtures`);
