package com.xiaoyumi.droidbuild.ui

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.ui.screens.WorkspaceTab

/**
 * Workspace UI state of one project (open tabs, active tab, log panel and its height).
 *
 * It lives in the ViewModel instead of the composition so leaving the project screen for the
 * AI chat and coming back restores the same tabs and layout instead of resetting everything.
 */
class ProjectUiState(startDir: String, fileTitle: String) {
    val tabs = mutableStateListOf<WorkspaceTab>(WorkspaceTab.Files(startDir, fileTitle))
    val activeTabState = mutableIntStateOf(0)
    val panelOpenState = mutableStateOf(false)
    val logHeightState = mutableStateOf(190.dp)
}
