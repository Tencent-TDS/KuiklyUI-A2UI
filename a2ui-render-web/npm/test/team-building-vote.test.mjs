import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createTeamBuildingVoteDemo } from '../demo/team-building-vote.js';

const fixture = JSON.parse(readFileSync(new URL('../../../androidAppForTest/src/main/assets/v1_0/a2ui_pages/team-building-vote.json', import.meta.url), 'utf8'));
const create = fixture.messages[0].createSurface;
const event = (name, surfaceId = create.surfaceId, pollId = create.surfaceId) => ({ surfaceId, action: { version: '1.0', action: { name, context: { pollId } } } });

function setup(messages = fixture.messages) {
  const updates = [];
  const notices = [];
  const demo = createTeamBuildingVoteDemo(messages, (message) => updates.push(message), (message, rules) => notices.push({ message, rules }));
  return { demo, updates, notices };
}

test('fixture merges all components and data in a V1.0 surface with resolvable bindings', () => {
  assert.equal(fixture.messages.length, 1);
  assert.equal(fixture.messages[0].version, '1.0');
  assert.equal(create.catalogId, 'kuikly_a2ui_catalog_v1_0.json');
  assert.equal(create.sendDataModel, true);
  assert.equal(create.components.length, 31);
  const ids = new Set(create.components.map((component) => component.id));
  assert.equal(ids.size, 31);
  for (const component of create.components) {
    for (const child of [...(component.children ?? []), ...(component.child ? [component.child] : []), ...(component.tabs ?? []).map((tab) => tab.child)]) assert.ok(ids.has(child), child);
  }
  function checkBindings(value) {
    if (!value || typeof value !== 'object') return;
    if (value['@path']) assert.notEqual(create.dataModel[value['@path'].slice(1)], undefined, value['@path']);
    for (const child of Object.values(value)) checkBindings(child);
  }
  checkBindings(create.components);
  assert.equal(create.dataModel.results[0].points.reduce((sum, point) => sum + point.y, 0), 128);
  assert.equal(create.dataModel.slices.reduce((sum, slice) => sum + slice.value, 0), 128);
});

test('every choice increments matching chart values and rejects repeat submissions', () => {
  for (const [index, option] of ['dali', 'sanya', 'chengdu', 'moganshan'].entries()) {
    const { demo, updates, notices } = setup();
    demo.syncDataModel({ ...create.dataModel, selectedOptions: [option] });
    assert.equal(demo.handleAction(event('submit_vote')), true);
    assert.equal(updates.length, 1);
    assert.equal(updates[0].version, '1.0');
    assert.equal(updates[0].updateDataModel.surfaceId, create.surfaceId);
    const next = updates[0].updateDataModel.value;
    assert.equal(next.participants, '129');
    assert.equal(next.totalVotesText, '共 129 票 · 刚刚更新');
    assert.equal(next.submitLabel, '已提交投票');
    for (let i = 0; i < 4; i += 1) {
      const expected = create.dataModel.slices[i].value + (i === index ? 1 : 0);
      assert.equal(next.results[0].points[i].y, expected);
      assert.equal(next.slices[i].value, expected);
    }
    demo.syncDataModel(next);
    demo.handleAction(event('submit_vote'));
    assert.equal(updates.length, 1);
    assert.equal(notices.at(-1).message, '你已提交投票，请勿重复投票');
  }
  assert.equal(create.dataModel.participants, '128');
});

test('empty, unknown and multiple selections are rejected and can then be corrected', () => {
  for (const selectedOptions of [[], ['unknown'], ['dali', 'sanya']]) {
    const { demo, updates, notices } = setup();
    demo.syncDataModel({ ...create.dataModel, selectedOptions });
    demo.handleAction(event('submit_vote'));
    assert.equal(updates.length, 0);
    assert.equal(notices.at(-1).message, '请先选择一个选项再提交');
    demo.syncDataModel(create.dataModel);
    demo.handleAction(event('submit_vote'));
    assert.equal(updates.length, 1);
  }
});

test('rules, foreign events and other demos cannot change vote counts', () => {
  const { demo, updates, notices } = setup();
  assert.equal(demo.handleAction(event('view_vote_rules')), true);
  assert.equal(notices[0].rules, true);
  assert.match(notices[0].message, /本地 Demo/);
  assert.equal(demo.handleAction(event('other')), false);
  assert.equal(demo.handleAction(event('submit_vote', 'other')), false);
  assert.equal(demo.handleAction(event('submit_vote', create.surfaceId, 'other')), false);
  assert.equal(updates.length, 0);
  assert.equal(setup([]).demo, null);
  assert.equal(setup([{ version: '1.0', createSurface: { surfaceId: 'other' } }]).demo, null);
});

test('restoring creates a fresh vote session with the original counts', () => {
  const first = setup();
  first.demo.handleAction(event('submit_vote'));
  const restored = setup();
  restored.demo.handleAction(event('submit_vote'));
  assert.equal(restored.updates[0].updateDataModel.value.participants, '129');
});
