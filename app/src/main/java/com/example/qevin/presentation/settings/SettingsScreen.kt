package com.example.qevin.presentation.settings

import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.example.qevin.core.designsystem.color.QevinColors
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.qevin.presentation.settings.components.SupportLinks
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.semantics.Role
import com.example.qevin.domain.model.ThemeMode
import android.app.KeyguardManager
import androidx.compose.material.icons.outlined.Fingerprint
import com.example.qevin.presentation.security.askDeviceUnlock
@Composable
fun SettingsScreen(
    onBackClick: () -> Unit = {},
    onProfileClick: () -> Unit = {},
    onBlockedUsersClick: () -> Unit = {},
    onPrivacyPolicyClick: () -> Unit = {},
    onAccountDeleted: () -> Unit = {},
    deletionViewModel: AccountDeletionViewModel = hiltViewModel(),
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    var showEncryption by remember { mutableStateOf(false) }
    var showClearHistory by remember { mutableStateOf(false) }
    var showTheme by remember { mutableStateOf(false) }
    val themeMode by viewModel.themeMode.collectAsState()
    val readReceipts by viewModel.readReceipts.collectAsState()
    val onlineStatus by viewModel.onlineStatus.collectAsState()
    val appLockEnabled by viewModel.appLockEnabled.collectAsState()


    val supportReady = SupportLinks.SUPPORT_EMAIL.contains('@')

    LaunchedEffect(viewModel) {
        viewModel.events.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(QevinColors.Background)
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBackClick, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = QevinColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Settings",
                        color = QevinColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                SettingsSection("Account") {
                    SettingsRow(
                        icon = Icons.Outlined.Person,
                        title = "Profile",
                        subtitle = "Name, username, photo and About",
                        onClick = onProfileClick
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.DeleteForever,
                        title = "Delete account",
                        subtitle = "Permanently remove your account and data",
                        danger = true,
                        onClick = deletionViewModel::open
                    )
                }

                SettingsSection("Privacy & security") {
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Fingerprint,
                        title = "App lock",
                        subtitle = "Use your phone's screen lock to open QEVIN",
                        trailing = if (appLockEnabled) "On" else "Off",
                        onClick = {
                            val keyguard = context.getSystemService(KeyguardManager::class.java)
                            if (!keyguard.isDeviceSecure) {
                                Toast.makeText(
                                    context,
                                    "Set up a screen lock in your phone settings first.",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                askDeviceUnlock(context, "Confirm it's you") {
                                    viewModel.setAppLock(!appLockEnabled)
                                }
                            }
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Lock,
                        title = "Encryption & backup",
                        subtitle = "Your key, backup password and reset",
                        onClick = { showEncryption = true }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Block,
                        title = "Blocked users",
                        subtitle = "People you blocked",
                        onClick = onBlockedUsersClick
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Shield,
                        title = "Screen protection",
                        subtitle = "Screenshots and screen recording are blocked",
                        trailing = "On"
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Visibility,
                        title = "Online status",
                        subtitle = "When off, you won't share or see it",
                        trailing = if (onlineStatus) "On" else "Off",
                        onClick = viewModel::toggleOnlineStatus
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.DoneAll,
                        title = "Read receipts",
                        subtitle = "When off, you won't send or see them",
                        trailing = if (readReceipts) "On" else "Off",
                        onClick = viewModel::toggleReadReceipts
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.History,
                        title = "Clear search history",
                        subtitle = "Removes recent searches on this phone",
                        onClick = { showClearHistory = true }
                    )
                }

                SettingsSection("Notifications") {
                    SettingsRow(
                        icon = Icons.Outlined.Notifications,
                        title = "Message notifications",
                        subtitle = "Sounds and alerts for new messages",
                        soon = true
                    )
                }

                SettingsSection("Appearance") {
                    SettingsRow(
                        icon = Icons.Outlined.Palette,
                        title = "Theme",
                        trailing = themeMode.label,
                        onClick = { showTheme = true }
                    )
                }

                SettingsSection("Help & about") {
                    SettingsRow(
                        icon = Icons.Outlined.HelpOutline,
                        title = "Help & support",
                        subtitle = if (supportReady) "Email us with a question or problem" else null,
                        soon = !supportReady,
                        onClick = { openSupportEmail(context) }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Description,
                        title = "Privacy policy",
                        subtitle = "How QEVIN handles your data",
                        onClick = onPrivacyPolicyClick
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Info,
                        title = "About QEVIN",
                        trailing = "Version ${appVersion(context)}"
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        if (showEncryption) {
            EncryptionSettingsDialog(onDismiss = { showEncryption = false })
        }

        if (showTheme) {
            AlertDialog(
                onDismissRequest = { showTheme = false },
                containerColor = QevinColors.ElevatedSurface,
                title = { Text("Theme", color = QevinColors.TextPrimary) },
                text = {
                    Column {
                        ThemeMode.entries.forEach { mode ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = mode == themeMode,
                                        role = Role.RadioButton,
                                        onClick = {
                                            viewModel.setThemeMode(mode)
                                            showTheme = false
                                        }
                                    )
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = mode == themeMode, onClick = null)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(mode.label, color = QevinColors.TextPrimary)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showTheme = false }) {
                        Text("Cancel", color = QevinColors.TextSecondary)
                    }
                }
            )
        }

        if (showClearHistory) {
            AlertDialog(
                onDismissRequest = { showClearHistory = false },
                containerColor = QevinColors.ElevatedSurface,
                title = { Text("Clear search history?", color = QevinColors.TextPrimary) },
                text = {
                    Text(
                        "Your recent searches on this phone will be removed.",
                        color = QevinColors.TextSecondary
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showClearHistory = false
                        viewModel.clearSearchHistory()
                    }) {
                        Text("Clear", color = QevinColors.Lavender, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearHistory = false }) {
                        Text("Cancel", color = QevinColors.TextSecondary)
                    }
                }
            )
        }

        //---------------
        DeleteAccountDialog(
            viewModel = deletionViewModel,
            onDeleted = onAccountDeleted
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        text = title,
        color = QevinColors.Lavender,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 8.dp, top = 14.dp, bottom = 6.dp)
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(QevinColors.Surface),
        content = content
    )
}

@Composable
private fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 60.dp)
            .height(0.5.dp)
            .background(QevinColors.Divider.copy(alpha = 0.5f))
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    trailing: String? = null,
    soon: Boolean = false,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val tappable = onClick != null && !soon

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (tappable) Modifier.clickable(onClick = onClick!!) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(QevinColors.Primary.copy(alpha = if (soon) 0.08f else 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (soon) QevinColors.TextDisabled else if (danger) QevinColors.Error else QevinColors.Lavender,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (soon) QevinColors.TextSecondary else if (danger) QevinColors.Error else QevinColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = QevinColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
        }

        when {
            soon -> Text(
                text = "Soon",
                color = QevinColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(QevinColors.SurfaceVariant)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )

            trailing != null -> Text(
                text = trailing,
                color = QevinColors.TextSecondary,
                fontSize = 12.sp
            )

            tappable -> Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = QevinColors.TextDisabled,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun appVersion(context: Context): String =
    try {
        context.packageManager
            .getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
            .versionName ?: "1.0"
    } catch (exception: Exception) {
        "1.0"
    }


internal fun openPrivacyPolicy(context: Context) {
    val url = SupportLinks.PRIVACY_POLICY_URL
    if (!url.startsWith("https://")) return
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (exception: ActivityNotFoundException) {
        Toast.makeText(context, "No browser available.", Toast.LENGTH_SHORT).show()
    }
}

private fun openSupportEmail(context: Context) {
    val address = SupportLinks.SUPPORT_EMAIL
    if (!address.contains('@')) return

    val footer = "\n\n---\nPlease keep the lines below. They help us fix problems.\n" +
            "App version: ${appVersion(context)}\n" +
            "Android: ${Build.VERSION.RELEASE}\n" +
            "Phone: ${Build.MANUFACTURER} ${Build.MODEL}"

    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
        putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
        putExtra(Intent.EXTRA_SUBJECT, "QEVIN support")
        putExtra(Intent.EXTRA_TEXT, footer)
    }
    try {
        context.startActivity(intent)
    } catch (exception: ActivityNotFoundException) {
        Toast.makeText(context, "No email app available.", Toast.LENGTH_SHORT).show()
    }
}