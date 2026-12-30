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

const pad = (value) => String(value).padStart(2, '0');
const dateKey = (date) => `${String(date.getUTCFullYear()).padStart(4, '0')}-${pad(date.getUTCMonth() + 1)}-${pad(date.getUTCDate())}`;
const utcDate = (value) => new Date(`${value}T00:00:00Z`);
const todayKey = () => {
  const today = new Date();
  return `${today.getFullYear()}-${pad(today.getMonth() + 1)}-${pad(today.getDate())}`;
};

export function calendarDays(month) {
  const first = utcDate(`${month}-01`);
  first.setUTCDate(1 - (first.getUTCDay() + 6) % 7);
  return Array.from({ length: 42 }, (_, index) => {
    const day = new Date(first);
    day.setUTCDate(first.getUTCDate() + index);
    return dateKey(day);
  });
}

export function pickerPosition(anchor, size, viewport) {
  const margin = 8;
  const gap = 6;
  const below = viewport.height - anchor.bottom - margin - gap;
  const above = anchor.top - margin - gap;
  const placement = below >= size.height || below >= above ? 'bottom' : 'top';
  return {
    left: Math.max(margin, Math.min(anchor.left, viewport.width - size.width - margin)),
    top: Math.max(margin, Math.min(placement === 'bottom' ? anchor.bottom + gap : anchor.top - size.height - gap, viewport.height - size.height - margin)),
    placement,
  };
}

export function createDateTimePicker(surface, container) {
  let active;
  let lastAnchor;
  let anchorTime = 0;
  let destroyed = false;
  function rememberAnchor(event) {
    const path = event.composedPath().filter((node) => node instanceof HTMLElement && node !== container && container.contains(node));
    lastAnchor = path.find((node) => {
      const style = getComputedStyle(node);
      return parseFloat(style.borderTopWidth) > 0 && node.getBoundingClientRect().width > 0;
    }) ?? path.find((node) => node.id);
    anchorTime = performance.now();
  }
  container.addEventListener('click', rememberAnchor, true);
  function close(restoreFocus = false) {
    if (!active) return;
    const { popup, anchor, cleanup } = active;
    active = undefined;
    if (restoreFocus && anchor.isConnected) anchor.focus({ preventScroll: true });
    cleanup();
    popup.remove();
  }
  function cancel(restoreFocus = false) {
    if (!active) return;
    surface.cancelPicker(active.request.tag, active.request.token);
    close(restoreFocus);
  }
  return {
    cancel() { cancel(); lastAnchor = undefined; },
    destroy() {
      cancel();
      destroyed = true;
      lastAnchor = undefined;
      container.removeEventListener('click', rememberAnchor, true);
    },
    show(request) {
      if (destroyed) throw new Error('日期选择宿主已销毁');
      if (!request || !Number.isInteger(request.tag) || typeof request.token !== 'string' || !request.token ||
          typeof request.enableDate !== 'boolean' || typeof request.enableTime !== 'boolean' ||
          typeof request.value !== 'string' || typeof request.label !== 'string' ||
          (request.min != null && typeof request.min !== 'string') || (request.max != null && typeof request.max !== 'string')) {
        throw new Error('日期选择请求字段错误');
      }
      const anchor = lastAnchor;
      lastAnchor = undefined;
      if (!anchor?.isConnected || performance.now() - anchorTime > 1000) {
        surface.cancelPicker(request.tag, request.token);
        throw new Error('日期选择请求缺少有效控件锚点');
      }
      cancel();
      const popup = document.createElement('div');
      popup.className = 'date-time-picker';
      popup.dataset.colorMode = request.colorMode === 'dark' ? 'dark' : 'light';
      popup.setAttribute('role', 'dialog');
      popup.setAttribute('aria-modal', 'false');
      popup.setAttribute('aria-label', request.label || '选择日期时间');
      popup.innerHTML = '<form><h2></h2><section class="picker-calendar"><div class="picker-month"><button type="button" aria-label="上个月">‹</button><strong aria-live="polite"></strong><button type="button" aria-label="下个月">›</button></div><div class="picker-weekdays" aria-hidden="true"><span>一</span><span>二</span><span>三</span><span>四</span><span>五</span><span>六</span><span>日</span></div><div class="picker-days" role="group" aria-label="日历"></div></section><label class="picker-time">时间<input type="time" aria-label="时间值" step="any"></label><p class="note" hidden>此组件未启用日期或时间选择。</p><div class="picker-actions"><button type="button" data-today>今天</button><button type="button" data-clear>清除</button><button type="button" data-cancel>取消</button><button type="submit" class="primary">确认</button></div></form>';
      popup.querySelector('h2').textContent = request.label || '选择日期时间';
      const type = pickerInputType(request);
      const initial = pickerInputValue(request.value, type);
      const boundDate = (value) => pickerInputValue(value, request.enableTime ? 'datetime-local' : 'date').slice(0, 10);
      const minDate = boundDate(request.min);
      const maxDate = boundDate(request.max);
      let selectedDate = request.enableDate ? initial.slice(0, 10) : '';
      let focusedDate = selectedDate || todayKey();
      if (minDate && focusedDate < minDate) focusedDate = minDate;
      if (maxDate && focusedDate > maxDate) focusedDate = maxDate;
      let month = focusedDate.slice(0, 7);
      const time = popup.querySelector('input');
      time.value = pickerInputValue(initial, 'time') || '00:00';
      const allowed = (day) => day >= '0001-01-01' && day <= '9999-12-31' && (!minDate || day >= minDate) && (!maxDate || day <= maxDate);
      const enabled = request.enableDate || request.enableTime;
      popup.querySelector('.picker-calendar').hidden = !request.enableDate;
      popup.querySelector('.picker-time').hidden = !request.enableTime;
      popup.querySelector('p').hidden = enabled;
      popup.querySelector('[type="submit"]').hidden = !request.enableTime;
      popup.querySelector('[type="submit"]').disabled = !enabled;
      popup.querySelector('[data-clear]').hidden = !enabled;
      const today = popup.querySelector('[data-today]');
      today.hidden = !request.enableDate;
      today.disabled = !allowed(todayKey());
      function updateTimeBounds() {
        const applies = (bound) => !request.enableDate || boundDate(bound) === selectedDate;
        time.min = applies(request.min) ? pickerInputValue(request.min, 'time') : '';
        time.max = applies(request.max) ? pickerInputValue(request.max, 'time') : '';
      }
      function commit(value) {
        surface.pickerResult(request.tag, pickerResultValue(value, request), request.token);
        close(true);
      }
      function choose(day) {
        if (!allowed(day)) return;
        selectedDate = focusedDate = day;
        month = day.slice(0, 7);
        if (!request.enableTime) commit(day);
        else { renderCalendar(); updateTimeBounds(); }
      }
      function shiftMonth(amount) {
        const date = utcDate(`${month}-01`);
        date.setUTCMonth(date.getUTCMonth() + amount);
        const next = dateKey(date).slice(0, 7);
        if (next < '0001-01' || next > '9999-12' || (minDate && next < minDate.slice(0, 7)) || (maxDate && next > maxDate.slice(0, 7))) return;
        month = next;
        focusedDate = calendarDays(month).find((day) => day.startsWith(month) && allowed(day));
        renderCalendar();
      }
      function renderCalendar(focus = false) {
        popup.querySelector('.picker-month strong').textContent = `${Number(month.slice(0, 4))}年${Number(month.slice(5))}月`;
        const previous = popup.querySelector('[aria-label="上个月"]');
        const next = popup.querySelector('[aria-label="下个月"]');
        previous.disabled = month === '0001-01' || Boolean(minDate && month <= minDate.slice(0, 7));
        next.disabled = month === '9999-12' || Boolean(maxDate && month >= maxDate.slice(0, 7));
        const days = calendarDays(month).map((day) => {
          const button = document.createElement('button');
          button.type = 'button';
          button.textContent = String(Number(day.slice(-2)));
          button.dataset.date = day;
          button.dataset.outside = String(!day.startsWith(month));
          button.setAttribute('aria-label', day);
          button.setAttribute('aria-pressed', String(day === selectedDate));
          if (day === todayKey()) button.setAttribute('aria-current', 'date');
          button.disabled = !allowed(day);
          button.tabIndex = day === focusedDate ? 0 : -1;
          button.onclick = () => choose(day);
          button.onkeydown = (event) => {
            const date = utcDate(day);
            const deltas = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7, Home: -(date.getUTCDay() + 6) % 7, End: 6 - (date.getUTCDay() + 6) % 7 };
            if (event.key === 'PageUp' || event.key === 'PageDown') {
              event.preventDefault();
              shiftMonth(event.key === 'PageUp' ? -1 : 1);
              popup.querySelector(`[data-date="${focusedDate}"]`)?.focus({ preventScroll: true });
            } else if (event.key in deltas) {
              event.preventDefault();
              date.setUTCDate(date.getUTCDate() + deltas[event.key]);
              const target = dateKey(date);
              if (!allowed(target)) return;
              focusedDate = target;
              month = target.slice(0, 7);
              renderCalendar(true);
            }
          };
          return button;
        });
        popup.querySelector('.picker-days').replaceChildren(...days);
        if (focus) popup.querySelector(`[data-date="${focusedDate}"]`)?.focus({ preventScroll: true });
      }
      popup.querySelector('[aria-label="上个月"]').onclick = () => shiftMonth(-1);
      popup.querySelector('[aria-label="下个月"]').onclick = () => shiftMonth(1);
      today.onclick = () => choose(todayKey());
      popup.querySelector('[data-clear]').onclick = () => commit('');
      popup.querySelector('[data-cancel]').onclick = () => cancel(true);
      popup.querySelector('form').onsubmit = (event) => {
        event.preventDefault();
        if (!enabled || !time.value || !time.reportValidity()) return;
        if (request.enableDate && !allowed(selectedDate)) return;
        commit(request.enableDate ? `${selectedDate}T${time.value}` : time.value);
      };
      function position() {
        if (!anchor.isConnected) { cancel(); return; }
        const rect = anchor.getBoundingClientRect();
        if (rect.bottom <= 0 || rect.top >= innerHeight || rect.right <= 0 || rect.left >= innerWidth) { cancel(); return; }
        const location = pickerPosition(rect, popup.getBoundingClientRect(), { width: innerWidth, height: innerHeight });
        popup.style.left = `${location.left}px`;
        popup.style.top = `${location.top}px`;
        popup.dataset.placement = location.placement;
      }
      const outside = (event) => { if (!popup.contains(event.target)) cancel(); };
      const escape = (event) => { if (event.key === 'Escape') { event.preventDefault(); cancel(true); } };
      const focusOutside = (event) => { if (!popup.contains(event.target) && !anchor.contains(event.target)) cancel(); };
      const resizeObserver = new ResizeObserver(position);
      const removalObserver = new MutationObserver(() => { if (!anchor.isConnected) cancel(); });
      const oldTabIndex = anchor.getAttribute('tabindex');
      anchor.tabIndex = -1;
      active = { popup, anchor, request, cleanup() {
        document.removeEventListener('pointerdown', outside, true);
        document.removeEventListener('keydown', escape, true);
        document.removeEventListener('focusin', focusOutside);
        window.removeEventListener('scroll', position, true);
        window.removeEventListener('resize', position);
        resizeObserver.disconnect();
        removalObserver.disconnect();
        if (oldTabIndex === null) anchor.removeAttribute('tabindex');
        else anchor.setAttribute('tabindex', oldTabIndex);
      } };
      renderCalendar();
      updateTimeBounds();
      document.body.append(popup);
      position();
      if (!active) return;
      document.addEventListener('pointerdown', outside, true);
      document.addEventListener('keydown', escape, true);
      document.addEventListener('focusin', focusOutside);
      window.addEventListener('scroll', position, true);
      window.addEventListener('resize', position);
      resizeObserver.observe(anchor);
      removalObserver.observe(container, { childList: true, subtree: true });
      (request.enableDate ? popup.querySelector(`[data-date="${focusedDate}"]`) : request.enableTime ? time : popup.querySelector('[data-cancel]'))?.focus({ preventScroll: true });
    },
  };
}
