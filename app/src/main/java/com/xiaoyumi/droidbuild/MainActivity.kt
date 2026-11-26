package com.xiaoyumi.droidbuild

import com.xiaoyumi.droidbuild.ui.AppBasicAlertDialog
import com.xiaoyumi.droidbuild.ui.AppAlertDialog
import com.xiaoyumi.droidbuild.R

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.viewModels
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.navigation.compose.rememberNavController
import com.xiaoyumi.droidbuild.ui.AppViewModel
import com.xiaoyumi.droidbuild.ui.screens.ApkSignScreen
import com.xiaoyumi.droidbuild.ui.screens.ApkSignatureScreen
import com.xiaoyumi.droidbuild.ui.screens.StorageCleanupScreen
import com.xiaoyumi.droidbuild.ui.screens.ToolboxScreen
import com.xiaoyumi.droidbuild.ui.screens.SignToolsScreen
import com.xiaoyumi.droidbuild.ui.screens.EnvSetupScreen
import com.xiaoyumi.droidbuild.ui.screens.EnvironmentScreen
import com.xiaoyumi.droidbuild.ui.screens.HomeScreen
import com.xiaoyumi.droidbuild.ui.screens.InstallScreen
import com.xiaoyumi.droidbuild.ui.screens.KeystoreScreen
import com.xiaoyumi.droidbuild.ui.screens.NewProjectScreen
import com.xiaoyumi.droidbuild.ui.screens.PermissionScreen
import com.xiaoyumi.droidbuild.ui.screens.TerminalScreen
import com.xiaoyumi.droidbuild.ui.screens.ProjectScreen
import com.xiaoyumi.droidbuild.ui.screens.SafHelpScreen
import com.xiaoyumi.droidbuild.ui.screens.SettingsScreen
import com.xiaoyumi.droidbuild.ui.screens.AboutScreen
import com.xiaoyumi.droidbuild.ui.screens.LicensesScreen
import com.xiaoyumi.droidbuild.ui.LanguageRoot
import com.xiaoyumi.droidbuild.ui.screens.ThemeScreen
import com.xiaoyumi.droidbuild.ui.theme.DroidBuildTheme

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    private var crashText by mutableStateOf<String?>(null)

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        crashText = (application as DroidBuildApp).lastCrash
        val supportsDynamic = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        val initialDynamic = vm.prefsRef.dynamicColor() && supportsDynamic
        val themeState = com.xiaoyumi.droidbuild.ui.theme.ThemeState(
            mode = vm.prefsRef.themeMode(),
            dynamic = initialDynamic,
            // Devices without dynamic color always fall back to the default blue seed.
            seed = if (supportsDynamic) vm.prefsRef.seedColor()
            else com.xiaoyumi.droidbuild.ui.theme.SeedColor.BLUE.key,
        )
        com.xiaoyumi.droidbuild.ai.AiState.load(this)
        setContent {
            DroidBuildTheme(themeState = themeState) {
              LanguageRoot(prefs = vm.prefsRef) {
                Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize()) {
                val nav = rememberNavController()
                // Rapid taps during a screen transition used to enqueue a second pop/navigate and
                // wedge the NavHost into a blank screen. Every navigation now passes this gate.
                val navGate = remember { NavGate() }
                val go: (() -> Unit) -> Unit = { block -> if (navGate.acquire()) runCatching(block) }
                // A usable environment goes home. An interrupted install resumes on the
                // install screen (the service may already be running after a rotation),
                // never silently landing on home while the toolchain is still downloading.
                val interrupted = vm.interruptedInstallId() != null
                val start = when {
                    vm.hasUsableEnvironment() -> "home"
                    interrupted -> "install"
                    else -> "permission"
                }
                var interruptedDialog by remember {
                    mutableStateOf(vm.interruptedInstallId() != null)
                }
                var dontShowAgain by remember { mutableStateOf(false) }

                // Shared motion specs: a springy slide + fade + subtle scale so every screen
                // change feels like one continuous gesture rather than a hard cut.
                val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(
                    durationMillis = 420, easing = FastOutSlowInEasing
                )
                val fadeSpec = tween<Float>(durationMillis = 320, easing = FastOutSlowInEasing)
                val scaleSpec = tween<Float>(durationMillis = 420, easing = FastOutSlowInEasing)

                NavHost(
                    navController = nav,
                    startDestination = start,
                    enterTransition = {
                        slideInHorizontally(slideSpec) { it } +
                            fadeIn(fadeSpec) +
                            scaleIn(scaleSpec, initialScale = 0.92f)
                    },
                    exitTransition = {
                        slideOutHorizontally(slideSpec) { -it / 4 } +
                            fadeOut(fadeSpec) +
                            scaleOut(scaleSpec, targetScale = 0.96f)
                    },
                    popEnterTransition = {
                        slideInHorizontally(slideSpec) { -it / 4 } +
                            fadeIn(fadeSpec) +
                            scaleIn(scaleSpec, initialScale = 0.96f)
                    },
                    popExitTransition = {
                        slideOutHorizontally(slideSpec) { it } +
                            fadeOut(fadeSpec) +
                            scaleOut(scaleSpec, targetScale = 0.92f)
                    },
                ) {

                    composable("permission") {
                        PermissionScreen(
                            alreadyInstalled = vm.hasUsableEnvironment(),
                            onDone = {
                                go {
                                    val next = if (vm.hasUsableEnvironment()) "home" else "env_setup/first"
                                    nav.navigate(next) {
                                        popUpTo("permission") { inclusive = true }
                                    }
                                }
                            },
                        )
                    }

                    composable("env_setup/{mode}") { entry ->
                        val mode = entry.arguments?.getString("mode") ?: "first"
                        EnvSetupScreen(
                            vm = vm,
                            // Only the very first configuration of the app has no back button.
                            allowBack = mode != "first" || vm.environments.value.size > 1,
                            editing = mode == "edit",
                            onBack = {
                                go {
                                    if (mode == "manage") vm.abortPendingEnvironment()
                                    nav.popBackStack()
                                }
                            },
                            onNext = {
                                go {
                                    nav.navigate("install") {
                                        popUpTo("env_setup/{mode}") { inclusive = true }
                                    }
                                }
                            },
                        )
                    }

                    composable("install") {
                        InstallScreen(vm = vm) {
                            go {
                                nav.navigate("home") {
                                    popUpTo("home") { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                        }
                    }

                    composable("home") {
                        HomeScreen(
                            vm = vm,
                            onCreate = { go { nav.navigate("new_project") } },
                            onOpen = { name -> go { nav.navigate("project/$name") } },
                            onTerminal = { go { nav.navigate("terminal") } },
                            onToolbox = { go { nav.navigate("toolbox") } },
                            onKeystores = { go { nav.navigate("keystores") } },
                            onEnvironments = { go { nav.navigate("environments") } },
                            onSafHelp = { go { nav.navigate("saf_help") } },
                            onSettings = { go { nav.navigate("settings") } },
                        )
                    }

                    composable("environments") {
                        EnvironmentScreen(
                            vm = vm,
                            onBack = { go { nav.popBackStack() } },
                            onNeedSetup = {
                                go { nav.navigate("env_setup/manage") }
                            },
                            onEditConfig = { go { nav.navigate("env_setup/edit") } },
                            onResetting = { go { nav.navigate("install") } },
                        )
                    }

                    composable("saf_help") {
                        SafHelpScreen(onBack = { go { nav.popBackStack() } })
                    }

                    composable("settings") {
                        SettingsScreen(
                            prefs = vm.prefsRef,
                            onBack = { go { nav.popBackStack() } },
                            onAbout = { go { nav.navigate("about") } },
                            onTheme = { go { nav.navigate("theme") } },
                            onAi = { go { nav.navigate("ai_settings") } },
                        )
                    }

                    composable("ai_settings") {
                        com.xiaoyumi.droidbuild.ai.AiSettingsScreen(
                            onBack = { go { nav.popBackStack() } },
                            onSkills = { go { nav.navigate("ai_skills") } },
                        )
                    }

                    composable("ai_skills") {
                        com.xiaoyumi.droidbuild.ai.AiSkillsScreen(
                            onBack = { go { nav.popBackStack() } },
                        )
                    }

                    composable("theme") {
                        ThemeScreen(
                            prefs = vm.prefsRef,
                            themeState = themeState,
                            onBack = { go { nav.popBackStack() } },
                        )
                    }

                    composable("about") {
                        AboutScreen(
                            onBack = { go { nav.popBackStack() } },
                            onLicenses = { go { nav.navigate("licenses") } },
                        )
                    }

                    composable("licenses") {
                        LicensesScreen(onBack = { go { nav.popBackStack() } })
                    }

                    composable("keystores") {
                        KeystoreScreen(vm = vm, onBack = { go { nav.popBackStack() } })
                    }

                    composable("toolbox") {
                        ToolboxScreen(
                            onBack = { go { nav.popBackStack() } },
                            onSign = { go { nav.navigate("toolbox/sign") } },
                            onCleanup = { go { nav.navigate("toolbox/cleanup") } },
                        )
                    }

                    composable("toolbox/sign") {
                        SignToolsScreen(
                            onBack = { go { nav.popBackStack() } },
                            onViewSignature = { go { nav.navigate("toolbox/sign/view") } },
                            onSignApk = { go { nav.navigate("toolbox/sign/create") } },
                        )
                    }

                    composable("toolbox/sign/view") {
                        ApkSignatureScreen(vm = vm, onBack = { go { nav.popBackStack() } })
                    }

                    composable("toolbox/sign/create") {
                        ApkSignScreen(
                            vm = vm,
                            onBack = { go { nav.popBackStack() } },
                            onManageKeystores = { go { nav.navigate("keystores") } },
                        )
                    }

                    composable("toolbox/cleanup") {
                        StorageCleanupScreen(vm = vm, onBack = { go { nav.popBackStack() } })
                    }

                    composable("terminal") {
                        TerminalScreen(vm = vm, onBack = { go { nav.popBackStack() } })
                    }

                    composable("new_project") {
                        NewProjectScreen(
                            vm = vm,
                            onCreated = { name ->
                                go {
                                    nav.navigate("project/$name") {
                                        popUpTo("new_project") { inclusive = true }
                                    }
                                }
                            },
                            onBack = { go { nav.popBackStack() } },
                        )
                    }

                    composable("project/{name}") { entry ->
                        ProjectScreen(
                            vm = vm,
                            name = entry.arguments?.getString("name").orEmpty(),
                            onBack = { go { nav.popBackStack() } },
                            onKeystores = { go { nav.navigate("keystores") } },
                            onAiChat = {
                                go {
                                    nav.navigate(
                                        "ai_chat/" + android.net.Uri.encode(
                                            entry.arguments?.getString("name").orEmpty()
                                        )
                                    )
                                }
                            },
                        )
                    }

                    composable("ai_chat/{name}") { entry ->
                        val projectName = entry.arguments?.getString("name").orEmpty()
                        val project = vm.projects.value.firstOrNull { it.name == projectName }
                        if (project == null) {
                            LaunchedEffect(Unit) { nav.popBackStack() }
                        } else {
                            com.xiaoyumi.droidbuild.ai.AiChatScreen(
                                vm = vm,
                                projectPath = project.path,
                                projectName = projectName,
                                onBack = { go { nav.popBackStack() } },
                                onSwitchProject = { target ->
                                    go { nav.navigate("ai_chat/" + android.net.Uri.encode(target)) }
                                },
                                onNewProject = { go { nav.navigate("new_project") } },
                            )
                        }
                    }
                }

                // Interrupted-install prompt: retry immediately, ignore once (the marker
                // survives and the prompt returns next launch), or ignore permanently via the
                // checkbox, which force-marks the environment as installed.
                if (interruptedDialog) {
                    AppBasicAlertDialog(
                        onDismissRequest = { interruptedDialog = false },
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 6.dp,
                        ) {
                            Column(Modifier.padding(20.dp)) {
                                Text(
                                    stringResource(R.string.interrupted_install_title),
                                    style = MaterialTheme.typography.headlineSmall,
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    stringResource(R.string.interrupted_install_message),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = dontShowAgain,
                                        onCheckedChange = { dontShowAgain = it },
                                    )
                                    Text(
                                        stringResource(R.string.dont_show_again),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    TextButton(onClick = {
                                        vm.dismissInterruptedInstall(permanent = dontShowAgain)
                                        interruptedDialog = false
                                        dontShowAgain = false
                                    }) { Text(stringResource(R.string.ignore_now)) }
                                    TextButton(onClick = {
                                        vm.retryInterruptedInstall()
                                        interruptedDialog = false
                                        go { nav.navigate("install") }
                                    }) { Text(stringResource(R.string.reinstall_now)) }
                                }
                            }
                        }
                    }
                }
                }

                val crashClipboard = LocalClipboardManager.current
                val crashContext = LocalContext.current
                val rootSnackbar = remember { SnackbarHostState() }
                val rootScope = rememberCoroutineScope()
                crashText?.let { crash ->
                    AppAlertDialog(
                        onDismissRequest = { },
                        title = { Text(stringResource(R.string.last_crash_title)) },
                        text = {
                            androidx.compose.foundation.layout.Box(
                                Modifier
                                    .height(260.dp)
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(crash, style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                crashClipboard.setText(AnnotatedString(crash))
                                rootScope.launch {
                                    rootSnackbar.showSnackbar(
                                        crashContext.getString(R.string.copied_to_clipboard)
                                    )
                                }
                            }) {
                                Text(stringResource(R.string.common_copy))
                            }
                            TextButton(onClick = { crashText = null }) {
                                Text(stringResource(R.string.common_confirm))
                            }
                        },
                    )
                }
                SnackbarHost(
                    hostState = rootSnackbar,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
                }
            }
        }
              }
        }
    }

/**
 * Debounces navigation so a burst of taps during a screen transition cannot enqueue a second
 * popBackStack/navigate and leave the NavHost showing an empty screen.
 */
class NavGate {
    private var lastAt = 0L

    @Synchronized
    fun acquire(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - lastAt < 600) return false
        lastAt = now
        return true
    }
}
