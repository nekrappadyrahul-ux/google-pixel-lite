package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.ChatModelTier
import com.example.data.model.AgentRole
import com.example.ui.components.StatusChip
import com.example.ui.components.TerminalPanel
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CrtBorder
import com.example.ui.theme.CrtCharcoal
import com.example.ui.theme.CrtVoid
import com.example.ui.theme.CyanVector
import com.example.ui.theme.PhosphorDeep
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.PhosphorInk
import com.example.ui.theme.TelemetryMuted
import com.example.ui.theme.TerminalRed
import com.example.ui.theme.TerminalRedSurface
import com.example.ui.viewmodel.HaiViewModel

@Composable
fun CommsScreen(
    viewModel: HaiViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val messages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val selectedRole by viewModel.chatRole.collectAsStateWithLifecycle()
    val selectedTier by viewModel.chatTier.collectAsStateWithLifecycle()
    val customSystemRole by viewModel.customSystemRole.collectAsStateWithLifecycle()
    val chatError by viewModel.chatError.collectAsStateWithLifecycle()
    val liveVoiceState by viewModel.liveVoiceState.collectAsStateWithLifecycle()

    var messageInput by remember { mutableStateOf("") }
    var customRoleDraft by remember(customSystemRole) { mutableStateOf(customSystemRole) }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var audioPermissionDeniedMsg by remember { mutableStateOf<String?>(null) }

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            audioPermissionDeniedMsg = null
            viewModel.startLiveVoice()
        } else {
            audioPermissionDeniedMsg = "Microphone permission is required for Gemini 3.8 Live voice conversations."
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            attachedBitmap = decodeSampledBitmap(context, uri)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Spacer(Modifier.height(6.dp))

            // 1. Live Voice Console (gemini-3.8-live)
            TerminalPanel(
                borderColor = if (liveVoiceState.isActive) PhosphorGreen else CrtBorder
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("LIVE VOICE CONSOLE", style = MaterialTheme.typography.labelLarge, color = PhosphorGreen)
                        Text(
                            text = liveVoiceState.statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (liveVoiceState.isActive) CyanVector else TelemetryMuted
                        )
                    }
                    Button(
                        onClick = {
                            if (liveVoiceState.isActive) {
                                viewModel.stopLiveVoice()
                            } else {
                                val hasMic = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasMic) {
                                    audioPermissionDeniedMsg = null
                                    viewModel.startLiveVoice()
                                } else {
                                    audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                        enabled = !liveVoiceState.isConnecting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (liveVoiceState.isActive) TerminalRed else PhosphorGreen,
                            contentColor = CrtVoid
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("live_voice_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (liveVoiceState.isActive) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                liveVoiceState.isConnecting -> "LINKING..."
                                liveVoiceState.isActive -> "END VOICE"
                                else -> "START LIVE VOICE"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                if (audioPermissionDeniedMsg != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(audioPermissionDeniedMsg!!, style = MaterialTheme.typography.bodySmall, color = AmberAlert)
                }
                if (liveVoiceState.errorMessage != null) {
                    Spacer(Modifier.height(6.dp))
                    Text("[VOICE FAULT] ${liveVoiceState.errorMessage}", style = MaterialTheme.typography.bodySmall, color = TerminalRed)
                }
                if (liveVoiceState.transcriptLog.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = liveVoiceState.transcriptLog.takeLast(3).joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = TelemetryMuted
                    )
                }
            }

            // 2. Role & Model Tier Selector for Multi-Turn Agent Chat
            TerminalPanel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("MULTI-TURN AGENT TERMINAL", style = MaterialTheme.typography.labelLarge, color = PhosphorGreen)
                    IconButton(onClick = { viewModel.resetChatThread() }) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear Chat Thread", tint = TelemetryMuted)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AgentRole.entries.forEach { role ->
                        FilterChip(
                            selected = selectedRole == role,
                            onClick = { viewModel.configureChat(role, selectedTier, customRoleDraft) },
                            label = { Text(role.code, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PhosphorDeep,
                                selectedLabelColor = PhosphorGreen
                            )
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ChatModelTier.entries.forEach { tier ->
                        FilterChip(
                            selected = selectedTier == tier,
                            onClick = { viewModel.configureChat(selectedRole, tier, customRoleDraft) },
                            label = { Text(tier.badge, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PhosphorDeep,
                                selectedLabelColor = CyanVector
                            ),
                            modifier = Modifier.testTag("chat_tier_${tier.name.lowercase()}")
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = customRoleDraft,
                    onValueChange = {
                        customRoleDraft = it
                        viewModel.configureChat(selectedRole, selectedTier, it)
                    },
                    placeholder = { Text("Optional system instruction override...", style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PhosphorGreen,
                        unfocusedBorderColor = CrtBorder,
                        focusedTextColor = PhosphorInk,
                        unfocusedTextColor = PhosphorInk
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (chatError != null) {
                Surface(
                    color = TerminalRedSurface,
                    border = BorderStroke(1.dp, TerminalRed),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "[COMMS ERROR] $chatError",
                        style = MaterialTheme.typography.bodySmall,
                        color = TerminalRed,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // 3. Scrollable Multi-Turn Conversation Thread
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        TerminalPanel(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "> Direct channel open with ${selectedRole.title} on ${selectedTier.modelName}.\n> Conversation history and role context persist across turns.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TelemetryMuted
                            )
                        }
                    }
                }
                items(messages, key = { it.id }) { msg ->
                    TerminalPanel(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = if (msg.isUser) PhosphorGreen.copy(alpha = 0.55f) else CyanVector.copy(alpha = 0.55f),
                        containerColor = if (msg.isUser) PhosphorDeep.copy(alpha = 0.45f) else CrtCharcoal
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = msg.sender,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (msg.isUser) PhosphorGreen else CyanVector
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (msg.modelTag.isNotBlank()) {
                                    StatusChip(msg.modelTag, CyanVector, PhosphorDeep)
                                }
                                Text(msg.timestampLabel, style = MaterialTheme.typography.labelSmall, color = TelemetryMuted)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (msg.text.isBlank() && msg.isStreaming) "Streaming telemetry..." else msg.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = PhosphorInk
                        )
                    }
                }
            }

            // 4. Input Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    border = BorderStroke(1.dp, if (attachedBitmap != null) CyanVector else CrtBorder),
                    modifier = Modifier.height(52.dp)
                ) {
                    Icon(
                        Icons.Filled.AttachFile,
                        contentDescription = "Attach image to chat",
                        tint = if (attachedBitmap != null) CyanVector else PhosphorInk
                    )
                }
                OutlinedTextField(
                    value = messageInput,
                    onValueChange = { messageInput = it },
                    placeholder = { Text("Transmit message to ${selectedRole.code}...", style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PhosphorGreen,
                        unfocusedBorderColor = CrtBorder,
                        focusedTextColor = PhosphorInk,
                        unfocusedTextColor = PhosphorInk
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )
                Button(
                    onClick = {
                        val txt = messageInput
                        val bmp = attachedBitmap
                        messageInput = ""
                        attachedBitmap = null
                        viewModel.sendChatMessage(txt, bmp)
                    },
                    enabled = messageInput.isNotBlank() || attachedBitmap != null,
                    colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen, contentColor = CrtVoid),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("send_chat_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                }
            }
        }
    }
}
