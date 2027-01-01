# Design — Shared action authorization

## Context

ConfirmationGuard, tool sensitivity metadata and channel selection currently participate in separate decisions. Different entry points can disagree about destructive actions. Related implementation steps 01, 05, 12.

## Goals / Non-Goals

- Goal — Apply the same consent rules across voice, text and resumed actions and bind approval to one immutable action target.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Centralize classification and pending consent in a domain policy returning allow, clarify, confirm or deny. Include canonical arguments and target identity in a single-use decision and invalidate it on edits or session changes.

## Risks / Trade-offs

Over-prompting breaks the explicit-channel flow. Preserve default and explicit routing for ordinary sends, clarify missing channels and always confirm deletion.

## Verification

Exercise the routing matrix and concurrent double-confirmation for projects, notebooks, Plan and forget-fact actions. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
