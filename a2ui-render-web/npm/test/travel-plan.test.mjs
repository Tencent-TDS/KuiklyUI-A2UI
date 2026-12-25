import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';

const fixtureUrl = new URL('../../../androidAppForTest/src/main/assets/v1_0/a2ui_pages/travel-plan.json', import.meta.url);
const fixture = JSON.parse(readFileSync(fixtureUrl, 'utf8'));
const surface = fixture.messages[0].createSurface;

function references(component) {
  return [component.child, ...(Array.isArray(component.children) ? component.children : []), ...(component.tabs ?? []).map((tab) => tab.child)].filter(Boolean);
}

function visit(value, callback) {
  if (!value || typeof value !== 'object') return;
  callback(value);
  for (const child of Object.values(value)) visit(child, callback);
}

test('travel fixture is a complete inline A2UI 1.0 surface with reachable components and resolved bindings', () => {
  assert.equal(fixture.messages.length, 1);
  assert.deepEqual(Object.keys(fixture.messages[0]).sort(), ['createSurface', 'version']);
  assert.equal(fixture.messages[0].version, '1.0');
  assert.equal(surface.surfaceId, 'gallery-travel-plan');
  assert.equal(surface.catalogId, 'kuikly_a2ui_catalog_v1_0.json');
  assert.equal(surface.components.length, 64);
  const components = new Map(surface.components.map((component) => [component.id, component]));
  assert.equal(components.size, surface.components.length);
  assert.equal(components.get('root').component, 'Card');
  const reached = new Set();
  function walk(id, ancestors = new Set()) {
    assert.ok(components.has(id), `Missing component: ${id}`);
    assert.ok(!ancestors.has(id), `Cyclic component reference: ${id}`);
    reached.add(id);
    for (const child of references(components.get(id))) walk(child, new Set([...ancestors, id]));
  }
  walk('root');
  assert.equal(reached.size, components.size);
  visit(surface.components, (value) => {
    if (!Object.hasOwn(value, '@path')) return;
    assert.ok(value['@path'].startsWith('/travel/'));
    const result = value['@path'].slice(1).split('/').reduce((model, key) => model?.[key], surface.dataModel);
    assert.equal(typeof result, 'string', `Unresolved binding: ${value['@path']}`);
    assert.ok(result.length > 0);
  });
});

test('travel fixture preserves three days, nine stops, five navigation buttons and missing-photo index fallbacks', () => {
  assert.equal(surface.dataModel.travel.title, '重庆三日游玩规划');
  assert.deepEqual(surface.dataModel.travel.days.map((day) => day.stops.length), [3, 3, 3]);
  const components = new Map(surface.components.map((component) => [component.id, component]));
  assert.deepEqual(components.get('days').tabs.map((tab) => tab.child), ['day1', 'day2', 'day3']);
  for (let day = 1; day <= 3; day += 1) {
    assert.equal(components.get(`day${day}`).direction, 'horizontal');
    assert.deepEqual(components.get(`day${day}`).children, [1, 2, 3].map((stop) => `d${day}s${stop}`));
  }
  const buttons = surface.components.filter((component) => component.component === 'Button');
  assert.equal(buttons.length, 5);
  for (const button of buttons) {
    assert.equal(button.action.functionCall['@call'], 'openUrl');
    const url = button.action.functionCall.args.url['@path'].slice(1).split('/').reduce((model, key) => model[key], surface.dataModel);
    assert.equal(new URL(url).origin, 'https://uri.amap.com');
  }
  assert.equal(components.get('d1s3_index').text, '03');
  assert.equal(components.get('d3s2_index').text, '02');
  assert.equal(components.get('root').styles.backgroundColor, 'bg_primary');
  assert.equal(components.get('hero').styles.height, 278);
  assert.equal(components.get('cover').styles.positionType, 'absolute');
  assert.equal(components.get('cover').styles.height, 278);
  assert.equal(Object.hasOwn(components.get('cover').styles, 'margin'), false);
  assert.equal(components.get('cover').styles.left, 0);
  assert.equal(components.get('cover').styles.right, 0);
});

test('Web gallery synchronizes the exact Android travel messages', () => {
  execFileSync(process.execPath, [new URL('../scripts/sync-demo.mjs', import.meta.url).pathname]);
  const examples = JSON.parse(readFileSync(new URL('../demo/generated/examples.json', import.meta.url), 'utf8'));
  const travel = examples.find((example) => example.id === 'travel-plan');
  assert.ok(travel);
  assert.deepEqual(travel.messages, fixture.messages);
  assert.equal(travel.name, fixture.name);
  assert.equal(travel.source, 'androidAppForTest/src/main/assets/v1_0/a2ui_pages/travel-plan.json');
});
