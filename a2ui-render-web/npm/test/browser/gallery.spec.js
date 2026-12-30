import { test, expect } from '@playwright/test';

const cards = [
  ['coffee-order', 'Sunrise Coffee', 'Add to cart'],
  ['login-form', 'Welcome back', 'Sign in'],
  ['contact-card', 'David Park', 'Message'],
  ['product-card', 'Wireless Headphones Pro', 'Add to Cart'],
  ['chat-message', 'Mike Chen', 'Sarah Kim'],
  ['travel-plan', '重庆三日游玩规划', '解放碑'],
  ['team-building-vote', '年度团建目的地投票', '投票全程匿名，截止后将自动公布最终结果并同步至活动群。'],
  ['todo-task', '检查模板的浅色与深色效果', '保存待办'],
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

async function savedTask(page) {
  await page.locator('#card-host').getByText('保存待办', { exact: true }).click();
  await expect(page.locator('#events')).toContainText('save_task');
  const events = JSON.parse(await page.locator('#events').textContent());
  return events.filter((event) => event.type === 'action' && event.value.action?.name === 'save_task').at(-1).value.action;
}

test('todo edits checkbox and date, submits latest context and restores defaults', async ({ page }) => {
  await page.goto('/?card=todo-task');
  const host = page.locator('#card-host');
  await expect(host).toContainText('检查模板的浅色与深色效果');
  expect((await savedTask(page)).context).toEqual({ completed: false, dueDate: '2026-12-18', id: 'task-demo-01' });
  await host.getByText('标记为已完成', { exact: true }).click();
  await host.getByText('Dec 18, 2026', { exact: true }).click();
  const dialog = page.getByRole('dialog', { name: '截止日期' });
  const input = dialog.getByLabel('日期时间值', { exact: true });
  await expect(input).toHaveAttribute('type', 'date');
  await expect(input).toHaveValue('2026-12-18');
  await input.fill('2026-12-20');
  await dialog.getByRole('button', { name: '确认', exact: true }).click();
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
  await dialog.getByLabel('日期时间值', { exact: true }).fill('2026-12-21');
  await dialog.getByRole('button', { name: '取消', exact: true }).click();
  await expect(dialog).toHaveCount(0);
  await expect(host).toContainText('Dec 18, 2026');
  await host.getByText('Dec 18, 2026', { exact: true }).click();
  await dialog.getByRole('button', { name: '清除', exact: true }).click();
  await dialog.getByRole('button', { name: '确认', exact: true }).click();
  await page.locator('#clear-events').click();
  expect((await savedTask(page)).context.dueDate).toBe('');
  await page.locator('#restore').click();
  await host.getByText('Dec 18, 2026', { exact: true }).click();
  await page.keyboard.press('Escape');
  await expect(dialog).toHaveCount(0);
  await host.getByText('Dec 18, 2026', { exact: true }).click();
  await page.evaluate(() => document.getElementById('restore').click());
  await expect(dialog).toHaveCount(0);
  await expect(host).toContainText('Dec 18, 2026');
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
});
