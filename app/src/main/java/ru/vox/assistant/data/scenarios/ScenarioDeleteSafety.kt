package ru.vox.assistant.data.scenarios

import ru.vox.core.data.scenarios.ScenarioType

/**
 * Pure delete-safety policy for Explorer scenarios.
 * Deletes may only target artifacts the run itself created and identified.
 */
object ScenarioDeleteSafety {

    enum class DeleteDecision {
        ALLOW,
        SKIP_UNIDENTIFIED,
        REFUSE,
    }

    data class PlannedArtifact(val kind: ScenarioArtifactKind, val label: String)

    data class ArtifactPlan(
        val artifacts: List<PlannedArtifact>,
        val customDeletes: List<String> = emptyList(),
    ) {
        fun isEmpty(): Boolean = artifacts.isEmpty() && customDeletes.isEmpty()

        fun confirmationLines(localeIsRu: Boolean): List<String> =
            artifacts.map { line(it, localeIsRu) } + customDeletes.map { title ->
                if (localeIsRu) {
                    "Свой сценарий «$title» может удалить данные; агент запросит подтверждение"
                } else {
                    "Custom scenario «$title» may delete data; the agent will ask for confirmation"
                }
            }

        private fun line(a: PlannedArtifact, ru: Boolean): String = when (a.kind) {
            ScenarioArtifactKind.ALARM -> if (ru) {
                "Будет создан и затем удалён будильник «${a.label}». " +
                    "Старые будильники «${a.label}» от прошлых тестов тоже будут удалены"
            } else {
                "Alarm «${a.label}» will be created and then deleted. " +
                    "Leftover «${a.label}» alarms from earlier tests will also be deleted"
            }
            ScenarioArtifactKind.WORLD_CITY -> if (ru) {
                "Будет добавлен и затем удалён город «${a.label}» в мировых часах " +
                    "(или другой тестовый город, если этот уже есть). " +
                    "Города, оставшиеся от прошлых тестов Vox, тоже будут удалены"
            } else {
                "World clock city «${a.label}» will be added and then removed " +
                    "(or another test city if this one exists). " +
                    "Cities left by earlier Vox tests will also be removed"
            }
            ScenarioArtifactKind.TASK -> if (ru) {
                "Будет создана и затем удалена задача «${a.label}»"
            } else {
                "Task «${a.label}» will be created and then deleted"
            }
            ScenarioArtifactKind.NOTE -> if (ru) {
                "Будет создана и затем удалена заметка «${a.label}»"
            } else {
                "Note «${a.label}» will be created and then deleted"
            }
            else -> a.label
        }
    }

    fun requiresConfirmation(scenarios: List<ScenarioDefinition>): Boolean =
        !artifactPlan(scenarios).isEmpty()

    fun artifactPlan(
        scenarios: List<ScenarioDefinition>,
        localeIsRu: Boolean = true,
    ): ArtifactPlan {
        val artifacts = linkedMapOf<ScenarioArtifactKind, PlannedArtifact>()
        val custom = mutableListOf<String>()
        for (s in scenarios) {
            if (s.type == ScenarioType.CUSTOM) {
                if (looksLikeDelete(s.prompt)) custom += s.titleRu
                continue
            }
            val kind = s.artifact ?: continue
            if (!kind.removable) continue
            val label = if (kind == ScenarioArtifactKind.WORLD_CITY && !localeIsRu) {
                BuiltinScenarioPacks.WORLD_CITY_EN
            } else {
                s.createsArtifactLabel ?: s.deletesArtifactLabel
                    ?: s.requiresScenarioId?.let { BuiltinScenarioPacks.byId(it)?.createsArtifactLabel }
                    ?: continue
            }
            artifacts.putIfAbsent(kind, PlannedArtifact(kind, label))
        }
        return ArtifactPlan(artifacts.values.toList(), custom)
    }

    fun looksLikeDelete(prompt: String): Boolean {
        val t = prompt.lowercase()
        return DELETE_WORDS.any { t.contains(it) }
    }

    /**
     * @param artifact artifact recorded by this run for the target package
     * @param matches number of on-screen items matching that artifact's label/time
     */
    fun canDeleteArtifact(
        artifact: ScenarioArtifact?,
        packageName: String,
        matches: Int,
    ): DeleteDecision {
        if (artifact == null) return DeleteDecision.REFUSE
        if (!artifact.packageName.equals(packageName, ignoreCase = true)) return DeleteDecision.REFUSE
        if (artifact.label.isBlank()) return DeleteDecision.REFUSE
        if (matches != 1) return DeleteDecision.SKIP_UNIDENTIFIED
        return DeleteDecision.ALLOW
    }

    private val DELETE_WORDS = listOf(
        "удал", "сотри", "стереть", "очист", "забудь", "убери",
        "delete", "remove", "erase", "clear", "forget", "wipe",
    )
}

/** Per-run ledger of artifacts created by that run. */
class ScenarioArtifactLedger {
    private val items = linkedMapOf<Pair<String, ScenarioArtifactKind>, ScenarioArtifact>()

    @Synchronized
    fun put(artifact: ScenarioArtifact) {
        items[key(artifact.packageName, artifact.kind)] = artifact
    }

    @Synchronized
    fun get(packageName: String, kind: ScenarioArtifactKind): ScenarioArtifact? =
        items[key(packageName, kind)]

    @Synchronized
    fun remove(packageName: String, kind: ScenarioArtifactKind) {
        items.remove(key(packageName, kind))
    }

    @Synchronized
    fun all(): List<ScenarioArtifact> = items.values.toList()

    private val prepared = mutableSetOf<String>()

    /** True the first time [key] is claimed in this run. */
    @Synchronized
    fun claimOnce(key: String): Boolean = prepared.add(key.lowercase())

    private fun key(pkg: String, kind: ScenarioArtifactKind) = pkg.lowercase() to kind
}
