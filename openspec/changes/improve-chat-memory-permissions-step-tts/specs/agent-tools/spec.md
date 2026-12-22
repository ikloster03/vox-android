## ADDED Requirements

### Requirement: ICU-safe user-facing speech sanitizer
`UserFacingSpeechSanitizer` and other production `Regex` / `Pattern.compile` patterns used at class init or on the agent hot path MUST be compatible with Android ICU (`com.android.icu.util.regex`). Literal `}` and `]` outside a character class or quantifier MUST be escaped. Patterns that JVM accepts but Android ICU rejects MUST NOT ship.

#### Scenario: Sanitizer class loads
- **WHEN** the process loads `UserFacingSpeechSanitizer`
- **THEN** no `PatternSyntaxException` is thrown and `forSpeech` can sanitize a screen-context dump

#### Scenario: Regression guards bare braces
- **WHEN** unit tests inspect sanitizer regex sources (or equivalent compiled patterns)
- **THEN** they fail if a literal unescaped `}` or `]` would break Android ICU
