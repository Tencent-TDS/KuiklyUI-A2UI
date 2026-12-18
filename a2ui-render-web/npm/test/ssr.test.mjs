import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mount } from '../src/index.js';

test('SDK import is SSR safe and mounting requires a browser', async () => {
  await assert.rejects(mount(null), /requires a browser/);
  assert.equal(globalThis.KuiklyA2UIRuntime, undefined);
});
