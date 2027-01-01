package ru.vox.architecture.fitness

object KonsistNoDataImportsPresentation {
    const val CHECK_ID = "KonsistNoDataImportsPresentation"
    const val BOUNDARY =
        "ADR-0001/ADR-0002 / data must not import presentation (ru.vox.assistant.ui)"

    fun evaluate(
        files: List<KotlinImportScanner.SourceFileImports>,
        baseline: BaselineStore,
        pathMapper: (String) -> String = { it },
    ): CheckReport {
        val dataFiles = files.inPackage(ArchitectureModules.DATA_PACKAGE_PREFIX)
        val actual = linkedSetOf<ImportEdge>()
        for (file in dataFiles) {
            val sourcePath = pathMapper(file.repoRelativePath)
            for (fqn in file.importedFqns) {
                if (fqn == ArchitectureModules.UI_PACKAGE_PREFIX ||
                    fqn.startsWith(ArchitectureModules.UI_PACKAGE_PREFIX + ".")
                ) {
                    actual += ImportEdge(sourceFile = sourcePath, importedFqn = fqn)
                }
            }
        }

        val violations = mutableListOf<FitnessViolation>()
        for (edge in baseline.unexpectedAmong(actual)) {
            violations += FitnessViolation(
                checkId = CHECK_ID,
                source = edge.sourceFile,
                target = edge.importedFqn,
                boundary = BOUNDARY,
                detail = "new forbidden data→ui import (not in baseline)",
            )
        }
        for (edge in baseline.obsoleteAmong(actual)) {
            violations += FitnessViolation(
                checkId = CHECK_ID,
                source = edge.sourceFile,
                target = edge.importedFqn,
                boundary = BOUNDARY,
                detail = "obsolete baseline entry (legacy import no longer present)",
            )
        }
        return CheckReport(
            checkId = CHECK_ID,
            activation = CheckActivation.Active,
            statusDetail = "active; actualEdges=${actual.size}; baseline=${baseline.all().size}",
            violations = violations,
        )
    }
}

object KonsistNoDomainImportsAndroid {
    const val CHECK_ID = "KonsistNoDomainImportsAndroid"
    const val BOUNDARY = "ADR-0002/ADR-0004 / domain must not import Android framework"

    fun evaluate(files: List<KotlinImportScanner.SourceFileImports>): CheckReport {
        val domain = files.filter { file ->
            val module = file.repoRelativePath.substringBefore("/src/main/").substringAfterLast('/')
            module == "domain" || module.endsWith("-domain") ||
                "domain" in file.packageName.split('.') ||
                "/domain/" in file.repoRelativePath
        }
        if (domain.isEmpty()) {
            return CheckReport(
                checkId = CHECK_ID,
                activation = CheckActivation.Inactive,
                statusDetail = "INACTIVE: no domain package/module found in production sources",
            )
        }

        val violations = domain.flatMap { file ->
            file.importedFqns.filter(::isAndroidImport).map { fqn ->
                FitnessViolation(
                    checkId = CHECK_ID,
                    source = file.repoRelativePath,
                    target = fqn,
                    boundary = BOUNDARY,
                    detail = "domain imports Android",
                )
            }
        }
        return CheckReport(
            checkId = CHECK_ID,
            activation = CheckActivation.Active,
            statusDetail = "active; domainFiles=${domain.size}",
            violations = violations,
        )
    }

    fun isAndroidImport(fqn: String): Boolean =
        fqn == "android" ||
            fqn.startsWith("android.") ||
            fqn == "androidx" ||
            fqn.startsWith("androidx.")
}

object KonsistLayerDependencyDirection {
    const val CHECK_ID = "KonsistLayerDependencyDirection"
    const val BOUNDARY =
        "ADR-0002 / package dependencies must point inward " +
            "(presentation → domain ← data; non-app modules must not import app packages)"

    /**
     * CURRENT active rules:
     * 1) App data packages must not import presentation (baseline shared with
     *    [KonsistNoDataImportsPresentation]).
     * 2) Production sources outside `:app` must not import `ru.vox.assistant.*`.
     */
    fun evaluate(
        scanner: KotlinImportScanner,
        baseline: BaselineStore,
        files: List<KotlinImportScanner.SourceFileImports> = scanner.scanAllProduction(),
    ): CheckReport {
        val violations = mutableListOf<FitnessViolation>()

        val dataUi = KonsistNoDataImportsPresentation.evaluate(files, baseline)
        violations += dataUi.violations.map {
            it.copy(checkId = CHECK_ID, boundary = BOUNDARY)
        }

        for (file in files) {
            if (file.repoRelativePath.startsWith("app/")) continue
            for (fqn in file.importedFqns) {
                if (fqn == ArchitectureModules.APP_PACKAGE_PREFIX ||
                    fqn.startsWith(ArchitectureModules.APP_PACKAGE_PREFIX + ".")
                ) {
                    violations += FitnessViolation(
                        checkId = CHECK_ID,
                        source = file.repoRelativePath,
                        target = fqn,
                        boundary = BOUNDARY,
                        detail = "non-app module imports :app package",
                    )
                }
            }
        }

        return CheckReport(
            checkId = CHECK_ID,
            activation = CheckActivation.Active,
            statusDetail = "active",
            violations = violations,
        )
    }
}
