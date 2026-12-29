# Tasks: fix-scroll-target-pager

## 1. OpenSpec
- [x] 1.1 Draft proposal + delta specs (`accessibility-snapshot`, `agent-tools`)
- [x] 1.2 `openspec validate --strict` for `fix-scroll-target-pager`

## 2. Scroll target selection policy
- [x] 2.1 Pure `ScrollTargetPolicy`: prefer innermost vertical scrollable; exclude
      ViewPager / ViewPager2 / HorizontalScrollView / TabLayout / horizontal-only
- [x] 2.2 Use CollectionInfo (row vs column), class names, bounds aspect
- [x] 2.3 Capture optional `selected` + collection + scroll-action hints on distill
- [x] 2.4 Replace `largestScrollableNodeId` call sites for vertical scroll with policy
- [x] 2.5 Log chosen target (class, bounds, direction, method) to diagnostics

## 3. Directional scroll + vertical gesture
- [x] 3.1 Prefer `ACTION_SCROLL_DOWN` / `UP` over FORWARD / BACKWARD
- [x] 3.2 Gesture fallback: strictly vertical swipe inside list bounds, 15% margins
- [x] 3.3 Wire into `VoxAccessibilityService` + AssistRuntime / CommandTest / scroll_until

## 4. Tab-change verification and bounded retry
- [x] 4.1 Tab/title fingerprint before and after scroll
- [x] 4.2 On tab change: restore previous tab, log revert, exclude node, next candidate
- [x] 4.3 Bounded retry (no infinite loop)

## 5. Tests
- [x] 5.1 ViewPager containing RecyclerView → vertical target is RecyclerView
- [x] 5.2 Horizontal-only pager rejected
- [x] 5.3 Tab-change detection → revert + next candidate
- [x] 5.4 Directional action preferred over FORWARD
- [x] 5.5 JVM fixture mimicking Xiaomi Clock alarm tab structure

## 6. Copy / recipes
- [x] 6.1 Update tool description + system prompts (vertical list, not “largest”)
- [x] 6.2 Confirm App Explorer / deskclock knowledge does not encode wrong scroll

## 7. Verification
- [x] 7.1 `openspec validate --strict`
- [x] 7.2 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 7.3 `./gradlew releaseE2eSmokeTest` twice (both green)
- [ ] 7.4 PR against `main` (do not merge); Device Verification Checklist in body
