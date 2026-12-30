import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { calendarDays, pickerPosition, pickerInputType, pickerInputValue, pickerResultValue } from '../demo/date-time-picker.js';

const fixture = JSON.parse(readFileSync(new URL('../../../androidAppForTest/src/main/assets/v1_0/a2ui_pages/todo-task.json', import.meta.url), 'utf8'));
const [create, update, data] = fixture.messages;
const components = new Map(update.updateComponents.components.map((component) => [component.id, component]));
const model = data.updateDataModel.value;

function resolve(path) {
  return path.slice(1).split('/').reduce((value, key) => value?.[key], model);
}

function checkBindings(value) {
  if (!value || typeof value !== 'object') return;
  if (Object.hasOwn(value, '@path')) {
    assert.ok(value['@path'].startsWith('/task/'));
    assert.notEqual(resolve(value['@path']), undefined);
  }
  for (const child of Object.values(value)) checkBindings(child);
}

test('todo fixture combines all supplied components and data into complete A2UI 1.0 messages', () => {
  assert.equal(fixture.messages.length, 3);
  for (const [index, message] of fixture.messages.entries()) {
    const type = ['createSurface', 'updateComponents', 'updateDataModel'][index];
    assert.deepEqual(Object.keys(message).sort(), [type, 'version']);
    assert.equal(message.version, '1.0');
    assert.equal(message[type].surfaceId, 'gallery-todo-task');
  }
  assert.equal(create.createSurface.catalogId, 'https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json');
  assert.equal(create.createSurface.sendDataModel, true);
  assert.equal(components.size, 13);
  const reached = new Set();
  function walk(id, ancestors = new Set()) {
    assert.ok(components.has(id), `Missing component: ${id}`);
    assert.ok(!ancestors.has(id), `Cyclic component reference: ${id}`);
    reached.add(id);
    const component = components.get(id);
    for (const child of [component.child, ...(component.children ?? [])].filter(Boolean)) walk(child, new Set([...ancestors, id]));
  }
  walk('root');
  assert.equal(reached.size, components.size);
  checkBindings(update.updateComponents.components);
  assert.deepEqual(model, { task: {
    completed: false,
    description: '核对文字层级、控件和边框。',
    dueDate: '2026-12-18',
    id: 'task-demo-01',
    title: '检查模板的浅色与深色效果',
  } });
});

test('todo controls bind to task data and save action uses current values', () => {
  assert.equal(components.get('completed').value['@path'], '/task/completed');
  assert.equal(components.get('due').value['@path'], '/task/dueDate');
  assert.equal(components.get('due').enableDate, true);
  assert.ok(!components.get('due').enableTime);
  const event = components.get('save').action.event;
  assert.equal(event.name, 'save_task');
  assert.deepEqual(event.context, {
    completed: { '@path': '/task/completed' },
    dueDate: { '@path': '/task/dueDate' },
    id: { '@path': '/task/id' },
  });
  assert.equal(components.get('root').styles.backgroundColor, 'bg_primary');
  assert.equal(components.get('root').styles.borderColor, 'card_border');
  assert.equal(components.get('controls').styles.backgroundColor, 'table_stripe_bg');
  assert.equal(components.get('title').styles.color, 'brand_primary');
});

test('Web gallery synchronizes the exact Android todo messages', () => {
  execFileSync(process.execPath, [new URL('../scripts/sync-demo.mjs', import.meta.url).pathname]);
  const examples = JSON.parse(readFileSync(new URL('../demo/generated/examples.json', import.meta.url), 'utf8'));
  const todo = examples.find((example) => example.id === 'todo-task');
  assert.ok(todo);
  assert.deepEqual(todo.messages, fixture.messages);
  assert.equal(todo.name, fixture.name);
  assert.equal(todo.source, 'androidAppForTest/src/main/assets/v1_0/a2ui_pages/todo-task.json');
});

test('date picker preserves date-only values and supports changed and cleared dates', () => {
  const request = { enableDate: true, enableTime: false, value: '2026-12-18' };
  assert.equal(pickerInputType(request), 'date');
  assert.equal(pickerInputValue(request.value, 'date'), '2026-12-18');
  assert.equal(pickerResultValue('2026-12-18', request), '2026-12-18');
  assert.equal(pickerResultValue('2026-12-20', request), '2026-12-20');
  assert.equal(pickerResultValue('', request), '');
});

test('date picker preserves unchanged ISO timestamps and converts local changes to ISO', () => {
  const request = { enableDate: true, enableTime: true, value: '2026-12-18T10:15:00Z' };
  assert.equal(pickerInputType(request), 'datetime-local');
  assert.equal(pickerResultValue(pickerInputValue(request.value, 'datetime-local'), request), request.value);
  assert.equal(pickerResultValue('2026-12-20T10:30', request), new Date('2026-12-20T10:30').toISOString());
  assert.equal(pickerInputType({ enableDate: false, enableTime: true }), 'time');
  assert.equal(pickerInputValue('2026-12-18T10:15:00Z', 'time'), '10:15:00');
});

test('calendar uses Monday-first weeks and includes leap days and year boundaries', () => {
  const december = calendarDays('2026-12');
  assert.equal(december.length, 42);
  assert.equal(december[0], '2026-11-30');
  assert.equal(december.at(-1), '2027-01-10');
  assert.equal(new Set(december).size, 42);
  assert.ok(calendarDays('2024-02').includes('2024-02-29'));
  assert.ok(!calendarDays('2026-02').includes('2026-02-29'));
});

test('calendar anchors below, flips above and clamps to viewport edges', () => {
  const size = { width: 304, height: 326 };
  assert.deepEqual(pickerPosition({ left: 100, top: 200, bottom: 240 }, size, { width: 1280, height: 900 }), { left: 100, top: 246, placement: 'bottom' });
  assert.deepEqual(pickerPosition({ left: 100, top: 500, bottom: 540 }, size, { width: 1280, height: 650 }), { left: 100, top: 168, placement: 'top' });
  assert.equal(pickerPosition({ left: 1100, top: 200, bottom: 240 }, size, { width: 1280, height: 900 }).left, 968);
  assert.equal(pickerPosition({ left: -20, top: 200, bottom: 240 }, size, { width: 1280, height: 900 }).left, 8);
});
