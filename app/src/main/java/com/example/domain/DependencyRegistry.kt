package com.example.domain

/**
 * Verified companion dependency definitions (e.g. MicroG-RE for Morphe builds,
 * GmsCore for ReVanced/RVX builds, Shizuku for Shizuku-powered apps).
 * Never assumes every app from a developer shares the same dependency;
 * matches explicit package names, verified app slugs/keywords, or upstream metadata.
 */
data class DependencyRule(
    val id: String,
    val displayName: String,
    val packageName: String,
    val legacyPackageNames: List<String> = emptyList(),
    val minVersion: String = "",
    val officialRepoSlug: String,
    val officialRepoUrl: String,
    val releaseKeyword: String = "apk",
    val reason: String,
    val documentationSource: String,
    val isRequired: Boolean = true,
)

enum class DependencyStatusKind(val label: String) {
    INSTALLED("Installed & Ready"),
    INSTALLED_LEGACY("Legacy Package Installed"),
    OUTDATED("Update Recommended"),
    MISSING("Missing Companion"),
}

data class EvaluatedDependency(
    val rule: DependencyRule,
    val status: DependencyStatusKind,
    val installedPackageName: String? = null,
    val installedVersion: String? = null,
    val verificationNote: String = "",
)

object DependencyRegistry {

    val MORPHE_MICROG_RULE = DependencyRule(
        id = "morphe_microg_re",
        displayName = "MicroG-RE (Morphe GmsCore)",
        packageName = "app.morphe.android.gms",
        legacyPackageNames = listOf("app.revanced.android.gms"),
        minVersion = "8.0.0",
        officialRepoSlug = "MorpheApp/MicroG-RE",
        officialRepoUrl = "https://github.com/MorpheApp/MicroG-RE",
        releaseKeyword = "microg",
        reason = "Morphe-patched YouTube / YouTube Music builds require MicroG-RE to sign in to a Google account and receive push notifications without root.",
        documentationSource = "MorpheApp/MicroG-RE official README (v8.0+ uses app.morphe.android.gms)",
        isRequired = true,
    )

    val REVANCED_GMSCORE_RULE = DependencyRule(
        id = "revanced_gmscore",
        displayName = "ReVanced GmsCore",
        packageName = "app.revanced.android.gms",
        legacyPackageNames = listOf("com.mgoogle.android.gms"),
        minVersion = "0.3.13",
        officialRepoSlug = "ReVanced/GmsCore",
        officialRepoUrl = "https://github.com/ReVanced/GmsCore",
        releaseKeyword = "apk",
        reason = "Non-root ReVanced / RVX builds require GmsCore (MicroG) to provide Google account login and playback services.",
        documentationSource = "ReVanced/GmsCore official GitHub releases",
        isRequired = true,
    )

    val SHIZUKU_COMPANION_RULE = DependencyRule(
        id = "shizuku_companion",
        displayName = "Shizuku",
        packageName = "moe.shizuku.privileged.api",
        legacyPackageNames = emptyList(),
        minVersion = "",
        officialRepoSlug = "RikkaApps/Shizuku",
        officialRepoUrl = "https://github.com/RikkaApps/Shizuku",
        releaseKeyword = "shizuku",
        reason = "This utility uses Shizuku binder APIs to run privileged Android operations without root.",
        documentationSource = "RikkaApps/Shizuku official GitHub",
        isRequired = true,
    )

    /**
     * Explicit verified rules evaluated against both upstream catalogue metadata
     * and known package/app identifiers. Prevents false positives on unrelated apps.
     */
    fun findDependenciesFor(app: StoreApp): List<DependencyRule> {
        // Avoid self-dependency when browsing the companion itself
        val selfPkg = app.packageName.lowercase()
        val selfName = app.name.lowercase()
        val selfId = app.id.lowercase()
        val selfDesc = app.description.lowercase()
        val selfRepo = app.githubRepo.lowercase()

        if (
            selfPkg == "app.morphe.android.gms" ||
            selfPkg == "app.revanced.android.gms" ||
            selfPkg == "com.mgoogle.android.gms" ||
            selfRepo == "morpheapp/microg-re" ||
            selfRepo == "revanced/gmscore" ||
            "microg" in selfName && "morphe" !in selfDesc.replace("requires microg", "")
        ) {
            return emptyList()
        }

        val rules = mutableListOf<DependencyRule>()

        // 1. Orion's verified MicroG-dependent IDs & Morphe Google/YouTube builds
        val orionVerifiedMicrogIds = setOf("youtube-revanced", "yt-music-revanced", "google-photos-revanced")
        val isMorpheApp = (
            "morphe" in selfName ||
                "morphe" in selfId ||
                selfPkg.startsWith("app.morphe.") && selfPkg != "app.morphe.android.gms"
            )
        val isMorpheManagerOrUtility = "manager" in selfName || "microg" in selfName ||
            "gmscore" in selfName || "remover" in selfName || "helper" in selfName
        if (!isMorpheManagerOrUtility && (
                selfId in orionVerifiedMicrogIds ||
                    (isMorpheApp && (
                        "youtube" in selfName || "yt " in selfName || "yt music" in selfName ||
                            "photos" in selfName || "google news" in selfName ||
                            "microg" in selfDesc || "gmscore" in selfDesc ||
                            app.requiresMicroG ||
                            app.dependencyHints.any { "microg" in it.lowercase() || "gms" in it.lowercase() }
                        ))
                )
        ) {
            rules.add(MORPHE_MICROG_RULE)
        }

        // 2. ReVanced / RVX non-root patched builds
        val isRevancedBuild = (
            ("revanced" in selfName || "rvx" in selfName || "revanced extended" in selfName) &&
                "manager" !in selfName &&
                "gmscore" !in selfName &&
                "microg" !in selfName
            ) || (
            (selfPkg.startsWith("app.revanced.android.youtube") ||
                selfPkg.startsWith("app.revanced.android.apps.youtube") ||
                selfPkg.startsWith("app.rvx.android.youtube") ||
                selfPkg.startsWith("app.rvx.android.apps.youtube"))
            )
        if (isRevancedBuild && rules.none { it.id == MORPHE_MICROG_RULE.id }) {
            rules.add(REVANCED_GMSCORE_RULE)
        }

        // 3. Explicit upstream dependency metadata from apps.json
        if (rules.isEmpty() && (app.requiresMicroG || app.dependencyHints.any { "morphe" in it.lowercase() && "gms" in it.lowercase() })) {
            if ("morphe" in selfName || "morphe" in selfDesc || app.dependencyHints.any { "morphe" in it.lowercase() }) {
                rules.add(MORPHE_MICROG_RULE)
            } else {
                rules.add(REVANCED_GMSCORE_RULE)
            }
        }

        // 4. Shizuku companion requirement (skip Shizuku app itself)
        if (app.isShizuku && selfPkg != "moe.shizuku.privileged.api" && !selfName.equals("shizuku", ignoreCase = true)) {
            rules.add(SHIZUKU_COMPANION_RULE)
        }

        return rules.distinctBy { it.id }
    }

    /**
     * Evaluates dependency rules against real Android PackageManager installed packages.
     * Never reports a companion as installed unless actually present in installedByPackage.
     */
    fun evaluate(
        app: StoreApp,
        installedByPackage: Map<String, InstalledAppInfo>,
    ): List<EvaluatedDependency> {
        return findDependenciesFor(app).map { rule ->
            val primary = installedByPackage[rule.packageName]
            if (primary != null) {
                val outdated = rule.minVersion.isNotBlank() &&
                    primary.versionName.isNotBlank() &&
                    VersionUtils.compareVersions(primary.versionName, rule.minVersion) < 0
                if (outdated) {
                    EvaluatedDependency(
                        rule = rule,
                        status = DependencyStatusKind.OUTDATED,
                        installedPackageName = primary.packageName,
                        installedVersion = primary.versionName,
                        verificationNote = "Installed v${primary.versionName}, recommended v${rule.minVersion}+",
                    )
                } else {
                    EvaluatedDependency(
                        rule = rule,
                        status = DependencyStatusKind.INSTALLED,
                        installedPackageName = primary.packageName,
                        installedVersion = primary.versionName.ifBlank { "installed" },
                        verificationNote = "Verified via Android PackageManager",
                    )
                }
            } else {
                val legacy = rule.legacyPackageNames.firstNotNullOfOrNull { installedByPackage[it] }
                if (legacy != null) {
                    EvaluatedDependency(
                        rule = rule,
                        status = DependencyStatusKind.INSTALLED_LEGACY,
                        installedPackageName = legacy.packageName,
                        installedVersion = legacy.versionName,
                        verificationNote = "Found legacy ${legacy.packageName} (v${legacy.versionName.ifBlank { "?" }}). Newer builds may require ${rule.packageName}.",
                    )
                } else {
                    EvaluatedDependency(
                        rule = rule,
                        status = DependencyStatusKind.MISSING,
                        verificationNote = "${rule.packageName} is not installed on this device.",
                    )
                }
            }
        }
    }

    fun toStoreApp(rule: DependencyRule): StoreApp = StoreApp(
        id = "dep_${rule.id}",
        name = rule.displayName,
        description = rule.reason,
        iconUrl = "https://github.com/${rule.officialRepoSlug.substringBefore('/')}.png?size=128",
        repoUrl = rule.officialRepoUrl,
        githubRepo = rule.officialRepoSlug,
        gitlabRepo = "",
        gitlabDomain = "gitlab.com",
        codebergRepo = "",
        releaseKeyword = rule.releaseKeyword,
        packageName = rule.packageName,
        category = "Dependencies",
        author = rule.officialRepoSlug.substringBefore('/'),
        downloadUrl = "",
        screenshots = emptyList(),
        platform = "Android",
        sourceOrigin = "DependencyRegistry",
    )
}
