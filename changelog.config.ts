/**
 * changelogen config — groups Conventional Commits for release notes.
 * @see https://github.com/unjs/changelogen
 */
export default {
  types: {
    feat: { title: '✨ Features' },
    fix: { title: '🐛 Fixes' },
    perf: { title: '⚡ Performance' },
    refactor: { title: '♻️ Refactors' },
    docs: { title: '📚 Docs' },
    test: { title: '✅ Tests' },
    build: { title: '🏗️ Build' },
    ci: { title: '🤖 CI' },
    chore: { title: '🧹 Chore' },
    style: { title: '🎨 Style' },
    revert: { title: '⏪ Reverts' },
  },
};
