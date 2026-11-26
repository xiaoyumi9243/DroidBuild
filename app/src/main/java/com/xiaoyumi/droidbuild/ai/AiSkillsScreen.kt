package com.xiaoyumi.droidbuild.ai

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton

/** Settings > AI > skills: every built-in tool can be switched on or off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSkillsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)

    val store = remember { AiConfigStore(ctx) }
    var cfg by remember { mutableStateOf(store.load()) }
    var tick by remember { mutableStateOf(0) }

    val skills = listOf(
        Triple(AiToolCatalog.READ, R.string.ai_skill_read, R.string.ai_skill_read_desc),
        Triple(AiToolCatalog.WRITE, R.string.ai_skill_write, R.string.ai_skill_write_desc),
        Triple(AiToolCatalog.EDIT, R.string.ai_skill_edit, R.string.ai_skill_edit_desc),
        Triple(AiToolCatalog.LIST, R.string.ai_skill_list, R.string.ai_skill_list_desc),
        Triple(AiToolCatalog.BASH, R.string.ai_skill_bash, R.string.ai_skill_bash_desc),
        Triple(AiToolCatalog.TIME, R.string.ai_skill_time, R.string.ai_skill_time_desc),
        Triple(AiToolCatalog.WEB_SEARCH, R.string.ai_skill_web, R.string.ai_skill_web_desc),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s(R.string.ai_skills_section)) },
                navigationIcon = {
                    TooltipIconButton(s(R.string.common_back_desc), onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, s(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Text(
                s(R.string.ai_skills_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            HorizontalDivider()
            val t = tick
            skills.forEach { (id, title, desc) ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s(title), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            s(desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = if (t >= 0) cfg.toolEnabled(id) else true,
                        onCheckedChange = { on ->
                            cfg.setToolEnabled(id, on)
                            store.save(cfg)
                            tick += 1
                        },
                    )
                }
                HorizontalDivider()
            }
        }
    }
}
