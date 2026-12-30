import { test, expect } from '@playwright/test';

const cards = [
  ['coffee-order', 'Sunrise Coffee', 'Add to cart'],
  ['login-form', 'Welcome back', 'Sign in'],
  ['contact-card', 'David Park', 'Message'],
  ['product-card', 'Wireless Headphones Pro', 'Add to Cart'],
  ['chat-message', 'Mike Chen', 'Sarah Kim'],
  ['travel-plan', '重庆三日游玩规划', '解放碑'],
  ['team-building-vote', '年度团建目的地投票', '投票全程匿名，截止后将自动公布最终结果并同步至活动群。'],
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
