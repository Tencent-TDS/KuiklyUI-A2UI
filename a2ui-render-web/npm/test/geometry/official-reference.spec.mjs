import { test, expect } from '@playwright/test';
import { mkdir, readFile, readdir, writeFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import { packageDirectory, referenceMetadata } from './reference.config.mjs';

const widths = [320, 600, 960];
const referenceDirectory = resolve(packageDirectory, 'build/geometry/reference');
let snapshots;
let browserVersion;
const near = (actual, expected) => expect(Math.abs(actual - expected)).toBeLessThanOrEqual(0.75);
const rectangle = (snapshot, id) => snapshot.nodes[id].bounds;

async function capture(page, operation, argument) {
  const snapshot = await page.evaluate(async ({ operation, argument }) => window.geometryReference[operation](argument), { operation, argument });
  snapshots.push(snapshot);
  expect(snapshot.nodes.root).toBeDefined();
  return snapshot;
}

function textContentBoxes(snapshot) {
  for (const id of ['left', 'right']) {
    const node = snapshot.nodes[id];
    expect(node.text).toBe(id === 'left' ? 'alpha' : 'bravo');
    expect(node.hostStyle.display).toBe('contents');
    near(node.hostBounds.width, 0);
    near(node.hostBounds.height, 0);
    expect(node.bounds.width).toBeGreaterThan(0);
    expect(node.bounds.height).toBeGreaterThan(0);
    expect(node.style.fontFamily).toBe('"Courier New", monospace');
    expect(node.style.fontSize).toBe('16px');
  }
}

function naturalRow(snapshot) {
  textContentBoxes(snapshot);
  const root = rectangle(snapshot, 'root');
  const left = rectangle(snapshot, 'left');
  const right = rectangle(snapshot, 'right');
  near(root.width, snapshot.scenario.width);
  near(left.x, root.x);
  near(right.x, left.right + 8);
  near(left.width, right.width);
  near(left.y, right.y);
  expect(left.width + right.width + 8).toBeLessThan(root.width);
}

function weightedRow(snapshot, leftId = 'left', rightId = 'right') {
  const root = rectangle(snapshot, 'root');
  const left = rectangle(snapshot, leftId);
  const right = rectangle(snapshot, rightId);
  near(root.width, snapshot.scenario.width);
  near(left.x, root.x);
  near(right.x, left.right + 8);
  near(right.right, root.right);
  near(left.width, (root.width - 8) / 3);
  near(right.width, 2 * (root.width - 8) / 3);
}

test.beforeEach(async ({ page, browser }) => {
  snapshots = [];
  browserVersion = browser.version();
  expect(browserVersion).toBe(referenceMetadata.chromium.version);
  await page.goto('/');
  await page.waitForFunction(() => !!window.geometryReference);
});

test.afterEach(async ({}, testInfo) => {
  const record = {
    metadata: referenceMetadata,
    browserVersion,
    title: testInfo.title,
    status: testInfo.status,
    expectedStatus: testInfo.expectedStatus,
    errors: testInfo.errors.map(error => error.message),
    snapshots,
  };
  await mkdir(referenceDirectory, { recursive: true });
  const file = resolve(referenceDirectory, `${testInfo.title.replace(/[^a-zA-Z0-9-]+/g, '-')}.json`);
  await writeFile(file, `${JSON.stringify(record, null, 2)}\n`);
  await testInfo.attach('official-reference-bounds', { path: file, contentType: 'application/json' });
});

test.afterAll(async () => {
  const filenames = await readdir(referenceDirectory).catch(() => []);
  const records = (await Promise.all(filenames.filter(name => name.endsWith('.json')).map(async name => JSON.parse(await readFile(resolve(referenceDirectory, name), 'utf8')))))
    .filter(record => record.metadata.runId === referenceMetadata.runId)
    .sort((left, right) => left.title.localeCompare(right.title));
  await mkdir(resolve(packageDirectory, 'build/geometry'), { recursive: true });
  await writeFile(resolve(packageDirectory, 'build/geometry/official-reference.json'), `${JSON.stringify({
    metadata: referenceMetadata,
    expectedCases: widths.length * 9,
    observedCases: records.length,
    passedCases: records.filter(record => record.status === 'passed').length,
    records,
  }, null, 2)}\n`);
});

for (const width of widths) {
  test(`${width}-row-absent-weight-content-boxes`, async ({ page }) => {
    const snapshot = await capture(page, 'mount', { width });
    naturalRow(snapshot);
    expect(snapshot.nodes.left.style.flexGrow).toBe('0');
    expect(snapshot.nodes.left.style.flexBasis).toBe('auto');
  });

  test(`${width}-row-zero-weight-does-not-fill`, async ({ page }) => {
    const snapshot = await capture(page, 'mount', { width, weights: [0, 0] });
    naturalRow(snapshot);
    expect(snapshot.nodes.left.style.flexGrow).toBe('0');
    expect(snapshot.nodes.left.style.flexBasis).toBe('0%');
  });

  test(`${width}-row-one-to-two-weights`, async ({ page }) => {
    const snapshot = await capture(page, 'mount', { width, weights: [1, 2] });
    textContentBoxes(snapshot);
    weightedRow(snapshot);
    expect(snapshot.nodes.left.style.flexGrow).toBe('1');
    expect(snapshot.nodes.right.style.flexGrow).toBe('2');
  });

  test(`${width}-row-fractional-grow-retains-free-space`, async ({ page }) => {
    const snapshot = await capture(page, 'mount', { width, weights: [0.25, 0.25] });
    textContentBoxes(snapshot);
    const root = rectangle(snapshot, 'root');
    const left = rectangle(snapshot, 'left');
    const right = rectangle(snapshot, 'right');
    const rootStyle = snapshot.nodes.root.style;
    const leftStyle = snapshot.nodes.left.style;
    const rightStyle = snapshot.nodes.right.style;
    const pixels = (style, keys) => keys.reduce((sum, key) => sum + Number.parseFloat(style[key]), 0);
    const insets = ['paddingLeft', 'paddingRight', 'borderLeftWidth', 'borderRightWidth'];
    const margins = ['marginLeft', 'marginRight'];
    near(pixels(rootStyle, insets), 0);
    near(pixels(leftStyle, [...insets, ...margins]), 0);
    near(pixels(rightStyle, [...insets, ...margins]), 0);
    const available = root.width - pixels(rootStyle, insets) - Number.parseFloat(rootStyle.gap)
      - pixels(leftStyle, margins) - pixels(rightStyle, margins);
    near(available, width - 8);
    near(left.x, root.x);
    near(right.x, left.right + 8);
    near(left.width, available * 0.25);
    near(right.width, available * 0.25);
    near(root.right - right.right, available * 0.5);
    expect(snapshot.nodes.left.style.flexGrow).toBe('0.25');
  });

  test(`${width}-row-weight-removal-restores-natural-boxes`, async ({ page }) => {
    const before = await capture(page, 'mount', { width });
    const weighted = await capture(page, 'updateWeights', [1, 2]);
    weightedRow(weighted);
    const removed = await capture(page, 'updateWeights', []);
    naturalRow(removed);
    near(rectangle(removed, 'left').width, rectangle(before, 'left').width);
    near(rectangle(removed, 'right').width, rectangle(before, 'right').width);
    expect(removed.nodes.left.style.flexBasis).toBe('auto');
    expect(removed.nodes.right.style.flexGrow).toBe('0');
    expect(removed.messages.at(-1).updateComponents.components.every(component => !('weight' in component))).toBe(true);
  });

  test(`${width}-row-justify-stretch-does-not-create-weights`, async ({ page }) => {
    const snapshot = await capture(page, 'mount', { width, justify: 'stretch' });
    naturalRow(snapshot);
    expect(snapshot.nodes.root.style.justifyContent).toBe('stretch');
    expect(snapshot.nodes.left.style.flexGrow).toBe('0');
  });

  test(`${width}-column-order-and-cross-axis-alignment`, async ({ page }) => {
    const stretched = await capture(page, 'mount', { width, axis: 'Column' });
    textContentBoxes(stretched);
    const root = rectangle(stretched, 'root');
    const left = rectangle(stretched, 'left');
    const right = rectangle(stretched, 'right');
    near(root.width, width);
    near(left.x, root.x);
    near(left.width, width);
    near(right.width, width);
    near(right.y, left.bottom + 8);
    near(root.height, left.height + right.height + 8);
    const start = await capture(page, 'mount', { width, axis: 'Column', align: 'start' });
    near(rectangle(start, 'left').x, rectangle(start, 'root').x);
    expect(rectangle(start, 'left').width).toBeLessThan(width);
    near(rectangle(start, 'right').y, rectangle(start, 'left').bottom + 8);
  });

  test(`${width}-nested-column-default-vs-natural-theme`, async ({ page }) => {
    const defaults = await capture(page, 'mount', { width, nested: true });
    const defaultLeft = rectangle(defaults, 'left_column');
    const defaultRight = rectangle(defaults, 'right_column');
    near(defaultLeft.width, (width - 8) / 2);
    near(defaultRight.width, (width - 8) / 2);
    near(defaultRight.right, rectangle(defaults, 'root').right);
    const natural = await capture(page, 'mount', { width, nested: true, naturalColumns: true });
    const naturalLeft = rectangle(natural, 'left_column');
    const naturalRight = rectangle(natural, 'right_column');
    near(naturalLeft.width, rectangle(natural, 'left').width);
    near(naturalRight.x, naturalLeft.right + 8);
    expect(naturalLeft.width + naturalRight.width + 8).toBeLessThan(width);
    expect(defaultLeft.width).toBeGreaterThan(naturalLeft.width);
  });

  test(`${width}-nested-column-weights-and-removal`, async ({ page }) => {
    const before = await capture(page, 'mount', { width, nested: true, naturalColumns: true });
    const weighted = await capture(page, 'updateWeights', [1, 2]);
    weightedRow(weighted, 'left_column', 'right_column');
    near(rectangle(weighted, 'left').width, rectangle(weighted, 'left_column').width);
    near(rectangle(weighted, 'right').width, rectangle(weighted, 'right_column').width);
    const removed = await capture(page, 'updateWeights', []);
    near(rectangle(removed, 'left_column').width, rectangle(before, 'left_column').width);
    near(rectangle(removed, 'right_column').width, rectangle(before, 'right_column').width);
    expect(removed.nodes['left_column'].style.flexBasis).toBe('auto');
    expect(rectangle(removed, 'right_column').right).toBeLessThan(rectangle(removed, 'root').right);
  });
}
