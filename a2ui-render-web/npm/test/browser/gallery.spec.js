import { test, expect } from '@playwright/test';
import { readFileSync } from 'node:fs';

const cards = [
  ['coffee-order', 'Sunrise Coffee', 'Add to cart'],
  ['login-form', 'Welcome back', 'Sign in'],
  ['contact-card', 'David Park', 'Message'],
  ['product-card', 'Wireless Headphones Pro', 'Add to Cart'],
  ['chat-message', 'Mike Chen', 'Sarah Kim'],
  ['travel-plan', '重庆三日游玩规划', '解放碑'],
  ['team-building-vote', '年度团建目的地投票', '投票全程匿名，截止后将自动公布最终结果并同步至活动群。'],
  ['todo-task', '检查模板的浅色与深色效果', '保存待办'],
  ['contact-form', '填写联系信息', '提交信息'],
];

for (const [id, text, bottom] of cards) {
  test(`renders full ${id} fixture without protocol errors`, async ({ page }) => {
    const errors = [];
    page.on('pageerror', (error) => errors.push(error.message));
    await page.goto(`/?card=${id}`);
    const host = page.locator('#card-host');
    await expect(host).toContainText(text);
    await expect(host).toContainText(bottom);
    if (id === 'product-card') await expect(host).toContainText('(2,847 reviews)');
    await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
    const frame = await host.boundingBox();
    const bottomFrame = await host.getByText(bottom, { exact: true }).boundingBox();
    expect(bottomFrame.y + bottomFrame.height).toBeLessThanOrEqual(frame.y + frame.height + 2);
    expect(errors).toEqual([]);
  });
}

test('keeps contact form input dimensions independent of labels and errors', async ({ page }) => {
  await page.goto('/?card=contact-form');
  const host = page.locator('#card-host');
  const name = host.getByPlaceholder('请输入姓名', { exact: true });
  const email = host.getByPlaceholder('例如 name@example.com');
  const notes = host.getByPlaceholder('如有补充说明，可填写在这里');
  const error = host.getByText('请输入姓名。', { exact: true });
  await expect(error).toBeVisible();
  await expect(name).toHaveCSS('height', '44px');
  await expect(email).toHaveCSS('height', '44px');
  await expect(notes).toHaveCSS('height', '116px');
  const field = name.locator('..');
  const invalidHeight = (await field.boundingBox()).height;

  await name.fill('张三');
  await email.fill('test@example.com');
  await expect(error).toBeHidden();
  expect((await field.boundingBox()).height).toBeLessThan(invalidHeight);
  await expect(name).toHaveCSS('height', '44px');
  await host.getByText('提交信息', { exact: true }).click();
  await expect(page.locator('#events')).toContainText('submit_contact_form');

  await page.locator('#theme').selectOption('dark');
  await expect(name).toHaveCSS('height', '44px');
});

test('keeps the contact form submit button at its minimum height with or without a validation error', async ({ page }) => {
  await page.goto('/?card=contact-form');
  const host = page.locator('#card-host');
  const label = host.getByText('提交信息', { exact: true });
  const button = label.locator('..');
  const wrapper = button.locator('..');
  const error = wrapper.getByText('请先填写姓名。', { exact: true });
  await expect(error).toBeVisible();
  await expect(button).toHaveCSS('height', '48px');
  await expect(button).toHaveCSS('pointer-events', 'none');
  const buttonFrame = await button.boundingBox();
  const errorFrame = await error.boundingBox();
  expect(errorFrame.y).toBeGreaterThanOrEqual(buttonFrame.y + buttonFrame.height - 1);
  const invalidHeight = (await wrapper.boundingBox()).height;

  await host.getByPlaceholder('请输入姓名', { exact: true }).fill('张三');
  await host.getByPlaceholder('例如 name@example.com').fill('test@example.com');
  await expect(error).toBeHidden();
  await expect(button).toHaveCSS('height', '48px');
  expect((await wrapper.boundingBox()).height).toBeLessThan(invalidHeight);

  await page.locator('#theme').selectOption('dark');
  await expect(button).toHaveCSS('height', '48px');
  await label.click();
  await expect(page.locator('#events')).toContainText('submit_contact_form');
});

test('renders the order table card and records table and button actions', async ({ page }) => {
  const errors = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.goto('/?card=order-table');
  const host = page.locator('#card-host');
  await expect(host).toContainText('本周订单明细');
  await expect(host).toContainText('订单号');
  await expect(host).toContainText('燕麦拿铁');
  await expect(host).toContainText('生椰拿铁');
  await expect(host).toContainText('导出明细');
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
  const frame = await host.boundingBox();
  const bottom = await host.getByText('导出明细', { exact: true }).boundingBox();
  expect(bottom.y + bottom.height).toBeLessThanOrEqual(frame.y + frame.height + 2);

  await page.locator('#clear-events').click();
  await host.getByText('冷萃咖啡', { exact: true }).click();
  await expect(page.locator('#events')).toContainText('tableClicked');
  await expect(page.locator('#events')).toContainText('orderTable');
  await host.getByText('导出明细', { exact: true }).click();
  await expect(page.locator('#events')).toContainText('exportOrders');
  expect(errors).toEqual([]);
});

test('opens the Android agenda from the card list and renders its bound rows', async ({ page }) => {
  const fixture = JSON.parse(readFileSync(new URL(
    '../../../../androidAppForTest/src/main/assets/v1_0/a2ui_pages/agenda.json', import.meta.url,
  ), 'utf8'));
  const { dateLabel, summary, items } = fixture.messages[0].createSurface.dataModel.agenda;
  await page.goto('/');
  await page.getByRole('navigation', { name: '卡片示例' }).getByRole('button', { name: /今日日程/ }).click();
  await expect(page).toHaveURL(/\?card=agenda$/);
  await page.reload();
  const host = page.locator('#card-host');
  await expect(host.getByText('今日日程', { exact: true })).toBeVisible();
  expect(JSON.parse(await page.locator('#json').inputValue())).toEqual(fixture.messages);

  await page.locator('#width').selectOption('360');
  await page.locator('#theme').selectOption('dark');
  await expect(host.locator('.kuikly-a2ui-root')).toHaveCSS('width', '360px');
  await expect(page.locator('#stage')).toHaveClass(/dark/);
  for (const text of [dateLabel, summary, ...items.flatMap(item => [item.time, item.title, item.location])]) {
    await expect(host.getByText(text, { exact: true })).toBeVisible();
  }
  const frame = await host.boundingBox();
  const last = await host.getByText(items.at(-1).location, { exact: true }).boundingBox();
  expect(last.y + last.height).toBeLessThanOrEqual(frame.y + frame.height + 2);
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
});

test('opens the shared Shenzhen weather card and renders all three forecast columns', async ({ page }) => {
  const fixture = JSON.parse(readFileSync(new URL(
    '../../../../androidAppForTest/src/main/assets/v1_0/a2ui_pages/shenzhen-weather.json', import.meta.url,
  ), 'utf8'));
  await page.goto('/');
  await page.getByRole('navigation', { name: '卡片示例' }).getByRole('button', { name: /深圳天气/ }).click();
  await expect(page).toHaveURL(/\?card=shenzhen-weather$/);
  await page.reload();
  const host = page.locator('#card-host');
  await expect(host.getByText('体感 20°C · 湿度 58%', { exact: true })).toBeVisible();
  expect(JSON.parse(await page.locator('#json').inputValue())).toEqual(fixture.messages);

  await page.locator('#width').selectOption('360');
  await page.locator('#theme').selectOption('dark');
  await expect(host.locator('.kuikly-a2ui-root')).toHaveCSS('width', '360px');
  for (const text of ['当前天气', '深圳', '分时预报', '22°C', '24°C', '晴间多云']) {
    await expect(host.getByText(text, { exact: true })).toBeVisible();
  }
  await expect(host.getByText('21°C', { exact: true })).toHaveCount(2);
  await expect(host.getByText('多云', { exact: true })).toHaveCount(3);

  const city = host.getByText('深圳', { exact: true });
  const hero = await city.locator('..').boundingBox();
  for (const label of [city, host.getByText('21°C', { exact: true }).first(),
    host.getByText('多云', { exact: true }).first(), host.getByText('体感 20°C · 湿度 58%', { exact: true })]) {
    const box = await label.boundingBox();
    expect(box.width).toBeLessThan(hero.width / 2);
    expect(Math.abs((box.x + box.width / 2) - (hero.x + hero.width / 2))).toBeLessThan(1);
  }
  const badge = host.getByText('多云', { exact: true }).first();
  await expect(badge).not.toHaveCSS('background-color', 'rgba(0, 0, 0, 0)');

  const times = [];
  for (const time of ['12:00', '15:00', '18:00']) {
    const text = host.getByText(time, { exact: true });
    await expect(text).toBeVisible();
    times.push(await text.boundingBox());
  }
  const [first, second, third] = times;
  expect(first.x).toBeLessThan(second.x);
  expect(second.x).toBeLessThan(third.x);
  expect(Math.abs((second.x - first.x) - (third.x - second.x))).toBeLessThan(2);
  expect(Math.max(...times.map(({ y }) => y)) - Math.min(...times.map(({ y }) => y))).toBeLessThan(2);
  const frame = await host.boundingBox();
  const bottom = await host.getByText('晴间多云', { exact: true }).boundingBox();
  expect(bottom.y + bottom.height).toBeLessThanOrEqual(frame.y + frame.height + 2);
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');

  const editor = page.locator('#json');
  const messages = JSON.parse(await editor.inputValue());
  const forecast = '深圳今日多云转晴，夜间气温下降，预计明早有小雨';
  messages[2].updateDataModel.value.weather.forecast[1].condition = forecast;
  await editor.fill(JSON.stringify(messages));
  await page.locator('#render').click();
  const longLabel = host.getByText(forecast, { exact: true });
  const layout = await longLabel.evaluate((node) => {
    const text = node.getBoundingClientRect();
    const slot = node.parentElement.getBoundingClientRect();
    return {
      width: text.width,
      height: text.height,
      slotWidth: slot.width,
      offsetFromCenter: text.x + text.width / 2 - (slot.x + slot.width / 2),
      lineHeight: parseFloat(getComputedStyle(node).lineHeight),
    };
  });
  expect(layout.height).toBeGreaterThan(layout.lineHeight);
  expect(layout.width).toBeLessThanOrEqual(layout.slotWidth - 5); // Both 3px slot insets, with rounding tolerance.
  expect(Math.abs(layout.offsetFromCenter)).toBeLessThan(1);
});

test('opens the shared Yangtaishan hiking card with its chart, route rows and actions', async ({ page }) => {
  const fixture = JSON.parse(readFileSync(new URL(
    '../../../../androidAppForTest/src/main/assets/v1_0/a2ui_pages/yangtaishan-hiking.json', import.meta.url,
  ), 'utf8'));
  const model = fixture.messages.find(message => message.updateDataModel).updateDataModel.value;
  const { surfaceId, components } = fixture.messages.find(message => message.updateComponents).updateComponents;
  const cover = components.find(component => component.id === 'heroImage');
  await page.route(cover.url, route => route.fulfill({
    contentType: 'image/svg+xml',
    body: '<svg xmlns="http://www.w3.org/2000/svg" width="640" height="360"><rect width="640" height="360" fill="#6b89a8"/></svg>',
  }));
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));

  await page.goto('/');
  await page.getByRole('navigation', { name: '卡片示例' }).getByRole('button', { name: /阳台山登山攻略/ }).click();
  await expect(page).toHaveURL(/\?card=yangtaishan-hiking$/);
  await page.reload();
  const host = page.locator('#card-host');
  await expect(host.getByText(model.title, { exact: true })).toBeVisible();
  await page.locator('#width').selectOption('360');
  await expect(host.locator('.kuikly-a2ui-root')).toHaveCSS('width', '360px');
  expect(JSON.parse(await page.locator('#json').inputValue())).toEqual(fixture.messages);
  for (const text of [
    model.title, model.subtitle, model.difficulty, model.climbValue, model.distanceValue, model.durationValue,
    model.seasonValue, '海拔爬升剖面', '推荐路线', ...model.routeRows.map(([segment]) => segment), model.tip,
  ]) {
    await expect(host.getByText(text, { exact: true })).toBeVisible();
  }
  const image = host.getByAltText(cover.description);
  await expect(image).toHaveAttribute('src', cover.url);
  await expect(image).toHaveCSS('height', '140px');
  await expect(image).toHaveCSS('object-fit', 'cover');
  await expect.poll(() => image.evaluate(node => node.naturalWidth)).toBe(640);
  const chart = host.locator('canvas');
  await expect(chart).toBeVisible();
  await expect.poll(() => chart.evaluate(canvas => {
    const data = canvas.getContext('2d').getImageData(0, 0, canvas.width, canvas.height).data;
    for (let i = 0; i < data.length; i += 4) {
      if (data[i + 3] && Math.max(data[i], data[i + 1], data[i + 2]) - Math.min(data[i], data[i + 1], data[i + 2]) > 50) return true;
    }
    return false;
  })).toBe(true);

  const events = page.locator('#events');
  for (const [label, name] of [[model.primaryAction, 'view_full_guide'], [model.secondaryAction, 'save_route']]) {
    await host.getByText(label, { exact: true }).click();
    await expect(events).toContainText(name);
  }
  const actions = JSON.parse(await events.textContent())
    .filter(event => event.type === 'action')
    .map(event => event.value.action.action);
  expect(actions).toMatchObject([
    { name: 'view_full_guide', surfaceId, sourceComponentId: 'btnPrimary' },
    { name: 'save_route', surfaceId, sourceComponentId: 'btnSecondary' },
  ]);
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
  expect(errors).toEqual([]);
});

for (const [layout, width, height] of [['desktop', 1280, 650], ['two columns', 1024, 650], ['narrow', 390, 600]]) {
  test(`scrolls the card list independently on ${layout} and selects the last example`, async ({ page }) => {
    await page.setViewportSize({ width, height });
    await page.goto('/');
    const list = page.getByRole('navigation', { name: '卡片示例' });
    const heading = page.getByRole('heading', { name: '卡片示例' });
    const lastCard = list.getByRole('button').last();
    await expect(lastCard).toBeEnabled();
    await expect(page.locator('.library')).toBeInViewport({ ratio: 0.99 });
    await expect(lastCard).not.toBeInViewport();

    await list.hover();
    await page.mouse.wheel(0, 4000);
    await expect(lastCard).toBeInViewport({ ratio: 0.99 });
    await expect(heading).toBeInViewport();
    expect(await page.evaluate(() => window.scrollY)).toBe(0);

    await lastCard.click();
    await expect(lastCard).toHaveAttribute('aria-pressed', 'true');
    await expect(page.locator('#card-host')).toContainText('本周订单明细');
    await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
  });
}

test('the card library does not overlap the inspector below it in two columns', async ({ page }) => {
  await page.setViewportSize({ width: 1024, height: 650 });
  await page.goto('/');
  await expect(page.locator('#card-host')).toContainText('Sunrise Coffee');
  await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));

  await expect(page.getByRole('heading', { name: '协议与交互' })).toBeInViewport();
  const library = await page.locator('.library').boundingBox();
  const inspector = await page.locator('.inspector').boundingBox();
  expect(library.y + library.height).toBeLessThanOrEqual(inspector.y);
  const editor = page.getByRole('textbox', { name: 'A2UI JSON' });
  await editor.click();
  await expect(editor).toBeFocused();
});

test('switches cards, edits JSON, restores, records action and resizes', async ({ page }) => {
  await page.goto('/');
  const host = page.locator('#card-host');
  await expect(host).toContainText('Sunrise Coffee');
  await host.getByText('Purchase', { exact: true }).click();
  await expect(page.locator('#events')).toContainText('purchase');
  const editor = page.locator('#json');
  await editor.fill((await editor.inputValue()).replace('Sunrise Coffee', 'Edited Coffee'));
  await page.locator('#render').click();
  await expect(host).toContainText('Edited Coffee');
  await page.locator('#restore').click();
  await expect(host).toContainText('Sunrise Coffee');
  await page.locator('#width').selectOption('360');
  await expect(host.locator('.kuikly-a2ui-root')).toHaveCSS('width', '360px');
  await page.locator('#theme').selectOption('dark');
  await expect(page.locator('#stage')).toHaveClass(/dark/);
  await page.locator('#examples button[data-id="login-form"]').click();
  await expect(host).toContainText('Welcome back');
  await expect(host).not.toContainText('Sunrise Coffee');
  await editor.fill('invalid json');
  await page.locator('#render').click();
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'true');
  await expect(host).toContainText('Welcome back');
  await page.locator('#restore').click();
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
});

for (const theme of ['light', 'dark']) {
  test(`todo date icon stays vertically centered in ${theme} theme`, async ({ page }) => {
    await page.goto('/?card=todo-task');
    const host = page.locator('#card-host');
    const icon = host.locator('p').filter({ hasText: /^▦$/ });
    await expect(icon).toBeVisible();
    await page.locator('#theme').selectOption(theme);
    await expect(page.locator('#card-summary')).toHaveCSS('font-size', '13px');
    await expect(page.locator('#card-summary')).toHaveCSS('line-height', '21.45px');
    for (const width of ['360', '440', '600']) {
      await page.locator('#width').selectOption(width);
      await expect(host.locator('.kuikly-a2ui-root')).toHaveCSS('width', `${width}px`);
      await expect.poll(() => icon.evaluate((node) => {
        const style = getComputedStyle(node);
        return parseFloat(style.lineHeight) - parseFloat(style.fontSize);
      })).toBe(0);
      await expect.poll(() => icon.evaluate((node) => {
        const rect = node.getBoundingClientRect();
        const parent = node.parentElement.getBoundingClientRect();
        return Math.abs(rect.y + rect.height / 2 - parent.y - parent.height / 2);
      })).toBeLessThan(1);
    }
  });
}

async function savedTask(page) {
  await page.locator('#card-host').getByText('保存待办', { exact: true }).click();
  await expect(page.locator('#events')).toContainText('save_task');
  const events = JSON.parse(await page.locator('#events').textContent());
  return events.filter((event) => event.type === 'action').map((event) => event.value.action.action).filter((action) => action?.name === 'save_task').at(-1);
}

test('todo edits checkbox and date, submits latest context and restores defaults', async ({ page }) => {
  await page.goto('/?card=todo-task');
  const host = page.locator('#card-host');
  await expect(host).toContainText('检查模板的浅色与深色效果');
  expect((await savedTask(page)).context).toEqual({ completed: false, dueDate: '2026-12-18', id: 'task-demo-01' });
  await host.getByText('标记为已完成', { exact: true }).locator('..').locator(':scope > div').click();
  await host.getByText('Dec 18, 2026', { exact: true }).click();
  const dialog = page.getByRole('dialog', { name: '截止日期' });
  await expect(dialog).toHaveAttribute('aria-modal', 'false');
  await expect(dialog.getByRole('group', { name: '日历' })).toBeVisible();
  await expect(dialog.locator('input[type="date"]')).toHaveCount(0);
  await expect(dialog.getByRole('button', { name: '2026-12-18', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await dialog.getByRole('button', { name: '2026-12-20', exact: true }).click();
  await expect(dialog).toHaveCount(0);
  await expect(host).toContainText('Dec 20, 2026');
  await page.locator('#clear-events').click();
  expect((await savedTask(page)).context).toEqual({ completed: true, dueDate: '2026-12-20', id: 'task-demo-01' });
  await page.locator('#theme').selectOption('dark');
  await expect(host).toContainText('保存待办');
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
  await page.locator('#restore').click();
  await expect(host).toContainText('Dec 18, 2026');
  await page.locator('#clear-events').click();
  expect((await savedTask(page)).context).toEqual({ completed: false, dueDate: '2026-12-18', id: 'task-demo-01' });
});

test('todo date picker cancels without mutation, clears and closes on reset', async ({ page }) => {
  await page.goto('/?card=todo-task');
  const host = page.locator('#card-host');
  await host.getByText('Dec 18, 2026', { exact: true }).click();
  const dialog = page.getByRole('dialog', { name: '截止日期' });
  await dialog.getByRole('button', { name: '下个月', exact: true }).click();
  await expect(dialog.locator('.picker-month strong')).toHaveText('2027年1月');
  await dialog.getByRole('button', { name: '取消', exact: true }).click();
  await expect(dialog).toHaveCount(0);
  await expect(host).toContainText('Dec 18, 2026');
  await host.getByText('Dec 18, 2026', { exact: true }).click();
  await dialog.getByRole('button', { name: '清除', exact: true }).click();
  await expect(dialog).toHaveCount(0);
  await page.locator('#clear-events').click();
  expect((await savedTask(page)).context.dueDate).toBe('');
  await page.locator('#restore').click();
  await host.getByText('Dec 18, 2026', { exact: true }).click();
  await page.keyboard.press('Escape');
  await expect(dialog).toHaveCount(0);
  await host.getByText('Dec 18, 2026', { exact: true }).click();
  await page.locator('#restore').click();
  await expect(dialog).toHaveCount(0);
  await expect(host).toContainText('Dec 18, 2026');
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
});

async function dateAnchor(page, text = 'Dec 18, 2026') {
  return page.locator('#card-host').getByText(text, { exact: true }).evaluate((node) => {
    while (node && !parseFloat(getComputedStyle(node).borderTopWidth)) node = node.parentElement;
    const rect = node.getBoundingClientRect();
    return { x: rect.x, y: rect.y, width: rect.width, height: rect.height };
  });
}

async function editTodo(page, edit) {
  const editor = page.locator('#json');
  const messages = JSON.parse(await editor.inputValue());
  edit(messages[1].updateComponents.components, messages[2].updateDataModel.value);
  await editor.fill(JSON.stringify(messages));
  await page.locator('#render').click();
}

test('todo calendar anchors below the field, tracks scrolling and closes outside', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 1100 });
  await page.goto('/?card=todo-task');
  await page.addStyleTag({ content: 'body { min-height: 1800px; }' });
  await page.locator('#card-host').getByText('Dec 18, 2026', { exact: true }).click();
  const calendar = page.getByRole('dialog', { name: '截止日期' });
  await expect(calendar).toHaveAttribute('data-placement', 'bottom');
  const anchor = await dateAnchor(page);
  const rect = await calendar.boundingBox();
  expect(Math.abs(rect.x - anchor.x)).toBeLessThan(2);
  expect(Math.abs(rect.y - anchor.y - anchor.height - 6)).toBeLessThan(2);
  await page.evaluate(() => window.scrollBy(0, 50));
  await expect.poll(async () => {
    const current = await dateAnchor(page);
    return Math.abs((await calendar.boundingBox()).y - current.y - current.height - 6);
  }).toBeLessThan(2);
  await page.locator('#card-title').click();
  await expect(calendar).toHaveCount(0);
  expect((await savedTask(page)).context.dueDate).toBe('2026-12-18');
});

test('todo calendar flips above when there is no space below', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 650 });
  await page.goto('/?card=todo-task');
  await page.locator('#card-host').getByText('Dec 18, 2026', { exact: true }).click();
  const calendar = page.getByRole('dialog', { name: '截止日期' });
  await expect(calendar).toHaveAttribute('data-placement', 'top');
  const anchor = await dateAnchor(page);
  const rect = await calendar.boundingBox();
  expect(Math.abs(rect.x - anchor.x)).toBeLessThan(2);
  expect(Math.abs(rect.y + rect.height + 6 - anchor.y)).toBeLessThan(2);
  await calendar.getByRole('button', { name: '2026-12-20', exact: true }).click();
  await expect(page.locator('#card-host')).toContainText('Dec 20, 2026');
});

test('todo calendar supports limits, keyboard selection and dark theme', async ({ page }) => {
  await page.goto('/?card=todo-task');
  await expect(page.locator('#card-host')).toContainText('Dec 18, 2026');
  await editTodo(page, (components) => Object.assign(components.find((component) => component.id === 'due'), { min: '2026-12-15', max: '2026-12-20' }));
  await page.locator('#theme').selectOption('dark');
  await page.locator('#card-host').getByText('Dec 18, 2026', { exact: true }).click();
  const calendar = page.getByRole('dialog', { name: '截止日期' });
  await expect(calendar).toHaveAttribute('data-color-mode', 'dark');
  await expect(calendar.getByRole('button', { name: '2026-12-14', exact: true })).toBeDisabled();
  await expect(calendar.getByRole('button', { name: '2026-12-21', exact: true })).toBeDisabled();
  await expect(calendar.getByRole('button', { name: '上个月', exact: true })).toBeDisabled();
  await expect(calendar.getByRole('button', { name: '2026-12-18', exact: true })).toBeFocused();
  await page.keyboard.press('ArrowRight');
  await expect(calendar.getByRole('button', { name: '2026-12-19', exact: true })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(calendar).toHaveCount(0);
  expect((await savedTask(page)).context.dueDate).toBe('2026-12-19');
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
});

test('todo calendar anchors to each field and survives resize and card switching', async ({ page }) => {
  await page.goto('/?card=todo-task');
  await expect(page.locator('#card-host')).toContainText('Dec 18, 2026');
  await editTodo(page, (components, model) => {
    const due = components.find((component) => component.id === 'due');
    components.push({ ...due, id: 'second_due', label: '第二日期', value: { '@path': '/task/secondDueDate' } });
    components.find((component) => component.id === 'controls').children.push('second_due');
    model.task.secondDueDate = '2027-01-08';
  });
  await page.locator('#card-host').getByText('Jan 8, 2027', { exact: true }).click();
  const calendar = page.getByRole('dialog', { name: '第二日期' });
  await expect(calendar).toBeVisible();
  const anchor = await dateAnchor(page, 'Jan 8, 2027');
  expect(Math.abs((await calendar.boundingBox()).x - anchor.x)).toBeLessThan(2);
  await page.setViewportSize({ width: 900, height: 900 });
  await expect(calendar).toBeVisible();
  await calendar.getByRole('button', { name: '2027-01-10', exact: true }).click();
  await expect(page.locator('#card-host')).toContainText('Jan 10, 2027');
  await page.locator('#card-host').getByText('Dec 18, 2026', { exact: true }).click();
  await page.locator('#examples button[data-id="login-form"]').click();
  await expect(page.getByRole('dialog')).toHaveCount(0);
  await expect(page.locator('#card-host')).toContainText('Welcome back');
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
});

test('todo calendar retains combined date and time input without a nested date picker', async ({ page }) => {
  await page.goto('/?card=todo-task');
  await expect(page.locator('#card-host')).toContainText('Dec 18, 2026');
  await editTodo(page, (components, model) => {
    components.find((component) => component.id === 'due').enableTime = true;
    model.task.dueDate = '2026-12-18T10:00:00Z';
  });
  await page.locator('#card-host').getByText(/Dec 18, 2026/, { exact: false }).click();
  const calendar = page.getByRole('dialog', { name: '截止日期' });
  await calendar.getByRole('button', { name: '2026-12-20', exact: true }).click();
  await expect(calendar).toBeVisible();
  await calendar.getByLabel('时间值', { exact: true }).fill('10:30');
  await calendar.getByRole('button', { name: '确认', exact: true }).click();
  await expect(calendar).toHaveCount(0);
  const expected = await page.evaluate(() => new Date('2026-12-20T10:30').toISOString());
  expect((await savedTask(page)).context.dueDate).toBe(expected);
});
