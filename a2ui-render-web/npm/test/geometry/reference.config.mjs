import { existsSync, readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { createHash } from 'node:crypto';

export const fixtureDirectory = dirname(fileURLToPath(import.meta.url));
export const packageDirectory = resolve(fixtureDirectory, '../..');
export const referenceModules = resolve(process.env.A2UI_REFERENCE_NODE_MODULES || resolve(packageDirectory, 'node_modules'));
const referenceRequire = createRequire(resolve(referenceModules, '__geometry_reference__.cjs'));

function dependency(name, expectedVersion) {
  let directory = dirname(referenceRequire.resolve(name));
  while (!existsSync(resolve(directory, 'package.json')) || JSON.parse(readFileSync(resolve(directory, 'package.json'), 'utf8')).name !== name) {
    const parent = dirname(directory);
    if (parent === directory) throw new Error(`Cannot locate package.json for ${name}`);
    directory = parent;
  }
  const manifest = JSON.parse(readFileSync(resolve(directory, 'package.json'), 'utf8'));
  if (manifest.version !== expectedVersion) {
    throw new Error(`${name} must be ${expectedVersion}, found ${manifest.version}. Set A2UI_REFERENCE_NODE_MODULES to an existing compatible node_modules directory.`);
  }
  return { directory, version: manifest.version };
}

export const dependencies = {
  renderer: dependency('@a2ui/react', '0.16.1'),
  core: dependency('@a2ui/web_core', '0.16.1'),
  react: dependency('react', '18.3.1'),
  reactDom: dependency('react-dom', '18.3.1'),
  vite: dependency('vite', '6.4.6'),
};
const localRequire = createRequire(resolve(packageDirectory, 'package.json'));
const playwrightManifest = localRequire('@playwright/test/package.json');
if (playwrightManifest.version !== '1.56.1') throw new Error('Geometry reference requires @playwright/test 1.56.1');
const browsers = JSON.parse(readFileSync(resolve(dirname(localRequire.resolve('playwright-core/package.json')), 'browsers.json'), 'utf8'));
const chromium = browsers.browsers.find(browser => browser.name === 'chromium');
const fingerprint = path => createHash('sha256').update(readFileSync(path)).digest('hex');

process.env.A2UI_GEOMETRY_RUN_ID ||= new Date().toISOString();
export const referenceMetadata = {
  runId: process.env.A2UI_GEOMETRY_RUN_ID,
  track: 'official-reference-only',
  sdkComparison: 'not-run-current-DSL-dist-not-rebuilt',
  protocol: '1.0',
  catalogId: 'https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json',
  versions: Object.fromEntries(Object.entries(dependencies).map(([name, dependency]) => [name, dependency.version])),
  playwright: playwrightManifest.version,
  chromium: { revision: chromium.revision, version: chromium.browserVersion },
  sourceHashes: {
    renderer: fingerprint(resolve(dependencies.renderer.directory, 'index.js')),
    row: fingerprint(resolve(dependencies.core.directory, 'src/universal/basic_catalog/components/Row.js')),
    column: fingerprint(resolve(dependencies.core.directory, 'src/universal/basic_catalog/components/Column.js')),
    text: fingerprint(resolve(dependencies.core.directory, 'src/universal/basic_catalog/components/Text.js')),
  },
};
