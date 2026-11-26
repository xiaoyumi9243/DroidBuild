package com.xiaoyumi.droidbuild.ai

import com.xiaoyumi.droidbuild.ui.AppBasicAlertDialog

import com.xiaoyumi.droidbuild.ui.AppAlertDialog
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.data.ProjectInfo
import com.xiaoyumi.droidbuild.ui.AppViewModel
import com.xiaoyumi.droidbuild.ui.components.verticalScrollBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "AI 创建" flow: collect a requirement, scaffold a buildable project in the chosen
 * directory, then let the agent rewrite it inside that directory (the AI workspace).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiCreateDialog(
    vm: AppViewModel,
    defaultName: String,
    projectsRoot: String,
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)

    remember { AiChatSessions.configure(ctx, vm.envManager.root) }
    val store = remember { AiConfigStore(ctx) }
    val cfg = remember { store.load() }
    val scope = rememberCoroutineScope()
    val main = remember { Handler(Looper.getMainLooper()) }

    var name by remember { mutableStateOf(defaultName) }
    var pkg by remember {
        mutableStateOf("com.example." + defaultName.lowercase().replace(Regex("[^a-z0-9]"), ""))
    }
    var requirement by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf(cfg.apiKey) }

    var running by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var output by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var createdName by remember { mutableStateOf<String?>(null) }
    var agent by remember { mutableStateOf<AiAgent?>(null) }

    val outputScroll = rememberScrollState()

    fun start() {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty() || requirement.isBlank()) {
            error = s(R.string.ai_need_input)
            return
        }
        if (apiKey.isBlank()) {
            error = s(R.string.ai_need_key)
            return
        }
        if (vm.projects.value.any { it.name == trimmedName }) {
            error = s(R.string.project_name_exists)
            return
        }
        cfg.apiKey = apiKey.trim()
        store.save(cfg)

        error = null
        output = ""
        status = s(R.string.ai_scaffolding)
        running = true

        val sdk = vm.envConfig.value.sdkApis.maxOrNull()?.takeIf { it > 24 } ?: 35
        val project = ProjectInfo(
            name = trimmedName,
            packageName = pkg.trim(),
            minSdk = 24,
            compileSdk = sdk,
            targetSdk = sdk,
            path = "$projectsRoot/$trimmedName",
            language = "kotlin",
            useCompose = true,
        )

        scope.launch {
            val scaffolded = withContext(Dispatchers.IO) { vm.createProject(project) }
            if (scaffolded.isFailure) {
                running = false
                error = scaffolded.exceptionOrNull()?.message ?: s(R.string.ai_failed)
                return@launch
            }
            createdName = project.name

            val shell = AiShellProvider(vm.envManager, vm.envManager.environment(vm.envConfig.value))
            val session = AiChatSessions.ensure(ctx, project.path, project.name, project.name)
            val ai = AiAgent(cfg, shell, File(project.path), store.permissionFor(project.path))
            agent = ai
            ai.restore(
                AiPrompts.PROJECT_SYSTEM,
                withContext(Dispatchers.IO) { AiChatSessions.loadTail(ctx, session.id, 40) },
            )
            main.post { status = s(R.string.ai_generating) }

            val buffer = StringBuilder()
            val thinking = StringBuilder()
            val callbacks = object : AiCallbacks {
                override fun onText(delta: String) {
                    buffer.append(delta)
                    main.post { output = buffer.toString() }
                }

                override fun onThinking(delta: String) {
                    thinking.append(delta)
                }

                override fun onToolCall(toolName: String, id: String) {
                    main.post {
                        status = s(R.string.ai_tool_running, toolName)
                        buffer.append("\n· ").append(toolName).append('\n')
                        output = buffer.toString()
                    }
                }

                override fun onToolResult(toolName: String, isError: Boolean, summary: String) {
                    main.post {
                        buffer.append(if (isError) "  ✗ " else "  ✓ ").append(summary).append('\n')
                        output = buffer.toString()
                    }
                }
            }

            val result = withContext(Dispatchers.IO) {
                runCatching { ai.send(AiPrompts.projectTask(requirement), callbacks) }
            }
            // Persist the whole conversation so the project chat can show it later.
            AiChatSessions.save(ctx, project.path, session.title, session.id, ai.snapshot())
            main.post {
                running = false
                agent = null
                result.onSuccess {
                    finished = true
                    status = s(R.string.ai_done)
                }.onFailure {
                    error = it.message ?: s(R.string.ai_failed)
                    status = s(R.string.ai_failed)
                }
                if (buffer.isEmpty() && thinking.isNotEmpty()) output = thinking.toString()
            }
        }
    }

    AppBasicAlertDialog(onDismissRequest = { if (!running) onDismiss() }) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.imePadding(),
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AiSparkIcon(Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(s(R.string.ai_create), style = MaterialTheme.typography.headlineSmall)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    s(R.string.ai_create_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))

                if (!running && !finished) {
                    OutlinedTextField(
                        requirement,
                        { requirement = it },
                        label = { Text(s(R.string.ai_requirement)) },
                        placeholder = { Text(s(R.string.ai_requirement_hint)) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp, max = 130.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        name, { name = it },
                        label = { Text(s(R.string.project_name)) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        pkg, { pkg = it },
                        label = { Text(s(R.string.app_package)) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                    )
                    if (apiKey.isBlank()) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            apiKey, { apiKey = it },
                            label = { Text(s(R.string.ai_api_key)) },
                            placeholder = { Text(s(R.string.ai_api_key_hint)) },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                        )
                    }
                }

                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }

                if (running || finished) {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (running) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            status.orEmpty(),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (finished) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (output.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                        ) {
                            Text(
                                output,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .verticalScrollBar(outputScroll)
                                    .verticalScroll(outputScroll),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (!finished) {
                        TextButton(onClick = {
                            agent?.cancel()
                            running = false
                            onDismiss()
                        }) { Text(s(R.string.common_cancel)) }
                    }
                    if (!running) {
                        if (finished && createdName != null) {
                            TextButton(onClick = { onCreated(createdName!!) }) {
                                Text(s(R.string.ai_open_project))
                            }
                        } else {
                            TextButton(onClick = { start() }) { Text(s(R.string.ai_start)) }
                        }
                    }
                }
            }
        }
    }
}
