package com.gotohex.rdp.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.gotohex.rdp.R
import com.gotohex.rdp.data.model.RdpProfile
import com.gotohex.rdp.ui.MainViewModel
import com.gotohex.rdp.ui.components.*
import com.gotohex.rdp.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    navController: NavController,
    viewModel: MainViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var showAddDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<RdpProfile?>(null) }
    var deletingProfile by remember { mutableStateOf<RdpProfile?>(null) }

    // Dialogs
    if (uiState.showFirstLaunchDialog) {
        SubscribeDialog(
            isFirstLaunch = true,
            onDismiss = { viewModel.dismissFirstLaunchDialog() },
            onSubscribe = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/GoToHEX")))
                viewModel.dismissFirstLaunchDialog()
            }
        )
    } else if (uiState.showSubscribeDialog) {
        SubscribeDialog(
            isFirstLaunch = false,
            onDismiss = { viewModel.dismissSubscribeDialog() },
            onSubscribe = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/GoToHEX")))
                viewModel.dismissSubscribeDialog()
            }
        )
    }

    if (showAddDialog) {
        ProfileFormDialog(
            onDismiss = { showAddDialog = false },
            onSave = { profile ->
                viewModel.addProfile(profile)
                showAddDialog = false
            }
        )
    }

    editingProfile?.let { profile ->
        ProfileFormDialog(
            profile = profile,
            onDismiss = { editingProfile = null },
            onSave = { updated ->
                viewModel.updateProfile(updated)
                editingProfile = null
            }
        )
    }

    deletingProfile?.let { profile ->
        DeleteConfirmDialog(
            profileName = profile.name,
            onConfirm = {
                viewModel.deleteProfile(profile)
                deletingProfile = null
            },
            onDismiss = { deletingProfile = null }
        )
    }

    StarfieldBackground(
        isDark = uiState.settings.isDarkMode,
        modifier = Modifier.fillMaxSize()
    ) {
        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = {
                HomeTopBar(
                    networkQuality = uiState.networkQuality,
                    onSettingsClick = { navController.navigate("settings") }
                )
            },
            floatingActionButton = {
                SpaceFab(onClick = { showAddDialog = true })
            }
        ) { padding ->
            if (uiState.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = PulsarCyan)
                }
            } else if (uiState.profiles.isEmpty()) {
                EmptyState(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    onAddClick = { showAddDialog = true }
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        // Network quality banner
                        NetworkBanner(quality = uiState.networkQuality)
                        Spacer(Modifier.height(4.dp))
                    }

                    items(
                        items = uiState.profiles,
                        key = { it.id }
                    ) { profile ->
                        AnimatedVisibility(
                            visible = true,
                            enter = fadeIn() + slideInVertically { it / 2 }
                        ) {
                            RdpProfileCard(
                                profile = profile,
                                onConnect = {
                                    val intent = Intent(context, RdpSessionActivity::class.java)
                                        .putExtra("profile_id", profile.id)
                                    context.startActivity(intent)
                                },
                                onEdit = { editingProfile = profile },
                                onDelete = { deletingProfile = profile }
                            )
                        }
                    }

                    item { Spacer(Modifier.height(80.dp)) } // FAB clearance
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar(
    networkQuality: com.gotohex.rdp.ui.NetworkQuality,
    onSettingsClick: () -> Unit
) {
    TopAppBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // HEX logo mark
                Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                    color = PulsarCyan.copy(alpha = 0.15f),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("H", style = MaterialTheme.typography.titleMedium,
                            color = PulsarCyan, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "HexRDP",
                    style = MaterialTheme.typography.titleLarge,
                    color = StarDust,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        actions = {
            NetworkQualityBadge(networkQuality)
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = onSettingsClick) {
                Icon(Icons.Outlined.Settings, contentDescription = null, tint = CometTail)
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = androidx.compose.ui.graphics.Color.Transparent
        )
    )
}

@Composable
private fun SpaceFab(onClick: () -> Unit) {
    FloatingActionButton(
        onClick = onClick,
        containerColor = PulsarCyan,
        contentColor = DeepSpace,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    ) {
        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun NetworkBanner(quality: com.gotohex.rdp.ui.NetworkQuality) {
    if (quality == com.gotohex.rdp.ui.NetworkQuality.POOR) {
        Surface(
            color = SolarFlare.copy(alpha = 0.15f),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.SignalWifiBad, null, tint = SolarFlare, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.poor_network_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = SolarFlare
                )
            }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier, onAddClick: () -> Unit) {
    val infiniteTransition = rememberInfiniteTransition(label = "empty")
    val floatY by infiniteTransition.animateFloat(
        initialValue = -8f, targetValue = 8f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "float"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.Computer,
            contentDescription = null,
            tint = PulsarCyan.copy(alpha = 0.5f),
            modifier = Modifier
                .size(96.dp)
                .offset(y = floatY.dp)
        )
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.no_connections),
            style = MaterialTheme.typography.headlineSmall,
            color = StarDust,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.add_first_connection),
            style = MaterialTheme.typography.bodyMedium,
            color = CometTail
        )
        Spacer(Modifier.height(32.dp))
        SpaceButton(
            text = stringResource(R.string.add_connection),
            onClick = onAddClick,
            modifier = Modifier.width(200.dp)
        )
    }
}
