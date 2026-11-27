package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.firebase.authStateFlow
import com.example.data.firebase.signOutOperator
import com.example.security.configureAppCheck
import com.example.ui.components.CrtOverlay
import com.example.ui.components.StatusChip
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CommandCenterScreen
import com.example.ui.screens.CommsScreen
import com.example.ui.screens.TelemetryLabScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.ui.theme.CrtBorder
import com.example.ui.theme.CrtCharcoal
import com.example.ui.theme.CrtVoid
import com.example.ui.theme.HaiOsTheme
import com.example.ui.theme.PhosphorDeep
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.PhosphorInk
import com.example.ui.theme.TelemetryMuted
import com.example.ui.viewmodel.HaiViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

enum class HaiNavTab(val route: String, val label: String, val icon: ImageVector) {
    COMMAND("command", "COMMAND", Icons.Filled.Terminal),
    WORKSPACE("workspace", "WORKSPACE", Icons.Filled.FolderSpecial),
    COMMS("comms", "COMMS", Icons.Filled.RecordVoiceOver),
    LAB("lab", "TELEMETRY", Icons.Filled.Analytics)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Mandatory App Check setup with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            HaiOsTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation() {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = { })
    } else {
        key(user.uid) {
            HaiAuthenticatedShell(
                currentUserId = user.uid,
                displayName = user.displayName ?: "Operator"
            )
        }
    }
}

@Composable
private fun HaiAuthenticatedShell(
    currentUserId: String,
    displayName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val databaseId = remember(context) { context.getString(R.string.firestore_database_id) }

    val viewModel: HaiViewModel = viewModel(
        key = currentUserId,
        factory = HaiViewModel.provideFactory(databaseId, currentUserId, displayName)
    )

    val profile by viewModel.operatorProfile.collectAsStateWithLifecycle()
    val bannerError by viewModel.bannerError.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(bannerError) {
        bannerError?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBannerError()
        }
    }

    var activeTab by remember { mutableStateOf(HaiNavTab.COMMAND) }
    val crtScanlines = profile?.crtScanlines ?: true
    val reducedMotion = profile?.reducedMotion ?: false

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(CrtVoid)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = CrtVoid,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Surface(
                    color = CrtCharcoal,
                    border = BorderStroke(1.dp, CrtBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Terminal,
                                contentDescription = "HAI OS",
                                tint = PhosphorGreen,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "HAI // OS",
                                style = MaterialTheme.typography.titleMedium,
                                color = PhosphorGreen
                            )
                            StatusChip("ONLINE", PhosphorGreen, PhosphorDeep)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = displayName.take(16),
                                style = MaterialTheme.typography.labelSmall,
                                color = TelemetryMuted
                            )
                            Spacer(Modifier.width(4.dp))
                            IconButton(
                                onClick = {
                                    signOutOperator(credentialManager, scope)
                                },
                                modifier = Modifier.testTag("sign_out_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = "Sign out",
                                    tint = PhosphorInk
                                )
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = CrtCharcoal,
                        contentColor = PhosphorInk
                    ) {
                        HaiNavTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = PhosphorGreen,
                                    selectedTextColor = PhosphorGreen,
                                    indicatorColor = PhosphorDeep,
                                    unselectedIconColor = TelemetryMuted,
                                    unselectedTextColor = TelemetryMuted
                                ),
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = CrtCharcoal,
                            contentColor = PhosphorInk,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            HaiNavTab.entries.forEach { tab ->
                                NavigationRailItem(
                                    selected = activeTab == tab,
                                    onClick = { activeTab = tab },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = PhosphorGreen,
                                        selectedTextColor = PhosphorGreen,
                                        indicatorColor = PhosphorDeep,
                                        unselectedIconColor = TelemetryMuted,
                                        unselectedTextColor = TelemetryMuted
                                    ),
                                    modifier = Modifier.testTag("rail_${tab.route}")
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (activeTab) {
                            HaiNavTab.COMMAND -> CommandCenterScreen(
                                viewModel = viewModel,
                                reducedMotion = reducedMotion
                            )
                            HaiNavTab.WORKSPACE -> WorkspaceScreen(viewModel = viewModel)
                            HaiNavTab.COMMS -> CommsScreen(viewModel = viewModel)
                            HaiNavTab.LAB -> TelemetryLabScreen(
                                viewModel = viewModel,
                                onJumpToCommandCenter = { activeTab = HaiNavTab.COMMAND }
                            )
                        }
                    }
                }

                // Non-intercepting CRT overlay across workspace
                CrtOverlay(enabled = crtScanlines, reducedMotion = reducedMotion)
            }
        }
    }
}
