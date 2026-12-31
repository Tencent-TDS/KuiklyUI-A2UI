import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';

const fixture = JSON.parse(readFileSync(new URL('../../../androidAppForTest/src/main/assets/v1_0/a2ui_pages/contact-form.json', import.meta.url), 'utf8'));
const [create, update, data] = fixture.messages;
const components = new Map(update.updateComponents.components.map((component) => [component.id, component]));

test('contact form fixture combines the supplied UI tree and empty form data into A2UI 1.0 messages', () => {
  assert.equal(fixture.name, '填写联系信息');
  assert.equal(fixture.messages.length, 3);
  for (const [index, message] of fixture.messages.entries()) {
    const type = ['createSurface', 'updateComponents', 'updateDataModel'][index];
    assert.deepEqual(Object.keys(message).sort(), [type, 'version']);
    assert.equal(message.version, '1.0');
    assert.equal(message[type].surfaceId, 'gallery-contact-form');
  }
  assert.equal(create.createSurface.catalogId, 'kuikly_a2ui_catalog_v1_0.json');
  assert.equal(components.get('root').component, 'Card');
  assert.equal(components.get('title').text, '填写联系信息');
  assert.deepEqual(components.get('name_field').value, { '@path': '/form/name' });
  assert.deepEqual(components.get('email_field').value, { '@path': '/form/email' });
  assert.deepEqual(components.get('notes_field').value, { '@path': '/form/notes' });
  assert.equal(components.get('submit').action.event.name, 'submit_contact_form');
  assert.deepEqual(data.updateDataModel.value, { form: { email: '', name: '', notes: '' } });
});

test('Web gallery synchronizes the exact Android contact form messages', () => {
  execFileSync(process.execPath, [new URL('../scripts/sync-demo.mjs', import.meta.url).pathname]);
  const examples = JSON.parse(readFileSync(new URL('../demo/generated/examples.json', import.meta.url), 'utf8'));
  const contact = examples.find((example) => example.id === 'contact-form');
  assert.ok(contact);
  assert.deepEqual(contact.messages, fixture.messages);
  assert.equal(contact.name, fixture.name);
  assert.equal(contact.source, 'androidAppForTest/src/main/assets/v1_0/a2ui_pages/contact-form.json');
});
