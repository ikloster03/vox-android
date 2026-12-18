#!/usr/bin/env node
/**
 * Structured release notes for GitHub Releases.
 * Prefers changelogen (Conventional Commits); falls back to heuristic
 * grouping for legacy subjects so notes stay readable.
 */
import { execFileSync } from 'node:child_process';
import { readFileSync, writeFileSync, existsSync } from 'node:fs';
import path from 'node:path';
import {
  generateMarkDown,
  getGitDiff,
  loadChangelogConfig,
  parseCommits,
} from 'changelogen';

const releaseTag = process.env.RELEASE_TAG;
const prevTag = process.env.PREV_TAG || '';
const signingMode = process.env.SIGNING_MODE || 'debug';
const outPath = process.env.RELEASE_NOTES_PATH || 'release-notes.md';
const shaSumsPath = process.env.SHA256SUMS_PATH || 'release-assets/SHA256SUMS.txt';
const repo = process.env.GITHUB_REPOSITORY || 'ikloster03/vox-android';

if (!releaseTag) {
  console.error('RELEASE_TAG is required');
  process.exit(1);
}

const TYPE_TITLES = {
  feat: '✨ Features',
  fix: '🐛 Fixes',
  perf: '⚡ Performance',
  refactor: '♻️ Refactors',
  docs: '📚 Docs',
  test: '✅ Tests',
  build: '🏗️ Build',
  ci: '🤖 CI',
  chore: '🧹 Chore',
  style: '🎨 Style',
  revert: '⏪ Reverts',
  other: '📝 Other',
};

const TYPE_ORDER = [
  'feat',
  'fix',
  'perf',
  'refactor',
  'docs',
  'test',
  'build',
  'ci',
  'chore',
  'style',
  'revert',
  'other',
];

function classifySubject(message) {
  const subject = (message || '').trim().split('\n')[0];
  const conv = subject.match(
    /^(feat|fix|refactor|perf|test|docs|chore|ci|build|style|revert)(?:\([^)]*\))?!?:\s*(.+)$/i,
  );
  if (conv) {
    return {
      type: conv[1].toLowerCase(),
      description: conv[2].trim(),
      raw: subject,
    };
  }
  if (/^merge\b/i.test(subject)) return null;
  if (/^(fix|bugfix)\b/i.test(subject) || /^исправ/i.test(subject)) {
    return { type: 'fix', description: subject.replace(/^(fix|bugfix)\b[:\s-]*/i, '').trim() || subject, raw: subject };
  }
  if (/^(feat|feature|add)\b/i.test(subject) || /^добав/i.test(subject)) {
    return { type: 'feat', description: subject.replace(/^(feat|feature|add)\b[:\s-]*/i, '').trim() || subject, raw: subject };
  }
  if (/^(refactor|perf|docs|test|ci|build|chore|style|revert)\b/i.test(subject)) {
    const m = subject.match(/^(\w+)\b[:\s-]*(.*)$/i);
    return {
      type: m[1].toLowerCase(),
      description: (m[2] || subject).trim() || subject,
      raw: subject,
    };
  }
  return { type: 'other', description: subject, raw: subject };
}

function renderGrouped(entries) {
  const buckets = Object.fromEntries(TYPE_ORDER.map((t) => [t, []]));
  for (const e of entries) {
    (buckets[e.type] || buckets.other).push(e);
  }
  const lines = [];
  for (const type of TYPE_ORDER) {
    const items = buckets[type];
    if (!items.length) continue;
    lines.push(`### ${TYPE_TITLES[type] || type}`, '');
    for (const item of items) {
      const hash = item.shortHash ? ` (${item.shortHash})` : '';
      lines.push(`- ${item.description}${hash}`);
    }
    lines.push('');
  }
  return lines.join('\n').trim();
}

async function buildChangelogBody() {
  const toRef = 'HEAD';
  const fromRef = prevTag || undefined;
  try {
    const config = await loadChangelogConfig(process.cwd(), {
      from: fromRef,
      to: toRef,
      newVersion: releaseTag.replace(/^v/, ''),
    });
    const raw = await getGitDiff(config.from, config.to);
    const parsed = parseCommits(raw, config).filter((c) => c.type && c.type !== 'release');
    if (parsed.length > 0) {
      const md = await generateMarkDown(parsed, {
        ...config,
        from: config.from || prevTag || undefined,
        to: releaseTag,
      });
      return md.trim();
    }
    const heuristic = [];
    for (const row of raw) {
      const classified = classifySubject(row.message);
      if (!classified) continue;
      heuristic.push({
        ...classified,
        shortHash: row.shortHash,
      });
    }
    if (heuristic.length) {
      const header = prevTag
        ? `## ${prevTag}...${releaseTag}\n\n[compare changes](https://github.com/${repo}/compare/${prevTag}...${releaseTag})\n`
        : `## ${releaseTag}\n`;
      return `${header}\n${renderGrouped(heuristic)}`;
    }
  } catch (err) {
    console.warn('changelogen path failed:', err?.message || err);
  }

  const range = prevTag ? `${prevTag}..HEAD` : 'HEAD';
  const log = execFileSync(
    'git',
    ['log', '--no-merges', '--pretty=format:%h%x09%s', range],
    { encoding: 'utf8' },
  ).trim();
  const entries = log
    .split('\n')
    .filter(Boolean)
    .map((line) => {
      const [shortHash, ...rest] = line.split('\t');
      const classified = classifySubject(rest.join('\t'));
      return classified ? { ...classified, shortHash } : null;
    })
    .filter(Boolean);
  return renderGrouped(entries) || '_No commits._';
}

const body = await buildChangelogBody();
const parts = [`## Vox ${releaseTag}`, ''];

if (signingMode !== 'release') {
  parts.push(
    '> **Signing note:** release keystore secrets (`VOX_KEYSTORE_*`) were not configured for this run, so the published APK is a **debug-signed** build. Installs may require uninstalling the previous APK when the runner keystore changes. Add the four secrets documented in README for persistent signing.',
    '',
  );
}

parts.push(body, '');

if (prevTag) {
  parts.push(
    `**Full Changelog:** https://github.com/${repo}/compare/${prevTag}...${releaseTag}`,
    '',
  );
} else {
  parts.push('_First release — no previous tag._', '');
}

if (existsSync(shaSumsPath)) {
  const sums = readFileSync(shaSumsPath, 'utf8').trim();
  if (sums) {
    parts.push('### SHA-256', '', '```', sums, '```', '');
  }
}

writeFileSync(outPath, `${parts.join('\n').trim()}\n`, 'utf8');
console.log(`Wrote ${path.resolve(outPath)}`);
