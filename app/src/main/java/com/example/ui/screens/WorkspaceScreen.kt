package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.ImageResolutionOption
import com.example.data.model.ArtifactType
import com.example.data.model.WorkspaceArtifact
import com.example.ui.components.StatusChip
import com.example.ui.components.TerminalPanel
import com.example.ui.components.statusToneColors
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CrtBorder
import com.example.ui.theme.CrtVoid
import com.example.ui.theme.CyanVector
import com.example.ui.theme.PhosphorDeep
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.PhosphorInk
import com.example.ui.theme.TelemetryMuted
import com.example.ui.theme.TerminalRed
import com.example.ui.viewmodel.HaiViewModel
import com.example.ui.viewmodel.ImageGenUiState
import com.example.ui.viewmodel.UiState
import com.example.ui.viewmodel.VisionUiState

private enum class WorkspaceSubTab(val label: String) {
    ARTIFACTS("SHARED DOCS"),
    BOARD("TASK BOARD"),
    VISION("VISION (4-NEON)"),
    STUDIO("IMAGE STUDIO")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkspaceScreen(
    viewModel: HaiViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activeMission by viewModel.activeMission.collectAsStateWithLifecycle()
    val artifactsState by viewModel.artifactsState.collectAsStateWithLifecycle()
    val subtasksState by viewModel.subtasksState.collectAsStateWithLifecycle()
    val revisions by viewModel.selectedArtifactRevisions.collectAsStateWithLifecycle()
    val visionState by viewModel.visionState.collectAsStateWithLifecycle()
    val imageGenState by viewModel.imageGenState.collectAsStateWithLifecycle()

    var currentSubTab by remember { mutableStateOf(WorkspaceSubTab.ARTIFACTS) }
    var editingArtifact by remember { mutableStateOf<WorkspaceArtifact?>(null) }
    var newNoteTitle by remember { mutableStateOf("") }
    var newNoteContent by remember { mutableStateOf("") }
    var showNewNoteForm by remember { mutableStateOf(false) }

    // Vision states
    var visionBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var visionPrompt by remember { mutableStateOf("") }
    val visionPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            visionBitmap = decodeSampledBitmap(context, uri)
        }
    }

    // Image studio states
    var imagePrompt by remember { mutableStateOf("") }
    var selectedResolution by remember { mutableStateOf(ImageResolutionOption.K1) }

    val artifacts = (artifactsState as? UiState.Success)?.data.orEmpty()
    val subtasks = (subtasksState as? UiState.Success)?.data.orEmpty()

    if (editingArtifact != null) {
        BackHandler {
            editingArtifact = null
            viewModel.selectArtifact(null)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "[SHARED::WORKSPACE]",
                        style = MaterialTheme.typography.titleMedium,
                        color = PhosphorGreen
                    )
                    activeMission?.let {
                        StatusChip(it.objective.take(24), CyanVector, PhosphorDeep)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WorkspaceSubTab.entries.forEach { tab ->
                        FilterChip(
                            selected = currentSubTab == tab,
                            onClick = { currentSubTab = tab },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PhosphorDeep,
                                selectedLabelColor = PhosphorGreen
                            ),
                            modifier = Modifier.testTag("workspace_tab_${tab.name.lowercase()}")
                        )
                    }
                }
            }
        }

        when (currentSubTab) {
            WorkspaceSubTab.ARTIFACTS -> {
                if (activeMission == null) {
                    item {
                        TerminalPanel(Modifier.fillMaxWidth().widthIn(max = 860.dp)) {
                            Text(
                                text = "Launch a mission in the Command Center to create shared plans, research briefs, and editable reports.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TelemetryMuted
                            )
                        }
                    }
                } else {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 860.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(
                                onClick = { showNewNoteForm = !showNewNoteForm },
                                border = BorderStroke(1.dp, PhosphorGreen),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("add_workspace_note_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, tint = PhosphorGreen, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("NEW COLLAB NOTE", color = PhosphorGreen, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    if (showNewNoteForm) {
                        item {
                            TerminalPanel(Modifier.fillMaxWidth().widthIn(max = 860.dp)) {
                                OutlinedTextField(
                                    value = newNoteTitle,
                                    onValueChange = { newNoteTitle = it },
                                    label = { Text("Note Title") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = newNoteContent,
                                    onValueChange = { newNoteContent = it },
                                    label = { Text("Shared Context / Instructions") },
                                    minLines = 3,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        viewModel.saveWorkspaceArtifact(
                                            missionId = activeMission!!.id,
                                            artifactId = null,
                                            title = newNoteTitle.ifBlank { "Operator Note" },
                                            artifactType = ArtifactType.NOTE,
                                            content = newNoteContent
                                        )
                                        newNoteTitle = ""
                                        newNoteContent = ""
                                        showNewNoteForm = false
                                    },
                                    enabled = newNoteContent.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen, contentColor = CrtVoid),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("SAVE TO SHARED WORKSPACE", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }

                    editingArtifact?.let { art ->
                        item {
                            ArtifactEditorPanel(
                                artifact = art,
                                hasRevisions = revisions.isNotEmpty(),
                                onSave = { updatedTitle, updatedContent ->
                                    viewModel.saveWorkspaceArtifact(
                                        missionId = activeMission!!.id,
                                        artifactId = art.id,
                                        title = updatedTitle,
                                        artifactType = ArtifactType.fromRaw(art.artifactType),
                                        content = updatedContent
                                    )
                                    editingArtifact = null
                                    viewModel.selectArtifact(null)
                                },
                                onUndo = {
                                    viewModel.undoArtifactRevision(activeMission!!.id, art.id)
                                    editingArtifact = null
                                    viewModel.selectArtifact(null)
                                },
                                onCancel = {
                                    editingArtifact = null
                                    viewModel.selectArtifact(null)
                                },
                                modifier = Modifier.fillMaxWidth().widthIn(max = 860.dp)
                            )
                        }
                    }

                    items(artifacts, key = { it.id }) { art ->
                        TerminalPanel(Modifier.fillMaxWidth().widthIn(max = 860.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusChip(art.artifactType, CyanVector, PhosphorDeep)
                                Text(
                                    text = "v${art.version} • ${art.lastEditedBy}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TelemetryMuted
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(art.title, style = MaterialTheme.typography.titleMedium, color = PhosphorInk)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = art.content,
                                style = MaterialTheme.typography.bodySmall,
                                color = TelemetryMuted
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.selectArtifact(art.id)
                                        editingArtifact = art
                                    },
                                    border = BorderStroke(1.dp, CrtBorder),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("EDIT / UNDO HISTORY", color = PhosphorGreen, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }

            WorkspaceSubTab.BOARD -> {
                if (subtasks.isEmpty()) {
                    item {
                        TerminalPanel(Modifier.fillMaxWidth().widthIn(max = 860.dp)) {
                            Text("No subtasks on the board yet.", style = MaterialTheme.typography.bodyMedium, color = TelemetryMuted)
                        }
                    }
                } else {
                    val grouped = subtasks.groupBy { it.status }
                    grouped.forEach { (status, list) ->
                        item {
                            val (tone, bg) = statusToneColors(status)
                            TerminalPanel(
                                modifier = Modifier.fillMaxWidth().widthIn(max = 860.dp),
                                borderColor = tone.copy(alpha = 0.55f)
                            ) {
                                StatusChip("$status (${list.size})", tone, bg)
                                Spacer(Modifier.height(8.dp))
                                list.forEach { sub ->
                                    Text(
                                        text = "• [${sub.assignedAgent}] ${sub.title}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = PhosphorInk
                                    )
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                        }
                    }
                }
            }

            WorkspaceSubTab.VISION -> {
                item {
                    TerminalPanel(Modifier.fillMaxWidth().widthIn(max = 860.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("MULTIMODAL IMAGE ANALYSIS", style = MaterialTheme.typography.labelLarge, color = PhosphorGreen)
                            StatusChip("GEMINI-4-NEON", CyanVector, PhosphorDeep)
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                visionPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            border = BorderStroke(1.dp, PhosphorGreen),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("vision_pick_photo_button")
                        ) {
                            Icon(Icons.Filled.ImageSearch, contentDescription = null, tint = PhosphorGreen)
                            Spacer(Modifier.width(8.dp))
                            Text("SELECT PHOTO VIA ANDROID PHOTO PICKER", color = PhosphorGreen, style = MaterialTheme.typography.labelLarge)
                        }
                        if (visionBitmap != null) {
                            Spacer(Modifier.height(10.dp))
                            Image(
                                bitmap = visionBitmap!!.asImageBitmap(),
                                contentDescription = "Selected photo for analysis",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = visionPrompt,
                            onValueChange = { visionPrompt = it },
                            label = { Text("Analysis Question or Inspection Prompt") },
                            minLines = 2,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = PhosphorGreen,
                                unfocusedBorderColor = CrtBorder,
                                focusedTextColor = PhosphorInk,
                                unfocusedTextColor = PhosphorInk
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                visionBitmap?.let { viewModel.analyzeImage(it, visionPrompt) }
                            },
                            enabled = visionBitmap != null && visionState !is VisionUiState.Loading,
                            colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen, contentColor = CrtVoid),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("run_vision_analysis_button")
                        ) {
                            Text("ANALYZE WITH GEMINI-4-NEON", style = MaterialTheme.typography.labelLarge)
                        }
                        Spacer(Modifier.height(10.dp))
                        when (val st = visionState) {
                            is VisionUiState.Idle -> Text("Select an image above to run multimodal analysis.", style = MaterialTheme.typography.bodySmall, color = TelemetryMuted)
                            is VisionUiState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(20.dp), color = PhosphorGreen, strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Analyzing visual payload...", style = MaterialTheme.typography.bodyMedium, color = CyanVector)
                            }
                            is VisionUiState.Success -> Text(st.analysis, style = MaterialTheme.typography.bodyMedium, color = PhosphorInk)
                            is VisionUiState.Error -> Text("[ERROR] ${st.message}", style = MaterialTheme.typography.bodyMedium, color = TerminalRed)
                        }
                    }
                }
            }

            WorkspaceSubTab.STUDIO -> {
                item {
                    TerminalPanel(Modifier.fillMaxWidth().widthIn(max = 860.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("HIGH-RES IMAGE SYNTHESIS", style = MaterialTheme.typography.labelLarge, color = PhosphorGreen)
                            StatusChip("GEMINI-3-PRO-IMAGE-PREVIEW", AmberAlert, PhosphorDeep)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("TARGET RESOLUTION", style = MaterialTheme.typography.labelSmall, color = TelemetryMuted)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ImageResolutionOption.entries.forEach { res ->
                                FilterChip(
                                    selected = selectedResolution == res,
                                    onClick = { selectedResolution = res },
                                    label = { Text(res.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = PhosphorDeep,
                                        selectedLabelColor = PhosphorGreen
                                    ),
                                    modifier = Modifier.testTag("image_size_${res.name.lowercase()}")
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = imagePrompt,
                            onValueChange = { imagePrompt = it },
                            label = { Text("Image Generation Prompt") },
                            minLines = 2,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = PhosphorGreen,
                                unfocusedBorderColor = CrtBorder,
                                focusedTextColor = PhosphorInk,
                                unfocusedTextColor = PhosphorInk
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("image_gen_prompt_input")
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { viewModel.generateImage(imagePrompt, selectedResolution) },
                            enabled = imagePrompt.isNotBlank() && imageGenState !is ImageGenUiState.Loading,
                            colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen, contentColor = CrtVoid),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("generate_image_button")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("SYNTHESIZE (${selectedResolution.label})", style = MaterialTheme.typography.labelLarge)
                        }
                        Spacer(Modifier.height(12.dp))
                        when (val st = imageGenState) {
                            is ImageGenUiState.Idle -> Text("Choose 1K, 2K, or 4K and enter a visual prompt.", style = MaterialTheme.typography.bodySmall, color = TelemetryMuted)
                            is ImageGenUiState.Loading -> Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(color = PhosphorGreen)
                                Spacer(Modifier.height(8.dp))
                                Text("Synthesizing ${selectedResolution.label} image (30-60s)...", style = MaterialTheme.typography.bodySmall, color = CyanVector)
                            }
                            is ImageGenUiState.Success -> {
                                StatusChip("RENDERED ${st.resolutionLabel}", PhosphorGreen, PhosphorDeep)
                                Spacer(Modifier.height(8.dp))
                                Image(
                                    bitmap = st.bitmap.asImageBitmap(),
                                    contentDescription = "Generated image artifact",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(300.dp)
                                )
                            }
                            is ImageGenUiState.Error -> Text("[SYNTHESIS ERROR] ${st.message}", style = MaterialTheme.typography.bodyMedium, color = TerminalRed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtifactEditorPanel(
    artifact: WorkspaceArtifact,
    hasRevisions: Boolean,
    onSave: (String, String) -> Unit,
    onUndo: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var title by remember(artifact.id) { mutableStateOf(artifact.title) }
    var content by remember(artifact.id) { mutableStateOf(artifact.content) }

    TerminalPanel(modifier = modifier, borderColor = PhosphorGreen) {
        Text("COLLABORATIVE EDITOR (v${artifact.version})", style = MaterialTheme.typography.labelLarge, color = PhosphorGreen)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = content,
            onValueChange = { content = it },
            label = { Text("Content") },
            minLines = 6,
            maxLines = 12,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (hasRevisions) {
                OutlinedButton(
                    onClick = onUndo,
                    border = BorderStroke(1.dp, AmberAlert),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("undo_artifact_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, tint = AmberAlert, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("UNDO", color = AmberAlert, style = MaterialTheme.typography.labelLarge)
                }
            }
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.height(48.dp)
            ) {
                Text("CANCEL", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { onSave(title, content) },
                colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen, contentColor = CrtVoid),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("save_artifact_button")
            ) {
                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("SAVE", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
