package com.xiaoyumi.droidbuild.scaffold

import android.content.Context
import com.xiaoyumi.droidbuild.core.EnvManager
import com.xiaoyumi.droidbuild.core.ToolManifest
import com.xiaoyumi.droidbuild.data.EnvConfig
import com.xiaoyumi.droidbuild.data.ProjectInfo
import java.io.File

/**
 * Generates a ready-to-build Gradle Android project from the wizard choices.
 *
 * The templates live in assets/template/<java|kotlin|compose>. Every template is complete on its
 * own: settings.gradle, gradle.properties, root build.gradle, app module, manifest, resources and
 * sources. Copying one directory is all it takes, and the `__PLACEHOLDER__` tokens are then
 * substituted, so editing a template never requires code changes.
 */
class ProjectScaffolder(
    private val env: EnvManager,
    private val context: Context,
) {

    fun scaffold(project: ProjectInfo, cfg: EnvConfig): File {
        val root = File(project.path)
        require(root.mkdirs() || root.exists()) { "无法创建项目目录：${project.path}" }

        val flavor = when {
            project.useCompose -> "compose"
            project.language == "kotlin" -> "kotlin"
            else -> "java"
        }

        // Each template is self-contained: it carries every file the project needs.
        copyAssetTree("template/$flavor", root)

        val pkgPath = project.packageName.replace('.', '/')
        // Flavor sources keep a neutral "SRC" package folder; rename it to the real package.
        File(root, "app/src/main/java/SRC").let { src ->
            if (src.exists()) {
                val target = File(root, "app/src/main/java/$pkgPath")
                target.parentFile!!.mkdirs()
                if (!src.renameTo(target)) {
                    src.copyRecursively(target, overwrite = true)
                    src.deleteRecursively()
                }
            }
        }

        // AGP 9 ships built-in Kotlin (KGP 2.2.10) and refuses an explicitly applied
        // org.jetbrains.kotlin.android plugin ("Cannot add extension with name 'kotlin'"), so the
        // Kotlin plugin is only injected for AGP 8.x and below.
        val agpMajor = cfg.agpVersion.substringBefore('.').toIntOrNull() ?: 8
        val builtInKotlin = agpMajor >= 9
        val ktVersion = if (builtInKotlin) "2.2.10" else "2.0.21"

        val kotlinClasspath = buildString {
            if (flavor == "java") return@buildString
            if (!builtInKotlin) append("        classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:$ktVersion'\n")
            if (flavor == "compose") {
                append("        classpath 'org.jetbrains.kotlin:compose-compiler-gradle-plugin:$ktVersion'\n")
            }
        }

        val kotlinPlugins = buildString {
            if (flavor == "java") return@buildString
            if (!builtInKotlin) append("apply plugin: 'org.jetbrains.kotlin.android'\n")
            if (flavor == "compose") append("apply plugin: 'org.jetbrains.kotlin.plugin.compose'\n")
        }

        // AGP 9 built-in Kotlin derives jvmTarget from compileOptions; kotlinOptions is legacy.
        val kotlinOptions = if (flavor == "java" || builtInKotlin) ""
        else "    kotlinOptions { jvmTarget = '17' }\n"

        val replacements = mapOf(
            "__PKG__" to project.packageName,
            "__PKG_PATH__" to pkgPath,
            "__NAME__" to project.name,
            "__MIN_SDK__" to project.minSdk.toString(),
            "__COMPILE_SDK__" to project.compileSdk.toString(),
            "__TARGET_SDK__" to project.targetSdk.coerceIn(project.minSdk, project.compileSdk).toString(),
            "__BUILD_TOOLS__" to ToolManifest.buildToolsVersion(project.compileSdk),
            "__AGP__" to cfg.agpVersion,
            "__AAPT2__" to "${env.prefix.absolutePath}/bin/aapt2",
            "__KOTLIN_CLASSPATH__" to kotlinClasspath.trimEnd(),
            "__KOTLIN_PLUGINS__" to kotlinPlugins.trimEnd(),
            "__KOTLIN_OPTIONS__" to kotlinOptions,
        )

        // Substitute tokens in every generated text file.
        root.walkTopDown().filter { it.isFile }.forEach { file ->
            val text = file.readText()
            var updated = text
            replacements.forEach { (token, value) -> updated = updated.replace(token, value) }
            if (updated != text) file.writeText(updated)
        }

        // Safety net: AGP 9 makes compileSdk mandatory, so make sure the injected value really
        // landed in the app module even if a template was edited without the token.
        val appGradle = File(root, "app/build.gradle")
        if (appGradle.exists()) {
            var text = appGradle.readText()
            if (!text.contains("compileSdk")) {
                text = text.replaceFirst(
                    "android {",
                    "android {\n    compileSdk ${project.compileSdk}",
                )
                appGradle.writeText(text)
            }
            check(!text.contains("__")) { "模板占位符未替换：$appGradle" }
        }
        return root
    }

    /** Copies every asset under [assetPath] into [target], preserving relative paths. */
    private fun copyAssetTree(assetPath: String, target: File) {
        val names = context.assets.list(assetPath) ?: return
        names.forEach { name ->
            val childAsset = "$assetPath/$name"
            val childTarget = File(target, name)
            val children = context.assets.list(childAsset) ?: emptyArray()
            if (children.isEmpty()) {
                childTarget.parentFile!!.mkdirs()
                context.assets.open(childAsset).use { input ->
                    childTarget.outputStream().use { input.copyTo(it) }
                }
            } else {
                copyAssetTree(childAsset, childTarget)
            }
        }
    }
}
