package com.mie.kreaworkbench.ui.screens.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mie.kreaworkbench.R
import com.mie.kreaworkbench.data.library.LibraryMeta
import com.mie.kreaworkbench.data.settings.UserSettings
import com.mie.kreaworkbench.data.workflows.BuiltinTemplates
import com.mie.kreaworkbench.data.workflows.ImportedWorkflowMeta
import com.mie.kreaworkbench.ui.components.PileDeck
import com.mie.kreaworkbench.ui.components.PileHeader
import com.mie.kreaworkbench.ui.components.PileMiniButton
import com.mie.kreaworkbench.ui.components.PileSheet
import com.mie.kreaworkbench.ui.locale.knownText
import com.mie.kreaworkbench.ui.locale.workflowLabel
import com.mie.kreaworkbench.ui.motion.LocalExtraBottom
import com.mie.kreaworkbench.ui.theme.pileColors

@Composable
fun PileLibraryPage(
    s: UserSettings,
    libs: List<LibraryMeta>,
    currentId: String?,
    imported: List<ImportedWorkflowMeta>,
    deletedBuiltins: Set<String>,
    wfImporting: Boolean,
    importing: Boolean,
    onImportWorkflow: () -> Unit,
    onImportLibrary: () -> Unit,
    onShowExample: () -> Unit,
    onSetWorkflow: (String) -> Unit,
    onSetLibrary: (String) -> Unit,
    onWorkflowMenu: (ImportedWorkflowMeta) -> Unit,
    onLibraryMenu: (LibraryMeta) -> Unit,
    onShowDeletedBuiltins: () -> Unit,
) {
    val colors = pileColors()
    val builtins = imported.filter { it.source == BuiltinTemplates.SOURCE }
    val userWfs = imported.filter { it.source != BuiltinTemplates.SOURCE }
    val showGroupLabels = (builtins.isNotEmpty() && userWfs.isNotEmpty()) || deletedBuiltins.isNotEmpty()
    val promptsVisible = !s.advGacha
    Column(Modifier.fillMaxSize().background(colors.page)) {
        PileHeader(stringResource(R.string.tab_library))
        PileDeck(modifier = Modifier.weight(1f), lastFill = true) {
            PileSheet(
                stringResource(R.string.section_workflows),
                colors.yellow,
                16.dp,
                deep = colors.yellowDeep,
                fill = !promptsVisible,
                bottomPad = if (!promptsVisible) LocalExtraBottom.current else 58.dp,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showGroupLabels) {
                        Text(
                            stringResource(R.string.group_builtin),
                            color = colors.ink.copy(alpha = 0.62f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    PileMiniButton(
                        stringResource(R.string.import_workflow),
                        onClick = onImportWorkflow,
                        enabled = !wfImporting,
                    )
                }
                if (builtins.isNotEmpty() || deletedBuiltins.isNotEmpty()) {
                    builtins.forEach { wf ->
                        PileLibraryRow(
                            name = workflowLabel(wf),
                            current = s.currentWorkflow == wf.id,
                            sheet = colors.yellow,
                            onClick = { onSetWorkflow(wf.id) },
                            onMenu = { onWorkflowMenu(wf) },
                        )
                    }
                    if (deletedBuiltins.isNotEmpty()) {
                        Text(
                            stringResource(R.string.builtin_missing_count, deletedBuiltins.size),
                            color = colors.ink.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onShowDeletedBuiltins)
                                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp),
                        )
                    }
                }
                if (userWfs.isNotEmpty()) {
                    if (showGroupLabels) {
                        Text(
                            stringResource(R.string.group_imported),
                            color = colors.ink.copy(alpha = 0.62f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                    }
                    userWfs.forEach { wf ->
                        PileLibraryRow(
                            name = workflowLabel(wf),
                            current = s.currentWorkflow == wf.id,
                            sheet = colors.yellow,
                            onClick = { onSetWorkflow(wf.id) },
                            onMenu = { onWorkflowMenu(wf) },
                        )
                    }
                }
                if (imported.isEmpty() && deletedBuiltins.isEmpty()) {
                    Text(
                        if (wfImporting) stringResource(R.string.state_importing_long) else
                            stringResource(R.string.workflows_empty),
                        color = colors.ink.copy(alpha = 0.62f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (wfImporting) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.ink,
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            stringResource(R.string.state_importing),
                            color = colors.ink.copy(alpha = 0.62f),
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            if (promptsVisible) {
                PileSheet(
                    stringResource(R.string.section_prompts),
                    colors.sky,
                    168.dp,
                    deep = colors.skyDeep,
                    fill = true,
                    bottomPad = LocalExtraBottom.current,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                    ) {
                        PileMiniButton(stringResource(R.string.example_format), onClick = onShowExample)
                        Spacer(Modifier.width(8.dp))
                        PileMiniButton(
                            stringResource(R.string.action_import),
                            onClick = onImportLibrary,
                            enabled = !importing,
                        )
                    }
                    if (importing) {
                        Row(
                            Modifier.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.ink,
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(
                                stringResource(R.string.state_importing),
                                color = colors.ink.copy(alpha = 0.62f),
                                fontSize = 12.sp,
                            )
                        }
                    }
                    if (libs.isEmpty()) {
                        Text(
                            if (importing) stringResource(R.string.state_importing_long) else
                                stringResource(R.string.prompts_empty),
                            color = colors.ink.copy(alpha = 0.62f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    libs.forEach { lib ->
                        PileLibraryRow(
                            name = knownText(lib.name),
                            current = lib.id == currentId,
                            sheet = colors.sky,
                            subtitle = pluralStringResource(R.plurals.entry_count, lib.count, lib.count),
                            onClick = { onSetLibrary(lib.id) },
                            onMenu = { onLibraryMenu(lib) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PileLibraryRow(
    name: String,
    current: Boolean,
    sheet: Color,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    subtitle: String? = null,
) {
    val colors = pileColors()
    val moreLabel = stringResource(R.string.more)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(14.dp))
            .then(if (current) Modifier.background(colors.glaze) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onMenu)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (current) {
                    Text(
                        stringResource(R.string.badge_current),
                        color = sheet,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(colors.ink)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    name,
                    color = colors.ink,
                    fontSize = 16.sp,
                    fontWeight = if (current) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    color = colors.ink.copy(alpha = 0.62f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
                )
            }
        }
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onMenu)
                .semantics { contentDescription = moreLabel },
            contentAlignment = Alignment.Center,
        ) {
            Text("⋯", color = colors.ink, fontSize = 22.sp, fontWeight = FontWeight.Black)
        }
    }
}
