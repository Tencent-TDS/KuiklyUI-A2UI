import { test } from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { licenseFiles, projectRoot, syncLicenseFilesTo, verifyHar, verifyLicenseCopies } from '../sync-licenses.mjs';

function temporaryDirectory(t) {
  const build = resolve(projectRoot, 'build/license-tests');
  mkdirSync(build, { recursive: true });
  const directory = mkdtempSync(resolve(build, 'case-'));
  t.after(() => rmSync(directory, { recursive: true, force: true }));
  return directory;
}

function createHar(t, { license = 'Apache-2.0', missingUpstream = false, internalDependency = false, rawfile = false } = {}) {
  const directory = temporaryDirectory(t);
  const pkg = resolve(directory, 'package');
  mkdirSync(pkg);
  syncLicenseFilesTo(pkg);
  if (rawfile) {
    syncLicenseFilesTo(resolve(pkg, 'src/main/resources/rawfile/kuikly-a2ui-licenses'));
    rmSync(resolve(pkg, 'THIRD_PARTY_LICENSES'));
    rmSync(resolve(pkg, 'licenses'), { recursive: true });
  }
  if (missingUpstream) rmSync(resolve(pkg, 'licenses'), { recursive: true });
  const source = readFileSync(resolve(projectRoot, 'a2ui-render-ohos/oh-package.json5'), 'utf8');
  const manifest = Object.fromEntries(['name', 'version'].map((field) => [field, source.match(new RegExp(`"${field}"\\s*:\\s*"([^"]+)"`))[1]]));
  const dependency = source.match(/"@kuikly-open\/render"\s*:\s*"([^"]+)"/)[1];
  manifest.license = license;
  manifest.dependencies = internalDependency ? { '@kuikly/render': '2.30.0-fix2-beta' } : { '@kuikly-open/render': dependency };
  writeFileSync(resolve(pkg, 'oh-package.json5'), JSON.stringify(manifest));
  const har = resolve(directory, 'sample.har');
  execFileSync('tar', ['-czf', har, '-C', directory, 'package']);
  return har;
}

test('own license is Apache-2.0 and upstream terms remain independent', () => {
  const own = readFileSync(resolve(projectRoot, 'LICENSE'), 'utf8');
  const upstream = readFileSync(resolve(projectRoot, 'licenses/KuiklyUI-LICENSE'), 'utf8');
  assert.match(own, /Apache License\s+Version 2\.0/);
  assert.match(own, /APPENDIX: How to apply/);
  assert.doesNotMatch(own, /Without Tencent's prior written consent/);
  assert.match(upstream, /Without Tencent's prior written consent/);
  assert.match(readFileSync(resolve(projectRoot, 'THIRD_PARTY_LICENSES'), 'utf8'), /Copyright Google LLC/);
});

test('synchronization preserves all legal files and detects stale copies', (t) => {
  const directory = temporaryDirectory(t);
  syncLicenseFilesTo(directory);
  verifyLicenseCopies(directory);
  for (const name of licenseFiles) assert.deepEqual(readFileSync(resolve(directory, name)), readFileSync(resolve(projectRoot, name)));
  writeFileSync(resolve(directory, 'LICENSE'), 'outdated');
  assert.throws(() => verifyLicenseCopies(directory), /Outdated license file/);
});

test('current HAR with independent licenses is accepted', (t) => verifyHar(createHar(t)));
test('legal notices embedded as rawfile resources are accepted', (t) => verifyHar(createHar(t, { rawfile: true })));
test('custom-license HAR is rejected', (t) => assert.throws(() => verifyHar(createHar(t, { license: 'KuiklyUI' })), /license mismatch/));
test('HAR without upstream license is rejected', (t) => assert.throws(() => verifyHar(createHar(t, { missingUpstream: true })), /missing the current licenses\/KuiklyUI-LICENSE/));
test('HAR containing internal renderer dependency is rejected', (t) => assert.throws(() => verifyHar(createHar(t, { internalDependency: true })), /published @kuikly-open\/render/));
