import { test, expect } from '@playwright/test';

test('shared runtime renders two surfaces, actions, reset, resize and destroy', async ({ page }) => {
  const failures = [];
  const runtimeRequests = [];
  page.on('pageerror', (error) => failures.push(error.message));
  page.on('request', (request) => { if (request.url().endsWith('/runtime/kuikly-a2ui-web.js')) runtimeRequests.push(request.url()); });
  await page.goto('/demo/smoke.html');
  await expect(page.locator('#first')).toContainText('Kuikly First');
  await expect(page.locator('#second')).toContainText('Kuikly Second');
  expect(runtimeRequests).toHaveLength(1);
  await page.locator('#first').getByText('Kuikly First', { exact: true }).click();
  await expect.poll(() => page.evaluate(() => window.sdkEvents.filter((event) => event.type === 'action').length)).toBe(1);
  const action = await page.evaluate(() => window.sdkEvents.find((event) => event.type === 'action').value);
  expect(action.surfaceId).toBe('first');
  await page.locator('#second').getByText('Kuikly Second', { exact: true }).click();
  await expect.poll(() => page.evaluate(() => window.sdkEvents.filter((event) => event.type === 'action').length)).toBe(2);
  expect(await page.evaluate(() => window.sdkEvents.filter((event) => event.type === 'action')[1].value.surfaceId)).toBe('second');
  await page.locator('#reset').click();
  await expect(page.locator('#first')).toContainText('Kuikly Reset');
  await expect(page.locator('#first')).not.toContainText('Kuikly First');
  await expect(page.locator('#first').getByText('Kuikly Reset', { exact: true })).toHaveCount(1);
  await expect(page.locator('#second')).toContainText('Kuikly Second');
  await page.evaluate(() => window.surfaces[0].resize(320, 240));
  await expect(page.locator('#first .kuikly-a2ui-root')).toHaveCSS('width', '320px');
  await page.locator('#destroy').click();
  await expect(page.locator('.kuikly-a2ui-root')).toHaveCount(0);
  const useAfterDestroy = await page.evaluate(() => {
    try { window.surfaces[0].writeStream('{}'); return false; } catch { return true; }
  });
  expect(useAfterDestroy).toBe(true);
  expect(await page.evaluate(() => window.sdkEvents.filter((event) => event.type === 'error'))).toEqual([]);
  expect(failures).toEqual([]);
});

test('rejects duplicate containers and permits remount after destroy', async ({ page }) => {
  await page.goto('/demo/smoke.html');
  await expect(page.locator('#first')).toContainText('Kuikly First');
  const duplicate = await page.evaluate(async () => {
    const { mount } = await import('/dist/index.js');
    try { await mount(document.getElementById('first')); return ''; } catch (error) { return error.message; }
  });
  expect(duplicate).toContain('already hosts');
  await page.evaluate(async () => {
    window.surfaces[0].destroy();
    const { mount } = await import('/dist/index.js');
    const surface = await mount(document.getElementById('first'));
    surface.applyMessages(window.makeMessages('remounted', 'Kuikly Remount'));
    window.surfaces[0] = surface;
  });
  await expect(page.locator('#first')).toContainText('Kuikly Remount');
  await expect(page.locator('#second')).toContainText('Kuikly Second');
});

test('reports protocol errors without corrupting other instances', async ({ page }) => {
  await page.goto('/demo/smoke.html');
  await expect(page.locator('#first')).toContainText('Kuikly First');
  await page.evaluate(() => window.surfaces[0].applyMessages([{ version: '0.8', createSurface: { surfaceId: 'bad' } }]));
  await expect.poll(() => page.evaluate(() => window.sdkEvents.filter((event) => event.type === 'error').length)).toBeGreaterThan(0);
  await expect(page.locator('#second')).toContainText('Kuikly Second');
});
