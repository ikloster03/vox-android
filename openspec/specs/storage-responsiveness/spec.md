# storage-responsiveness Specification

## Purpose

VoxApp constructs eager stores during startup and NotesScreen calls synchronous SQLite writes after a debounce. Either path can block interaction. This capability defines the contract for main-safe local storage.

## Requirements

### Requirement: Main-safe local storage

Vox SHALL keep startup and editing responsive during local reads and writes while exposing loading, durable success and recoverable failure.

#### Scenario: Note storage is delayed during typing
- **WHEN** note storage is delayed during typing
- **THEN** the editor remains responsive and the last accepted revision wins after writes settle

#### Scenario: A Plan or task load fails at startup
- **WHEN** a Plan or task load fails at startup
- **THEN** the UI exposes retry and never commits an empty replacement over existing data
