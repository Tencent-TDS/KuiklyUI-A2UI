import { test, expect } from '@playwright/test';

async function coverGeometry(page) {
  let geometry;
  await expect.poll(async () => {
    geometry = await page.locator('#card-host img').first().evaluate((image) => {
      const cover = image.parentElement;
      const hero = cover?.parentElement;
      if (!hero?.isConnected) return null;
      const tabs = [...hero.children].find((child) => child !== cover);
      const track = tabs?.firstElementChild;
      if (!track) return null;
      const parent = hero.getBoundingClientRect();
      const bounds = (element) => {
        const rect = element.getBoundingClientRect();
        return { left: rect.left - parent.left, right: rect.right - parent.left, top: rect.top - parent.top, width: rect.width, height: rect.height };
      };
      return { heroWidth: parent.width, cover: bounds(cover), track: bounds(track), naturalWidth: image.naturalWidth };
    });
    return geometry !== null;
  }).toBe(true);
  return geometry;
}

function expectCoverToFillHero(geometry) {
  expect(geometry.cover.height).toBeCloseTo(278, 1);
  expect(geometry.cover.left).toBeGreaterThan(0);
  expect(geometry.cover.right).toBeLessThan(geometry.heroWidth);
  expect(geometry.cover.left).toBeCloseTo(geometry.heroWidth - geometry.cover.right, 1);
  expect(geometry.cover.width).toBeCloseTo(geometry.heroWidth - 2 * geometry.cover.left, 1);
  expect(geometry.cover.top).toBeCloseTo(geometry.cover.left, 1);
  expect(geometry.track.left).toBeGreaterThanOrEqual(geometry.cover.left);
  expect(geometry.track.right).toBeLessThanOrEqual(geometry.cover.right);
  expect(geometry.track.left - geometry.cover.left).toBeCloseTo(geometry.cover.right - geometry.track.right, 1);
}

for (const [width, height] of [[1200, 822], [300, 600]]) {
  test(`travel cover keeps its fixed slot across delayed ${width}x${height} image loading, reload and resize`, async ({ page }) => {
    let release;
    let gate;
    await page.route('https://images.pexels.com/**', async (route) => {
      await gate;
      await route.fulfill({
        contentType: 'image/svg+xml',
        body: `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}"><rect width="100%" height="100%" fill="#6b89a8"/></svg>`,
      });
    });
    for (let refresh = 0; refresh < 2; refresh += 1) {
      gate = new Promise((resolve) => { release = resolve; });
      if (refresh === 0) await page.goto('/?card=travel-plan');
      else await page.reload();
      await expect(page.locator('#card-host')).toContainText('重庆三日游玩规划');
      await expect.poll(async () => (await coverGeometry(page)).cover.width).toBeGreaterThan(0);
      const before = await coverGeometry(page);
      expect(before.naturalWidth).toBe(0);
      expectCoverToFillHero(before);
      release();
      await expect.poll(async () => (await coverGeometry(page)).naturalWidth).toBe(width);
      await page.waitForTimeout(300);
      const after = await coverGeometry(page);
      expectCoverToFillHero(after);
      expect(after.cover).toEqual(before.cover);
      expect(after.track).toEqual(before.track);
      await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
    }
    for (const size of ['360', '600', '440']) {
      await page.locator('#width').selectOption(size);
      await expect.poll(async () => (await coverGeometry(page)).heroWidth).toBe(Number(size) - 24);
      expectCoverToFillHero(await coverGeometry(page));
    }
    await page.locator('#theme').selectOption('dark');
    expectCoverToFillHero(await coverGeometry(page));
    await page.locator('#restore').click();
    await expect(page.locator('#card-host')).toContainText('重庆三日游玩规划');
    await expect.poll(async () => (await coverGeometry(page)).naturalWidth).toBe(width);
    expectCoverToFillHero(await coverGeometry(page));
  });
}
