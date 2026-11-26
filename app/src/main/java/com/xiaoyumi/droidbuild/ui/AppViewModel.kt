package com.xiaoyumi.droidbuild.ui

import android.app.Application
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoyumi.droidbuild.DroidBuildApp
import com.xiaoyumi.droidbuild.I18n
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.core.DownloadService
import com.xiaoyumi.droidbuild.core.EnvInstaller
import com.xiaoyumi.droidbuild.core.InstallEvent
import com.xiaoyumi.droidbuild.core.ShellExecutor
import com.xiaoyumi.droidbuild.data.EnvConfig
import com.xiaoyumi.droidbuild.data.KeystoreInfo
import com.xiaoyumi.droidbuild.data.ProjectInfo
import com.xiaoyumi.droidbuild.scaffold.ProjectScaffolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val application = app as DroidBuildApp
    private val prefs = application.prefs

    /**
     * Build logs and snackbars are produced outside the Compose tree, so they cannot use
     * stringResource(). [I18n] resolves them against the in-app language.
     */
    private fun t(@androidx.annotation.StringRes id: Int, vararg args: Any): String =
        I18n.s(id, *args)

    /** Read-only access for UI-only flags (e.g. the SAF hint). */
    val prefsRef get() = prefs

    // Paths must follow the active environment, so they are resolved on every access.
    private val env get() = application.envManager
    val projectsRootPath: String get() = env.projectsRoot.absolutePath
    val envManager get() = env

    val environments: MutableStateFlow<List<com.xiaoyumi.droidbuild.data.EnvironmentInfo>> =
        MutableStateFlow(prefs.loadEnvironments())
    val activeEnvId: MutableStateFlow<String> = MutableStateFlow(prefs.activeEnvId())

    val envConfig: MutableStateFlow<EnvConfig> = MutableStateFlow(prefs.loadEnv(prefs.activeEnvId()))
    // Projects and signing keys belong to the environment: each one is fully isolated.
    val projects: MutableStateFlow<List<ProjectInfo>> =
        MutableStateFlow(prefs.loadProjects(prefs.activeEnvId()))

    // Build console state.
    private val _buildLog = MutableStateFlow("")
    val buildLog: StateFlow<String> = _buildLog
    private val _building = MutableStateFlow(false)
    val building: StateFlow<Boolean> = _building

    /** APK copy progress (0..1), or null when no copy is running. */
    val copyProgress: MutableStateFlow<Float?> = MutableStateFlow(null)

    /** Shown after a successful build: icon/name/version + install action. */
    val buildResult: MutableStateFlow<BuildResultInfo?> = MutableStateFlow(null)

    data class BuildResultInfo(
        val installUri: Uri,
        val label: String,
        val versionName: String,
        val packageName: String,
        val icon: android.graphics.Bitmap?,
        // True for an unsigned release: the result page warns in red that it cannot install,
        // but the install button stays enabled so the user can try anyway.
        val unsigned: Boolean = false,
        // Set only when the dialog was opened from the built-in file manager; the sign button
        // uses this real file path.
        val sourcePath: String = "",
    )

    // ------------------------------------------------------------------ signing keys

    val keystores: MutableStateFlow<List<KeystoreInfo>> =
        MutableStateFlow(prefs.loadKeystores(prefs.activeEnvId()))
    /**
     * Startup repair: the "installed" flag is only a cached hint. The real source of truth is
     * the on-disk toolchain. If the prefix, Gradle distribution and at least one platform are
     * present, the environment is usable even if the flag was left false (e.g. by a failed
     * edit/reset run), so the flag is restored instead of forcing the permission flow again.
     */
    init {
        // Repair every environment, not just the active one: any usable on-disk toolchain must
        // count at startup so the app never falls back into the permission flow while a working
        // environment exists.
        environments.value.forEach { info ->
            val cfg = prefs.loadEnv(info.id)
            if (!cfg.installed) {
                val manager = com.xiaoyumi.droidbuild.core.EnvManager(application, info.id)
                val hasPlatform = manager.platformsDir.listFiles()
                    ?.any { File(it, "android.jar").exists() } == true
                val usable = manager.isBootstrapReady() &&
                    manager.gradleHomeFor(cfg.gradleVersion).exists() && hasPlatform
                if (usable) prefs.saveEnv(info.id, cfg.copy(installed = true))
            }
        }
        // The active config may have been repaired above.
        envConfig.value = prefs.loadEnv(activeEnvId.value)
    }

    /** True when at least one environment has an installed (usable) toolchain. */
    fun hasUsableEnvironment(): Boolean =
        environments.value.any { prefs.loadEnv(it.id).installed }

    /**
     * Returns the id of an environment whose toolchain download was interrupted (the
     * in-progress marker is still set and it never reached the installed state).
     */
    fun interruptedInstallId(): String? = environments.value.firstOrNull {
        prefs.isInstallInProgress(it.id) && !prefs.loadEnv(it.id).installed
    }?.id

    /** Restarts the toolchain download for the active environment. */
    fun retryInterruptedInstall() {
        DownloadService.logs.value = ""
        DownloadService.state.value = DownloadService.InstallUiState.Idle
        DownloadService.start(application, envConfig.value)
    }

    /**
     * Dismisses the interrupted-install prompt.
     *
     * @param permanent when true the environment is force-marked installed and the marker is
     * cleared so the prompt never returns; when false the marker survives, so the next launch
     * shows the prompt again.
     */
    fun dismissInterruptedInstall(permanent: Boolean) {
        val id = activeEnvId.value
        if (permanent) {
            val cfg = envConfig.value.copy(installed = true)
            envConfig.value = cfg
            prefs.saveEnv(id, cfg)
        }
        prefs.setInstallInProgress(id, false)
    }

    /** Clears the in-progress marker after a successful install. */
    fun clearInstallInProgress() {
        prefs.setInstallInProgress(activeEnvId.value, false)
    }

    private var keystoreManager = com.xiaoyumi.droidbuild.core.KeystoreManager(application.envManager)
    /** Read-only access for the toolbox signature tools. */
    val keystoreManagerRef get() = keystoreManager

    /** Pending release build that needs a key selected before it can be signed/installed. */
    val releaseSignRequest: MutableStateFlow<String?> = MutableStateFlow(null)

    // ------------------------------------------------------------------ environments

    /**
     * Holds the name chosen in the create dialog while the user configures the toolchain.
     * Nothing is created on disk yet: the environment only exists after
     * [commitPendingEnvironment] runs on the setup screen's "next" step.
     */
    private var pendingEnvName: String? = null

    /** Remembers the user's chosen name without touching disk or switching environments. */
    fun prepareEnvironment(name: String) {
        pendingEnvName = name
    }

    /**
     * Actually creates the pending environment: allocates its id, writes the chosen config,
     * registers it and switches to it. Called only from the toolchain screen's next step.
     *
     * On the very first run the default placeholder (env1) is reused instead of allocating
     * env2 alongside a phantom env1.
     */
    fun commitPendingEnvironment(cfg: EnvConfig): String {
        val existing = environments.value
        val firstRunPlaceholder = existing.singleOrNull()
            ?.takeIf { it.id == com.xiaoyumi.droidbuild.data.EnvironmentInfo.DEFAULT_ID &&
                !File(application.filesDir, it.id).exists() }

        val id: String
        val displayName: String
        if (firstRunPlaceholder != null) {
            id = firstRunPlaceholder.id
            displayName = pendingEnvName ?: firstRunPlaceholder.name
        } else {
            var index = 1
            while (existing.any { it.id == "env$index" } ||
                File(application.filesDir, "env$index").exists()
            ) index++
            id = "env$index"
            displayName = pendingEnvName ?: t(R.string.env_default_name, index)
        }

        File(application.filesDir, id).mkdirs()
        val info = com.xiaoyumi.droidbuild.data.EnvironmentInfo(id, displayName)
        val updated = existing.filterNot { it.id == id } + info
        environments.value = updated
        prefs.saveEnvironments(updated)
        prefs.saveEnv(id, cfg)
        pendingEnvName = null
        switchEnvironment(id)
        return id
    }

    /**
     * Cancels setup navigation. Since the environment is only created on the final step,
     * there is nothing on disk to delete — the in-memory name is simply dropped.
     */
    fun abortPendingEnvironment(): Boolean {
        val had = pendingEnvName != null
        pendingEnvName = null
        return had
    }

    /** True while a name is awaiting its toolchain configuration. */
    fun isPendingEnvironment(id: String): Boolean = pendingEnvName != null

    /**
     * Applies edited settings: obsolete toolchain components are deleted and the rest is
     * re-downloaded by the installer.
     */
    fun applyEnvChanges(cfg: EnvConfig) {
        envConfig.value = cfg.copy(installed = false)
        prefs.saveEnv(activeEnvId.value, envConfig.value)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { EnvInstaller(env).pruneObsolete(envConfig.value) { } }
        }
    }

    /**
     * Wipes every downloaded component of the active environment while keeping its projects
     * and signing keys, then starts a fresh install with the current configuration.
     */
    fun resetEnvironment() {
        // Clear the last install result first so the install screen does not immediately think
        // the (old) previous run has finished.
        DownloadService.logs.value = ""
        DownloadService.state.value = DownloadService.InstallUiState.Idle
        viewModelScope.launch(Dispatchers.IO) {
            val kept = setOf("projects", "keystores")
            env.root.listFiles()?.forEach {
                if (it.name !in kept) it.deleteRecursively()
            }
            env.root.mkdirs()
            val cfg = envConfig.value.copy(installed = false)
            envConfig.value = cfg
            prefs.saveEnv(activeEnvId.value, cfg)
            DownloadService.start(application, cfg)
        }
    }

    /** Makes [id] the active environment; all toolchain paths follow immediately. */
    fun switchEnvironment(id: String) {
        application.useEnvironment(id)
        prefs.saveActiveEnvId(id)
        activeEnvId.value = id
        envConfig.value = prefs.loadEnv(id)
        projects.value = prefs.loadProjects(id)
        keystores.value = prefs.loadKeystores(id)
        keystoreManager = com.xiaoyumi.droidbuild.core.KeystoreManager(application.envManager)
    }

    /** Deletes an environment directory and its config; the active one falls back to another. */
    fun deleteEnvironment(info: com.xiaoyumi.droidbuild.data.EnvironmentInfo) {
        val remaining = environments.value.filterNot { it.id == info.id }
        if (remaining.isEmpty()) {
            notice.value = t(R.string.env_keep_one)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            File(application.filesDir, info.id).deleteRecursively()
        }
        environments.value = remaining
        prefs.saveEnvironments(remaining)
        if (info.id == activeEnvId.value) switchEnvironment(remaining.first().id)
        notice.value = t(R.string.env_deleted, info.name)
    }

    /** Whether [id] already has an installed toolchain (reads the per-environment config). */
    fun isEnvInstalled(id: String): Boolean = prefs.loadEnv(id).installed

    fun envSummary(id: String): String {
        val c = prefs.loadEnv(id)
        return "AGP ${c.agpVersion} · JDK ${c.jdkVersion} · Gradle ${c.gradleVersion} · SDK " +
            c.sdkApis.sortedDescending().joinToString("/")
    }

    fun renameEnvironment(id: String, newName: String) {
        val updated = environments.value.map {
            if (it.id == id) it.copy(name = newName.ifBlank { it.name }) else it
        }
        environments.value = updated
        prefs.saveEnvironments(updated)
    }

    /** Release requested without any verified keystore: prompt the user to configure one. */
    val needKeystore: MutableStateFlow<Boolean> = MutableStateFlow(false)

    /** Entry point for the "构建 Release 版本" menu item. */
    fun startReleaseBuild(project: ProjectInfo) {
        if (hasUsableKeystore()) build(project, release = true) else needKeystore.value = true
    }

    /** Transient busy banner text (copying, signing ...), null when idle. */
    val busyMessage: MutableStateFlow<String?> = MutableStateFlow(null)

    /** One-off error/notice text consumed by the UI as a snackbar. */
    val notice: MutableStateFlow<String?> = MutableStateFlow(null)

    fun createKeystore(
        name: String,
        storePassword: String,
        alias: String,
        keyPassword: String,
        validityYears: Int,
        cn: String,
        ou: String,
        o: String,
        l: String,
        st: String,
        c: String,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            busyMessage.value = t(R.string.keystore_generating)
            val result = keystoreManager.create(
                envConfig.value, name, storePassword, alias, keyPassword,
                validityYears, cn, ou, o, l, st, c,
            )
            busyMessage.value = null
            result.fold(
                onSuccess = { info ->
                    val updated = keystores.value.filterNot { it.name == info.name } + info
                    keystores.value = updated
                    prefs.saveKeystores(activeEnvId.value, updated)
                    notice.value = t(R.string.keystore_generated_pending, info.name)
                },
                onFailure = { notice.value = it.message ?: t(R.string.keystore_generate_failed) },
            )
        }
    }

    /** Verifies the credentials of an existing keystore and marks it usable. */
    fun importKeystore(info: KeystoreInfo, storePassword: String, alias: String, keyPassword: String) {
        viewModelScope.launch(Dispatchers.IO) {
            busyMessage.value = t(R.string.keystore_verifying)
            val result = keystoreManager.verify(
                envConfig.value, info, storePassword, alias, keyPassword
            )
            busyMessage.value = null
            result.fold(
                onSuccess = { verified ->
                    val updated = keystores.value.map { if (it.name == verified.name) verified else it }
                    keystores.value = updated
                    prefs.saveKeystores(activeEnvId.value, updated)
                    notice.value = t(R.string.keystore_imported, verified.name)
                },
                onFailure = { notice.value = it.message ?: t(R.string.keystore_import_failed) },
            )
        }
    }

    /**
     * Copies an external JKS file (picked through SAF) into the managed keystore directory.
     * Like freshly generated keys, it lands in the "未导入" group until the user verifies it.
     */
    fun importKeystoreFile(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            busyMessage.value = t(R.string.keystore_copying)
            val displayName = runCatching {
                application.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
                }
            }.getOrNull().orEmpty()
            val base = displayName.removeSuffix(".jks").removeSuffix(".keystore")
                .ifBlank { "imported" }
            runCatching {
                val name = keystoreManager.uniqueName(base)
                val stream = application.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException(t(R.string.keystore_unreadable_file))
                val file = keystoreManager.storeCopy(name, stream)
                KeystoreInfo(
                    name = name,
                    path = file.absolutePath,
                    alias = "",
                    storePassword = "",
                    keyPassword = "",
                    dname = "",
                    imported = false,
                )
            }.fold(
                onSuccess = { info ->
                    busyMessage.value = null
                    val updated = keystores.value + info
                    keystores.value = updated
                    prefs.saveKeystores(activeEnvId.value, updated)
                    notice.value = t(R.string.keystore_pending_verify, info.name)
                },
                onFailure = { e ->
                    busyMessage.value = null
                    notice.value = e.message ?: t(R.string.keystore_import_file_failed)
                },
            )
        }
    }

    /**
     * Exports a keystore (imported or not) to a user-chosen destination through SAF.
     * The JKS bytes are copied verbatim, so the file works in Android Studio / keytool.
     */
    fun exportKeystore(info: KeystoreInfo, target: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            busyMessage.value = t(R.string.keystore_exporting)
            val result = runCatching {
                val source = File(info.path)
                if (!source.exists())
                    throw IllegalStateException(t(R.string.keystore_file_missing, info.path))
                val out = application.contentResolver.openOutputStream(target)
                    ?: throw IllegalStateException(t(R.string.keystore_target_unwritable))
                out.use { o -> source.inputStream().use { it.copyTo(o) } }
            }
            busyMessage.value = null
            notice.value = result.fold(
                onSuccess = { t(R.string.keystore_exported, info.name) },
                onFailure = { t(R.string.keystore_export_failed, it.message ?: "") },
            )
        }
    }

    fun deleteKeystore(info: KeystoreInfo) {
        runCatching { File(info.path).delete() }
        val updated = keystores.value.filterNot { it.name == info.name }
        keystores.value = updated
        prefs.saveKeystores(activeEnvId.value, updated)
        notice.value = t(R.string.keystore_deleted, info.name)
    }

    /** True when at least one keystore has been verified and can sign release builds. */
    fun hasUsableKeystore(): Boolean = keystores.value.any { it.imported }

    /** Signs the pending release APK with [info], then shows the install dialog. */
    fun signRelease(info: KeystoreInfo) {
        val request = releaseSignRequest.value ?: return
        releaseSignRequest.value = null
        viewModelScope.launch(Dispatchers.IO) {
            busyMessage.value = t(R.string.sign_signing)
            val apk = File(request)
            // "app-release-unsigned.apk" -> "app-release.apk" so the shared copy reads naturally.
            val signedName = apk.name.replace("-unsigned", "")
            val privateRoot = application.filesDir.canonicalPath
            val isPrivate = apk.canonicalPath.startsWith(privateRoot + File.separator)
            val outFile = if (isPrivate) {
                File(env.tmp, signedName)
            } else {
                File(apk.parentFile, signedName)
            }
            val result = keystoreManager.sign(envConfig.value, apk, outFile, info)
            busyMessage.value = null
            if (result.isFailure) {
                val err = result.exceptionOrNull()?.message ?: t(R.string.sign_failed_fallback)
                emitLog("\n$err\n")
                notice.value = err
                return@launch
            }
            emitLog(t(R.string.sign_success_log, info.name, outFile.name))
            prepareResult(outFile)
        }
    }

    fun persistEnv(cfg: EnvConfig) {
        envConfig.value = cfg
        prefs.saveEnv(activeEnvId.value, cfg)
    }

    /**
     * The Gradle version an AGP release insists on. AGP 9.0 evaluates a version check plugin
     * that refuses anything below Gradle 9.1, so the pair must always stay consistent.
     */
    fun gradleForAgp(agpVersion: String): String =
        com.xiaoyumi.droidbuild.core.ToolManifest.AGP_CHOICES
            .firstOrNull { it.agp == agpVersion }?.gradle ?: envConfig.value.gradleVersion

    fun createProject(project: ProjectInfo): Result<Unit> = runCatching {
        ProjectScaffolder(env, application).scaffold(project, envConfig.value)
        val updated = listOf(project) + projects.value
        projects.value = updated
        prefs.saveProjects(activeEnvId.value, updated)
    }

    /** Creates only an empty project folder: no template, no scaffolded files at all. */
    fun createEmptyProject(project: ProjectInfo): Result<Unit> = runCatching {
        File(project.path).mkdirs()
        val updated = listOf(project) + projects.value
        projects.value = updated
        prefs.saveProjects(activeEnvId.value, updated)
    }

    fun findProject(name: String): ProjectInfo? = projects.value.firstOrNull { it.name == name }

    private val projectUiStates = mutableMapOf<String, ProjectUiState>()

    /** Workspace tabs and panel state, kept per project across screen navigation. */
    @Synchronized
    fun projectUiState(name: String, startDir: String, fileTitle: String): ProjectUiState =
        projectUiStates.getOrPut(startDir.ifBlank { name }) { ProjectUiState(startDir, fileTitle) }

    /** Removes the project entry and deletes its whole folder from disk (on the IO thread). */
    suspend fun deleteProject(project: ProjectInfo): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(project.path)
            if (dir.exists()) dir.deleteRecursively()
            // Conversations are keyed by the project path; without this they survive the
            // project and later reappear / keep consuming space.
            com.xiaoyumi.droidbuild.ai.AiChatSessions.deleteForProject(application, project.path)
            val updated = projects.value.filterNot { it.name == project.name }
            projects.value = updated
            prefs.saveProjects(activeEnvId.value, updated)
        }
    }

    /**
     * Persists edited project info. When the path changed, the whole project directory is
     * copied to the new location and the old one is removed only after a successful copy.
     */
    suspend fun updateProject(old: ProjectInfo, new: ProjectInfo): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (old.path != new.path) {
                    val src = File(old.path)
                    val dst = File(new.path)
                    dst.parentFile?.mkdirs()
                    if (dst.exists() && dst.listFiles()?.isNotEmpty() == true)
                        throw IllegalStateException(t(R.string.project_target_exists))
                    src.copyRecursively(dst, overwrite = false)
                    src.deleteRecursively()
                }
                val updated = projects.value.map { if (it.name == old.name) new else it }
                projects.value = updated
                prefs.saveProjects(activeEnvId.value, updated)
            }
        }

    fun build(project: ProjectInfo, release: Boolean) {
        if (_building.value) return
        _building.value = true
        _buildLog.value = ""
        val shell = ShellExecutor(env)
        val projectDir = File(project.path)
        val task = if (release) "assembleRelease" else "assembleDebug"
        viewModelScope.launch(Dispatchers.IO) {
            try {
            // Projects scaffolded by older versions omit buildToolsVersion, which makes AGP ask
            // for its default (34.0.0) and fail without licences. Add it before building.
            patchBuildTools(projectDir, project.compileSdk)
            // AGP/Gradle compatibility guard: never hand a project to a Gradle that AGP rejects.
            val requiredGradle = gradleForAgp(envConfig.value.agpVersion)
            if (requiredGradle != envConfig.value.gradleVersion) {
                emitLog(
                    t(
                        R.string.build_gradle_mismatch_log,
                        envConfig.value.gradleVersion,
                        envConfig.value.agpVersion,
                        requiredGradle,
                    )
                )
            }
            if (!File(env.gradleHomeFor(requiredGradle), "bin/gradle").exists()) {
                val err = t(
                    R.string.build_gradle_missing,
                    envConfig.value.agpVersion,
                    requiredGradle,
                    envConfig.value.gradleVersion,
                )
                emitLog("\n$err\n")
                notice.value = err
                _building.value = false
                return@launch
            }
            // SDK components are prepared quietly: licence/apt maintenance chatter does not
            // belong in a user-facing build log, only a real failure does.
            runCatching { EnvInstaller(env).ensureSdk(envConfig.value, {}, requiredApi = project.compileSdk) }.onFailure {
                emitLog(t(R.string.build_sdk_check_failed_log, it.message ?: ""))
            }
            emitLog("> gradle $task\n")
            val buildCfg = envConfig.value.copy(gradleVersion = requiredGradle)
            val code = shell.gradle(projectDir, task, buildCfg) { line ->
                emitLog(line + "\n")
            }
            emitLog(
                if (code == 0) t(R.string.build_success_log)
                else t(R.string.build_failed_log, code)
            )
            if (code == 0) {
                val apk = locateApk(projectDir, release)
                if (apk != null) {
                    if (release) {
                        // Release APKs are unsigned by AGP unless a signingConfig was injected.
                        if (hasUsableKeystore()) {
                            emitLog(t(R.string.build_signing_key_prompt_log))
                            releaseSignRequest.value = apk.absolutePath
                        } else {
                            // No key: still treat the unsigned APK as a normal result — it is
                            // copied to Documents like any other and the result page warns it
                            // cannot install, while leaving the install button usable.
                            emitLog(t(R.string.build_release_unsigned_log))
                            prepareResult(apk, unsigned = true)
                        }
                    } else {
                        prepareResult(apk)
                    }
                }
            }
            } catch (t: Throwable) {
                // A crash here would take the whole app down: report it inside the log instead.
                emitLog(t(R.string.build_internal_error_log, t.message ?: t.toString()))
                notice.value = t(R.string.build_flow_failed, t.message ?: t.toString())
            } finally {
                _building.value = false
            }
        }
    }

    private fun locateApk(projectDir: File, release: Boolean): File? {
        val dir = File(projectDir, "app/build/outputs/apk/${if (release) "release" else "debug"}")
        val apk = dir.listFiles()?.firstOrNull { it.extension == "apk" }
        emitLog(
            if (apk != null) t(R.string.build_artifact_log, apk.absolutePath)
            else t(R.string.build_artifact_missing_log)
        )
        return apk
    }

    /**
     * Decides where the installable APK lives. When the project is inside the private
     * directory, the APK is copied to the public Documents/DroidBuild folder (with a progress
     * dialog); projects already on shared storage are used directly with no copy.
     *
     * Metadata (label/icon/version) is always parsed from [apk], a real readable File — never
     * from a content:// URI. The install URI is tracked separately and only used for the
     * system installer intent.
     */
    private suspend fun prepareResult(
        apk: File,
        unsigned: Boolean = false,
        sourcePath: String = "",
    ) {
        val privateRoot = application.filesDir.canonicalPath
        val isPrivate = apk.canonicalPath.startsWith(privateRoot + File.separator)

        val installUri = if (isPrivate) {
            emitLog(t(R.string.build_apk_private_copy_log))
            copyToDocuments(apk)
        } else {
            emitLog(t(R.string.build_apk_public_log))
            FileProvider.getUriForFile(
                application, "com.xiaoyumi.droidbuild.fileprovider", apk
            )
        }

        // Metadata parsing happens off the main thread and never throws: a broken/odd APK must
        // not kill the app right after a successful copy.
        buildResult.value = withContext(Dispatchers.IO) {
            runCatching { readArchiveInfo(apk, installUri, unsigned) }.getOrElse {
                emitLog(t(R.string.build_apk_read_failed_log, it.message ?: ""))
                BuildResultInfo(
                    installUri,
                    projectLabelFallback(apk.absolutePath),
                    "1.0",
                    "",
                    null,
                    unsigned,
                    sourcePath = sourcePath,
                )
            }
        }
    }

    /** Public wrapper used by the toolbox signer: publish an APK into Documents/DroidBuild. */
    suspend fun publishApkToDocuments(apk: File): Uri = copyToDocuments(apk)

    /** Copies the APK to Documents/DroidBuild, trying direct File access then MediaStore. */
    private suspend fun copyToDocuments(apk: File): Uri = withContext(Dispatchers.IO) {
        copyProgress.value = 0f
        val targetDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            "DroidBuild",
        )
        val target = File(targetDir, apk.name)
        try {
            targetDir.mkdirs()
            streamCopy(apk, target)
            copyProgress.value = 1f
            FileProvider.getUriForFile(
                application, "com.xiaoyumi.droidbuild.fileprovider", target
            )
        } catch (t: Throwable) {
            // Scoped storage blocked direct file access: fall back to MediaStore and return its
            // content URI directly (no sentinel file, no fake path).
            if (target.exists()) target.delete()
            copyViaMediaStore(apk)
        } finally {
            // Small delay so the dialog visibly reaches 100% before the result screen opens.
            Thread.sleep(400)
            copyProgress.value = null
        }
    }

    private fun streamCopy(source: File, target: File) {
        File(target.absolutePath + ".part").outputStream().use { out ->
            source.inputStream().use { input ->
                val total = source.length().coerceAtLeast(1)
                val buffer = ByteArray(64 * 1024)
                var copied = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    copied += n
                    copyProgress.value = (copied.toFloat() / total).coerceIn(0f, 1f)
                }
                out.flush()
            }
        }
        File(target.absolutePath + ".part").renameTo(target)
    }

    /** MediaStore fallback for devices where direct writes to Documents are denied. */
    private fun copyViaMediaStore(apk: File): Uri {
        val resolver = application.contentResolver
        val values = android.content.ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, apk.name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOCUMENTS}/DroidBuild")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Files.getContentUri("external")
        val uri = resolver.insert(collection, values)
            ?: throw IllegalStateException(t(R.string.media_store_create_failed))
        resolver.openOutputStream(uri)?.use { out ->
            apk.inputStream().use { it.copyTo(out, 64 * 1024) }
        } ?: throw IllegalStateException(t(R.string.media_store_write_failed))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }

    /**
     * Reads label/version/icon from [apk], which is always a real readable File. The separate
     * [installUri] (a FileProvider or MediaStore content URI) is only handed to the installer.
     */
    private fun readArchiveInfo(
        apk: File,
        installUri: Uri,
        unsigned: Boolean = false,
        sourcePath: String = "",
    ): BuildResultInfo {
        val pm = application.packageManager
        val realPath = apk.absolutePath

        // Parse the archive directly with PackageManager. The source path is always a real,
        // readable APK File (never a content:// URI), so label and icon resources resolve.
        val arch = pm.getPackageArchiveInfo(realPath, 0)
        val appInfo = arch?.applicationInfo?.apply {
            sourceDir = realPath
            publicSourceDir = realPath
        }

        var label = appInfo?.let { runCatching { it.loadLabel(pm).toString() }.getOrNull() }
        // Reject a raw integer resource id in case the ROM fails to resolve it.
        if (label.isNullOrBlank() || label.toIntOrNull() != null) label = null
        // Convert to a small bitmap here (IO thread) so the dialog never allocates on the UI.
        val icon = appInfo?.let {
            runCatching {
                it.loadIcon(pm).let { d ->
                    android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
                        .also { bmp ->
                            val canvas = android.graphics.Canvas(bmp)
                            d.setBounds(0, 0, 96, 96)
                            d.draw(canvas)
                        }
                }
            }.getOrNull()
        }
        if (label == null) label = projectLabelFallback(realPath)

        return BuildResultInfo(
            installUri = installUri,
            label = label,
            versionName = arch?.versionName ?: "1.0",
            packageName = arch?.packageName ?: "",
            icon = icon,
            unsigned = unsigned,
            sourcePath = sourcePath,
        )
    }

    private fun projectLabelFallback(path: String): String =
        File(path).nameWithoutExtension.replaceFirstChar { it.uppercase() }

    /** File manager tapped an APK: copy it out (when private) and show the install dialog. */
    fun inspectApkFile(file: File) {
        viewModelScope.launch {
            prepareResult(file, sourcePath = file.absolutePath)
        }
    }

    /** The install dialog was opened from the file manager: pick a key to sign that file. */
    fun requestSignOfResult() {
        val info = buildResult.value ?: return
        val path = info.sourcePath
        if (path.isBlank()) return
        buildResult.value = null
        releaseSignRequest.value = path
    }

    /** Launches the system package installer; returns a user-readable failure message. */
    fun installApk(uri: Uri): Result<Unit> {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        // First try the standard ACTION_VIEW; if nothing handles it, fall back to the legacy
        // ACTION_INSTALL_PACKAGE used by some OEM package installers.
        val firstError = runCatching {
            application.startActivity(viewIntent)
            return Result.success(Unit)
        }.exceptionOrNull()

        val legacyIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            data = uri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            application.startActivity(legacyIntent)
            Unit
        }.recoverCatching {
            // Last resort: open the "install unknown apps" settings for this package.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val settings = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${application.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                application.startActivity(settings)
                Unit
            } else {
                throw IllegalStateException(
                    t(
                        R.string.installer_failed_fmt,
                        "${firstError?.message}; ${it.message}",
                    )
                )
            }
        }
    }

    /**
     * Inserts an explicit buildToolsVersion into an existing app/build.gradle when missing,
     * so AGP stops falling back to its default (34.0.0) and trying to download it.
     */
    private fun patchBuildTools(projectDir: File, compileSdk: Int) {
        val gradleFile = File(projectDir, "app/build.gradle")
        if (!gradleFile.exists()) return
        val text = gradleFile.readText()
        if (text.contains("buildToolsVersion")) return
        val api = compileSdk
        val version = com.xiaoyumi.droidbuild.core.ToolManifest.buildToolsVersion(api)
        val patched = text.replaceFirst(
            Regex("compileSdk\\s+[0-9]+"),
            "compileSdk $api\n                buildToolsVersion '$version'",
        )
        if (patched != text) {
            gradleFile.writeText(patched)
            emitLog(t(R.string.build_patch_build_tools_log, version))
        }
    }

    /** Regenerates script wrappers and fixes shebangs (called when the terminal screen opens). */
    fun ensureWrappers() {
        if (!env.isBootstrapReady()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val installer = EnvInstaller(env)
                installer.writeAptConfig { }
                installer.patchPrefixPaths { }
                installer.rewriteShebangs { }
                installer.rebuildWrappers { }
            }
        }
    }

    // MutableStateFlow.value is safe to update from any thread.
    private fun emitLog(text: String) {
        _buildLog.value += text
    }
}
