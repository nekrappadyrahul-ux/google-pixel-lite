package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.data.firebase.attemptAutoSignIn
import com.example.data.firebase.onGoogleSignInClicked
import com.example.ui.components.AiCore3DCanvas
import com.example.ui.components.CoreVisualState
import com.example.ui.components.CrtOverlay
import com.example.ui.components.StatusChip
import com.example.ui.components.TerminalPanel
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CrtVoid
import com.example.ui.theme.PhosphorDeep
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.PhosphorInk
import com.example.ui.theme.TelemetryMuted
import com.example.ui.theme.TerminalRed
import com.example.ui.theme.TerminalRedSurface

@Composable
fun AuthScreen(onAuthSuccess: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isLoading by remember { mutableStateOf(false) }
    var autoChecking by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                autoChecking = false
                onAuthSuccess()
            },
            onUnauthenticated = {
                autoChecking = false
            },
            scope = scope
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CrtVoid)
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Column(
                modifier = Modifier.widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Terminal,
                        contentDescription = "HAI OS Terminal",
                        tint = PhosphorGreen,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = "HAI // OS v4.0",
                        style = MaterialTheme.typography.headlineSmall,
                        color = PhosphorGreen
                    )
                    Spacer(Modifier.weight(1f))
                    StatusChip("ZERO-TRUST", AmberAlert, PhosphorDeep)
                }

                AiCore3DCanvas(
                    visualState = CoreVisualState.NOMINAL,
                    reducedMotion = false,
                    statusLabel = if (autoChecking) "CHECKING CREDENTIALS..." else "OPERATOR AUTH REQUIRED",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                )

                TerminalPanel(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "HUMAN-AGENT INTERACTION PLATFORM",
                        style = MaterialTheme.typography.titleMedium,
                        color = PhosphorInk
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "> Multi-agent orchestration (Planner, Research, Analyst, Execution, Reviewer)\n" +
                            "> Backend-enforced human approval gates\n" +
                            "> Live voice link, shared undoable workspace & A/B research lab",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TelemetryMuted
                    )
                }

                if (errorMessage != null) {
                    Surface(
                        color = TerminalRedSurface,
                        border = BorderStroke(1.dp, TerminalRed),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "[AUTH FAULT] $errorMessage",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TerminalRed,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Button(
                    onClick = {
                        errorMessage = null
                        isLoading = true
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                isLoading = false
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                isLoading = false
                                errorMessage = msg
                            },
                            scope = scope,
                            onAuthCancelled = {
                                isLoading = false
                            }
                        )
                    },
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PhosphorGreen,
                        contentColor = CrtVoid
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("google_sign_in_button")
                ) {
                    if (isLoading || autoChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = CrtVoid,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (autoChecking) "VERIFYING SESSION..." else "AUTHENTICATING...",
                            style = MaterialTheme.typography.labelLarge
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "SIGN IN WITH GOOGLE // INITIATE SESSION",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }

        CrtOverlay(enabled = true, reducedMotion = false)
    }
}
