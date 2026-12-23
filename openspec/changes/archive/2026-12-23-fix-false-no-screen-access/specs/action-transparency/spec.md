## ADDED Requirements

### Requirement: Human-Readable open_app And ui_action Step Speech
Step TTS for `open_app` and `ui_action` SHALL use resolved human names before speech (app display name; node text/description). Raw `packageName` and numeric «элемент N» ids are forbidden. Missing labels use «Нажимаю кнопку».

#### Scenario: open_app speaks display name
- **WHEN** `open_app` runs for `com.android.deskclock` with launcher label «Часы»
- **THEN** the spoken step is «Открываю Часы» (or equivalent without the package name)

#### Scenario: ui_action click speaks node label
- **WHEN** `ui_action` click targets a distilled node labeled «Таймер»
- **THEN** the spoken step contains «Таймер» and does not contain «элемент 36» or the raw node id
