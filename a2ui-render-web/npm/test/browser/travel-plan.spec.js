import { test, expect } from '@playwright/test';

const navigationUrls = [
  'https://uri.amap.com/navigation?from=106.5773,29.5583,解放碑&to=106.5765,29.5566,八一好吃街&mode=walk&src=yuanbao',
  'https://uri.amap.com/navigation?from=106.4470,29.5810,磁器口古镇&to=106.5878,29.5601,白象居&mode=bus&src=yuanbao',
  'https://uri.amap.com/navigation?from=105.7960,29.6980,大足石刻&to=105.7160,29.7220,北山石刻&mode=car&src=yuanbao',
];

test('travel card switches days, scrolls stops and opens bound map links', async ({ page }) => {
  await page.addInitScript(() => {
    window.openedNavigation = [];
    window.open = (...args) => { window.openedNavigation.push(args); return null; };
  });
  await page.goto('/?card=travel-plan');
  const host = page.locator('#card-host');
  await expect(host).toContainText('重庆三日游玩规划');
  await expect(host.getByText('解放碑', { exact: true })).toBeVisible();
  await host.getByText('导航', { exact: true }).filter({ visible: true }).first().click();
  await expect.poll(() => page.evaluate(() => window.openedNavigation.length)).toBe(1);

  await host.getByText('第2天 · 古镇', { exact: true }).click();
  await expect(host.getByText('磁器口古镇', { exact: true })).toBeVisible();
  await host.getByText('导航', { exact: true }).filter({ visible: true }).first().click();
  await expect.poll(() => page.evaluate(() => window.openedNavigation.length)).toBe(2);

  await host.getByText('第3天 · 大足', { exact: true }).click();
  await expect(host.getByText('大足石刻', { exact: true })).toBeVisible();
  await host.getByText('导航', { exact: true }).filter({ visible: true }).first().click();
  await expect.poll(() => page.evaluate(() => window.openedNavigation.length)).toBe(3);
  const opened = await page.evaluate(() => window.openedNavigation);
  expect(opened).toEqual(navigationUrls.map((url) => [new URL(url).href, '_blank', 'noopener,noreferrer']));
  await expect(page.locator('#events')).toContainText('openUrl');

  const lastStop = host.getByText('龙水湖', { exact: true });
  await lastStop.scrollIntoViewIfNeeded();
  await expect(lastStop).toBeVisible();
  const frame = await host.boundingBox();
  const stopFrame = await lastStop.boundingBox();
  expect(stopFrame.x + stopFrame.width).toBeLessThanOrEqual(frame.x + frame.width + 2);
  expect(stopFrame.y + stopFrame.height).toBeLessThanOrEqual(frame.y + frame.height + 2);
  await page.locator('#width').selectOption('360');
  await expect(host.locator('.kuikly-a2ui-root')).toHaveCSS('width', '360px');
  await page.locator('#theme').selectOption('dark');
  await expect(page.locator('#stage')).toHaveClass(/dark/);
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
  await page.locator('#restore').click();
  await expect(host.getByText('解放碑', { exact: true })).toBeVisible();
});
