import { copyFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { dirname, resolve } from 'node:path';
import { syncLicenseFilesTo } from '../../../scripts/sync-licenses.mjs';

const pkgDir = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const root = resolve(pkgDir, '../..');
const env = { ...process.env };
if (process.platform === 'darwin') {
  const java = spawnSync('/usr/libexec/java_home', ['-v', '17'], { encoding: 'utf8' });
  if (java.status === 0) env.JAVA_HOME = java.stdout.trim();
}
if (env.A2UI_WEB_RENDERER_DIR || env.A2UI_WEB_RENDERER_COORDINATE) {
  throw new Error('Remove A2UI_WEB_RENDERER_DIR/A2UI_WEB_RENDERER_COORDINATE; Web SDK uses the configured open Kuikly Maven release');
}
const args = ['-c', 'settings.web.gradle.kts', ':a2ui-render-web:writeWebBuildInfo', '-Pkuikly.maven.channel=open', '-Pkuikly.useSource=false', '-Pkotlin.js.webpack.major.version=5', '--console=plain', '--no-daemon'];
const result = spawnSync(process.platform === 'win32' ? 'gradlew.bat' : './gradlew', args, { cwd: root, env, stdio: 'inherit', shell: process.platform === 'win32' });
if (result.error) throw result.error;
if (result.status !== 0) process.exit(result.status ?? 1);
const dist = resolve(pkgDir, 'dist');
mkdirSync(resolve(dist, 'runtime'), { recursive: true });
for (const name of ['index.js', 'rpc.js', 'index.d.ts', 'styles.css']) copyFileSync(resolve(pkgDir, 'src', name), resolve(dist, name));
const runtime = resolve(root, 'a2ui-render-web/build/kotlin-webpack/js/productionExecutable/kuikly-a2ui-web.js');
copyFileSync(runtime, resolve(dist, 'runtime/kuikly-a2ui-web.js'));
syncLicenseFilesTo(pkgDir);
const info = JSON.parse(readFileSync(resolve(root, 'a2ui-render-web/build/web-sdk/build-info.json'), 'utf8'));
const pkg = JSON.parse(readFileSync(resolve(pkgDir, 'package.json'), 'utf8'));
const bytes = readFileSync(runtime);
const licenses = resolve(dist, 'licenses');
mkdirSync(licenses, { recursive: true });
const rendererLicense = env.A2UI_WEB_RENDERER_LICENSE ?? resolve(root, 'licenses/KuiklyUI-LICENSE');
if (!readFileSync(rendererLicense, 'utf8').includes('Terms of the License Terms of KuiklyUI:')) throw new Error('Expected the independent upstream KuiklyUI license, not the project LICENSE');
copyFileSync(rendererLicense, resolve(licenses, 'KuiklyUI-LICENSE'));
const emittedLicense = runtime + '.LICENSE.txt';
if (existsSync(emittedLicense)) copyFileSync(emittedLicense, resolve(licenses, 'runtime-LICENSE.txt'));
writeFileSync(resolve(dist, 'manifest.json'), JSON.stringify({
  schemaVersion: 1,
  name: pkg.name,
  version: pkg.version,
  experimental: true,
  ...info,
  runtime: { path: 'runtime/kuikly-a2ui-web.js', bytes: bytes.length, integrity: `sha384-${createHash('sha384').update(bytes).digest('base64')}` },
  capabilities: {
    implementation: ['embeddedSurface', 'stream', 'action', 'reset', 'resize', 'theme', 'rpcBidirectional', 'rpcTimeout', 'rpcCancellation', 'basicCatalog18', 'chart', 'table', 'audio', 'video', 'dateTimePicker', 'svgIcons'],
    basicCatalogComponents: ['Text', 'Image', 'Icon', 'Video', 'AudioPlayer', 'Row', 'Column', 'List', 'Card', 'Tabs', 'Modal', 'Divider', 'Button', 'TextField', 'CheckBox', 'ChoicePicker', 'Slider', 'DateTimeInput'],
    kuiklyCatalog: { id: 'kuikly_a2ui_catalog_v1_0.json', additionalComponents: ['Chart', 'Table'], chartTypes: ['pie', 'doughnut', 'line', 'area', 'bar', 'scatter', 'radar'] },
    acceptance: 'See docs/web-sdk-plan.md; catalog declaration is not exhaustive schema acceptance',
    pending: ['fullKuiklyCatalogAcceptance', 'customViews', 'assetsResolver', 'fourPlatformVisualParity'],
  },
}, null, 2) + '\n');
if (!existsSync(resolve(dist, 'index.js'))) throw new Error('Missing SDK entry');
console.log(`SDK built: ${dist}`);
