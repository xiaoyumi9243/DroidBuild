package com.xiaoyumi.droidbuild.core

import com.xiaoyumi.droidbuild.I18n
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.data.EnvConfig
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths

sealed class InstallEvent {
    data class Stage(val message: String) : InstallEvent()
    data class Progress(val item: String, val fraction: Float) : InstallEvent()
    data class Log(val line: String) : InstallEvent()
}

/**
 * Orchestrates the full toolchain installation. Call [run] on a background thread.
 *
 * Robustness contract:
 *  - every component writes a completion marker; finished components are skipped on re-entry,
 *    so backgrounding the app or restarting never re-downloads what is already installed;
 *  - downloads are kept in a persistent archive dir and resume via Range (see [Downloader]);
 *  - a failing component is retried in later rounds instead of aborting the whole install.
 */
class EnvInstaller(private val env: EnvManager) {

    private lateinit var cfg: EnvConfig
    private lateinit var repo: TermuxRepo
    private var shell: ShellExecutor? = null

    companion object {
        // The Termux prefix baked into all upstream .deb archives.
        private const val UPSTREAM_PREFIX = "/data/data/com.termux/files/usr"
        private const val MAX_ROUNDS = 3
    }

    fun run(config: EnvConfig, emit: (InstallEvent) -> Unit) {
        cfg = config
        repo = TermuxRepo(env.cache, config.sourceRegion)

        // 1. Termux bootstrap ---------------------------------------------------------------
        emit(InstallEvent.Stage(I18n.s(R.string.install_stage_bootstrap)))
        if (env.isDone("bootstrap") && env.isBootstrapReady()) {
            emit(InstallEvent.Log(I18n.s(R.string.install_log_bootstrap_exists)))
        } else {
            installBootstrap(emit)
            if (env.isBootstrapReady()) env.markDone("bootstrap")
        }
        shell = ShellExecutor(env)
        verifyShell(emit)
        writeAptConfig(emit)
        patchPrefixPaths(emit)
        rewriteShebangs(emit)
        rebuildWrappers(emit)

        // 2. Resolve the dependency closure -------------------------------------------------
        val roots = buildList {
            add(ToolManifest.jdkPackage(config.jdkVersion))
            // bash is needed by many wrapper scripts (e.g. pkg).
            add("bash")
            if (config.includeAapt2) addAll(ToolManifest.NATIVE_PACKAGES)
            // C/C++ host-side tooling: CMake drives the NDK toolchain, Ninja executes the build.
            if (config.includeNdk) addAll(ToolManifest.NDK_PACKAGES)
        }
        emit(InstallEvent.Stage(I18n.s(R.string.install_stage_resolve)))
        val resolution = repo.resolve(roots) { emit(InstallEvent.Log(it)) }
        emit(InstallEvent.Log(I18n.s(R.string.install_log_packages_count, resolution.packages.size)))

        // 3. Install packages with retry rounds; failures are collected, not fatal ----------
        val pending = resolution.packages.toMutableList()
        for (round in 1..MAX_ROUNDS) {
            if (pending.isEmpty()) break
            emit(InstallEvent.Log(I18n.s(R.string.install_log_round, round, pending.size)))
            val failed = mutableListOf<TermuxRepo.Entry>()
            pending.forEachIndexed { i, entry ->
                val marker = "pkg.${entry.name}"
                if (env.isDone(marker)) {
                    emit(InstallEvent.Log(I18n.s(R.string.install_log_pkg_skipped, entry.name)))
                    return@forEachIndexed
                }
                emit(InstallEvent.Stage(I18n.s(R.string.install_stage_package, entry.name, entry.version)))
                val ok = try {
                    installDeb(entry, resolution.baseUrl, i, pending.size, emit)
                    env.markDone(marker)
                    emit(InstallEvent.Log(I18n.s(R.string.install_log_pkg_done, entry.name)))
                    true
                } catch (t: Throwable) {
                    emit(InstallEvent.Log(I18n.s(R.string.install_log_pkg_failed, entry.name, t.message ?: "")))
                    failed.add(entry)
                    false
                }
            }
            pending.clear(); pending.addAll(failed)
        }
        if (pending.isNotEmpty()) {
            throw IllegalStateException(
                I18n.s(
                    R.string.install_error_packages,
                    MAX_ROUNDS,
                    pending.joinToString { it.name },
                )
            )
        }
        // New packages may add shebang scripts; regenerate wrappers for them.
        patchPrefixPaths(emit)
        rewriteShebangs(emit)
        rebuildWrappers(emit)

        // 4. Gradle (portable zip, version matched to the selected AGP) --------------------
        emit(InstallEvent.Stage(I18n.s(R.string.install_stage_gradle, cfg.gradleVersion)))
        val gradleMarker = "gradle.${cfg.gradleVersion}"
        if (env.isDone(gradleMarker)) {
            emit(InstallEvent.Log(I18n.s(R.string.install_log_gradle_exists)))
        } else {
            val g = File(env.archives, "gradle-${cfg.gradleVersion}.zip")
            var lastError: Throwable? = null
            var ok = false
            for (gu in ToolManifest.gradleUrls(cfg.gradleVersion, cfg.sourceRegion)) {
                emit(InstallEvent.Log("\$ download $gu"))
                try {
                    Downloader.download(gu, g, attempts = 2, onProgress = { f, _, _ ->
                        emit(InstallEvent.Progress("Gradle ${cfg.gradleVersion}", f))
                    })
                    ok = true; break
                } catch (t: Throwable) {
                    lastError = t
                    emit(InstallEvent.Log(I18n.s(R.string.install_log_switch_mirror)))
                }
            }
            if (!ok) throw IllegalStateException(I18n.s(R.string.install_error_gradle, lastError?.message ?: ""))
            val tools = File(env.root, "tools").apply { mkdirs() }
            Downloader.unzip(g, tools)
            env.markDone(gradleMarker)
        }

        // 5. Android platform (android.jar) ------------------------------------------------
        emit(InstallEvent.Stage(I18n.s(R.string.install_stage_platform, config.sdkApi)))
        installPlatform(config.sdkApi, emit)

        emit(InstallEvent.Stage(I18n.s(R.string.install_stage_build_tools, ToolManifest.buildToolsVersion(config.sdkApi))))
        installBuildTools(config.sdkApi, emit)

        emit(InstallEvent.Stage(I18n.s(R.string.install_stage_licenses)))
        acceptLicenses(emit)

        if (config.includeNdk) {
            emit(InstallEvent.Stage(I18n.s(R.string.install_stage_ndk)))
            installNdk(emit)
        }

        emit(InstallEvent.Stage(I18n.s(R.string.install_stage_done)))
    }

    /**
     * Makes sure the SDK pieces a build needs are present. Older installs only fetched the
     * platform, so this is also called right before a build to add build-tools and licences
     * without forcing the user to reinstall the whole environment.
     */
    /**
     * Deletes toolchain components that are no longer part of [config]: other JDK versions,
     * other Gradle versions, platforms removed from the SDK list and their build-tools.
     * Projects and keystores are never touched.
     */
    fun pruneObsolete(config: EnvConfig, emit: (InstallEvent) -> Unit) {
        cfg = config
        // JDKs live in prefix/lib/jvm/java-<ver>-openjdk.
        val jvmDir = File(env.prefix, "lib/jvm")
        jvmDir.listFiles()?.forEach { dir ->
            val kept = dir.name.contains("java-${config.jdkVersion}-openjdk") ||
                dir.name.contains("jdk-${config.jdkVersion}") ||
                dir.name.contains("${config.jdkVersion}-openjdk")
            if (!kept) {
                dir.deleteRecursively()
                emit(InstallEvent.Log(I18n.s(R.string.install_log_removed_jdk, dir.name)))
            }
        }
        // Gradle distributions.
        val toolsDir = File(env.root, "tools")
        toolsDir.listFiles()?.forEach { dir ->
            if (dir.name.startsWith("gradle-") && dir.name != "gradle-${config.gradleVersion}") {
                dir.deleteRecursively()
                env.clearMarker("gradle.${dir.name.removePrefix("gradle-")}")
                emit(InstallEvent.Log(I18n.s(R.string.install_log_removed_gradle, dir.name)))
            }
        }
        // Android platforms and matching build-tools.
        val keepPlatforms = config.sdkApis.map { "android-$it" }.toSet()
        env.platformsDir.listFiles()?.forEach { dir ->
            if (dir.name !in keepPlatforms) {
                dir.deleteRecursively()
                env.clearMarker("platform.${dir.name.removePrefix("android-")}")
                emit(InstallEvent.Log(I18n.s(R.string.install_log_removed_platform, dir.name)))
            }
        }
        if (!config.includeNdk) {
            if (env.ndkRoot.exists()) {
                env.ndkRoot.deleteRecursively()
                env.clearMarker("ndk")
                emit(InstallEvent.Log(I18n.s(R.string.install_log_removed_ndk)))
            }
        }
        val keepBt = config.sdkApis.map { ToolManifest.buildToolsVersion(it) }.toSet()
        env.buildToolsDir.listFiles()?.forEach { dir ->
            if (dir.isDirectory && dir.name !in keepBt) {
                dir.deleteRecursively()
                emit(InstallEvent.Log(I18n.s(R.string.install_log_removed_build_tools, dir.name)))
            }
        }
    }

    fun ensureSdk(
        config: EnvConfig,
        emit: (InstallEvent) -> Unit = {},
        requiredApi: Int? = null,
    ) {
        cfg = config
        val apis = (config.sdkApis + listOfNotNull(requiredApi)).distinct()
        apis.forEach { normalizePlatform(it, emit) }
        apis.sortedDescending().forEach { api ->
            installPlatform(api, emit)
            installBuildTools(api, emit)
        }
        acceptLicenses(emit)
        writeAptConfig(emit)
        patchPrefixPaths(emit)
        rewriteShebangs(emit)
        rebuildWrappers(emit)
    }

    /**
     * Writes an apt configuration that redirects every compiled-in directory to our private
     * prefix. The apt/dpkg binaries keep the upstream Termux sysconfdir baked in and cannot be
     * rewritten (the strings live inside ELF files), so the environment exports APT_CONFIG
     * pointing at this file and apt uses it instead of its compiled config.
     */
    fun writeAptConfig(emit: (InstallEvent) -> Unit) {
        val etcApt = File(env.prefix, "etc/apt").apply { mkdirs() }
        val conf = File(etcApt, "droid-apt.conf")
        val p = env.prefix.absolutePath
        val content = """
            |Dir "$p";
            |Dir::State "var/lib/apt";
            |Dir::State::status "var/lib/dpkg/status";
            |Dir::State::lists "var/lib/apt/lists";
            |Dir::State::cdroms "var/lib/apt/cdroms.list";
            |Dir::Cache "var/cache/apt";
            |Dir::Cache::archives "var/cache/apt/archives";
            |Dir::Etc "etc/apt";
            |Dir::Etc::sourcelist "etc/apt/sources.list";
            |Dir::Etc::sourceparts "etc/apt/sources.list.d";
            |Dir::Etc::main "etc/apt/apt.conf";
            |Dir::Etc::parts "etc/apt/apt.conf.d";
            |Dir::Etc::preferences "etc/apt/preferences";
            |Dir::Etc::preferencesparts "etc/apt/preferences.d";
            |Dir::Etc::trusted "etc/apt/trusted.gpg";
            |Dir::Etc::trustedparts "etc/apt/trusted.gpg.d";
            |Dir::Bin::dpkg "bin/dpkg";
            |
        """.trimMargin()
        runCatching {
            conf.writeText(content)
            emit(InstallEvent.Log(I18n.s(R.string.install_log_apt_config)))
        }
    }

    /**
     * Scans $PREFIX/bin for scripts whose shebang hardcodes the upstream Termux path
     * (/data/data/com.termux/files/usr/...). The kernel cannot follow that path inside our
     * sandbox, so a wrapper is generated in env/wrappers (which is prepended to PATH) that
     * runs the original script through the matching interpreter in our private prefix.
     */
    /**
     * Rewrites the upstream Termux prefix *inside* scripts and config files. Termux scripts
     * reference "/data/data/com.termux/files/usr/bin/..." as plain strings (pkg calls
     * termux-setup-package-manager by absolute path, for example), so fixing the shebang alone
     * is not enough — those absolute paths simply do not exist in our sandbox.
     *
     * Only text files are touched (binaries contain NUL bytes and are skipped), which keeps
     * ELF binaries and shared libraries byte-identical.
     */
    fun patchPrefixPaths(emit: (InstallEvent) -> Unit) {
        val homePath = env.root.absolutePath
        var count = 0
        listOf("bin", "libexec", "etc").forEach { sub ->
            val dir = File(env.prefix, sub)
            if (!dir.isDirectory) return@forEach
            dir.walkTopDown().forEach { f ->
                if (!f.isFile || f.length() > 2_000_000L) return@forEach
                val bytes = runCatching { f.readBytes() }.getOrNull() ?: return@forEach
                // NUL byte in the head means binary content; leave it untouched.
                val head = bytes.take(8192)
                if (head.any { it.toInt() == 0 }) return@forEach
                val text = String(bytes, Charsets.UTF_8)
                if (!text.contains(UPSTREAM_PREFIX) &&
                    !text.contains("/data/data/com.termux/files")
                ) return@forEach
                val patched = text
                    .replace(UPSTREAM_PREFIX, env.prefix.absolutePath)
                    .replace("/data/data/com.termux/files/home", homePath)
                    .replace("/data/data/com.termux/files", homePath)
                if (patched == text) return@forEach
                runCatching {
                    f.writeText(patched)
                    f.setExecutable(true, true)
                    count++
                }
            }
        }
        if (count > 0) emit(InstallEvent.Log(I18n.s(R.string.install_log_rewrote_paths, count)))
    }

    /**
     * Rewrites shebangs in place: upstream Termux scripts start with
     * "#!/data/data/com.termux/files/usr/bin/bash", a path that does not exist in our sandbox,
     * which the kernel rejects with EACCES/ENOENT before the script even starts. Pointing the
     * interpreter at our private prefix makes `pkg`, `apt`, `dpkg` and friends executable
     * directly, without relying on the PATH wrapper indirection.
     */
    fun rewriteShebangs(emit: (InstallEvent) -> Unit) {
        val binDir = File(env.prefix, "bin")
        if (!binDir.isDirectory) return
        var count = 0
        binDir.listFiles()?.forEach { script ->
            if (!script.isFile) return@forEach
            val text = runCatching { script.readText() }.getOrNull() ?: return@forEach
            if (!text.startsWith("#!")) return@forEach
            val lineEnd = text.indexOf('\n')
            val firstLine = if (lineEnd >= 0) text.substring(0, lineEnd) else text
            val body = firstLine.removePrefix("#!").trim()
            val target = when {
                body.contains(UPSTREAM_PREFIX) ->
                    body.replace(UPSTREAM_PREFIX, env.prefix.absolutePath)
                // "/usr/bin/env x" does not exist on Android; use the system env instead.
                body.startsWith("/usr/bin/env") || body.startsWith("/bin/env") ->
                    "/system/bin/env" + body.substringAfter("env")
                else -> return@forEach
            }
            val rest = if (lineEnd >= 0) text.substring(lineEnd) else "\n"
            runCatching {
                script.writeText("#!$target$rest")
                script.setExecutable(true, true)
                count++
            }
        }
        if (count > 0) emit(InstallEvent.Log(I18n.s(R.string.install_log_fixed_shebangs, count)))
    }

    fun rebuildWrappers(emit: (InstallEvent) -> Unit) {
        val binDir = File(env.prefix, "bin")
        if (!binDir.isDirectory) return
        env.wrappersDir.mkdirs()
        var count = 0
        binDir.listFiles()?.forEach { script ->
            if (!script.isFile) return@forEach
            val first = runCatching { script.bufferedReader().use { it.readLine() } }
                .getOrNull() ?: return@forEach
            if (!first.startsWith("#!")) return@forEach
            val shebang = first.removePrefix("#!").trim()
            if (!shebang.contains("/data/data/com.termux/files/usr/")) return@forEach

            // Map the interpreter from the upstream path to our private prefix. Handle both
            // direct interpreters (/.../bin/bash) and env-based ones (/usr/bin/env python).
            val parts = shebang.split(Regex("\\s+")).filter { it.isNotBlank() }
            val interpreter: String
            val extraArgs: List<String>
            if (parts.first().endsWith("/env")) {
                val cmd = parts.drop(1).firstOrNull() ?: return@forEach
                interpreter = File(env.prefix, "bin/$cmd").absolutePath
                extraArgs = parts.drop(2)
            } else {
                val mapped = parts.first().removePrefix(
                    "/data/data/com.termux/files/usr/"
                )
                interpreter = File(env.prefix, mapped).absolutePath
                extraArgs = parts.drop(1)
            }
            val argText = extraArgs.joinToString(" ") { "'$it'" }
            val wrapper = File(env.wrappersDir, script.name)
            wrapper.writeText(
                """
                #!${env.prefix}/bin/sh
                exec '$interpreter' $argText '${script.absolutePath}' "${'$'}@"
                """.trimIndent() + "\n"
            )
            wrapper.setExecutable(true, true)
            count++
        }
        if (count > 0) emit(InstallEvent.Log(I18n.s(R.string.install_log_wrappers, count)))
    }

    // ---------------------------------------------------------------------------------------

    private fun installBootstrap(emit: (InstallEvent) -> Unit) {
        val zip = File(env.archives, "bootstrap.zip")
        val url = ToolManifest.githubUrl(ToolManifest.BOOTSTRAP_URL, cfg.sourceRegion)
        Downloader.download(url, zip) { f, _, _ ->
            emit(InstallEvent.Progress(I18n.s(R.string.install_progress_bootstrap), f))
        }

        // The archive holds the *contents* of $PREFIX (bin/, lib/, etc/ ...), not a "usr/"
        // directory, so it must be extracted into env.prefix.
        env.prefix.mkdirs()
        Downloader.unzip(zip, env.prefix)

        // zip cannot store symlinks: SYMLINKS.txt lists them as "<target>←<path relative to prefix>".
        val symlinkList = File(env.prefix, "SYMLINKS.txt")
        if (symlinkList.exists()) {
            var created = 0; var failed = 0
            symlinkList.readLines().forEach { line ->
                val sep = line.indexOf('←')
                if (sep <= 0) return@forEach
                val target = line.substring(0, sep).trim()
                val linkRel = line.substring(sep + 1).trim()
                if (linkRel.isEmpty()) return@forEach
                val link = File(env.prefix, linkRel.removePrefix("./"))
                val resolved = if (target.startsWith("/")) {
                    File(env.prefix, target.removePrefix(UPSTREAM_PREFIX).removePrefix("/"))
                } else {
                    File(link.parentFile, target)
                }
                try {
                    link.parentFile?.mkdirs()
                    if (link.exists() || Files.isSymbolicLink(link.toPath())) link.delete()
                    Files.createSymbolicLink(link.toPath(), Paths.get(resolved.absolutePath))
                    created++
                } catch (t: Throwable) {
                    failed++
                    if (failed <= 5) emit(InstallEvent.Log(I18n.s(R.string.install_log_symlink_failed, link.name, t.message ?: "")))
                }
            }
            emit(InstallEvent.Log(I18n.s(R.string.install_log_symlink_summary, created, failed)))
            symlinkList.delete()
        }

        makeExecutable(env.prefix, emit)
        emit(InstallEvent.Log(I18n.s(R.string.install_log_bootstrap_unpacked, env.prefix.absolutePath)))
    }

    /** Mark every regular file executable; Android has no real exec bits but tools check mode. */
    private fun makeExecutable(dir: File, emit: (InstallEvent) -> Unit) {
        if (!dir.exists()) return
        var count = 0
        dir.walkTopDown().forEach { f ->
            if (f.isFile) {
                f.setReadable(true, true)
                f.setExecutable(true, true)
                count++
            }
        }
        dir.setReadable(true, true)
        dir.setExecutable(true, true)
        if (count > 0) emit(InstallEvent.Log(I18n.s(R.string.install_log_permissions, count)))
    }

    private fun verifyShell(emit: (InstallEvent) -> Unit) {
        val sh = env.shell
        if (!sh.exists()) throw IllegalStateException(
            I18n.s(R.string.install_error_incomplete, sh.absolutePath)
        )
        val code = shell!!.exec("echo bootstrap-ok", cfg, env.prefix) {
            emit(InstallEvent.Log("bootstrap: $it"))
        }
        if (code != 0) throw IllegalStateException(
            I18n.s(R.string.install_error_not_executable, code)
        )
    }

    private fun installDeb(
        entry: TermuxRepo.Entry,
        baseUrl: String,
        index: Int,
        total: Int,
        emit: (InstallEvent) -> Unit,
    ) {
        // Archives are kept persistently; a partially downloaded file resumes via Range.
        val deb = File(env.archives, "${entry.name}.deb")
        val part = File(env.archives, "${entry.name}.deb.part")
        var current = entry
        var refreshed = false
        while (true) {
            // Try every repository base in turn. The filename is relative and identical on each
            // mirror, so a stalled CDN is simply replaced by the next base.
            val bases = (listOf(baseUrl) + ToolManifest.repoBases(cfg.sourceRegion)).distinct()
            for (base in bases) {
                val debUrl = "$base/${current.filename}"
                emit(InstallEvent.Log("\$ download $debUrl"))
                try {
                    // Two attempts per base: a stalled socket (no data for 15s) quickly rotates.
                    Downloader.download(debUrl, deb, attempts = 2, onProgress = { f, _, _ ->
                        val overall = (index + f.coerceIn(0f, 1f)) / total
                        emit(InstallEvent.Progress("${current.name} ${current.version}", overall))
                    })
                    // Invalid or truncated bodies (error pages, aborted TLS) must not reach dpkg.
                    if (current.size > 0 && deb.length() != current.size) {
                        val got = deb.length()
                        deb.delete(); part.delete()
                        throw java.io.IOException(I18n.s(R.string.install_error_archive_size, got, current.size))
                    }
                    unpackDeb(deb, current.name, emit)
                    return
                } catch (t: Throwable) {
                    emit(InstallEvent.Log(I18n.s(R.string.install_log_source_switch, t.message ?: "")))
                    // A bad archive would poison every retry, so drop it.
                    if (deb.exists() && deb.length() != current.size) deb.delete()
                }
            }

            // All mirrors failed. The most common reason is a stale index: Termux deletes old
            // package files, so the filename we resolved points at a 404 everywhere. Refresh the
            // index once and retry with the current filename/version.
            if (!refreshed) {
                refreshed = true
                deb.delete(); part.delete()
                emit(InstallEvent.Log(I18n.s(R.string.install_log_index_refresh, current.name)))
                val fresh = runCatching {
                    repo.refreshIndex { emit(InstallEvent.Log(it)) }[current.name]
                }.getOrNull()
                if (fresh != null) {
                    if (fresh.filename != current.filename) {
                        emit(InstallEvent.Log(
                            I18n.s(
                                R.string.install_log_index_updated,
                                current.name, current.version, fresh.version,
                            )
                        ))
                    }
                    current = fresh
                    continue
                }
            }
            throw IllegalStateException(I18n.s(R.string.install_error_all_sources, current.name, current.filename))
        }
    }

    /**
     * Upstream .deb archives store files under ./data/data/com.termux/files/usr/..., which is
     * outside our app sandbox. Extract with the bootstrap's own dpkg-deb, then copy the stashed
     * prefix contents into our private prefix (preserving symlinks and modes).
     */
    private fun unpackDeb(deb: File, name: String, emit: (InstallEvent) -> Unit) {
        val stage = File(env.cache, "stage-$name").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val stagedPrefix = File(stage, "data/data/com.termux/files/usr")
        emit(InstallEvent.Log("\$ dpkg-deb -x ${deb.name} -> ${env.prefix}"))
        val cmd = """
            set -e
            '${env.prefix}/bin/dpkg-deb' -x '$deb' '$stage'
            if [ -d '$stagedPrefix' ]; then
              mkdir -p '${env.prefix}'
              if '${env.prefix}/bin/cp' -a '$stagedPrefix/.' '${env.prefix}/' 2>/dev/null; then
                :
              else
                '${env.prefix}/bin/tar' -C '$stagedPrefix' -cf - . | '${env.prefix}/bin/tar' -C '${env.prefix}' -xf -
              fi
            else
              echo "no prefix payload in $name"; exit 1
            fi
            rm -rf '$stage'
        """.trimIndent()
        val code = shell!!.exec(cmd, cfg, env.root) { emit(InstallEvent.Log("[$name] $it")) }
        if (code != 0) {
            // A corrupt/partial archive would otherwise fail every retry; remove it so the
            // next attempt re-downloads, while the other components remain untouched.
            if (deb.exists()) deb.delete()
            throw java.io.IOException(I18n.s(R.string.install_error_unpack, name, code))
        }
        makeExecutable(File(env.prefix, "bin"), { })
    }

    /**
     * Installs the Termux-adapted NDK (lzhiyong/termux-ndk): the official NDK host tools are
     * x86_64 and cannot execute on Android, so the community build replaces them with statically
     * linked aarch64 clang while keeping the standard NDK layout (source.properties,
     * build/cmake/android.toolchain.cmake, ndk-build). It is placed under
     * <ANDROID_HOME>/ndk/<revision> so AGP discovers it exactly like a regular NDK install.
     */
    private fun installNdk(emit: (InstallEvent) -> Unit) {
        val existing = env.ndkHome()
        if (env.isDone("ndk") && existing != null) {
            emit(InstallEvent.Log(I18n.s(R.string.install_log_ndk_exists, existing.name)))
            return
        }
        val tar = File(env.archives, "android-ndk-${ToolManifest.NDK_VERSION_LABEL}-aarch64.tar.xz")
        var last: Throwable? = null
        var ok = false
        for (u in ToolManifest.ndkUrls(cfg.sourceRegion)) {
            emit(InstallEvent.Log("\$ download $u"))
            try {
                Downloader.download(u, tar) { f, _, _ ->
                    emit(InstallEvent.Progress("Android NDK", f))
                }
                ok = true
                break
            } catch (t: Throwable) {
                last = t
                emit(InstallEvent.Log(I18n.s(R.string.install_log_ndk_source_switch)))
            }
        }
        if (!ok) {
            if (tar.exists()) tar.delete()
            throw IllegalStateException(I18n.s(R.string.install_error_ndk_download, last?.message ?: ""))
        }

        val stage = File(env.cache, "ndk-stage").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        emit(InstallEvent.Log("\$ tar -xJf ${tar.name}"))
        val code = shell!!.exec(
            "set -e\n'${env.prefix}/bin/tar' -xJf '$tar' -C '$stage'",
            cfg, env.root,
        ) { emit(InstallEvent.Log("[ndk] $it")) }
        if (code != 0) {
            // Corrupt or truncated archive: drop it so the next retry downloads again.
            tar.delete()
            stage.deleteRecursively()
            throw java.io.IOException(I18n.s(R.string.install_error_ndk_unpack, code))
        }

        val top = stage.listFiles()?.firstOrNull {
            File(it, "source.properties").exists() && File(it, "toolchains").exists()
        } ?: run {
            stage.deleteRecursively()
            throw java.io.IOException(I18n.s(R.string.install_error_ndk_structure))
        }
        val revision = File(top, "source.properties").readLines()
            .firstOrNull { it.startsWith("Pkg.Revision") }
            ?.substringAfter('=')?.trim()
            ?.takeIf { Regex("[0-9]+(\\.[0-9]+)+").matches(it) }
            ?: "29.0.0"

        env.ndkRoot.mkdirs()
        val target = File(env.ndkRoot, revision)
        if (target.exists()) target.deleteRecursively()
        if (!top.renameTo(target)) {
            top.copyRecursively(target, overwrite = true)
            stage.deleteRecursively()
        }
        makeExecutable(target, emit)
        writeNdkProfile(target, emit)
        env.markDone("ndk")
        emit(InstallEvent.Log(I18n.s(R.string.install_log_ndk_installed, revision, target.absolutePath)))
    }

    /** Adds ANDROID_NDK_HOME / CMAKE_TOOLCHAIN_FILE to the shell, for cmake/ninja builds. */
    private fun writeNdkProfile(ndk: File, emit: (InstallEvent) -> Unit) {
        val script = """
            |export ANDROID_NDK_HOME='${ndk.absolutePath}'
            |export ANDROID_NDK_ROOT='${ndk.absolutePath}'
            |export CMAKE_TOOLCHAIN_FILE='${File(ndk, "build/cmake/android.toolchain.cmake").absolutePath}'
            |
        """.trimMargin()
        val profileDir = File(env.prefix, "etc/profile.d").apply { mkdirs() }
        File(profileDir, "ndk.sh").writeText(script)
        val helper = File(env.prefix, "bin/ndk-env")
        helper.writeText(
            "#!${env.prefix}/bin/sh\n" + script +
                "echo \"ANDROID_NDK_HOME=\$ANDROID_NDK_HOME\"\n"
        )
        helper.setExecutable(true, true)
        emit(InstallEvent.Log(I18n.s(R.string.install_log_ndk_env)))
    }

    private fun installPlatform(api: Int, emit: (InstallEvent) -> Unit) {
        val marker = "platform.$api"
        if (env.isDone(marker) && env.platformJar(api).exists()) {
            emit(InstallEvent.Log(I18n.s(R.string.install_log_platform_exists, api))); return
        }
        val target = File(env.platformsDir, "android-$api")
        val zip = File(env.archives, "platform-$api.zip")
        Downloader.download(ToolManifest.platformUrl(api), zip) { f, _, _ ->
            emit(InstallEvent.Progress("Platform $api", f))
        }
        val tmp = File(env.cache, "plat-$api").apply { mkdirs() }
        Downloader.unzip(zip, tmp)
        env.platformsDir.mkdirs()
        // The archive contains a top-level android-XX folder.
        val top = tmp.listFiles()?.firstOrNull() ?: tmp
        if (target.exists()) target.deleteRecursively()
        top.copyRecursively(target)
        tmp.deleteRecursively()
        normalizePlatform(api, emit)
        env.markDone(marker)
    }

    /**
     * Google's SDK manager installs platform 37 into `platforms/android-37.0`, while AGP only
     * looks for `platforms/android-37` (a well-known community issue). When the canonical
     * directory is missing, a symlink to the dotted directory is created.
     */
    fun normalizePlatform(api: Int, emit: (InstallEvent) -> Unit = {}) {
        env.platformsDir.mkdirs()
        val canonical = File(env.platformsDir, "android-$api")
        if (File(canonical, "android.jar").exists()) return
        val dotted = env.platformsDir.listFiles()?.firstOrNull {
            it.isDirectory && Regex("android-$api\\.\\d+(\\.\\d+)?").matches(it.name) &&
                File(it, "android.jar").exists()
        } ?: return
        runCatching {
            android.system.Os.symlink(dotted.absolutePath, canonical.absolutePath)
            emit(InstallEvent.Log(I18n.s(R.string.install_log_platform_symlink, api, dotted.name)))
        }.onFailure {
            emit(InstallEvent.Log(I18n.s(R.string.install_log_platform_symlink_failed, it.message ?: "")))
        }
    }

    private fun installBuildTools(api: Int, emit: (InstallEvent) -> Unit) {
        val version = ToolManifest.buildToolsVersion(api)
        val marker = "buildtools.$version"
        val target = env.buildToolsDirFor(api)
        if (env.isDone(marker) && File(target, "source.properties").exists()) {
            emit(InstallEvent.Log(I18n.s(R.string.install_log_build_tools_exists, version))); return
        }
        val zip = File(env.archives, "build-tools-$version.zip")
        Downloader.download(ToolManifest.buildToolsUrl(api), zip) { f, _, _ ->
            emit(InstallEvent.Progress("Build-Tools $version", f))
        }
        val tmp = File(env.cache, "bt-$version").apply {
            if (exists()) deleteRecursively(); mkdirs()
        }
        Downloader.unzip(zip, tmp)
        env.buildToolsDir.mkdirs()
        // The archive's single top folder is named "android-XX" (legacy scheme), but the SDK
        // layout requires build-tools/<version>, so it is renamed to the version on copy.
        val top = tmp.listFiles()?.firstOrNull() ?: tmp
        if (target.exists()) target.deleteRecursively()
        top.copyRecursively(target)
        makeExecutable(target, emit)
        tmp.deleteRecursively()
        env.markDone(marker)
    }

    /**
     * Writes accepted SDK licence hashes into <ANDROID_HOME>/licenses. Without these AGP
     * refuses to auto-install any missing SDK component and fails the build outright.
     */
    private fun acceptLicenses(emit: (InstallEvent) -> Unit) {
        env.licensesDir.mkdirs()
        val licences = mapOf(
            "android-sdk-license" to """
                8933bad161af4178b1185d1a37fbf41ea5269c55
                d56f5187479451eabf01fb78af6dfcb131a6481e
                24333f8a63b6825ea9c5514f83c2829b004d1fee
            """.trimIndent() + "\n",
            "android-sdk-preview-license" to """
                84831b9409646a918e30573bab4c9c91346d8abd
            """.trimIndent() + "\n",
            "android-googletv-license" to """
                601085b94cd77f0b54ff86406957099ebe79c4d6
            """.trimIndent() + "\n",
            "android-sdk-arm-dbt-license" to """
                859f317696f67ef3d7f30a50a5560e7834b43903
            """.trimIndent() + "\n",
        )
        licences.forEach { (name, content) ->
            File(env.licensesDir, name).writeText(content)
        }
        emit(InstallEvent.Log(I18n.s(R.string.install_log_licenses, licences.size)))
    }
}
