import { test, expect } from '@playwright/test';
import { readFileSync } from 'node:fs';

const catalog = JSON.parse(readFileSync(new URL('../../../../catalogs/kuikly_a2ui_catalog_v1_0.json', import.meta.url), 'utf8'));
const types = ['pie', 'doughnut', 'line', 'area', 'bar', 'scatter', 'radar'];
const surfaceId = 'chart-acceptance';

// Wire fixtures follow the checked-in Kuikly catalog and A2UIChartDemoPager, not renderer IR.
function data(type, revision = 0) {
  if (type === 'pie' || type === 'doughnut') return [
    { label: 'Alpha', value: revision ? 12 : 35 },
    { label: 'Beta', value: revision ? 48 : 25 },
    { label: 'Gamma', value: 20 },
  ];
  if (type === 'radar') return {
    dimensions: ['Speed', 'Quality', 'Reach', 'Value', 'Scale'].map((label) => ({ label, maxValue: 100 })),
    series: [{ name: 'Alpha', values: revision ? [25, 90, 35, 75, 40] : [85, 60, 90, 70, 80] }],
  };
  return [{ name: 'Alpha', points: [20, revision ? 75 : 45, revision ? 15 : 30, 65, 40]
    .map((y, x) => ({ label: `P${x + 1}`, x, y })) }];
}

function component(type, animation = { enabled: false }) {
  expect(catalog.components.Chart.properties.type.enum).toContain(type);
  return {
    id: 'chart', component: 'Chart', type, chartData: { '@path': '/chartData' },
    styles: { height: 300 },
    options: { showLegend: false, showGrid: false, showXAxis: false, showYAxis: false, showPoints: true, animation },
    action: { event: { name: 'chartSelected', context: { chartType: type } } },
  };
}

function messages(type, animation) {
  return [
    { version: '1.0', createSurface: { surfaceId, catalogId: 'kuikly_a2ui_catalog_v1_0.json' } },
    { version: '1.0', updateDataModel: { surfaceId, path: '/chartData', value: data(type) } },
    { version: '1.0', updateComponents: { surfaceId, components: [
      { id: 'root', component: 'Column', align: 'stretch', children: ['chart'] }, component(type, animation),
    ] } },
  ];
}

async function observe(page) {
  page.on('pageerror', (error) => { page.chartPageErrors.push(error.message); });
  page.chartPageErrors = [];
  await page.addInitScript(() => {
    const pending = { timeout: new Set(), interval: new Set(), raf: new Set() };
    for (const [schedule, cancel, kind] of [
      ['setTimeout', 'clearTimeout', 'timeout'], ['setInterval', 'clearInterval', 'interval'],
      ['requestAnimationFrame', 'cancelAnimationFrame', 'raf'],
    ]) {
      const original = window[schedule].bind(window);
      const originalCancel = window[cancel].bind(window);
      window[schedule] = (callback, ...args) => {
        let id;
        const wrapped = typeof callback === 'function' ? (...values) => {
          if (kind !== 'interval') pending[kind].delete(id);
          return callback(...values);
        } : callback;
        id = original(wrapped, ...args);
        pending[kind].add(id);
        return id;
      };
      window[cancel] = (id) => {
        pending[kind].delete(id);
        if (kind !== 'raf') { pending.timeout.delete(id); pending.interval.delete(id); }
        return originalCancel(id);
      };
    }
    window.chartTimers = () => Object.fromEntries(Object.entries(pending).map(([kind, ids]) => [kind, ids.size]));
    window.chartDraws = new WeakMap();
    for (const method of ['arc', 'lineTo', 'rect', 'fillRect', 'stroke', 'fill', 'closePath', 'bezierCurveTo']) {
      const original = CanvasRenderingContext2D.prototype[method];
      CanvasRenderingContext2D.prototype[method] = function (...args) {
        let log = window.chartDraws.get(this.canvas);
        if (!log) { log = { counts: {}, commands: [] }; window.chartDraws.set(this.canvas, log); }
        log.counts[method] = (log.counts[method] ?? 0) + 1;
        if (method === 'arc' || method === 'fillRect' || method === 'rect') {
          const transform = this.getTransform();
          log.commands.push({ method, args, fill: String(this.fillStyle), stroke: String(this.strokeStyle),
            transform: [transform.a, transform.b, transform.c, transform.d, transform.e, transform.f] });
          if (log.commands.length > 1000) log.commands.shift();
        }
        return original.apply(this, args);
      };
    }
  });
}

async function mountChart(page, type, animation) {
  await observe(page);
  await page.goto('/demo/smoke.html');
  await expect(page.locator('#first')).toContainText('Kuikly First');
  await page.evaluate(async (wire) => {
    window.surfaces.forEach((surface) => surface.destroy());
    const { mount } = await import('/dist/index.js');
    window.chartErrors = [];
    window.chartActions = [];
    const host = document.getElementById('first');
    host.style.width = '440px'; host.style.height = '340px';
    window.chartSurface = await mount(host, {
      width: 440, height: 340, autoResize: false,
      onError: (error) => window.chartErrors.push(error.message),
      onAction: (action) => window.chartActions.push(action),
    });
    window.chartWire = wire;
    window.chartSurface.applyMessages(wire);
  }, messages(type, animation));
}

async function pixels(page, selector = '#first canvas') {
  return page.locator(selector).evaluateAll((canvases) => canvases.map((canvas) => {
    const context = canvas.getContext('2d');
    const { data } = context.getImageData(0, 0, canvas.width, canvas.height);
    let colored = 0; let ink = 0; let hash = 2166136261;
    const colors = new Map();
    for (let index = 0; index < data.length; index += 4) {
      const [r, g, b, a] = data.subarray(index, index + 4);
      for (let channel = 0; channel < 4; channel++) hash = Math.imul(hash ^ data[index + channel], 16777619) >>> 0;
      if (a > 20) ink++;
      if (a > 20 && Math.max(r, g, b) - Math.min(r, g, b) > 40) {
        colored++;
        if (a > 200) { const key = `${r},${g},${b}`; colors.set(key, (colors.get(key) ?? 0) + 1); }
      }
    }
    const rect = canvas.getBoundingClientRect();
    return { width: canvas.width, height: canvas.height, cssWidth: rect.width, cssHeight: rect.height, colored, ink, hash,
      colors: [...colors].sort((a, b) => b[1] - a[1]).slice(0, 5),
      counts: window.chartDraws.get(canvas)?.counts ?? {} };
  }));
}

async function rendered(page) {
  await expect(page.locator('#first canvas')).toHaveCount(1);
  await expect.poll(async () => (await pixels(page))[0]?.colored ?? 0).toBeGreaterThan(100);
  const [image] = await pixels(page);
  expect(image.cssWidth).toBeGreaterThan(250);
  expect(image.cssHeight).toBeGreaterThan(150);
  expect(image.width).toBeGreaterThanOrEqual(image.cssWidth);
  expect(image.height).toBeGreaterThanOrEqual(image.cssHeight);
  return image;
}

async function updateData(page, value) {
  await page.evaluate(({ surfaceId, value }) => window.chartSurface.applyMessages([
    { version: '1.0', updateDataModel: { surfaceId, path: '/chartData', value } },
  ]), { surfaceId, value });
}

async function assertHealthy(page) {
  expect(await page.evaluate(() => window.chartErrors)).toEqual([]);
  expect(page.chartPageErrors).toEqual([]);
}

async function barRectangles(page) {
  return page.locator('#first canvas').evaluate((canvas) => {
    const { width, height } = canvas;
    const pixels = canvas.getContext('2d').getImageData(0, 0, width, height).data;
    const mask = new Uint8Array(width * height);
    for (let index = 0; index < mask.length; index++) {
      const offset = index * 4;
      const r = pixels[offset]; const g = pixels[offset + 1]; const b = pixels[offset + 2];
      mask[index] = pixels[offset + 3] > 20 && Math.max(r, g, b) - Math.min(r, g, b) > 40 ? 1 : 0;
    }
    const regions = [];
    const rect = canvas.getBoundingClientRect();
    for (let start = 0; start < mask.length; start++) {
      if (!mask[start]) continue;
      mask[start] = 0;
      const queue = [start];
      let minX = width; let maxX = 0; let minY = height; let maxY = 0;
      for (let cursor = 0; cursor < queue.length; cursor++) {
        const index = queue[cursor]; const x = index % width; const y = Math.floor(index / width);
        minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y);
        const neighbors = [];
        if (x > 0) neighbors.push(index - 1);
        if (x + 1 < width) neighbors.push(index + 1);
        if (y > 0) neighbors.push(index - width);
        if (y + 1 < height) neighbors.push(index + width);
        for (const next of neighbors) if (mask[next]) { mask[next] = 0; queue.push(next); }
      }
      if (queue.length > 100) regions.push({ width: maxX - minX + 1, height: maxY - minY + 1,
        density: queue.length / ((maxX - minX + 1) * (maxY - minY + 1)),
        x: rect.x + (minX + maxX + 1) / 2 / width * rect.width,
        y: rect.y + (minY + maxY + 1) / 2 / height * rect.height });
    }
    return regions;
  });
}

for (const type of types) {
  test(`real Kuikly ${type} paints its shape, updates bound data, clears and recovers`, async ({ page }) => {
    await mountChart(page, type);
    const first = await rendered(page);
    const counts = first.counts;
    if (['pie', 'doughnut', 'scatter'].includes(type)) expect(counts.arc).toBeGreaterThan(0);
    if (['line', 'area', 'radar'].includes(type)) expect(counts.lineTo).toBeGreaterThan(0);
    if (type === 'bar') {
      const rectangles = await barRectangles(page);
      expect(rectangles).toHaveLength(5);
      for (const rectangle of rectangles) {
        expect(rectangle.width).toBeGreaterThan(10);
        expect(rectangle.height).toBeGreaterThan(40);
        expect(rectangle.density).toBeGreaterThan(0.95);
      }
    }
    if (['pie', 'doughnut', 'area', 'bar', 'radar'].includes(type)) expect((counts.fill ?? 0) + (counts.fillRect ?? 0)).toBeGreaterThan(0);
    if (type === 'pie' || type === 'doughnut') {
      const center = await page.locator('#first canvas').evaluate((canvas) => {
        const x = Math.floor(canvas.width / 2); const y = Math.floor(canvas.height / 2);
        const image = canvas.getContext('2d').getImageData(x - 2, y - 2, 5, 5).data;
        return Array.from(image).filter((_, index) => index % 4 === 3 && image[index] > 20).length;
      });
      expect(center, `${type} center must distinguish a disk from a ring`).toBe(type === 'pie' ? 25 : 0);
    }
    await updateData(page, data(type, 1));
    await expect.poll(async () => (await pixels(page))[0]?.hash).not.toBe(first.hash);
    await updateData(page, type === 'radar' ? { ...data(type), series: [] } : null);
    await expect.poll(async () => (await pixels(page)).reduce((sum, image) => sum + image.colored, 0)).toBe(0);
    await updateData(page, data(type));
    await rendered(page);
    await assertHealthy(page);
  });
}

async function hitPosition(page, type) {
  return page.locator('#first canvas').evaluate((canvas, type) => {
    const context = canvas.getContext('2d');
    const rect = canvas.getBoundingClientRect();
    const commands = window.chartDraws.get(canvas)?.commands ?? [];
    const candidates = [];
    for (const command of commands) {
      const [x, y, size, fourth, end] = command.args;
      let point;
      if (command.method === 'arc') {
        if (type === 'pie' || type === 'doughnut') {
          if (size < 30) continue;
          const angle = (fourth + end) / 2;
          const radius = size * (type === 'doughnut' ? 0.85 : 0.6);
          point = [x + Math.cos(angle) * radius, y + Math.sin(angle) * radius];
        } else if (size > 0 && size < 20) point = [x, y];
      } else if (type === 'bar' && size > 0 && fourth > 0) point = [x + size / 2, y + fourth / 2];
      if (!point) continue;
      const [a, b, c, d, e, f] = command.transform;
      const px = a * point[0] + c * point[1] + e; const py = b * point[0] + d * point[1] + f;
      if (px < 3 || py < 3 || px >= canvas.width - 3 || py >= canvas.height - 3) continue;
      const [r, g, blue, alpha] = context.getImageData(Math.floor(px), Math.floor(py), 1, 1).data;
      if (alpha > 20 && Math.max(r, g, blue) - Math.min(r, g, blue) > 40) {
        candidates.push({ x: rect.x + px / canvas.width * rect.width, y: rect.y + py / canvas.height * rect.height });
      }
    }
    return candidates.at(-1) ?? null;
  }, type);
}

for (const type of types) {
  test(`real ${type} data hit emits exactly one SDK Action and blank space emits none`, async ({ page }) => {
    await mountChart(page, type);
    await rendered(page);
    const canvas = page.locator('#first canvas');
    await canvas.click({ position: { x: 2, y: 2 } });
    await page.waitForTimeout(100);
    expect(await page.evaluate(() => window.chartActions)).toEqual([]);
    const hit = type === 'bar' ? (await barRectangles(page)).at(-1) : await hitPosition(page, type);
    expect(hit, 'a painted native data mark must supply a real mouse hit target').toBeTruthy();
    await page.mouse.click(hit.x, hit.y);
    await expect.poll(() => page.evaluate(() => window.chartActions.length)).toBe(1);
    await page.waitForTimeout(100);
    const [action] = await page.evaluate(() => window.chartActions);
    expect(await page.evaluate(() => window.chartActions.length)).toBe(1);
    expect(action.surfaceId).toBe(surfaceId);
    expect(Number.isInteger(action.tag)).toBe(true);
    expect(action.action).toMatchObject({ version: '1.0', action: {
      surfaceId, name: 'chartSelected', sourceComponentId: 'chart', context: { chartType: type },
    } });
    expect(Number.isNaN(Date.parse(action.action.action.timestamp))).toBe(false);
    await canvas.click({ position: { x: 2, y: 2 } });
    await page.waitForTimeout(100);
    expect(await page.evaluate(() => window.chartActions.length)).toBe(1);
    await assertHealthy(page);
  });
}

test('type changes replace the inner real chart without duplicate canvases or stale pixels', async ({ page }) => {
  await mountChart(page, 'pie');
  let previous = await rendered(page);
  for (const type of ['line', 'bar', 'radar', 'doughnut']) {
    await page.evaluate(({ surfaceId, type, value, chart }) => window.chartSurface.applyMessages([
      { version: '1.0', updateDataModel: { surfaceId, path: '/chartData', value } },
      { version: '1.0', updateComponents: { surfaceId, components: [chart] } },
    ]), { surfaceId, type, value: data(type), chart: component(type) });
    const image = await rendered(page);
    expect(image.hash).not.toBe(previous.hash);
    previous = image;
  }
  await assertHealthy(page);
});

test('theme recolors real pixels, resize redraws, reset and destroy remove instances', async ({ page }) => {
  await mountChart(page, 'bar');
  const original = await rendered(page);
  await page.evaluate(() => window.chartSurface.setTheme({ colors: { chart_series_1: { light: '#E31A7A', dark: '#12C6A1' } } }));
  await expect.poll(async () => (await pixels(page))[0]?.colors[0]?.[0]).toBe('227,26,122');
  await page.evaluate(() => window.chartSurface.setColorMode('dark'));
  await expect.poll(async () => (await pixels(page))[0]?.colors[0]?.[0]).toBe('18,198,161');
  await page.evaluate(() => { window.chartSurface.setColorMode('light'); window.chartSurface.clearTheme(); });
  await expect.poll(async () => (await pixels(page))[0]?.hash).toBe(original.hash);
  await page.evaluate(() => window.chartSurface.resize(320, 340));
  await expect.poll(async () => (await pixels(page))[0]?.cssWidth ?? 0).toBeLessThan(original.cssWidth);
  await rendered(page);
  await page.evaluate(() => { window.retiredChart = document.querySelector('#first canvas'); window.chartSurface.reset(); });
  await expect(page.locator('#first canvas')).toHaveCount(0);
  expect(await page.evaluate(() => window.retiredChart.isConnected)).toBe(false);
  await page.evaluate(() => window.chartSurface.applyMessages(window.chartWire));
  await rendered(page);
  await page.evaluate(async () => {
    const { mount } = await import('/dist/index.js');
    window.chartSecond = await mount(document.getElementById('second'), { width: 400, height: 340, autoResize: false,
      onError: (error) => window.chartErrors.push(error.message) });
    window.chartSecond.applyMessages(window.chartWire);
    window.retiredChart = document.querySelector('#first canvas');
    window.chartSurface.destroy();
  });
  await expect(page.locator('#first canvas')).toHaveCount(0);
  await expect(page.locator('#second canvas')).toHaveCount(1);
  await expect.poll(async () => (await pixels(page, '#second canvas'))[0]?.colored ?? 0).toBeGreaterThan(100);
  expect(await page.evaluate(() => window.retiredChart.isConnected)).toBe(false);
  await page.evaluate(() => window.chartSecond.destroy());
  await expect(page.locator('.kuikly-a2ui-root')).toHaveCount(0);
  await assertHealthy(page);
});

test('real animation changes pixels and active timers are cancelled on clear, reset and destroy', async ({ page }) => {
  await mountChart(page, 'bar', { enabled: true, durationMs: 1600, easing: 'linear', animateDataChange: true });
  const first = await rendered(page);
  const active = await page.evaluate(() => window.chartTimers());
  expect(active.timeout + active.interval + active.raf).toBeGreaterThan(0);
  await page.waitForTimeout(180);
  expect((await pixels(page))[0].hash).not.toBe(first.hash);
  await updateData(page, null);
  await expect(page.locator('#first canvas')).toHaveCount(0);
  await expect.poll(() => page.evaluate(() => window.chartTimers())).toEqual({ timeout: 0, interval: 0, raf: 0 });
  await updateData(page, data('bar', 1));
  await rendered(page);
  await page.evaluate(() => window.chartSurface.reset());
  await expect(page.locator('#first canvas')).toHaveCount(0);
  await expect.poll(() => page.evaluate(() => window.chartTimers())).toEqual({ timeout: 0, interval: 0, raf: 0 });
  await page.evaluate(() => window.chartSurface.applyMessages(window.chartWire));
  await rendered(page);
  await page.evaluate(() => window.chartSurface.destroy());
  await expect(page.locator('.kuikly-a2ui-root')).toHaveCount(0);
  await expect.poll(() => page.evaluate(() => window.chartTimers())).toEqual({ timeout: 0, interval: 0, raf: 0 });
  await assertHealthy(page);
});

test('all seven default animations defer empty data, paint real frames and finish without timers', async ({ page }) => {
  test.setTimeout(30000);
  await mountChart(page, 'pie');
  for (const type of types) {
    const wire = messages(type);
    wire[1].updateDataModel.value = type === 'radar' ? { ...data(type), series: [] } : null;
    delete wire[2].updateComponents.components[1].options.animation;
    await page.evaluate((wire) => { window.chartSurface.reset(); window.chartSurface.applyMessages(wire); }, wire);
    await expect(page.locator('#first canvas')).toHaveCount(0);
    await expect.poll(() => page.evaluate(() => window.chartTimers())).toEqual({ timeout: 0, interval: 0, raf: 0 });
    await updateData(page, data(type));
    const first = await rendered(page);
    const active = await page.evaluate(() => window.chartTimers());
    expect(active.timeout + active.interval + active.raf, `${type} default entrance must run`).toBeGreaterThan(0);
    await expect.poll(async () => (await pixels(page))[0]?.hash).not.toBe(first.hash);
    await expect.poll(() => page.evaluate(() => window.chartTimers())).toEqual({ timeout: 0, interval: 0, raf: 0 });
    const final = await rendered(page);
    await page.waitForTimeout(80);
    expect((await pixels(page))[0].hash).toBe(final.hash);
  }
  expect(await page.evaluate(() => window.chartActions)).toEqual([]);
  await assertHealthy(page);
});

test('data changes replay real animation while theme, resize and animateDataChange=false do not', async ({ page }) => {
  await mountChart(page, 'bar', { enabled: true, durationMs: 600, easing: 'linear', animateDataChange: true });
  await rendered(page);
  await expect.poll(() => page.evaluate(() => window.chartTimers())).toEqual({ timeout: 0, interval: 0, raf: 0 });
  await updateData(page, data('bar', 1));
  const replay = await rendered(page);
  const active = await page.evaluate(() => window.chartTimers());
  expect(active.timeout + active.interval + active.raf).toBeGreaterThan(0);
  await expect.poll(async () => (await pixels(page))[0]?.hash).not.toBe(replay.hash);
  await expect.poll(() => page.evaluate(() => window.chartTimers())).toEqual({ timeout: 0, interval: 0, raf: 0 });
  await page.evaluate(() => window.chartSurface.setTheme({ colors: { chart_series_1: { light: '#E31A7A', dark: '#12C6A1' } } }));
  await expect.poll(async () => (await pixels(page))[0]?.colors[0]?.[0]).toBe('227,26,122');
  expect(await page.evaluate(() => window.chartTimers())).toEqual({ timeout: 0, interval: 0, raf: 0 });
  await page.evaluate(() => window.chartSurface.resize(320, 340));
  await rendered(page);
  expect(await page.evaluate(() => window.chartTimers())).toEqual({ timeout: 0, interval: 0, raf: 0 });
  await page.evaluate(({ surfaceId, chart }) => window.chartSurface.applyMessages([
    { version: '1.0', updateComponents: { surfaceId, components: [chart] } },
  ]), { surfaceId, chart: component('bar', { enabled: true, durationMs: 600, animateDataChange: false }) });
  await rendered(page);
  await expect.poll(() => page.evaluate(() => window.chartTimers())).toEqual({ timeout: 0, interval: 0, raf: 0 });
  const previous = await pixels(page);
  await updateData(page, data('bar'));
  await expect.poll(async () => (await pixels(page))[0]?.hash).not.toBe(previous[0].hash);
  const final = await rendered(page);
  expect(await page.evaluate(() => window.chartTimers())).toEqual({ timeout: 0, interval: 0, raf: 0 });
  await page.waitForTimeout(100);
  expect((await pixels(page))[0].hash).toBe(final.hash);
  await page.evaluate(({ surfaceId, chart }) => window.chartSurface.applyMessages([
    { version: '1.0', updateComponents: { surfaceId, components: [chart] } },
  ]), { surfaceId, chart: component('bar', { enabled: false }) });
  await rendered(page);
  expect(await page.evaluate(() => window.chartTimers())).toEqual({ timeout: 0, interval: 0, raf: 0 });
  await assertHealthy(page);
});
