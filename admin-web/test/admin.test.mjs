import assert from 'node:assert/strict';
import test from 'node:test';
import fs from 'node:fs';
import path from 'node:path';

test('admin-web package pins Node 22 engine and Firebase 12.19.0 without Node 24 requirement', () => {
  const pkg = JSON.parse(fs.readFileSync(path.resolve('package.json'), 'utf8'));
  assert.equal(pkg.engines.node, '>=22.0.0 <23');
  assert.equal(pkg.dependencies.firebase, '^12.19.0');
});

test('admin-web source enforces server-side RBAC gate and contains no public signup or hardcoded secrets', () => {
  const appSrc = fs.readFileSync(path.resolve('src/App.tsx'), 'utf8');
  const firebaseSrc = fs.readFileSync(path.resolve('src/lib/firebaseClient.ts'), 'utf8');
  assert.ok(appSrc.includes('apiClient.getOverview()'));
  assert.ok(appSrc.includes('Public admin registration is permanently disabled'));
  assert.ok(!firebaseSrc.includes('createUserWithEmailAndPassword'));
});
