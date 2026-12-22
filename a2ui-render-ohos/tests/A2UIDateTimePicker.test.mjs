import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { stripTypeScriptTypes } from 'node:module';
import test from 'node:test';
import vm from 'node:vm';

const source = readFileSync(new URL('../src/main/ets/A2UISurfaceView.ets', import.meta.url), 'utf8');
const start = source.indexOf('interface A2UIPickerConfig {');
const end = source.indexOf('// endregion', start);
assert.ok(start >= 0 && end > start, 'Production picker helper region must exist');
const javascript = stripTypeScriptTypes(source.slice(start, end));

for (const zone of ['UTC', 'Asia/Shanghai', 'America/New_York']) {
  test(`production picker helpers and mocked dialogs in ${zone}`, () => {
    const previousZone = process.env.TZ;
    process.env.TZ = zone;
    try {
      let dateDialog = null;
      let timeDialog = null;
      const context = vm.createContext({
        Date,
        DatePickerDialog: { show: options => { dateDialog = options; } },
        TimePickerDialog: { show: options => { timeDialog = options; } }
      });
      vm.runInContext(javascript, context);
      const config = (value, enableDate, enableTime, min = '', max = '') => ({
        tag: 7, value, enableDate, enableTime, label: '', min, max, dslInstanceId: ''
      });
      const parse = context.parseA2UIPickerValue;
      const format = (options, year = 2026, month = 6, day = 8, hour = 9, minute = 30) =>
        context.formatA2UIPickerValue(context.initialA2UIPickerValue(options), year, month, day, hour, minute);
      for (const invalid of [
        '2025-02-29', '2026-13-08', '2026-04-31', '0000-01-01', '24:00:00', '09:60:00',
        '09:30:60', '09:30:42+24:00', '09:30:42+08:60', '2026-06-08T',
        '2026-06-08TT09:30', '09:30:00\n', '2026-06-08\n', 'garbage'
      ]) assert.equal(parse(invalid), null, invalid);
      assert.equal(parse('2024-02-29').day, 29);
      assert.equal(parse('09:30:42.123456-05:30').hour, 9);
      assert.equal(parse('09:30:42.123456-05:30').zone, '-05:30');
      for (const [options, expected] of [
        [config('', true, false), '2026-06-08'],
        [config('', false, true), '09:30:00'],
        [config('', true, true), '2026-06-08T09:30:00'],
        [config('2026-06-08T09:30:42.123456-05:30', true, false), '2026-06-08'],
        [config('2026-06-08T09:30:42.123456-05:30', false, true), '09:30:42.123456-05:30'],
        [config('2026-06-08T09:30:42.123456-05:30', true, true), '2026-06-08T09:30:42.123456-05:30'],
        [config('2026-06-08T09:30', true, true), '2026-06-08T09:30']
      ]) assert.equal(format(options), expected);
      assert.equal(format(config('2026-06-08T09:30:42.123456-05:30', true, true), 2026, 6, 9, 10, 31),
        '2026-06-09T10:31:42.123456-05:30');
      for (const [value, options, expected] of [
        ['10:00:42.123456', config('', false, true, '10:00:42.123455', '10:00:42.123456'), true],
        ['10:00:42.123457', config('', false, true, '10:00:42.123455', '10:00:42.123456'), false],
        ['10:00:00.1000000000000000000000001', config('', false, true, '', '10:00:00.1'), false],
        ['2026-06-08T10:11:42.123+08:00', config('', true, true, '2026-06-08T02:11:42.123Z', '2026-06-08T02:11:42.123Z'), true],
        ['2026-06-08T00:30:00+08:00', config('', true, true, '2026-06-07T16:30:00Z', '2026-06-07T16:30:00Z'), true],
        ['2026-06-08', config('', true, false, '2026-06-08T23:59:59Z', '2026-06-08T00:00:00-10:00'), true],
        ['10:00:00', config('', false, true, '10:00:00Z', '10:00:00Z'), true],
        ['10:00:00', config('', false, true, 'invalid', ''), true]
      ]) assert.equal(context.isA2UIPickerValueInRange(value, options), expected, value);

      let results = [];
      context.showA2UIDateTimePickerFromConfig(config('09:30:42.123-05:30', false, true),
        (tag, value) => results.push([tag, value]));
      assert.equal(timeDialog.selected.getHours(), 9);
      assert.equal(timeDialog.selected.getMinutes(), 30);
      assert.equal(results.length, 0);
      timeDialog.onAccept({ minute: 31 });
      assert.equal(results[0][1], '09:31:42.123-05:30');
      results = [];
      context.showA2UIDateTimePickerFromConfig(config('09:30:42.123-05:30', false, true),
        (_tag, value) => results.push(value));
      timeDialog.onAccept({});
      assert.equal(results[0], '09:30:42.123-05:30');
      results = [];
      dateDialog = null;
      timeDialog = null;
      context.showA2UIDateTimePickerFromConfig(config('2026-06-08T09:30:42.123+08:00', true, true),
        (_tag, value) => results.push(value));
      assert.equal(timeDialog, null);
      assert.equal(results.length, 0);
      dateDialog.onDateAccept(new Date(2026, 5, 9));
      assert.equal(results.length, 0);
      assert.equal(timeDialog.selected.getHours(), 9);
      timeDialog.onAccept({ hour: 10, minute: 31 });
      assert.equal(results[0], '2026-06-09T10:31:42.123+08:00');
      results = [];
      context.showA2UIDateTimePickerFromConfig(config('09:30:42.123', false, true, '10:00:00'),
        (_tag, value) => results.push(value));
      timeDialog.onAccept({ hour: 9, minute: 31 });
      assert.equal(results.length, 0);
      for (const options of [
        config('', false, false), config('', false, true, '12:00', '10:00'),
        config('', true, false, '2026-06-09', '2026-06-08')
      ]) {
        dateDialog = null;
        timeDialog = null;
        context.showA2UIDateTimePickerFromConfig(options, () => results.push('unexpected'));
        assert.equal(dateDialog, null);
        assert.equal(timeDialog, null);
      }
      dateDialog = null;
      context.showA2UIDateTimePickerFromConfig(config('2026-06-08', true, false, '2026-06-07', '2026-06-09'), () => {});
      assert.equal(dateDialog.start.getDate(), 7);
      assert.equal(dateDialog.end.getDate(), 9);
    } finally {
      if (previousZone === undefined) delete process.env.TZ;
      else process.env.TZ = previousZone;
    }
  });
}
