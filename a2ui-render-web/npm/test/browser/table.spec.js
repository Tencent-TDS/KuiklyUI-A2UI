import { test, expect } from '@playwright/test';

const columns = [
  { title: 'Name' },
  { title: 'Count', type: 'number' },
  { title: 'Enabled', type: 'boolean' },
];
const wideColumns = columns.map((column) => ({ ...column, width: 160 }));
const rowAction = { event: { name: 'tableClicked', context: { demo: 'sdkTable' } } };
const makeRows = (count, revision = 'initial') => Array.from({ length: count }, (_, index) => [
  `${revision} row ${index + 1}`, String(index + 1), String(index % 2 === 0),
]);

function messages(surfaceId, config = {}) {
  const { rows = makeRows(2), options = {}, styles = {}, omitOptions = false, ...props } = config;
  return [
    { version: '1.0', createSurface: { surfaceId, catalogId: 'kuikly_a2ui_catalog_v1_0.json' } },
    { version: '1.0', updateDataModel: { surfaceId, path: '/rows', value: rows } },
    { version: '1.0', updateComponents: { surfaceId, components: [
      { id: 'root', component: 'Column', align: 'stretch', children: ['table'] },
      { id: 'table', component: 'Table', columns, rows: { '@path': '/rows' },
        ...(omitOptions ? {} : { options: { headerHeight: 44, ...options } }), styles: { padding: 0, ...styles }, ...props },
    ] } },
  ];
}

async function mountTables(page, configs = [{}]) {
  const pageErrors = [];
  page.on('pageerror', (error) => pageErrors.push(error.message));
  await page.goto('/demo/smoke.html');
  await expect(page.locator('#first')).toContainText('Kuikly First');
  await expect(page.locator('#second')).toContainText('Kuikly Second');
  await page.evaluate(async (configs) => {
    window.surfaces.forEach((surface) => surface.destroy());
    const { mount } = await import('/dist/index.js');
    window.tableErrors = [];
    window.tableActions = [];
    window.tableInstances = [];
    window.tableMessages = configs.map((config) => config.messages);
    for (const [index, config] of configs.entries()) {
      const hostId = index === 0 ? 'first' : 'second';
      const host = document.getElementById(hostId);
      host.style.width = `${config.width}px`;
      host.style.height = '420px';
      const surface = await mount(host, {
        width: config.width, height: 420, autoResize: false,
        onError: (error) => window.tableErrors.push({ hostId, message: error.message }),
        onAction: (action) => window.tableActions.push(action),
      });
      window.tableInstances.push(surface);
      surface.applyMessages(config.messages);
    }
  }, configs.map(({ width = 400, ...config }, index) => ({ width, messages: messages(`table-${index}`, config) })));
  for (const [index] of configs.entries()) {
    await expect(page.locator(`${index === 0 ? '#first' : '#second'} .isList`)).toHaveCount(2);
  }
  return { pageErrors };
}

function table(page, hostId = 'first') {
  const host = page.locator(`#${hostId}`);
  const horizontal = host.locator('.isList').nth(0);
  const body = host.locator('.isList').nth(1);
  const text = (value) => host.locator('p').filter({ hasText: new RegExp(`^${value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}$`) });
  return { host, horizontal, body, text,
    cell: (value) => text(value).locator('..'),
    row: (value) => text(value).locator('../..'),
  };
}

async function geometry(locator) {
  return locator.evaluate((element) => {
    const { x, y, width, height } = element.getBoundingClientRect();
    return { x, y, width, height };
  });
}

async function offsets(view) {
  return {
    x: await view.horizontal.evaluate((element) => element.scrollLeft),
    y: await view.body.evaluate((element) => element.scrollTop),
  };
}

async function wheel(page, locator, dx, dy) {
  const frame = await geometry(locator);
  await page.mouse.move(frame.x + Math.min(frame.width / 2, 60), frame.y + Math.min(frame.height / 2, 60));
  await page.mouse.wheel(dx, dy);
}

async function updateRows(page, rows, index = 0) {
  await page.evaluate(({ rows, index }) => {
    window.tableInstances[index].applyMessages([
      { version: '1.0', updateDataModel: { surfaceId: `table-${index}`, path: '/rows', value: rows } },
    ]);
  }, { rows, index });
}

async function updateTable(page, props, index = 0) {
  await page.evaluate(({ props, index }) => {
    const update = structuredClone(window.tableMessages[index].find((message) => message.updateComponents));
    const component = update.updateComponents.components.find((item) => item.id === 'table');
    Object.assign(component, props);
    window.tableMessages[index][2] = update;
    window.tableInstances[index].applyMessages([update]);
  }, { props, index });
}

async function assertClean(page, pageErrors, actionCount = 0) {
  expect(await page.evaluate(() => window.tableErrors)).toEqual([]);
  expect(await page.evaluate(() => window.tableActions.length)).toBe(actionCount);
  expect(pageErrors).toEqual([]);
}

test('short rows share column widths, align by type and explicit override, and shrink to content', async ({ page }) => {
  const customColumns = [...columns, { title: 'Override', type: 'number', align: 'start' }];
  const { pageErrors } = await mountTables(page, [{ columns: customColumns, rows: [['Apple', '12', 'true', '99'], ['Banana', '0', 'false', '20']] }]);
  const view = table(page);
  const available = (await geometry(view.horizontal)).width;
  expect((await geometry(view.horizontal)).height).toBe(124);
  expect((await geometry(view.body)).height).toBe(80);
  for (const [title, value, align] of [['Name', 'Apple', 'left'], ['Count', '12', 'right'], ['Enabled', 'true', 'center'], ['Override', '99', 'left']]) {
    expect((await geometry(view.cell(title))).width).toBeCloseTo(available / 4, 1);
    expect((await geometry(view.cell(value))).width).toBeCloseTo(available / 4, 1);
    expect((await geometry(view.cell(title))).height).toBe(44);
    expect((await geometry(view.cell(value))).height).toBe(40);
    await expect(view.text(title)).toHaveCSS('text-align', align);
    await expect(view.text(value)).toHaveCSS('text-align', align);
  }
  expect(await offsets(view)).toEqual({ x: 0, y: 0 });
  await updateTable(page, { columns: [{ title: 'Name', width: 60 }, { title: 'Count', width: 100 }], rows: [['Apple', '12']] });
  await expect(view.text('Enabled')).toHaveCount(0);
  await expect.poll(async () => (await geometry(view.horizontal)).height).toBe(84);
  const remainder = (available - 160) / 2;
  expect((await geometry(view.cell('Name'))).width).toBeCloseTo(60 + remainder, 1);
  expect((await geometry(view.cell('Count'))).width).toBeCloseTo(100 + remainder, 1);
  expect((await geometry(view.cell('Apple'))).width).toBeCloseTo(60 + remainder, 1);
  await assertClean(page, pageErrors);
});

test('narrow automatic columns keep minimum width and real horizontal wheel moves header and rows together', async ({ page }) => {
  const { pageErrors } = await mountTables(page, [{ width: 188, rows: [['Apple', '12', 'true']] }]);
  const view = table(page);
  expect((await geometry(view.horizontal)).width).toBe(180);
  expect((await geometry(view.horizontal)).height).toBe(84);
  for (const title of ['Name', 'Count', 'Enabled']) expect((await geometry(view.cell(title))).width).toBe(80);
  const headerBefore = await geometry(view.cell('Name'));
  const cellBefore = await geometry(view.cell('Apple'));
  await wheel(page, view.horizontal, 200, 0);
  await expect.poll(() => view.horizontal.evaluate((element) => element.scrollLeft)).toBe(60);
  expect((await geometry(view.cell('Name'))).x).toBeCloseTo(headerBefore.x - 60, 1);
  expect((await geometry(view.cell('Apple'))).x).toBeCloseTo(cellBefore.x - 60, 1);
  expect(await offsets(view)).toEqual({ x: 60, y: 0 });
  expect(await page.evaluate(() => window.tableActions)).toEqual([]);
  await assertClean(page, pageErrors);
});

test('table without an action still accepts real vertical wheel without emitting an action', async ({ page }) => {
  const { pageErrors } = await mountTables(page, [{ rows: makeRows(24) }]);
  const view = table(page);
  const headerBefore = await geometry(view.cell('Name'));
  await wheel(page, view.body, 0, 180);
  await expect.poll(() => view.body.evaluate((element) => element.scrollTop)).toBe(180);
  expect((await geometry(view.cell('Name'))).y).toBeCloseTo(headerBefore.y, 1);
  expect((await geometry(view.horizontal)).height).toBe(320);
  expect(await page.evaluate(() => window.tableActions.length)).toBe(0);
  await view.row('initial row 6').click();
  expect(await page.evaluate(() => window.tableActions.length)).toBe(0);
  await updateTable(page, { action: rowAction });
  await view.row('initial row 6').click();
  await expect.poll(() => page.evaluate(() => window.tableActions.length)).toBe(1);
  await page.evaluate(() => {
    const update = structuredClone(window.tableMessages[0].find((message) => message.updateComponents));
    delete update.updateComponents.components.find((item) => item.id === 'table').action;
    window.tableMessages[0][2] = update;
    window.tableInstances[0].applyMessages([update]);
  });
  await view.row('initial row 6').click();
  await wheel(page, view.body, 0, 180);
  await expect.poll(() => view.body.evaluate((element) => element.scrollTop)).toBe(360);
  expect((await geometry(view.cell('Name'))).y).toBeCloseTo(headerBefore.y, 1);
  await assertClean(page, pageErrors, 1);
});

test('long table caps at 320 and fixed header stays put during real vertical and horizontal wheel', async ({ page }) => {
  const { pageErrors } = await mountTables(page, [{ width: 320, columns: wideColumns, rows: makeRows(24), action: rowAction }]);
  const view = table(page);
  expect((await geometry(view.horizontal)).height).toBe(320);
  expect((await geometry(view.body)).height).toBe(276);
  expect(await view.body.evaluate((element) => element.scrollHeight)).toBe(960);
  const headerBefore = await geometry(view.cell('Name'));
  const rowBefore = await geometry(view.cell('initial row 1'));
  await wheel(page, view.body, 0, 180);
  await expect.poll(() => view.body.evaluate((element) => element.scrollTop)).toBe(180);
  expect((await geometry(view.cell('Name'))).y).toBeCloseTo(headerBefore.y, 1);
  expect((await geometry(view.cell('initial row 1'))).y).toBeCloseTo(rowBefore.y - 180, 1);
  await wheel(page, view.horizontal, 120, 0);
  await expect.poll(() => view.horizontal.evaluate((element) => element.scrollLeft)).toBe(120);
  expect((await geometry(view.cell('Name'))).x).toBeCloseTo(headerBefore.x - 120, 1);
  expect((await geometry(view.cell('initial row 1'))).x).toBeCloseTo(rowBefore.x - 120, 1);
  expect(await offsets(view)).toEqual({ x: 120, y: 180 });
  await assertClean(page, pageErrors);
});

test('fixedHeader false puts header inside vertical scroller and showHeader false removes it', async ({ page }) => {
  const { pageErrors } = await mountTables(page, [{ rows: makeRows(24), options: { fixedHeader: false }, action: rowAction }]);
  const view = table(page);
  expect((await geometry(view.body)).height).toBe(320);
  expect(await view.body.evaluate((element) => element.scrollHeight)).toBe(1004);
  const before = await geometry(view.cell('Name'));
  await wheel(page, view.body, 0, 140);
  await expect.poll(() => view.body.evaluate((element) => element.scrollTop)).toBe(140);
  expect((await geometry(view.cell('Name'))).y).toBeCloseTo(before.y - 140, 1);
  await updateTable(page, { options: { headerHeight: 44, showHeader: false } });
  await expect(view.text('Name')).toHaveCount(0);
  expect((await geometry(view.body)).height).toBe(320);
  await expect.poll(() => view.body.evaluate((element) => element.scrollTop)).toBe(140);
  await assertClean(page, pageErrors);
});

test('bound data updates preserve both offsets, structural updates and resize clamp them to actual bounds', async ({ page }) => {
  const { pageErrors } = await mountTables(page, [{ width: 320, columns: wideColumns, rows: makeRows(24), action: rowAction }]);
  const view = table(page);
  await wheel(page, view.body, 0, 2000);
  await expect.poll(() => view.body.evaluate((element) => element.scrollTop)).toBe(684);
  await wheel(page, view.horizontal, 160, 0);
  await expect.poll(() => view.horizontal.evaluate((element) => element.scrollLeft)).toBe(160);
  await updateRows(page, makeRows(24, 'updated'));
  await expect(view.text('updated row 1')).toHaveCount(1);
  expect(await offsets(view)).toEqual({ x: 160, y: 684 });
  await updateRows(page, makeRows(30, 'grown'));
  await expect.poll(() => offsets(view)).toEqual({ x: 160, y: 684 });
  await updateRows(page, makeRows(12, 'shrunk'));
  await expect.poll(() => offsets(view)).toEqual({ x: 160, y: 204 });
  await page.evaluate(() => {
    document.getElementById('first').style.width = '480px';
    window.tableInstances[0].resize(480, 420);
  });
  await expect(view.host.locator('.kuikly-a2ui-root')).toHaveCSS('width', '480px');
  await expect.poll(() => offsets(view)).toEqual({ x: 8, y: 204 });
  await page.evaluate(() => {
    document.getElementById('first').style.width = '640px';
    window.tableInstances[0].resize(640, 420);
  });
  await expect.poll(() => offsets(view)).toEqual({ x: 0, y: 204 });
  await updateRows(page, makeRows(2, 'short'));
  await expect.poll(async () => (await geometry(view.horizontal)).height).toBe(124);
  await expect.poll(() => offsets(view)).toEqual({ x: 0, y: 0 });
  await updateRows(page, makeRows(24, 'refilled'));
  await expect.poll(async () => (await geometry(view.horizontal)).height).toBe(320);
  expect(await offsets(view)).toEqual({ x: 0, y: 0 });
  await assertClean(page, pageErrors);
});

test('row and header height updates clamp existing scroll and fixed-height mode remains fixed for short data', async ({ page }) => {
  const { pageErrors } = await mountTables(page, [{ rows: makeRows(24), styles: { height: 320 }, action: rowAction }]);
  const view = table(page);
  await wheel(page, view.body, 0, 600);
  await expect.poll(() => view.body.evaluate((element) => element.scrollTop)).toBe(600);
  await updateTable(page, { options: { rowHeight: 32, headerHeight: 48 } });
  await expect.poll(async () => (await geometry(view.cell('Name'))).height).toBe(48);
  expect((await geometry(view.cell('initial row 1'))).height).toBe(32);
  await expect.poll(() => view.body.evaluate((element) => element.scrollTop)).toBe(496);
  await updateRows(page, makeRows(1, 'short'));
  await expect.poll(() => view.body.evaluate((element) => element.scrollTop)).toBe(0);
  expect((await geometry(view.horizontal)).height).toBe(320);
  expect((await geometry(view.body)).height).toBe(272);
  await assertClean(page, pageErrors);
});

test('missing cells use emptyCellText but empty strings stay empty, extra cells are ignored, and empty tables shrink', async ({ page }) => {
  const { pageErrors } = await mountTables(page, [{ rows: [['Apple'], ['', '0', 'false', 'ignored extra cell'], []], options: { emptyCellText: '(missing)', emptyText: 'No table data' } }]);
  const view = table(page);
  await expect(view.text('(missing)')).toHaveCount(5);
  await expect(view.text('ignored extra cell')).toHaveCount(0);
  await expect(view.host.locator('p').filter({ hasText: /^$/ })).toHaveCount(1);
  await updateRows(page, []);
  await expect(view.text('No table data')).toHaveCount(1);
  await expect(view.text('Apple')).toHaveCount(0);
  await expect.poll(async () => (await geometry(view.horizontal)).height).toBe(84);
  expect(await offsets(view)).toEqual({ x: 0, y: 0 });
  await updateTable(page, { columns: [], rows: [['not displayed']] });
  await expect(view.text('No table data')).toHaveCount(1);
  await expect(view.text('Name')).toHaveCount(0);
  await expect(view.text('not displayed')).toHaveCount(0);
  await updateTable(page, { columns, rows: [['Apple', '12', 'true']], options: { headerHeight: 44 } });
  await expect(view.text('Apple')).toHaveCount(1);
  await expect(view.text('No table data')).toHaveCount(0);
  await assertClean(page, pageErrors);
});

test('real row click emits exactly one generic action, wheel emits none, and reset/destroy isolate instances', async ({ page }) => {
  const action = { event: { name: 'tableClicked', context: { demo: 'sdkTable' } } };
  const { pageErrors } = await mountTables(page, [
    { width: 320, columns: wideColumns, rows: makeRows(24), action },
    { rows: makeRows(24, 'second'), action },
  ]);
  const first = table(page);
  const second = table(page, 'second');
  await first.row('initial row 1').click();
  await expect.poll(() => page.evaluate(() => window.tableActions.length)).toBe(1);
  const firstAction = await page.evaluate(() => window.tableActions[0]);
  expect(firstAction.surfaceId).toBe('table-0');
  expect(JSON.stringify(firstAction.action)).toContain('tableClicked');
  expect(JSON.stringify(firstAction.action)).toContain('sdkTable');
  await wheel(page, first.body, 0, 180);
  await expect.poll(() => first.body.evaluate((element) => element.scrollTop)).toBe(180);
  await wheel(page, first.horizontal, 100, 0);
  await expect.poll(() => first.horizontal.evaluate((element) => element.scrollLeft)).toBe(100);
  expect(await page.evaluate(() => window.tableActions.length)).toBe(1);
  await page.evaluate(() => {
    window.retiredTableRow = [...document.querySelectorAll('#first p')].find((element) => element.textContent === 'initial row 1').parentElement.parentElement;
    window.tableInstances[0].reset();
  });
  await expect(first.horizontal).toHaveCount(0);
  await expect(second.text('second row 1')).toHaveCount(1);
  const replacement = messages('table-0', { rows: makeRows(2, 'reset'), action });
  await page.evaluate((replacement) => window.tableInstances[0].applyMessages(replacement), replacement);
  await expect(first.text('reset row 1')).toHaveCount(1);
  expect(await offsets(first)).toEqual({ x: 0, y: 0 });
  expect(await page.evaluate(() => window.retiredTableRow.isConnected)).toBe(false);
  await first.row('reset row 1').click();
  await expect.poll(() => page.evaluate(() => window.tableActions.length)).toBe(2);
  await page.evaluate(() => window.tableInstances[0].destroy());
  await expect(first.host.locator('.kuikly-a2ui-root')).toHaveCount(0);
  await second.row('second row 1').click();
  await expect.poll(() => page.evaluate(() => window.tableActions.length)).toBe(3);
  expect(await page.evaluate(() => window.tableActions[2].surfaceId)).toBe('table-1');
  const rejected = await page.evaluate(() => {
    try { window.tableInstances[0].applyMessages([]); return false; } catch { return true; }
  });
  expect(rejected).toBe(true);
  await page.evaluate(async (replacement) => {
    const { mount } = await import('/dist/index.js');
    window.tableInstances[0] = await mount(document.getElementById('first'), { width: 320, height: 420, autoResize: false, onError: (error) => window.tableErrors.push(error.message) });
    window.tableInstances[0].applyMessages(replacement);
  }, replacement);
  await expect(first.text('reset row 1')).toHaveCount(1);
  await expect(second.text('second row 1')).toHaveCount(1);
  await page.evaluate(() => window.tableInstances.forEach((surface) => surface.destroy()));
  await expect(page.locator('.kuikly-a2ui-root')).toHaveCount(0);
  expect(await page.evaluate(() => window.tableActions.length)).toBe(3);
  await assertClean(page, pageErrors, 3);
});

test('client theme is instance-local, color mode is shared, and clearTheme restores table defaults', async ({ page }) => {
  const { pageErrors } = await mountTables(page, [{ options: { striped: true } }, { rows: makeRows(2, 'second') }]);
  const first = table(page);
  const second = table(page, 'second');
  const baselineColor = await first.row('Name').evaluate((element) => getComputedStyle(element).backgroundColor);
  await page.evaluate(() => window.tableInstances[0].setTheme({
    colors: {
      table_header_bg: { light: '#123456', dark: '#654321' },
      table_stripe_bg: { light: '#ABCDEF', dark: '#FEDCBA' },
      table_border: { light: '#112233', dark: '#332211' },
    },
    shape: { table_border_width: 2 },
  }));
  await expect(first.row('Name')).toHaveCSS('background-color', 'rgb(18, 52, 86)');
  await expect(first.row('initial row 2')).toHaveCSS('background-color', 'rgb(171, 205, 239)');
  await expect(first.cell('Name')).toHaveCSS('border-top-width', '2px');
  await expect(first.cell('Name')).toHaveCSS('border-top-color', 'rgb(17, 34, 51)');
  await expect(second.row('Name')).toHaveCSS('background-color', baselineColor);
  await page.evaluate(() => window.tableInstances[0].setColorMode('dark'));
  await expect(first.row('Name')).toHaveCSS('background-color', 'rgb(101, 67, 33)');
  await expect(first.row('initial row 2')).toHaveCSS('background-color', 'rgb(254, 220, 186)');
  await expect(second.row('Name')).toHaveCSS('background-color', 'rgb(35, 44, 60)');
  await page.evaluate(() => { window.tableInstances[0].clearTheme(); window.tableInstances[0].setColorMode('light'); });
  await expect(first.row('Name')).toHaveCSS('background-color', baselineColor);
  await expect(second.row('Name')).toHaveCSS('background-color', baselineColor);
  await expect(first.cell('Name')).toHaveCSS('border-top-width', '1px');
  expect((await geometry(first.cell('Name'))).height).toBe(44);
  await assertClean(page, pageErrors);
});

test('omitted options record the actual client-theme defaults separately from explicit header geometry', async ({ page }, testInfo) => {
  const { pageErrors } = await mountTables(page, [{ omitOptions: true }]);
  const view = table(page);
  const actual = {
    headerHeight: (await geometry(view.cell('Name'))).height,
    rowHeight: (await geometry(view.cell('initial row 1'))).height,
    tableHeight: (await geometry(view.horizontal)).height,
    viewportWidth: (await geometry(view.horizontal)).width,
  };
  await testInfo.attach('table-client-defaults', { body: JSON.stringify(actual, null, 2), contentType: 'application/json' });
  expect(actual.headerHeight).toBe(40);
  expect(actual.rowHeight).toBe(40);
  expect(actual.tableHeight).toBe(120);
  await expect(view.text('initial row 1')).toHaveCSS('font-size', '14px');
  await expect(view.text('initial row 1')).toHaveCSS('line-height', '20px');
  await assertClean(page, pageErrors);
});
