import { test, expect } from '@playwright/test';
import { readFileSync } from 'node:fs';

const types = ['pie', 'doughnut', 'line', 'area', 'bar', 'scatter', 'radar'];
const { colors } = JSON.parse(readFileSync(new URL('../../../../theme/tokens.json', import.meta.url), 'utf8'));

test('default pie theme uses high-contrast percentages and readable legend in both modes', async ({ page }) => {
  await page.addInitScript(() => {
    window.piePaint = new WeakMap();
    const prototype = CanvasRenderingContext2D.prototype;
    for (const method of ['fill', 'fillText']) {
      const original = prototype[method];
      prototype[method] = function (...args) {
        const paint = window.piePaint.get(this.canvas) ?? { fills: new Set(), labels: new Map() };
        window.piePaint.set(this.canvas, paint);
        if (method === 'fill') paint.fills.add(this.fillStyle);
        if (method === 'fillText') paint.labels.set(args[0], this.fillStyle);
        return original.apply(this, args);
      };
    }
  });
  await page.goto('/?card=chart-pie');
  const host = page.locator('#card-host');
  const canvas = host.locator('canvas');
  const legend = host.getByText('线上', { exact: true });
  const expectedInk = colors.chart_label.light.match(/[\da-f]{2}/gi).map((part) => parseInt(part, 16)).join(', ');
  for (const mode of ['light', 'dark']) {
    await page.locator('#theme').selectOption(mode);
    await expect.poll(() => canvas.evaluate((element) => ['45%', '35%', '20%']
      .map((label) => window.piePaint.get(element)?.labels.get(label))))
      .toEqual(Array(3).fill(colors.chart_label[mode].toLowerCase()));
    await expect.poll(() => canvas.evaluate((element) => Array.from(window.piePaint.get(element)?.fills ?? [])))
      .toEqual(expect.arrayContaining([1, 2, 3].map((index) => colors[`chart_series_${index}`][mode].toLowerCase())));
    await expect(legend).toHaveCSS('color', `rgb(${expectedInk})`);
  }
  await legend.click();
  await expect(legend).toHaveCSS('color', `rgb(${expectedInk})`);
});

async function observeChart(page) {
  await page.addInitScript(() => {
    window.demoDraws = new WeakMap();
    const original = CanvasRenderingContext2D.prototype.arc;
    CanvasRenderingContext2D.prototype.arc = function (...args) {
      const commands = window.demoDraws.get(this.canvas) ?? [];
      const transform = this.getTransform();
      commands.push({ args, transform: [transform.a, transform.b, transform.c, transform.d, transform.e, transform.f] });
      if (commands.length > 1000) commands.shift();
      window.demoDraws.set(this.canvas, commands);
      return original.apply(this, args);
    };
  });
}

async function fingerprint(canvas) {
  return canvas.evaluate((element) => {
    let hash = 0;
    for (const value of element.getContext('2d').getImageData(0, 0, element.width, element.height).data) {
      hash = (Math.imul(hash, 31) + value) | 0;
    }
    return hash;
  });
}

async function clickData(page, canvas, type) {
  await canvas.scrollIntoViewIfNeeded();
  const hit = await canvas.evaluate((element, type) => {
    const rect = element.getBoundingClientRect();
    const context = element.getContext('2d');
    const candidates = [];
    const colored = (x, y) => {
      const [r, g, b, alpha] = context.getImageData(Math.floor(x), Math.floor(y), 1, 1).data;
      return alpha > 20 && Math.max(r, g, b) - Math.min(r, g, b) > 40;
    };
    const add = (x, y) => candidates.push({ x: rect.x + x / element.width * rect.width, y: rect.y + y / element.height * rect.height });
    if (type === 'bar') {
      for (let y = 30; y < element.height - 20; y += 5) {
        for (let x = 30; x < element.width - 20; x += 5) {
          if ([[0, 0], [-5, 0], [5, 0], [0, -5], [0, 5]].every(([dx, dy]) => colored(x + dx, y + dy))) add(x, y);
        }
      }
    } else {
      for (const { args, transform } of window.demoDraws.get(element) ?? []) {
        const [x, y, radius, start, end] = args;
        let point;
        if (type === 'pie' || type === 'doughnut') {
          if (radius < 30) continue;
          const angle = (start + end) / 2;
          const distance = radius * (type === 'pie' ? 0.6 : 0.85);
          point = [x + Math.cos(angle) * distance, y + Math.sin(angle) * distance];
        } else if (radius > 0 && radius < 20) point = [x, y];
        if (!point) continue;
        const [a, b, c, d, e, f] = transform;
        const px = a * point[0] + c * point[1] + e;
        const py = b * point[0] + d * point[1] + f;
        if (px >= 3 && py >= 3 && px < element.width - 3 && py < element.height - 3 && colored(px, py)) add(px, py);
      }
    }
    return candidates.at(-1);
  }, type);
  expect(hit, `${type} must have a painted data hit target`).toBeTruthy();
  await page.mouse.click(hit.x, hit.y);
}

async function actions(page) {
  const text = await page.locator('#events').textContent();
  return text === '暂无事件' ? [] : JSON.parse(text).filter((event) => event.type === 'action');
}

for (const type of types) {
  test(`gallery ${type} keeps local interaction without action and toggles its legend`, async ({ page }) => {
    const errors = [];
    page.on('pageerror', (error) => errors.push(error.message));
    await observeChart(page);
    await page.goto(`/?card=chart-${type}`);
    const canvas = page.locator('#card-host canvas');
    const control = page.locator('#chart-action');
    await expect(canvas).toBeVisible();
    await expect(control).toBeChecked();
    await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
    await page.locator('#clear-events').click();
    await clickData(page, canvas, type);
    await expect.poll(async () => (await actions(page)).length).toBe(1);
    expect((await actions(page))[0].value.action.action).toMatchObject({ name: 'chartSelected', sourceComponentId: 'chart', context: { chartType: type } });
    await canvas.click({ position: { x: 2, y: 2 } });
    await page.waitForTimeout(300);
    expect(await actions(page)).toHaveLength(1);

    await control.uncheck();
    await page.locator('#clear-events').click();
    await expect(canvas).toHaveCSS('pointer-events', 'auto');
    const before = await fingerprint(canvas);
    await clickData(page, canvas, type);
    await expect.poll(() => fingerprint(canvas)).not.toBe(before);
    expect(await actions(page)).toEqual([]);
    const host = page.locator('#card-host');
    if (type === 'line') {
      await expect(host.getByText(/^5月\s*本月:\s*40\s*上月:\s*60$/)).toBeVisible();
    } else if (!['pie', 'doughnut'].includes(type)) {
      await expect(host).toContainText(type === 'radar' ? '规模:' : '5月:');
    }

    const legend = page.locator('#card-host').getByText(['pie', 'doughnut'].includes(type) ? '线上' : '本月', { exact: true });
    const selected = await fingerprint(canvas);
    await legend.click();
    await expect.poll(() => fingerprint(canvas)).not.toBe(selected);
    const hidden = await fingerprint(canvas);
    await legend.click();
    await expect.poll(() => fingerprint(canvas)).not.toBe(hidden);
    expect(await actions(page)).toEqual([]);
    await page.locator('#card-host').getByText('验证普通按钮事件', { exact: true }).click();
    await expect.poll(async () => (await actions(page)).length).toBe(1);
    expect((await actions(page))[0].value.action.action.name).toBe('chartControl');

    await page.locator('#restore').click();
    await expect(control).toBeChecked();
    await page.locator('#clear-events').click();
    await clickData(page, canvas, type);
    await expect.poll(async () => (await actions(page)).length).toBe(1);
    expect(errors).toEqual([]);
  });
}
