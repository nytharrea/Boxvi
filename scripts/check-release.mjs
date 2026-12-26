// Local preflight. Reads the checked-out source only. Runs without signing permissions.
import { readFileSync, readdirSync } from 'node:fs'
import { execFileSync } from 'node:child_process'
import assert from 'node:assert/strict'

const read = path => readFileSync(path, 'utf8')
const git = (...args) => execFileSync('git', args, {encoding: 'utf8'}).trim()
assert.equal(process.versions.node, read('.node-version').trim(), 'Check Node.js version')
const format = git('rev-parse', '--show-object-format')
const commit = git('rev-parse', 'HEAD')
assert.ok(['sha1', 'sha256'].includes(format))
assert.equal(commit.length, format === 'sha256' ? 64 : 40)
if (process.env.GITHUB_SHA) assert.equal(commit, process.env.GITHUB_SHA, 'Unexpected checkout')
const actions = '.github/workflows'
for (const file of readdirSync(actions).filter(x => /\.ya?ml$/.test(x))) {
  for (const [, ref] of read(actions + '/' + file).matchAll(/^\s*(?:-\s*)?uses:\s*(\S+)/gm)) {
    // The action's repository can use a different object format from Boxvi.
    assert.match(ref, /^actions\/[\w-]+@(?:[0-9a-f]{40}|[0-9a-f]{64})$/, 'Check action pin in ' + file)
  }
}
assert.equal(read('LICENSE'), read('common/res/raw/gpl.txt'), 'Check bundled license')
const locks = module => read(module + '/gradle.lockfile').split(/\r?\n/).filter(x => x && !x.startsWith('#')).sort().join('\n')
assert.ok(locks('mobile') === locks('tv'), 'Review Mobile and TV dependency drift')
assert.ok(read('RELEASE.md').trim(), 'Missing release notes')
console.log('Verified ' + format + ' checkout, workflow references, license and dependency locks.')
