import { test, expect } from '@playwright/test';

test('incremental JSON stream, theme, resize and runtime URL isolation', async ({ page }) => {
  await page.goto('/demo/smoke.html');
  await expect(page.locator('#first')).toContainText('Kuikly First');
  await page.evaluate(() => {
    const surface = window.surfaces[0];
    surface.reset();
    const stream = JSON.stringify(window.makeMessages('chunked', 'Kuikly Chunked'));
    for (let index = 0; index < stream.length; index += 7) surface.writeStream(stream.slice(index, index + 7));
    surface.finishStream();
    surface.setColorMode('dark');
    surface.setTheme({ shape: { button_corner_radius: 16 } });
  });
  await expect(page.locator('#first')).toContainText('Kuikly Chunked');
  await expect(page.locator('#second')).toContainText('Kuikly Second');
  await page.evaluate(() => { document.getElementById('first').style.width = '360px'; });
  await expect(page.locator('#first .kuikly-a2ui-root')).toHaveCSS('width', '360px');
  const rejected = await page.evaluate(async () => {
    const { mount } = await import('/dist/index.js');
    window.surfaces[0].destroy();
    try { await mount(document.getElementById('first'), { runtimeUrl: '/another-version.js' }); return ''; } catch (error) { return error.message; }
  });
  expect(rejected).toContain('different SDK or URL');
  expect(await page.evaluate(() => window.sdkEvents.filter((event) => event.type === 'error'))).toEqual([]);
});

test('failed runtime download can retry without retaining the container', async ({ page }) => {
  await page.goto('/dist/manifest.json');
  await page.setContent('<div id="host" style="width:400px;height:260px"></div>');
  const result = await page.evaluate(async () => {
    const { mount } = await import('/dist/index.js');
    const host = document.getElementById('host');
    let failure;
    try { await mount(host, { runtimeUrl: '/missing-runtime.js' }); } catch (error) { failure = error.message; }
    const surface = await mount(host);
    surface.destroy();
    return failure;
  });
  expect(result).toContain('Failed to load');
  await expect(page.locator('.kuikly-a2ui-root')).toHaveCount(0);
});
