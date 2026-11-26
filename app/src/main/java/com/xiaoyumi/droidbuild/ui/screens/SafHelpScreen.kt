package com.xiaoyumi.droidbuild.ui.screens
import androidx.compose.ui.platform.LocalContext
import com.xiaoyumi.droidbuild.R

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.xiaoyumi.droidbuild.ui.components.verticalScrollBar
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp

/**
 * Walkthrough for devices whose SAF picker does not honour EXTRA_INITIAL_URI. The screenshots
 * (help_saf_1.webp / help_saf_2.webp) are stored in assets alongside this screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SafHelpScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val formScroll = rememberScrollState()
    val context = LocalContext.current
    // The localized context already carries the effective language configuration.
    val langSuffix = remember(context) {
        val lang = context.resources.configuration.locales[0].language
        if (lang == "zh") "" else "_en"
    }
    val asset1 = "help_saf_1$langSuffix.webp"
    val asset2 = "help_saf_2$langSuffix.webp"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s(R.string.saf_title)) },
                navigationIcon = {
                    TooltipIconButton(s(R.string.common_back_desc), onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScrollBar(formScroll).verticalScroll(formScroll)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                s(R.string.saf_intro),
                style = MaterialTheme.typography.bodyMedium,
            )

            Text(s(R.string.saf_step1), style = MaterialTheme.typography.titleSmall)
            val bitmap1 = androidx.compose.runtime.remember(asset1) {
                context.assets.open(asset1).use {
                    BitmapFactory.decodeStream(it)
                }
            }
            Image(
                bitmap = bitmap1.asImageBitmap(),
                contentDescription = s(R.string.saf_menu_button),
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                s(R.string.saf_step2),
                style = MaterialTheme.typography.titleSmall,
            )
            val bitmap2 = androidx.compose.runtime.remember(asset2) {
                context.assets.open(asset2).use {
                    BitmapFactory.decodeStream(it)
                }
            }
            Image(
                bitmap = bitmap2.asImageBitmap(),
                contentDescription = s(R.string.saf_select_app),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
