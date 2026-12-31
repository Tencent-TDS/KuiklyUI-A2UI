import { test, expect } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { createHash } from 'node:crypto';

const repository = new URL('../../../../', import.meta.url);
const index = JSON.parse(readFileSync(new URL('../ka2ui-harness/fixtures/a2ui/manifest.json', repository), 'utf8'));
function fixture(group) {
  const entry = index.fixtures.find((item) => item.category === 'component' && item.path.startsWith(`a2ui_components/${group}/1_`));
  if (!entry) throw new Error(`Missing canonical fixture: ${group}`);
  const source = entry.sources[0];
  const bytes = readFileSync(new URL(`${source.root}/${source.path}`, repository));
  expect(createHash('sha256').update(bytes).digest('hex')).toBe(entry.sha256);
  return JSON.parse(bytes).messages;
}

function wave() {
  const rate = 8000;
  const samples = rate * 2;
  const data = Buffer.alloc(44 + samples * 2);
  data.write('RIFF', 0); data.writeUInt32LE(data.length - 8, 4); data.write('WAVEfmt ', 8);
  data.writeUInt32LE(16, 16); data.writeUInt16LE(1, 20); data.writeUInt16LE(1, 22);
  data.writeUInt32LE(rate, 24); data.writeUInt32LE(rate * 2, 28); data.writeUInt16LE(2, 32); data.writeUInt16LE(16, 34);
  data.write('data', 36); data.writeUInt32LE(samples * 2, 40);
  return data;
}

async function mountFixture(page, messages, component, source) {
  await page.goto('/demo/smoke.html');
  await page.evaluate(async ({ messages, component, source }) => {
    window.surfaces.forEach((surface) => surface.destroy());
    const { mount } = await import('/dist/index.js');
    window.mediaErrors = [];
    window.pickerRequests = [];
    window.mediaSurface = await mount(document.getElementById('first'), {
      width: 400, height: 400,
      onError: (error) => window.mediaErrors.push(error.message),
      onHostRequest: (method, payload) => { if (method === 'showDateTimePicker') window.pickerRequests.push(JSON.parse(payload)); return null; },
    });
    window.mediaMessages = structuredClone(messages);
    for (const message of window.mediaMessages) {
      const components = message.updateComponents?.components ?? message.createSurface?.components ?? [];
      for (const item of components) if (item.component === component && source !== undefined) item.url = source;
    }
    window.mediaSurface.applyMessages(window.mediaMessages);
  }, { messages, component, source });
}

test('real audio plays, updates its source and releases resources on reset and destroy', async ({ page }) => {
  await page.route('**/test-audio*.wav', (route) => route.fulfill({ contentType: 'audio/wav', body: wave() }));
  await mountFixture(page, fixture('audioplayer'), 'AudioPlayer', '/test-audio.wav');
  const audio = page.locator('#first audio');
  await expect(audio).toBeVisible();
  await expect.poll(() => audio.evaluate((element) => element.readyState)).toBeGreaterThanOrEqual(2);
  expect(await audio.evaluate((element) => element.controls)).toBe(true);
  await audio.evaluate(async (element) => { await element.play(); });
  await expect.poll(() => audio.evaluate((element) => element.currentTime)).toBeGreaterThan(0);
  await audio.evaluate((element) => { element.pause(); window.retiredAudio = element; });
  await page.evaluate(() => {
    const update = structuredClone(window.mediaMessages.find((message) => message.updateComponents));
    for (const item of update.updateComponents.components) if (item.component === 'AudioPlayer') item.url = '/test-audio-next.wav';
    window.mediaSurface.applyMessages([update]);
  });
  await expect(audio).toHaveAttribute('src', '/test-audio-next.wav');
  expect(await audio.evaluate((element) => element.paused)).toBe(true);
  await page.evaluate(() => window.mediaSurface.reset());
  await expect(audio).toHaveCount(0);
  expect(await page.evaluate(() => window.retiredAudio.paused && !window.retiredAudio.hasAttribute('src'))).toBe(true);
  await page.evaluate(() => window.mediaSurface.applyMessages(window.mediaMessages));
  await expect(audio).toBeVisible();
  await page.evaluate(() => { window.retiredAudio = document.querySelector('#first audio'); window.mediaSurface.destroy(); });
  expect(await page.evaluate(() => window.retiredAudio.paused && !window.retiredAudio.hasAttribute('src'))).toBe(true);
  expect(await page.evaluate(() => window.mediaErrors)).toEqual([]);
});

test('AudioPlayer dimensions size the actual player independently of its description', async ({ page }) => {
  await page.route('**/test-audio-size.wav', (route) => route.fulfill({ contentType: 'audio/wav', body: wave() }));
  const heights = { height: 72, minHeight: 88, maxHeight: 48 };
  const controls = Object.entries(heights).map(([id, height]) => ({
    id, component: 'AudioPlayer', description: `Clip ${id}`, styles: { width: 240, [id]: height },
  }));
  await mountFixture(page, [
    { version: '1.0', createSurface: { surfaceId: 'audio-size', catalogId: 'kuikly_a2ui_catalog_v1_0.json' } },
    { version: '1.0', updateComponents: { surfaceId: 'audio-size', components: [
      { id: 'root', component: 'Column', children: Object.keys(heights) }, ...controls,
    ] } },
  ], 'AudioPlayer', '/test-audio-size.wav');

  for (const [id, height] of Object.entries(heights)) {
    const caption = page.locator('#first').getByText(`Clip ${id}`, { exact: true });
    const wrapper = caption.locator('..');
    const player = wrapper.locator('audio');
    await expect(player).toHaveCSS('width', '240px');
    await expect(player).toHaveCSS('height', `${height}px`);
    const box = await player.boundingBox();
    const label = await caption.boundingBox();
    const outer = await wrapper.boundingBox();
    expect(box.y).toBeGreaterThanOrEqual(label.y + label.height - 1);
    expect(box.y + box.height).toBeLessThanOrEqual(outer.y + outer.height + 1);
    expect(outer.height).toBeGreaterThan(height);
  }
  expect(await page.evaluate(() => window.mediaErrors)).toEqual([]);
});

test('real video decodes controlled frames with controls and a poster, then stops on destroy', async ({ page }) => {
  await page.route('**/test-poster.svg', (route) => route.fulfill({ contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg" width="32" height="24"><rect width="32" height="24" fill="#4f46e5"/></svg>' }));
  await mountFixture(page, fixture('video'), 'Video', '');
  const recorded = await page.evaluate(async () => {
    const canvas = document.createElement('canvas'); canvas.width = 32; canvas.height = 24;
    const context = canvas.getContext('2d');
    const stream = canvas.captureStream(20);
    const chunks = [];
    const recorder = new MediaRecorder(stream, { mimeType: 'video/webm;codecs=vp8' });
    recorder.ondataavailable = (event) => chunks.push(event.data);
    const done = new Promise((resolve) => { recorder.onstop = resolve; });
    recorder.start();
    const timer = setInterval(() => { context.fillStyle = '#4f46e5'; context.fillRect(0, 0, 32, 24); }, 25);
    await new Promise((resolve) => setTimeout(resolve, 400));
    recorder.stop(); await done; clearInterval(timer); stream.getTracks().forEach((track) => track.stop());
    const url = URL.createObjectURL(new Blob(chunks, { type: 'video/webm' }));
    window.controlledVideoUrl = url;
    window.mediaErrors = [];
    const update = structuredClone(window.mediaMessages.find((message) => message.updateComponents));
    for (const item of update.updateComponents.components) if (item.component === 'Video') { item.url = url; item.posterUrl = '/test-poster.svg'; }
    window.mediaSurface.applyMessages([update]);
    return url;
  });
  const video = page.locator('#first video');
  await expect(video).toHaveAttribute('src', recorded);
  await expect(video).toHaveAttribute('poster', '/test-poster.svg');
  await expect.poll(() => video.evaluate((element) => element.videoWidth)).toBe(32);
  expect(await video.evaluate((element) => element.controls)).toBe(true);
  await video.evaluate(async (element) => { element.muted = true; await element.play(); });
  await expect.poll(() => video.evaluate((element) => element.currentTime)).toBeGreaterThan(0);
  await page.evaluate(() => { window.retiredVideo = document.querySelector('#first video'); window.mediaSurface.destroy(); URL.revokeObjectURL(window.controlledVideoUrl); });
  expect(await page.evaluate(() => window.retiredVideo.paused && !window.retiredVideo.hasAttribute('src') && !window.retiredVideo.hasAttribute('poster'))).toBe(true);
  expect(await page.evaluate(() => window.mediaErrors)).toEqual([]);
});

test('media load failures are visible and reported instead of simulating playback success', async ({ page }) => {
  await page.route('**/test-missing.wav', (route) => route.fulfill({ status: 404, body: '' }));
  await mountFixture(page, fixture('audioplayer'), 'AudioPlayer', '/test-missing.wav');
  await expect.poll(() => page.evaluate(() => window.mediaErrors.length)).toBeGreaterThan(0);
  await expect(page.locator('#first [data-a2ui-media-error]')).toHaveAttribute('data-a2ui-media-error', /Media could not be loaded/);
  expect(await page.locator('#first audio').evaluate((element) => element.paused)).toBe(true);
});

test('picker tokens isolate reset, cancellation and consecutive requests using the same tag', async ({ page }) => {
  const messages = fixture('datetimeinput');
  await mountFixture(page, messages, 'DateTimeInput');
  const picker = page.locator('#first').getByText('▦', { exact: true });
  await picker.click();
  await expect.poll(() => page.evaluate(() => window.pickerRequests.length)).toBe(1);
  const first = await page.evaluate(() => window.pickerRequests[0]);
  expect(typeof first.token).toBe('string');
  expect(await page.evaluate((request) => window.mediaSurface.pickerResult(request.tag, '1991-01-15', request.token), first)).toBe(true);
  await picker.click();
  await expect.poll(() => page.evaluate(() => window.pickerRequests.length)).toBe(2);
  const next = await page.evaluate(() => window.pickerRequests[1]);
  expect(next.tag).toBe(first.tag); expect(next.token).not.toBe(first.token);
  expect(await page.evaluate((request) => window.mediaSurface.pickerResult(request.tag, '1992-01-15'), first)).toBe(false);
  expect(await page.evaluate((request) => window.mediaSurface.pickerResult(request.tag, '1992-01-15', request.token), first)).toBe(false);
  expect(await page.evaluate((request) => window.mediaSurface.cancelPicker(request.tag, request.token), next)).toBe(true);
  expect(await page.evaluate((request) => window.mediaSurface.pickerResult(request.tag, '1992-01-15', request.token), next)).toBe(false);
  await picker.click();
  const retired = await page.evaluate(() => window.pickerRequests.at(-1));
  await page.evaluate(() => { window.mediaSurface.reset(); window.mediaSurface.applyMessages(window.mediaMessages); });
  expect(await page.evaluate((request) => window.mediaSurface.pickerResult(request.tag, '1992-01-15', request.token), retired)).toBe(false);
  await picker.click();
  const destroyed = await page.evaluate(() => window.pickerRequests.at(-1));
  await page.evaluate(() => window.mediaSurface.destroy());
  expect(await page.evaluate((request) => window.mediaSurface.pickerResult(request.tag, '1992-01-15', request.token), destroyed)).toBe(false);
  expect(await page.evaluate(() => window.mediaErrors)).toEqual([]);
});

test('optional check messages render real validation failures and recover without SDK errors', async ({ page }) => {
  const messages = fixture('textfield');
  const field = messages.flatMap((message) => message.updateComponents?.components ?? message.createSurface?.components ?? [])
    .find((component) => component.component === 'TextField');
  expect(field).toBeDefined();
  field['@checks'] = [{ condition: { '@path': '/validationState' } }];
  const surfaceId = messages[0].createSurface.surfaceId;
  messages.splice(1, 0, { version: '1.0', updateDataModel: { surfaceId, path: '/validationState', value: true } });
  await mountFixture(page, messages, 'TextField');
  await expect(page.locator('#first input')).toBeVisible();
  expect(await page.evaluate(() => window.mediaErrors)).toEqual([]);
  await page.evaluate((surfaceId) => window.mediaSurface.applyMessages([
    { version: '1.0', updateDataModel: { surfaceId, path: '/validationState', value: false } },
  ]), surfaceId);
  await expect(page.locator('#first').getByText('Invalid value', { exact: true })).toBeVisible();
  await page.evaluate((surfaceId) => window.mediaSurface.applyMessages([
    { version: '1.0', updateDataModel: { surfaceId, path: '/validationState', value: { valid: false, message: 'Structured validation error' } } },
  ]), surfaceId);
  await expect(page.locator('#first').getByText('Structured validation error', { exact: true })).toBeVisible();
  await page.evaluate((surfaceId) => window.mediaSurface.applyMessages([
    { version: '1.0', updateDataModel: { surfaceId, path: '/validationState', value: { valid: true, message: 'Must not display' } } },
  ]), surfaceId);
  await expect(page.locator('#first').getByText('Structured validation error', { exact: true })).not.toBeVisible();
  await expect(page.locator('#first').getByText('Must not display', { exact: true })).toHaveCount(0);
  expect(await page.evaluate(() => window.mediaErrors)).toEqual([]);
  await page.evaluate(() => window.mediaSurface.destroy());
});
