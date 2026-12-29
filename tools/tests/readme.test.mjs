import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, existsSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../../', import.meta.url));
const read = path => readFileSync(resolve(root, path), 'utf8').replace(/^\uFEFF/, '');
const buildVersion = read('release.properties').match(/^mod_version=(.+)$/m)[1].trim();
// Publication is independent of the working tree's build version and wrapper matrix.
const release = '1.0.26';
const releaseTag = 'v1.0.26';
const published = ['1.12.2', '1.17.1', '1.19.4', '1.20.1', '1.21', '1.21.1',
    '1.21.4', '1.21.6', '1.21.10', '1.21.11', '26.1.2', '26.2', '26.3', '26.4', '26.4.1'];
const artifactFor = (version, minecraft) =>
    `mmm-${version}+${minecraft}${minecraft === '1.12.2' ? '-liteloader.litemod' : '.jar'}`;
const versions = JSON.parse(read('versions.json'));
const readme = read('README.md');

test('published downloads match the release matrix', () => {
    const current = readme.match(/Current release: \[([^\]]+)\]\(https:\/\/github\.com\/darealshekel\/MMMod\/releases\/tag\/([^/)]+)\)/);
    assert.ok(current, 'README must link to the current release tag');
    assert.equal(current[1], release);
    assert.equal(current[2], releaseTag);
    const links = [...readme.matchAll(/https:\/\/github\.com\/darealshekel\/MMMod\/releases\/download\/([^/)]+)\/([^\s)]+)/g)];
    assert.equal(links.length, published.length);
    for (const minecraft of published) {
        const version = versions.find(v => v.minecraft === minecraft);
        assert.ok(version, minecraft + ' wrapper');
        const artifact = artifactFor(release, minecraft);
        assert.ok(links.some(([, tag, file]) => tag === releaseTag && decodeURIComponent(file) === artifact), artifact);
        const wrapper = read(`versions/${version.id}/README.md`);
        assert.ok(wrapper.includes(artifact), `${version.id} README artifact`);
        assert.ok(wrapper.includes(`**${release}`), `${version.id} README version`);
        assert.ok(wrapper.includes('/releases/tag/' + releaseTag + ')'), `${version.id} README release link`);
    }
});

test('published builds cover the full version matrix', () => {
    if (buildVersion !== release) {
        assert.ok(readme.includes(`Development build: ${buildVersion} (unreleased)`),
            'Distinguish the working version from publicly downloadable builds');
    }
    assert.deepEqual(new Set(versions.map(v => v.minecraft)), new Set(published));
    for (const version of versions) {
        const wrapper = read(`versions/${version.id}/README.md`);
        assert.doesNotMatch(wrapper, /candidate is not published|no published download/i);
    }
});

test('README relative links resolve inside the maintained source tree', () => {
    for (const path of ['README.md', ...versions.map(v => `versions/${v.id}/README.md`)]) {
        for (const [, target] of read(path).matchAll(/\]\(([^)]+)\)/g)) {
            if (/^(?:https?:|#)/.test(target)) continue;
            const file = decodeURIComponent(target.split('#')[0]);
            assert.ok(existsSync(resolve(root, dirname(path), file)), `${path}: ${target}`);
        }
    }
});

test('player documentation separates sync permission from linking', () => {
    assert.ok(readme.includes('canary sync access'));
    assert.ok(readme.includes('Linking an account does **not** automatically grant permission'));
    assert.ok(readme.includes('refactor/shared-core'));
});

test('legacy smoke launcher resolves the shared release instead of a stale jar', () => {
    const script = read('versions/1.12.2-liteloader/tools/smoke-client.ps1');
    assert.ok(script.includes('../../release.properties'));
    assert.ok(script.includes('mmm-$release+1.12.2-liteloader-development.jar'));
    assert.doesNotMatch(script, /mmm-\d+\.\d+\.\d+\+1\.12\.2/);
});
