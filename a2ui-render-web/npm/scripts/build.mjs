import { cpSync, copyFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { dirname, resolve } from 'node:path';

const pkgDir = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const root = resolve(pkgDir, '../..');
const env = { ...process.env };
if (process.platform === 'darwin') {
  const java = spawnSync('/usr/libexec/java_home', ['-v', '17'], { encoding: 'utf8' });
  if (java.status === 0) env.JAVA_HOME = java.stdout.trim();
}
const args = ['-c', 'settings.web.gradle.kts', ':a2ui-render-web:writeWebBuildInfo', '-Pkotlin.js.webpack.major.version=5', '--console=plain', '--no-daemon'];
if (env.A2UI_WEB_RENDERER_DIR) args.push(`-Pa2ui.web.rendererDir=${env.A2UI_WEB_RENDERER_DIR}`);
if (env.A2UI_WEB_RENDERER_COORDINATE) args.push(`-Pa2ui.web.rendererCoordinate=${env.A2UI_WEB_RENDERER_COORDINATE}`);
if (!env.A2UI_WEB_RENDERER_DIR && !env.A2UI_WEB_RENDERER_COORDINATE) throw new Error('Set A2UI_WEB_RENDERER_DIR or a verified A2UI_WEB_RENDERER_COORDINATE');
const result = spawnSync(process.platform === 'win32' ? 'gradlew.bat' : './gradlew', args, { cwd: root, env, stdio: 'inherit', shell: process.platform === 'win32' });
if (result.error) throw result.error;
if (result.status !== 0) process.exit(result.status ?? 1);
const dist = resolve(pkgDir, 'dist');
mkdirSync(resolve(dist, 'runtime'), { recursive: true });
for (const name of ['index.js', 'index.d.ts', 'styles.css']) copyFileSync(resolve(pkgDir, 'src', name), resolve(dist, name));
const runtime = resolve(root, 'a2ui-render-web/build/kotlin-webpack/js/productionExecutable/kuikly-a2ui-web.js');
copyFileSync(runtime, resolve(dist, 'runtime/kuikly-a2ui-web.js'));
for (const name of ['LICENSE', 'THIRD_PARTY_LICENSES']) cpSync(resolve(root, name), resolve(pkgDir, name), { recursive: true });
const info = JSON.parse(readFileSync(resolve(root, 'a2ui-render-web/build/web-sdk/build-info.json'), 'utf8'));
const pkg = JSON.parse(readFileSync(resolve(pkgDir, 'package.json'), 'utf8'));
const bytes = readFileSync(runtime);
const licenses = resolve(dist, 'licenses');
mkdirSync(licenses, { recursive: true });
if (env.A2UI_WEB_RENDERER_DIR) {
  copyFileSync(resolve(env.A2UI_WEB_RENDERER_DIR, 'LICENSE'), resolve(licenses, 'KuiklyUI-LICENSE'));
  const notice = resolve(env.A2UI_WEB_RENDERER_DIR, 'NOTICE');
  if (existsSync(notice)) copyFileSync(notice, resolve(licenses, 'KuiklyUI-NOTICE'));
} else {
  if (!env.A2UI_WEB_RENDERER_LICENSE) throw new Error('Maven renderer mode requires A2UI_WEB_RENDERER_LICENSE pointing to the matching license');
  copyFileSync(env.A2UI_WEB_RENDERER_LICENSE, resolve(licenses, 'KuiklyUI-LICENSE'));
}
const emittedLicense = runtime + '.LICENSE.txt';
if (existsSync(emittedLicense)) copyFileSync(emittedLicense, resolve(licenses, 'runtime-LICENSE.txt'));
writeFileSync(resolve(dist, 'manifest.json'), JSON.stringify({
  schemaVersion: 1,
  name: pkg.name,
  version: pkg.version,
  experimental: true,
  ...info,
  runtime: { path: 'runtime/kuikly-a2ui-web.js', bytes: bytes.length, integrity: `sha384-${createHash('sha384').update(bytes).digest('base64')}` },
  capabilities: { implementation: ['embeddedSurface', 'stream', 'action', 'reset', 'resize', 'theme'], acceptance: 'See docs/web-sdk-plan.md', pending: ['fullCatalog', 'customViews', 'rpcInbound', 'assetsResolver', 'fourPlatformVisualParity'] },
}, null, 2) + '\n');
if (!existsSync(resolve(dist, 'index.js'))) throw new Error('Missing SDK entry');
console.log(`SDK built: ${dist}`);
