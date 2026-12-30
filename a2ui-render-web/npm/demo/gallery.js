import { mount } from '/dist/index.js';
import { createTeamBuildingVoteDemo } from './team-building-vote.js';
import { createDateTimePicker } from './date-time-picker.js';

const el = (id) => document.getElementById(id);
const events = [];
let surface;
let selected;
let voteDemo;
let dateTimePicker;
let failures = 0;
let desiredHeight = 620;
let heightFrame;
let stopWatching;
let examples = [];

function status(text, error = false) {
  el('status').textContent = text;
  el('status').dataset.error = String(error);
}

function log(type, value) {
  events.push({ type, value });
  if (events.length > 60) events.shift();
  el('events').textContent = JSON.stringify(events, null, 2);
  if (type === 'error') {
    failures += 1;
    status(String(value), true);
  }
}

function fitHeight(height) {
  if (!Number.isFinite(height) || height <= 0) return;
  desiredHeight = Math.max(120, Math.ceil(height));
  el('height').textContent = `内容高度 ${Math.ceil(height)} px`;
  cancelAnimationFrame(heightFrame);
  heightFrame = requestAnimationFrame(() => {
    if (!surface) return;
    if (el('card-host').clientHeight !== desiredHeight) {
      el('card-host').style.height = `${desiredHeight}px`;
      surface.resize(el('card-host').clientWidth, desiredHeight);
    }
  });
}

function messagesFromJson(text) {
  const json = JSON.parse(text);
  const messages = Array.isArray(json) ? json : json?.messages;
  if (!Array.isArray(messages) || messages.length === 0 || messages.some((message) => !message || typeof message !== 'object' || Array.isArray(message) || message.version !== '1.0')) {
    throw new Error('请输入非空 A2UI 1.0 messages 数组，或含 messages 的示例对象');
  }
  return messages;
}

function renderJson() {
  let messages;
  try { messages = messagesFromJson(el('json').value); } catch (error) { log('error', error.message); return; }
  const chart = messages.flatMap((message) => message.updateComponents?.components ?? message.createSurface?.components ?? []).find((component) => component.component === 'Chart');
  el('chart-action-control').hidden = !chart;
  el('chart-action').checked = Boolean(chart?.action);
  failures = 0;
  status(`已提交 ${messages.length} 条消息，等待 Kuikly 布局…`);
  try {
    dateTimePicker?.cancel();
    surface.reset();
    voteDemo = createTeamBuildingVoteDemo(messages,
      (message) => {
        log('voteUpdate', message);
        surface.applyMessages([message]);
      },
      (message, rules = false) => {
        log('vote', message);
        status(message);
        if (rules) window.alert(message);
      });
    surface.applyMessages(messages);
    surface.finishStream();
  } catch (error) { log('error', error.message); }
  stopWatching?.();
  const observer = new MutationObserver(checkContent);
  const timeout = setTimeout(() => {
    stopWatching();
    if (failures === 0) status('消息已提交，暂无可见内容；请检查协议与资源或查看事件日志', true);
  }, 3000);
  stopWatching = () => { observer.disconnect(); clearTimeout(timeout); };
  function checkContent() {
    if (failures !== 0) { stopWatching(); return; }
    if (el('card-host').querySelector('.kuikly-a2ui-root')?.textContent?.trim()) {
      stopWatching();
      status('卡片已渲染，可在卡片中操作并查看事件日志');
    }
  }
  observer.observe(el('card-host'), { childList: true, subtree: true, characterData: true });
  checkContent();
}

function choose(example) {
  selected = example;
  for (const button of el('examples').querySelectorAll('button')) button.setAttribute('aria-pressed', String(button.dataset.id === example.id));
  el('card-title').textContent = example.label;
  el('card-summary').textContent = example.summary;
  el('source').textContent = `语料来源：${example.source}`;
  el('json').value = JSON.stringify(example.messages, null, 2);
  el('resource-note').hidden = !example.messages.some((message) => JSON.stringify(message).includes('images.unsplash.com'));
  history.replaceState(null, '', `?card=${encodeURIComponent(example.id)}`);
  renderJson();
}

try {
  const response = await fetch('/demo/generated/examples.json');
  if (!response.ok) throw new Error('示例语料未同步，请在 npm 目录执行 npm run demo');
  examples = await response.json();
  const manifestResponse = await fetch('/dist/manifest.json');
  if (!manifestResponse.ok) throw new Error('SDK尚未构建，请执行 npm run build');
  const manifest = await manifestResponse.json();
  el('version').textContent = `Kuikly ${manifest.coreCoordinate.split(':').at(-1)} · ${manifest.mavenChannel}`;
  for (const example of examples) {
    const button = document.createElement('button');
    button.dataset.id = example.id;
    button.disabled = true;
    button.setAttribute('aria-pressed', 'false');
    const title = document.createElement('strong');
    title.textContent = example.label;
    const subtitle = document.createElement('span');
    subtitle.textContent = example.summary;
    button.append(title, subtitle);
    button.onclick = () => choose(example);
    el('examples').append(button);
  }
  surface = await mount(el('card-host'), {
    autoResize: false,
    onReady: () => log('ready', 'Kuikly Web renderer'),
    onAction: (event) => {
      log('action', event);
      try { voteDemo?.handleAction(event); } catch (error) { log('error', error.message); }
    },
    onDataModelChanged: (event) => {
      log('dataModelChanged', event);
      voteDemo?.syncDataModel(event.snapshot);
    },
    onOpenUrl: (url) => {
      try {
        const target = new URL(url);
        if (!['https:', 'http:'].includes(target.protocol)) throw new Error('导航仅支持 HTTP/HTTPS 链接');
        log('openUrl', url);
        window.open(target.href, '_blank', 'noopener,noreferrer');
      } catch (error) { log('error', error.message); }
    },
    onHostRequest: (method, payload) => {
      if (method !== 'showDateTimePicker') throw new Error(`Unsupported host request: ${method}`);
      const request = JSON.parse(payload);
      log('hostRequest', { method, ...request });
      dateTimePicker.show(request);
      return null;
    },
    onError: (error) => log('error', error.message),
    onContentHeightChanged: fitHeight,
  });
  dateTimePicker = createDateTimePicker(surface, el('card-host'));
  for (const button of el('examples').querySelectorAll('button')) button.disabled = false;
  el('render').disabled = false;
  el('restore').disabled = false;
  const card = new URLSearchParams(location.search).get('card');
  choose(examples.find((example) => example.id === card) ?? examples[0]);
  el('render').onclick = renderJson;
  el('restore').onclick = () => choose(selected);
  el('chart-action').onchange = () => {
    try {
      const messages = messagesFromJson(el('json').value);
      const components = messages.flatMap((message) => message.updateComponents?.components ?? message.createSurface?.components ?? []);
      for (const chart of components.filter((component) => component.component === 'Chart')) {
        if (el('chart-action').checked) chart.action = { event: { name: 'chartSelected', context: { chartType: chart.type } } };
        else delete chart.action;
      }
      el('json').value = JSON.stringify(messages, null, 2);
      renderJson();
    } catch (error) { log('error', error.message); }
  };
  el('width').onchange = () => {
    el('card-host').style.width = `${Number(el('width').value)}px`;
    surface.resize(Number(el('width').value), desiredHeight);
  };
  el('theme').onchange = () => {
    surface.setColorMode(el('theme').value);
    el('stage').classList.toggle('dark', el('theme').value === 'dark');
  };
} catch (error) { log('error', error.message); }

el('clear-events').onclick = () => {
  events.length = 0;
  el('events').textContent = '暂无事件';
};
window.addEventListener('pagehide', () => {
  cancelAnimationFrame(heightFrame);
  stopWatching?.();
  dateTimePicker?.destroy();
  surface?.destroy();
});
