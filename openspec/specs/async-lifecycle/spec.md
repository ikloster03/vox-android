# async-lifecycle Specification

## Purpose

Session, screen and process lifetimes overlap in VoxApp and AgentSessionController. A callback can outlive the UI that initiated it. This capability defines the contract for owned asynchronous work.

## Requirements

### Requirement: Owned asynchronous work

Vox SHALL cancel work with its owning lifetime and prevent stale callbacks from mutating a replacement session.

#### Scenario: A screen rotates during an active automation
- **WHEN** a screen rotates during an active automation
- **THEN** the session continues once and the old collector stops updating UI

#### Scenario: A session closes before an STT result arrives
- **WHEN** a session closes before an STT result arrives
- **THEN** its jobs and audio resources are released and the result cannot affect the next session
