# Tasks — Stable Plan mutation targets

## 1. Contract

- [ ] 1.1 Capture the case where «купить» matches two tasks. Verify that Vox offers distinguishable options and leaves both tasks untouched.
- [ ] 1.2 Cover the case where a confirmed task disappears and another task inherits its title. Verify that the replacement is untouched and the user is told to select again.

## 2. Implementation

- [ ] 2.1 Separate read-only fuzzy search from mutation resolution.
- [ ] 2.2 Resolve ID or unique title before prompting and carry the selected ID and displayed summary through execution.

## 3. Acceptance

- [ ] 3.1 Test duplicate titles, partial details, exact IDs, stale confirmation and active-run deletion through voice and UI.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
