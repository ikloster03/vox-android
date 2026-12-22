## ADDED Requirements

### Requirement: Reliable step narration TTS
Significant automation steps SHALL speak a short human Russian phrase on Voice Interaction, Chat, and Test entry paths. Spoken text MUST omit tool ids and screen-node dumps. Step utterances MUST use non-flush queueing, MUST NOT restart STT on completion, and MUST retry briefly if TTS is still initializing instead of dropping the phrase. Speak / skip / error outcomes MUST appear in diagnostics under `ActionStep` and/or `TTS`.

#### Scenario: Step speech is attempted for tool steps
- **WHEN** a user task runs tools such as `open_app` or `ui_action` from Chat, Voice, or Test
- **THEN** the step narrator receives a human Russian phrase for that tool and diagnostics record the TTS speak or skip reason

#### Scenario: Step TTS does not restart listening
- **WHEN** a step utterance completes while an agent run is still busy
- **THEN** auto-listen / STT MUST NOT start from that step utterance id

#### Scenario: Speech omits technical noise
- **WHEN** a click step runs on a node with bounds and package
- **THEN** spoken text MUST NOT contain `pkg=`, node ids, or raw coordinates
