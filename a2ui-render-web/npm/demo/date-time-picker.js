export function pickerInputType(request) {
  return request.enableDate ? request.enableTime ? 'datetime-local' : 'date' : 'time';
}

export function pickerInputValue(value, type) {
  if (!value) return '';
  if (type === 'date') return /^\d{4}-\d{2}-\d{2}/.exec(value)?.[0] ?? '';
  if (type === 'time') return /(?:^|T)(\d{2}:\d{2}(?::\d{2}(?:\.\d+)?)?)/.exec(value)?.[1] ?? '';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '';
  const pad = (part) => String(part).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

export function pickerResultValue(value, request) {
  if (!value) return '';
  const type = pickerInputType(request);
  if (value === pickerInputValue(request.value, type)) return request.value;
  if (type !== 'datetime-local') return value;
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) throw new Error('无效的日期时间');
  return date.toISOString();
}

export function createDateTimePicker(surface) {
  let active;
  function close() {
    if (!active) return;
    active.dialog.close();
    active.dialog.remove();
    active = undefined;
  }
  function cancel() {
    if (!active) return;
    surface.cancelPicker(active.request.tag, active.request.token);
    close();
  }
  return {
    cancel,
    show(request) {
      if (!request || !Number.isInteger(request.tag) || typeof request.token !== 'string' || !request.token ||
          typeof request.enableDate !== 'boolean' || typeof request.enableTime !== 'boolean' ||
          typeof request.value !== 'string' || typeof request.label !== 'string' ||
          (request.min != null && typeof request.min !== 'string') || (request.max != null && typeof request.max !== 'string')) {
        throw new Error('日期选择请求字段错误');
      }
      cancel();
      const dialog = document.createElement('dialog');
      dialog.className = 'date-time-picker';
      dialog.setAttribute('aria-label', request.label || '选择日期时间');
      dialog.innerHTML = '<form><h2></h2><label>日期时间值<input aria-label="日期时间值" step="any" autofocus></label><p class="note" hidden>此组件未启用日期或时间选择。</p><div class="picker-actions"><button type="button" data-clear>清除</button><button type="button" data-cancel>取消</button><button type="submit" class="primary">确认</button></div></form>';
      dialog.querySelector('h2').textContent = request.label || '选择日期时间';
      const input = dialog.querySelector('input');
      const type = pickerInputType(request);
      const enabled = request.enableDate || request.enableTime;
      input.type = type;
      input.value = pickerInputValue(request.value, type);
      input.min = pickerInputValue(request.min, type);
      input.max = pickerInputValue(request.max, type);
      dialog.querySelector('label').hidden = !enabled;
      dialog.querySelector('p').hidden = enabled;
      dialog.querySelector('[type="submit"]').disabled = !enabled;
      dialog.querySelector('[data-clear]').hidden = !enabled;
      dialog.querySelector('[data-clear]').onclick = () => { input.value = ''; input.focus(); };
      dialog.querySelector('[data-cancel]').onclick = cancel;
      dialog.oncancel = (event) => { event.preventDefault(); cancel(); };
      dialog.querySelector('form').onsubmit = (event) => {
        event.preventDefault();
        if (!enabled || !input.reportValidity()) return;
        surface.pickerResult(request.tag, pickerResultValue(input.value, request), request.token);
        close();
      };
      active = { dialog, request };
      document.body.append(dialog);
      dialog.showModal();
    },
  };
}
