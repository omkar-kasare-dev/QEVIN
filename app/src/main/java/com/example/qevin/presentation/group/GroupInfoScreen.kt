package com.example.qevin.presentation.group

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExitToApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.qevin.core.designsystem.color.QevinColors
import com.example.qevin.domain.repository.GroupLimits
import com.example.qevin.presentation.home.LoadingState
import com.example.qevin.presentation.home.avatarColorFor
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.PersonAdd

@Composable
fun GroupInfoScreen(
    onBackClick: () -> Unit = {},
    onLeft: () -> Unit = {},
    onAddMembersClick: () -> Unit = {},
    viewModel: GroupInfoViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var showRename by remember { mutableStateOf(false) }
    var showLeave by remember { mutableStateOf(false) }
    var memberAction by remember { mutableStateOf<GroupMemberRowUi?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                GroupInfoEvent.Left -> onLeft()
                is GroupInfoEvent.Error ->
                    Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
            }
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
                        text = "Group info",
                        color = QevinColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when {
                    uiState.isLoading -> LoadingState()

                    uiState.unavailable -> Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "This group isn't available.",
                            color = QevinColors.TextSecondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }

                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item(key = "header") {
                            GroupHeader(
                                name = uiState.name,
                                memberCount = uiState.memberCount,
                                canRename = uiState.canRename,
                                onRenameClick = { showRename = true }
                            )
                        }
                        if (uiState.canManage && uiState.memberCount < GroupLimits.MAX_PARTICIPANTS) {
                            item(key = "add_members") {
                                OutlinedButton(
                                    onClick = onAddMembersClick,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                        .height(44.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PersonAdd,
                                        contentDescription = null,
                                        tint = QevinColors.Lavender,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Add members",
                                        color = QevinColors.Lavender,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        item(key = "members_title") {
                            Text(
                                text = "Members (${uiState.memberCount})",
                                color = QevinColors.Lavender,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 2.dp)
                            )
                        }

                        items(items = uiState.members, key = { it.uid }) { member ->
                            MemberRow(
                                member = member,
                                onClick = if (uiState.canManage && !member.isYou) {
                                    { memberAction = member }
                                } else {
                                    null
                                }
                            )
                        }

                        item(key = "leave") {
                            OutlinedButton(
                                onClick = { showLeave = true },
                                enabled = !uiState.isBusy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 16.dp)
                                    .height(46.dp)
                            ) {
                                if (uiState.isBusy) {
                                    CircularProgressIndicator(
                                        color = QevinColors.Error,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.ExitToApp,
                                        contentDescription = null,
                                        tint = QevinColors.Error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Leave group",
                                        color = QevinColors.Error,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                    }
                }
            }
        }
    }

    if (showRename) {
        RenameDialog(
            currentName = uiState.name,
            onDismiss = { showRename = false },
            onConfirm = { newName ->
                showRename = false
                viewModel.rename(newName)
            }
        )
    }

    if (showLeave) {
        AlertDialog(
            onDismissRequest = { showLeave = false },
            containerColor = QevinColors.ElevatedSurface,
            title = { Text("Leave group?", color = QevinColors.TextPrimary) },
            text = {
                Text(
                    "You will stop receiving messages and can't rejoin unless someone adds you again.",
                    color = QevinColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showLeave = false
                    viewModel.leave()
                }) {
                    Text("Leave", color = QevinColors.Error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeave = false }) {
                    Text("Cancel", color = QevinColors.Lavender)
                }
            }
        )
    }

    memberAction?.let { target ->
        AlertDialog(
            onDismissRequest = { memberAction = null },
            containerColor = QevinColors.ElevatedSurface,
            title = { Text(target.name, color = QevinColors.TextPrimary) },
            text = {
                Column {
                    if (target.isAdmin) {
                        Text(
                            "Admins can't be removed. They can leave the group themselves.",
                            color = QevinColors.TextSecondary
                        )
                    } else {
                        TextButton(onClick = {
                            viewModel.makeAdmin(target.uid)
                            memberAction = null
                        }) { Text("Make admin", color = QevinColors.Lavender) }

                        TextButton(onClick = {
                            viewModel.removeMember(target.uid)
                            memberAction = null
                        }) { Text("Remove from group", color = QevinColors.Error) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { memberAction = null }) {
                    Text("Cancel", color = QevinColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun GroupHeader(
    name: String,
    memberCount: Int,
    canRename: Boolean,
    onRenameClick: () -> Unit
) {
    val baseColor = avatarColorFor(name)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(baseColor, baseColor.copy(alpha = 0.7f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Groups,
                contentDescription = "Group",
                tint = Color.White,
                modifier = Modifier.size(42.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = name,
                color = QevinColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false)
            )

            if (canRename) {
                IconButton(onClick = onRenameClick, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Rename group",
                        tint = QevinColors.Lavender,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Text(
            text = if (memberCount == 1) "1 member" else "$memberCount members",
            color = QevinColors.TextSecondary,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun MemberRow(
    member: GroupMemberRowUi,
    onClick: (() -> Unit)? = null) {
    val baseColor = avatarColorFor(member.uid)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(baseColor, baseColor.copy(alpha = 0.7f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = member.initials,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            if (!member.photoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = member.photoUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (member.isYou) "${member.name} (You)" else member.name,
                color = QevinColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (member.username != null) {
                Text(
                    text = "@${member.username}",
                    color = QevinColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (member.isCreator || member.isAdmin) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (member.isCreator) "Creator" else "Admin",
                color = QevinColors.Lavender,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun RenameDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(currentName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = QevinColors.ElevatedSurface,
        title = { Text("Rename group", color = QevinColors.TextPrimary) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= GroupLimits.MAX_NAME_LENGTH) text = it },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = QevinColors.Lavender,
                    unfocusedBorderColor = QevinColors.TextDisabled,
                    cursorColor = QevinColors.Lavender
                )
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = QevinColors.Primary)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = QevinColors.Lavender)
            }
        }
    )
}