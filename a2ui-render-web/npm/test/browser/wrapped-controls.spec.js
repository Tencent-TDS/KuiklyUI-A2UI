import { test, expect } from '@playwright/test';

async function mountControlFixture(page, components, dataModel = {}) {
  await page.goto('/demo/smoke.html');
  await page.evaluate(async ({ components, dataModel }) => {
    window.surfaces.forEach(surface => surface.destroy());
    const { mount } = await import('/dist/index.js');
    window.controlErrors = [];
    window.controlSurface = await mount(document.getElementById('first'), {
      width: 400, height: 400, onError: error => window.controlErrors.push(error.message),
    });
    window.controlSurface.applyMessages([
      { version: '1.0', createSurface: { surfaceId: 'sizing', catalogId: 'kuikly_a2ui_catalog_v1_0.json' } },
      { version: '1.0', updateComponents: { surfaceId: 'sizing', components } },
      { version: '1.0', updateDataModel: { surfaceId: 'sizing', value: dataModel } },
    ]);
    window.controlSurface.finishStream();
  }, { components, dataModel });
  return page.locator('#first');
}

async function assertControlSizes(page, component, properties, captionKey, heights) {
  await page.goto('/?card=contact-form');
  const host = page.locator('#card-host');
  await expect(host.getByText('填写联系信息', { exact: true })).toBeVisible();
  const controls = Object.entries(heights).map(([key, height]) => ({
    id: key,
    component,
    ...properties,
    [captionKey]: `${component} ${key}`,
    styles: { width: 140, [key]: height },
  }));
  await page.locator('#json').fill(JSON.stringify([
    { version: '1.0', createSurface: { surfaceId: 'sizing', catalogId: 'kuikly_a2ui_catalog_v1_0.json' } },
    { version: '1.0', updateComponents: { surfaceId: 'sizing', components: [
      { id: 'root', component: 'Column', children: controls.map(({ id }) => id) }, ...controls,
    ] } },
  ]));
  await page.locator('#render').click();

  for (const [key, height] of Object.entries(heights)) {
    const caption = host.getByText(`${component} ${key}`, { exact: true });
    const wrapper = caption.locator('..');
    const control = wrapper.locator(':scope > div');
    await expect(control).toHaveCSS('width', '140px');
    await expect(control).toHaveCSS('height', `${height}px`);
    const box = await control.boundingBox();
    const label = await caption.boundingBox();
    const outer = await wrapper.boundingBox();
    expect(box.y).toBeGreaterThanOrEqual(label.y + label.height - 1);
    expect(box.y + box.height).toBeLessThanOrEqual(outer.y + outer.height + 1);
    expect(outer.height).toBeGreaterThan(height);
  }
  await expect(page.locator('#status')).toHaveAttribute('data-error', 'false');
}

test('DateTimeInput dimensions size the clickable field independently of the label', async ({ page }) => {
  await assertControlSizes(page, 'DateTimeInput', { enableDate: true, value: '2026-12-24' }, 'label',
    { height: 72, minHeight: 88, maxHeight: 32 });
});

test('Slider dimensions size the track and thumb independently of the label', async ({ page }) => {
  await assertControlSizes(page, 'Slider', { min: 0, max: 100, value: 40 }, 'label',
    { height: 72, minHeight: 88, maxHeight: 32 });
});

test('CheckBox row dimensions stay independent of the checkbox square during a live theme refresh', async ({ page }) => {
  const host = await mountControlFixture(page, [
    { id: 'root', component: 'Column', children: ['check'] },
    { id: 'check', component: 'CheckBox', label: 'Checkbox row', value: { '@path': '/checked' },
      styles: { width: 160, height: 44, minHeight: 40 } },
  ], { checked: false });
  const row = host.getByText('Checkbox row', { exact: true }).locator('..');
  const square = row.locator(':scope > div');
  for (const size of [16, 20]) {
    if (size === 20) await page.evaluate(() => window.controlSurface.setTheme({ shape: { check_box_size: 20 } }));
    await expect(row).toHaveCSS('width', '160px');
    await expect(row).toHaveCSS('height', '44px');
    await expect(square).toHaveCSS('width', `${size}px`);
    await expect(square).toHaveCSS('height', `${size}px`);
    const box = await square.boundingBox();
    const frame = await row.boundingBox();
    expect(box.y + box.height / 2).toBeCloseTo(frame.y + frame.height / 2);
  }
  expect(await page.evaluate(() => window.controlErrors)).toEqual([]);
});

test('ChoicePicker sizes each option without sizing its label or filter input', async ({ page }) => {
  const host = await mountControlFixture(page, [
    { id: 'root', component: 'Column', children: ['picker'] },
    { id: 'picker', component: 'ChoicePicker', label: 'Choose an option', filterable: true, value: ['a'],
      options: [{ label: 'Alpha option', value: 'a' }, { label: 'Beta option', value: 'b' }],
      styles: { width: 160, height: 54, minHeight: 52 } },
  ]);
  const title = host.getByText('Choose an option', { exact: true });
  const outer = title.locator('..');
  const search = outer.locator('input');
  const alpha = outer.getByText('Alpha option', { exact: true }).locator('..');
  const beta = outer.getByText('Beta option', { exact: true }).locator('..');
  await expect(title).not.toHaveCSS('height', '54px');
  await expect(search).toHaveCSS('height', '40px');
  for (const option of [alpha, beta]) {
    await expect(option).toHaveCSS('width', '160px');
    await expect(option).toHaveCSS('height', '54px');
  }
  const naturalHeight = (await outer.boundingBox()).height;
  expect(naturalHeight).toBeGreaterThan(108);

  await search.fill('Alpha');
  await expect(beta).toHaveCSS('height', '0px');
  await expect(search).toHaveCSS('height', '40px');
  await page.evaluate(() => window.controlSurface.setTheme({ shape: { button_corner_radius: 13 } }));
  await expect(beta).toHaveCSS('height', '0px');
  await expect(alpha).toHaveCSS('height', '54px');
  await search.clear();
  await expect(beta).toHaveCSS('height', '54px');
  await expect(beta).toHaveCSS('width', '160px');
  expect(await page.evaluate(() => window.controlErrors)).toEqual([]);
});

test('Modal dimension styles size the centered dialog without resizing the trigger', async ({ page }) => {
  const modal = { id: 'modal', component: 'Modal', trigger: 'trigger', content: 'body' };
  const host = await mountControlFixture(page, [
    { id: 'root', component: 'Column', children: ['modal'] },
    { ...modal, styles: { width: 160, height: 220 } },
    { id: 'trigger', component: 'Button', child: 'open', action: { event: { name: 'openModal' } },
      styles: { width: 110, height: 48 } },
    { id: 'open', component: 'Text', text: 'Open sized dialog' },
    { id: 'body', component: 'Column', children: ['message'] },
    { id: 'message', component: 'Text', text: 'Sized dialog body' },
  ]);
  const open = host.getByText('Open sized dialog', { exact: true });
  const trigger = open.locator('..');
  await expect(trigger).toHaveCSS('width', '110px');
  await expect(trigger).toHaveCSS('height', '48px');
  await open.click();

  const content = page.getByText('Sized dialog body', { exact: true }).and(page.locator('p:not(#measure_iframe)'));
  const dialog = content.locator('../..');
  await expect(dialog).toHaveCSS('width', '160px');
  await expect(dialog).toHaveCSS('height', '220px');
  const frame = await dialog.boundingBox();
  const backdrop = await dialog.locator('..').boundingBox();
  expect(frame.x + frame.width / 2).toBeCloseTo(backdrop.x + backdrop.width / 2);
  expect(frame.y + frame.height / 2).toBeCloseTo(backdrop.y + backdrop.height / 2);

  await page.evaluate(() => window.controlSurface.setTheme({ shape: { modal_min_height: 300 } }));
  await expect(dialog).toHaveCSS('height', '220px');
  await page.evaluate(modal => window.controlSurface.applyMessages([{
    version: '1.0', updateComponents: { surfaceId: 'sizing', components: [
      { ...modal, styles: { minWidth: 175, maxWidth: 175, maxHeight: 160 } },
    ] },
  }]), modal);
  await expect(dialog).toHaveCSS('width', '175px');
  await expect(dialog).toHaveCSS('height', '160px');
  await expect(trigger).toHaveCSS('width', '110px');
  await expect(trigger).toHaveCSS('height', '48px');
  await page.mouse.click(backdrop.x + 5, backdrop.y + 5);
  await expect(dialog).toHaveCount(0);
  expect(await page.evaluate(() => window.controlErrors)).toEqual([]);
});

test('Tabs keeps the active panel below the header and inside the bounded box', async ({ page }) => {
  const tabs = { id: 'tabs', component: 'Tabs', tabs: [
    { title: 'Short tab', child: 'short' }, { title: 'Tall tab', child: 'tall' },
  ] };
  const host = await mountControlFixture(page, [
    { id: 'root', component: 'Column', children: ['tabs', 'following'] },
    { ...tabs, styles: { height: 120, padding: 4 } },
    { id: 'short', component: 'Text', text: 'Short tab content', styles: { height: 30, margin: 0 } },
    { id: 'tall', component: 'Text', text: 'Tall tab content', styles: { height: 160, margin: 0 } },
    { id: 'following', component: 'Text', text: 'Following tabs', styles: { margin: 0 } },
  ]);
  const shortTab = host.getByText('Short tab', { exact: true });
  const tallTab = host.getByText('Tall tab', { exact: true });
  const track = tallTab.locator('../..');
  const outer = track.locator('..');
  const shortPanel = host.getByText('Short tab content', { exact: true }).locator('..');
  const tallPanel = host.getByText('Tall tab content', { exact: true }).locator('..');
  const following = host.getByText('Following tabs', { exact: true });

  await expect(outer).toHaveCSS('height', '120px');
  const trackHeight = (await track.boundingBox()).height;
  await expect(shortPanel).toHaveCSS('height', `${120 - 8 - trackHeight}px`);
  await tallTab.click();
  await expect(shortPanel).toHaveCSS('height', '0px');
  await expect(tallPanel).toHaveCSS('height', `${120 - 8 - trackHeight}px`);
  await expect(tallPanel).toHaveCSS('overflow', 'hidden');
  const frame = await tallPanel.boundingBox();
  expect(frame.y + frame.height).toBeLessThanOrEqual((await following.boundingBox()).y);

  const updateStyles = styles => page.evaluate(({ tabs, styles }) => {
    window.controlSurface.applyMessages([{
      version: '1.0', updateComponents: { surfaceId: 'sizing', components: [{ ...tabs, styles }] },
    }]);
    window.controlSurface.finishStream();
  }, { tabs, styles });
  await updateStyles({ maxHeight: 100, padding: 4 });
  await expect(tallPanel).toHaveCSS('height', `${100 - 8 - trackHeight}px`);
  await shortTab.click();
  await expect(shortPanel).toHaveCSS('height', '30px');
  await updateStyles({ padding: 4 });
  await tallTab.click();
  await expect(tallPanel).toHaveCSS('height', '160px');
  expect(await page.evaluate(() => window.controlErrors)).toEqual([]);
});

test('List keeps its allocated viewport separate from scrolling content and releases it on update', async ({ page }) => {
  const column = { id: 'root', component: 'Column', children: ['list', 'following'] };
  const list = { id: 'list', component: 'List', children: ['first', 'second', 'third', 'last'],
    styles: { minHeight: 30, margin: 0 } };
  const row = (id, height) => ({ id, component: 'Text', text: `List ${id}`, styles: { height, margin: 0 } });
  const host = await mountControlFixture(page, [
    { ...column, styles: { height: 180 } },
    { ...list, weight: 0 },
    ...list.children.map(id => row(id, 52)),
    row('following', 44),
  ]);
  const content = host.getByText('List first', { exact: true }).locator('..');
  const viewport = content.locator('..');
  const following = host.getByText('List following', { exact: true });
  const checkBoxes = async (viewportHeight, contentHeight) => {
    await expect(viewport).toHaveCSS('height', `${viewportHeight}px`);
    await expect(content).toHaveCSS('height', `${contentHeight}px`);
    expect(await viewport.evaluate(el => el.scrollHeight)).toBe(contentHeight);
    const box = await viewport.boundingBox();
    expect((await following.boundingBox()).y).toBeCloseTo(box.y + viewportHeight);
  };
  const update = components => page.evaluate(components => {
    window.controlSurface.applyMessages([{
      version: '1.0', updateComponents: { surfaceId: 'sizing', components },
    }]);
    window.controlSurface.finishStream();
  }, components);

  await checkBoxes(30, 208);
  await viewport.evaluate(el => { el.scrollTop = el.scrollHeight; });
  await expect.poll(() => viewport.evaluate(el => el.scrollTop)).toBe(178);
  await update([row('last', 64)]);
  await checkBoxes(30, 220);
  await update([{ ...list, weight: 1 }]);
  await checkBoxes(136, 220);
  await update([column, list]);
  await checkBoxes(220, 220);
  await update([{ ...list, styles: { ...list.styles, height: 220 } }, row('last', 80)]);
  await checkBoxes(220, 236);
  await update([list]);
  await checkBoxes(236, 236);
  expect(await page.evaluate(() => window.controlErrors)).toEqual([]);
});
