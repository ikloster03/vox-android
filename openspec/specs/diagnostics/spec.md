# diagnostics Specification

## Purpose

Diagnostic logging and export for agent turns, tool results, and device automation failures.

## Requirements

### Requirement: Memory And Context Diagnostic Dump
The Diagnostics screen SHALL be able to export a memory/context dump that includes: memory facts (count, source, category, text), action recipes (title/trigger, package, step count, success/fail counts, enabled), configured default apps (category + package), and chat context (stored turn count, LLM window size, last N turns). The dump MUST NOT include LLM API keys or other secrets.

#### Scenario: Copy memory dump without secrets
- **WHEN** the user copies the memory/context dump from Diagnostics
- **THEN** the clipboard text contains facts/recipes/default-apps/chat sections and does not contain `api_key` values or provider secret headers

#### Scenario: Dump included in full diagnostics export
- **WHEN** the user copies or shares the full diagnostics report
- **THEN** the report includes the memory/context dump section in addition to the log buffer
