# Domain inactive marker

This directory intentionally contains no `domain/` Kotlin sources and no
`:core-domain` module. Production `KonsistNoDomainImportsAndroid` must report
`INACTIVE` with an explicit status string — not a silent pass.
