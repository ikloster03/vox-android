## ADDED Requirements

### Requirement: Self-Check preflight banner stays compact
The default-apps preflight banner on Self-Check SHALL use existing Settings chrome (`MaterialTheme.colorScheme`, compact ≤2-line primary text where applicable, TalkBack touch target ≥ 48.dp) and MUST NOT introduce a card-heavy dashboard layout.

#### Scenario: Banner fits settings chrome
- **WHEN** the preflight banner is visible
- **THEN** it shows a short warning, category slug summary, and one configure action without multi-stat strips
