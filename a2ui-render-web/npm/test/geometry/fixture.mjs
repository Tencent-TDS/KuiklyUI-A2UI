import React from 'react';
import { createRoot } from 'react-dom/client';
import { A2uiSurface } from '@a2ui/react';
import { MessageProcessor } from '@a2ui/web_core';
import { basicCatalog, injectBasicCatalogStyles } from '@a2ui/web_core/catalogs/basic/v1';
import metadata from 'virtual:reference-metadata';

const stage = document.querySelector('#stage');
const reactRoot = createRoot(stage);
let processor;
let components;
let messages;
let scenario;

function allHosts() {
  const result = [];
  const seen = new Set();
  function visit(root) {
    for (const element of root.querySelectorAll('*')) {
      if (seen.has(element)) continue;
      seen.add(element);
      if (element.localName.startsWith('a2ui-basic-')) result.push(element);
      if (element.shadowRoot) visit(element.shadowRoot);
    }
  }
  visit(stage);
  return result;
}

async function settle() {
  await document.fonts.ready;
  for (let iteration = 0; iteration < 5; iteration++) {
    await new Promise(resolve => requestAnimationFrame(resolve));
    await Promise.all(allHosts().map(element => element.updateComplete));
  }
}

function process(message) {
  const errors = processor.processMessagesWithErrors([message]);
  if (errors.length) throw new Error(JSON.stringify(errors));
  messages.push(structuredClone(message));
}

function text(id, label, weight) {
  return { id, component: 'Text', text: label, ...(weight === undefined ? {} : { weight }) };
}

async function mount(options) {
  reactRoot.render(null);
  await settle();
  processor?.dispose();
  scenario = { axis: 'Row', nested: false, naturalColumns: false, weights: [], ...options };
  stage.style.width = `${scenario.width}px`;
  if (scenario.naturalColumns) stage.style.setProperty('--a2ui-column-width', 'auto');
  else stage.style.removeProperty('--a2ui-column-width');
  processor = new MessageProcessor([basicCatalog], undefined, { version: '1.0' });
  messages = [];
  const root = {
    id: 'root', component: scenario.axis,
    children: scenario.nested ? ['left_column', 'right_column'] : ['left', 'right'],
    ...(scenario.justify ? { justify: scenario.justify } : {}),
    ...(scenario.align ? { align: scenario.align } : {}),
  };
  components = [root, text('left', 'alpha', scenario.nested ? undefined : scenario.weights[0]), text('right', 'bravo', scenario.nested ? undefined : scenario.weights[1])];
  if (scenario.nested) {
    components.push(...['left', 'right'].map((id, index) => ({
      id: `${id}_column`, component: 'Column', children: [id],
      ...(scenario.weights[index] === undefined ? {} : { weight: scenario.weights[index] }),
    })));
  }
  process({ version: '1.0', createSurface: { surfaceId: 'geometry', catalogId: basicCatalog.id } });
  process({ version: '1.0', updateComponents: { surfaceId: 'geometry', components } });
  const surface = processor.getSurface('geometry');
  if (!surface) throw new Error('Official MessageProcessor did not create the surface');
  reactRoot.render(React.createElement(A2uiSurface, { surface }));
  await settle();
  return snapshot();
}

async function updateWeights(weights) {
  const ids = scenario.nested ? ['left_column', 'right_column'] : ['left', 'right'];
  const replacements = ids.map((id, index) => {
    const component = { ...components.find(component => component.id === id) };
    delete component.weight;
    if (weights[index] !== undefined) component.weight = weights[index];
    return component;
  });
  components = components.map(component => replacements.find(replacement => replacement.id === component.id) || component);
  process({ version: '1.0', updateComponents: { surfaceId: 'geometry', components: replacements } });
  await settle();
  return snapshot();
}

function bounds(element) {
  const rectangle = element.getBoundingClientRect();
  return Object.fromEntries(['x', 'y', 'width', 'height', 'top', 'right', 'bottom', 'left'].map(key => [key, rectangle[key]]));
}

function style(element) {
  const computed = getComputedStyle(element);
  return Object.fromEntries(['display', 'flex', 'flexGrow', 'flexShrink', 'flexBasis', 'flexDirection', 'justifyContent', 'alignItems', 'gap', 'width', 'minWidth', 'maxWidth', 'boxSizing', 'paddingLeft', 'paddingRight', 'paddingTop', 'paddingBottom', 'marginLeft', 'marginRight', 'marginTop', 'marginBottom', 'borderLeftWidth', 'borderRightWidth', 'fontFamily', 'fontSize', 'lineHeight'].map(key => [key, computed[key]]));
}

function snapshot() {
  const nodes = Object.fromEntries(allHosts().map(host => {
    const id = host.node?.componentId;
    if (!id) throw new Error(`Official ${host.localName} has no resolved node ID`);
    const content = host.localName === 'a2ui-basic-text' ? (host.shadowRoot || host).querySelector('.a2ui-text') : host;
    if (!content) throw new Error(`Official Text ${id} has no rendered content box`);
    return [id, {
      tag: host.localName,
      hostBounds: bounds(host), hostStyle: style(host),
      bounds: bounds(content), style: style(content),
      text: host.localName === 'a2ui-basic-text' ? content.textContent.trim() : null,
    }];
  }));
  const stageStyle = getComputedStyle(stage);
  return {
    metadata,
    environment: {
      userAgent: navigator.userAgent,
      devicePixelRatio,
      viewport: { width: innerWidth, height: innerHeight },
      theme: {
        fontFamily: stageStyle.fontFamily,
        fontSize: stageStyle.fontSize,
        lineHeight: stageStyle.lineHeight,
        rowGap: stageStyle.getPropertyValue('--a2ui-row-gap').trim(),
        columnGap: stageStyle.getPropertyValue('--a2ui-column-gap').trim(),
        columnWidth: stageStyle.getPropertyValue('--a2ui-column-width').trim() || '100% (official default)',
      },
    },
    scenario: structuredClone(scenario),
    messages: structuredClone(messages),
    stage: bounds(stage),
    nodes,
  };
}

injectBasicCatalogStyles(document);
window.geometryReference = { mount, updateWeights, snapshot, metadata };
