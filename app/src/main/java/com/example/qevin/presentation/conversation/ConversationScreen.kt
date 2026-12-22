package com.example.qevin.presentation.conversation
/*
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.SentimentSatisfiedAlt
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.qevin.core.designsystem.color.QevinColors

import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontStyle

import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll

@Composable
fun ConversationScreen(
    conversationId: String,
    onBackClick: () -> Unit = {},
    onVoiceCallClick: () -> Unit = {},
    onVideoCallClick: () -> Unit = {},
    onMoreClick: () -> Unit = {},
    viewModel: ConversationViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val items by viewModel.messages.collectAsStateWithLifecycle()
    val olderState by viewModel.olderState.collectAsStateWithLifecycle()
    val typingLabel by viewModel.typingLabel.collectAsStateWithLifecycle()


    val isRemoved by viewModel.isRemoved.collectAsStateWithLifecycle()
    // Real conversations use the loaded title. Sample IDs ("rahul", ...) fall
    // back to the old lookup. While loading, show nothing rather than flicker.
    val contactName = uiState.title
        ?: if (uiState.isLoading) "" else getContactName(conversationId)

    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.errors.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    var messageText by remember(conversationId) {
        mutableStateOf("")
    }
//------------------------------
    var actionTarget by remember(conversationId) { mutableStateOf<MessageUiModel?>(null) }

    actionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            containerColor = QevinColors.ElevatedSurface,
            titleContentColor = QevinColors.TextPrimary,
            textContentColor = QevinColors.TextSecondary,
            title = { Text("Delete message?") },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            viewModel.hideMessage(target.id)
                            actionTarget = null
                        }
                    ) { Text("Delete for me", color = QevinColors.Lavender) }

                    if (target.canDelete) {
                        TextButton(
                            onClick = {
                                viewModel.deleteMessage(target.id)
                                actionTarget = null
                            }
                        ) { Text("Delete for everyone", color = QevinColors.Lavender) }
                    }

                    TextButton(onClick = { actionTarget = null }) {
                        Text("Cancel", color = QevinColors.TextSecondary)
                    }
                }
            },
            confirmButton = {}
        )
    }

    //-----------------------------------

    val listState = rememberLazyListState()
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)

    // The first batch of messages jumps straight to the newest one.
    var didInitialScroll by remember(conversationId) { mutableStateOf(false) }
    val lastKey = items.lastOrNull()?.key

    // Runs when the newest row changes. Loading older messages adds rows at
    // the top, so it does not trigger this and never moves you to the bottom.
    LaunchedEffect(lastKey) {
        if (items.isEmpty()) return@LaunchedEffect

        if (!didInitialScroll) {
            listState.scrollToItem(items.lastIndex)
            didInitialScroll = true
            return@LaunchedEffect
        }

        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        val sentByMe = (items.last() as? ChatItem.Bubble)?.message?.isSent == true

        // Follow new messages only for your own, or when already near the
        // bottom, so reading history isn't interrupted.
        if (sentByMe || lastVisible >= items.lastIndex - 2) {
            listState.animateScrollToItem(items.lastIndex)
        }
    }

    // Scroll to the newest message when the keyboard opens
    LaunchedEffect(imeBottom > 0) {
        if (imeBottom > 0 && items.isNotEmpty()) {
            listState.animateScrollToItem(items.lastIndex)
        }
    }

    // Load older messages when the top of the list is reached.
    LaunchedEffect(didInitialScroll) {
        if (!didInitialScroll) return@LaunchedEffect

        snapshotFlow {
            listState.firstVisibleItemIndex <= 3 && olderState == OlderState.AVAILABLE
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { viewModel.loadOlder() }
    }

    val scope = rememberCoroutineScope()

    // True when you have scrolled well away from the newest message.
    val showJumpToLatest by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index
            didInitialScroll &&
                    lastVisible != null &&
                    lastVisible < info.totalItemsCount - 3
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(QevinColors.Background)
    ) {
        ChatWallpaper()

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                ChatHeader(
                    contactName = contactName,
                    initials = uiState.initials,
                    photoUrl = uiState.photoUrl,
                    isGroup = uiState.isGroup,
                    isOnline = uiState.isOnline,
                    statusLabel = if (isRemoved) null else typingLabel ?: uiState.statusLabel,
                    onBackClick = onBackClick,
                    onVoiceCallClick = onVoiceCallClick,
                    onVideoCallClick = onVideoCallClick,
                    onMoreClick = { if (uiState.isGroup && !isRemoved) onMoreClick() }
                )
            },
            bottomBar = {
                if (isRemoved) {
                    RemovedNotice(onBackClick = onBackClick)
                } else {
                    MessageComposer(
                        value = messageText,
                        onValueChange = {
                            if (it.length <= 4000) {
                                messageText = it
                                viewModel.onTextChanged(it)
                            }
                        },
                        onSendClick = {
                            val trimmedMessage = messageText.trim()
                            if (trimmedMessage.isNotEmpty()) {
                                // The sent message appears through the live list.
                                viewModel.sendMessage(trimmedMessage)
                                messageText = ""
                            }
                        }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(
                        horizontal = 12.dp,
                        vertical = 12.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = items,
                        key = { it.key }
                    ) { item ->
                        when (item) {
                            is ChatItem.DateHeader -> DateSeparator(label = item.label)
                            is ChatItem.Bubble ->
                                if (item.message.isSystem) {
                                    SystemNotice(
                                        text = item.message.text,
                                        onLongPress = { actionTarget = item.message }
                                    )
                                } else {
                                    ChatMessageBubble(
                                        message = item.message,
                                        onRetry = viewModel::retry,
                                        onDiscard = viewModel::discard,
                                        onLongPress = { actionTarget = item.message }
                                    )
                                }
                        }
                    }
                }

                when (olderState) {
                    OlderState.LOADING -> OlderMessagesPill(
                        text = "Loading earlier messages…",
                        showSpinner = true,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )

                    OlderState.FAILED -> OlderMessagesPill(
                        text = "Couldn't load earlier messages. Tap to retry",
                        showSpinner = false,
                        onClick = viewModel::loadOlder,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )

                    else -> Unit
                }

                if (showJumpToLatest && items.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 12.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(QevinColors.ElevatedSurface.copy(alpha = 0.95f))
                            .clickable {
                                scope.launch { listState.animateScrollToItem(items.lastIndex) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Jump to latest message",
                            tint = QevinColors.Lavender,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                if (items.isEmpty() && !uiState.isLoading && !isRemoved) {
                    Text(
                        text = "No messages yet.\nSay hello 👋",
                        color = QevinColors.TextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }
    }
}

// Fallback for local sample IDs only. Real conversations use the loaded title.
private fun getContactName(conversationId: String): String {
    return when (conversationId.lowercase()) {
        "rahul" -> "Rahul Sharma"
        "priya" -> "Priya Deshmukh"
        "dev-team" -> "Dev Team"
        "family" -> "Family Group"
        "aman" -> "Aman Patil"
        else -> "QEVIN Contact"
    }
}

@Composable
private fun ChatHeader(
    contactName: String,
    initials: String,
    photoUrl: String?,
    isGroup: Boolean,
    isOnline: Boolean,
    statusLabel: String?,
    onBackClick: () -> Unit,
    onVoiceCallClick: () -> Unit,
    onVideoCallClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(QevinColors.Background.copy(alpha = 0.95f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = QevinColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                QevinColors.Lavender,
                                QevinColors.PrimaryDark
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                // Always drawn. A loaded photo covers it; a missing or failed
                // photo leaves this fallback showing.
                if (isGroup) {
                    Icon(
                        imageVector = Icons.Outlined.Groups,
                        contentDescription = "Group",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        text = initials.ifEmpty { contactName.take(1).uppercase() },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                if (!photoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = photoUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = contactName,
                    color = QevinColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (statusLabel != null) {
                    Spacer(modifier = Modifier.height(1.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isOnline) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(QevinColors.Success)
                            )

                            Spacer(modifier = Modifier.width(4.dp))
                        }

                        Text(
                            text = statusLabel,
                            color = QevinColors.TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }
            }

            IconButton(
                onClick = onVoiceCallClick,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Call,
                    contentDescription = "Voice Call",
                    tint = QevinColors.TextPrimary,
                    modifier = Modifier.size(17.dp)
                )
            }

            IconButton(
                onClick = onVideoCallClick,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = "Video Call",
                    tint = QevinColors.TextPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }

            IconButton(
                onClick = onMoreClick,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "More Options",
                    tint = QevinColors.TextPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(QevinColors.Divider.copy(alpha = 0.5f))
        )
    }
}
//------------------

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ChatMessageBubble(
    message: MessageUiModel,
    onRetry: (String) -> Unit,
    onDiscard: (String) -> Unit,
    onLongPress: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isSent) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .clip(
                    RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 14.dp,
                        bottomStart = if (message.isSent) 14.dp else 4.dp,
                        bottomEnd = if (message.isSent) 4.dp else 14.dp
                    )
                )
                .background(
                    if (message.isSent) {
                        Brush.linearGradient(
                            colors = listOf(
                                QevinColors.Primary,
                                QevinColors.PrimaryDark
                            )
                        )
                    } else {
                        Brush.linearGradient(
                            colors = listOf(
                                QevinColors.ReceivedMessage,
                                QevinColors.SurfaceVariant
                            )
                        )
                    }
                )
                .then(
                    if (message.canDelete || message.canHideForMe) {
                        Modifier.combinedClickable(
                            onClick = {},
                            onLongClick = onLongPress
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 11.dp, vertical = 8.dp)
        ) {
            // Group chats: who sent this received message.
            if (message.senderName != null) {
                Text(
                    text = message.senderName,
                    color = QevinColors.Lavender,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))
            }

            Text(
                text = message.text,
                color = Color.White.copy(alpha = if (message.isDeleted) 0.65f else 1f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontStyle = if (message.isDeleted) FontStyle.Italic else FontStyle.Normal
            )

            Spacer(modifier = Modifier.height(3.dp))

            Row(
                modifier = Modifier.align(Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = message.timeLabel,
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 9.sp
                )

                if (message.isSent && !message.isDeleted){
                    Spacer(modifier = Modifier.width(4.dp))

                    when (message.status) {
                        MessageStatus.PENDING -> Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "Sending",
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(10.dp)
                        )

                        MessageStatus.SENT -> Icon(
                            imageVector = Icons.Rounded.Done,
                            contentDescription = "Sent",
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(13.dp)
                        )

                        MessageStatus.READ -> Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = "Read",
                            tint = ReadTickColor,
                            modifier = Modifier.size(13.dp)
                        )

                        MessageStatus.FAILED -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Not sent",
                            tint = FailedColor,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }

            if (message.status == MessageStatus.FAILED) {
                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.align(Alignment.End),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Not sent",
                        color = FailedColor,
                        fontSize = 11.sp
                    )
                    Text(
                        text = "Retry",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onRetry(message.id) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    Text(
                        text = "Discard",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onDiscard(message.id) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

// Light red that stays readable on the violet bubble.
private val FailedColor = Color(0xFFFFB4AB)
private val ReadTickColor = QevinColors.Info

//----------------------------------------

@Composable
private fun MessageComposer(
    value: String,
    onValueChange: (String) -> Unit,
    onSendClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        QevinColors.Background.copy(alpha = 0.98f)
                    )
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(QevinColors.SurfaceVariant)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.SentimentSatisfiedAlt,
                contentDescription = "Emoji",
                tint = QevinColors.Lavender,
                modifier = Modifier
                    .size(22.dp)
                    .clickable { }
            )

            Spacer(modifier = Modifier.width(10.dp))

            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                maxLines = 4,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 14.sp,
                    lineHeight = 19.sp
                ),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences
                ),
                cursorBrush = Brush.verticalGradient(
                    colors = listOf(
                        QevinColors.Lavender,
                        QevinColors.Primary
                    )
                ),
                decorationBox = { innerTextField ->
                    Box {
                        if (value.isEmpty()) {
                            Text(
                                text = "Type a message...",
                                color = QevinColors.TextSecondary,
                                fontSize = 14.sp
                            )
                        }
                        innerTextField()
                    }
                }
            )

            Spacer(modifier = Modifier.width(10.dp))

            Icon(
                imageVector = Icons.Outlined.AttachFile,
                contentDescription = "Attach file",
                tint = QevinColors.Lavender,
                modifier = Modifier
                    .size(22.dp)
                    .clickable { }
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            QevinColors.PurpleGlow,
                            QevinColors.PrimaryDark
                        )
                    )
                )
                .clickable(onClick = onSendClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Send,
                contentDescription = "Send",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ChatWallpaper() {
    Canvas(
        modifier = Modifier.fillMaxSize()
    ) {
        // 1. Immersive Deep Space / Cyberpunk Gradient
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    QevinColors.Background,
                    Color(0xFF0C052B),
                    Color(0xFF1B0B4C),
                    Color(0xFF08021A)
                )
            )
        )

        // 2. Holographic HUD / Radar Circles (Background Sci-Fi Accents)
        val hudCenter = Offset(size.width * 0.85f, size.height * 0.25f)
        drawCircle(
            color = QevinColors.Lavender.copy(alpha = 0.08f),
            radius = size.width * 0.3f,
            center = hudCenter,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = QevinColors.Lavender.copy(alpha = 0.04f),
            radius = size.width * 0.45f,
            center = hudCenter,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.5.dp.toPx())
        )

        // 3. Connected Data Nodes (Futuristic Constellation)
        val nodes = listOf(
            Offset(size.width * 0.15f, size.height * 0.18f),
            Offset(size.width * 0.35f, size.height * 0.12f),
            Offset(size.width * 0.65f, size.height * 0.22f),
            Offset(size.width * 0.85f, size.height * 0.35f),
            Offset(size.width * 0.25f, size.height * 0.38f),
            Offset(size.width * 0.50f, size.height * 0.45f)
        )

        // Draw connecting matrix lines
        for (i in 0 until nodes.size - 1) {
            drawLine(
                color = QevinColors.Lavender.copy(alpha = 0.15f),
                start = nodes[i],
                end = nodes[i + 1],
                strokeWidth = 1.dp.toPx()
            )
        }

        // Draw the glowing nodes
        nodes.forEach { node ->
            drawCircle(
                color = QevinColors.Lavender.copy(alpha = 0.3f),
                radius = 4.dp.toPx(),
                center = node
            )
            drawCircle(
                color = QevinColors.Lavender.copy(alpha = 0.9f),
                radius = 1.5.dp.toPx(),
                center = node
            )
        }

        // 4. Futuristic Abstract Wave Terrain 1 (Midground Cyber Wave)
        val cyberWave1 = Path().apply {
            moveTo(0f, size.height * 0.70f)
            cubicTo(
                size.width * 0.3f, size.height * 0.62f,
                size.width * 0.7f, size.height * 0.78f,
                size.width, size.height * 0.68f
            )
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }

        drawPath(
            path = cyberWave1,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF321A7A).copy(alpha = 0.7f),
                    Color(0xFF130638).copy(alpha = 0.9f)
                )
            )
        )

        // 5. Futuristic Abstract Wave Terrain 2 (Foreground Neon Horizon)
        val cyberWave2 = Path().apply {
            moveTo(0f, size.height * 0.84f)
            cubicTo(
                size.width * 0.25f, size.height * 0.92f,
                size.width * 0.75f, size.height * 0.78f,
                size.width, size.height * 0.88f
            )
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }

        drawPath(
            path = cyberWave2,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF24105D),
                    QevinColors.Background
                )
            )
        )

        // 6. Glowing Horizon Energy Line
        val horizonLine = Path().apply {
            moveTo(0f, size.height * 0.84f)
            cubicTo(
                size.width * 0.25f, size.height * 0.92f,
                size.width * 0.75f, size.height * 0.78f,
                size.width, size.height * 0.88f
            )
        }

        drawPath(
            path = horizonLine,
            color = QevinColors.Lavender.copy(alpha = 0.6f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
        )
    }
}

@Composable
private fun DateSeparator(label: String) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = QevinColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(QevinColors.SurfaceVariant.copy(alpha = 0.7f))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun OlderMessagesPill(
    text: String,
    showSpinner: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(QevinColors.ElevatedSurface.copy(alpha = 0.95f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showSpinner) {
            CircularProgressIndicator(
                color = QevinColors.Lavender,
                strokeWidth = 2.dp,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }

        Text(
            text = text,
            color = QevinColors.TextPrimary,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun RemovedNotice(onBackClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(QevinColors.Background.copy(alpha = 0.98f))
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "You were removed from this group.\nYou can't send or read messages anymore.",
            color = QevinColors.TextSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Go back",
            color = QevinColors.Lavender,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onBackClick)
                .padding(horizontal = 16.dp, vertical = 6.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SystemNotice(
    text: String,
    onLongPress: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = QevinColors.TextSecondary,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .clip(RoundedCornerShape(12.dp))
                .background(QevinColors.ElevatedSurface.copy(alpha = 0.7f))
                .combinedClickable(onClick = {}, onLongClick = onLongPress)
                .padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
}

 */

import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.SentimentSatisfiedAlt
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.qevin.core.designsystem.color.QevinColors

import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontStyle

import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll

// --- NEW: typing indicator ---
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.qevin.presentation.progress.QevinMessageWave
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.example.qevin.presentation.security.SafetyNumberDialog

@Composable
fun ConversationScreen(
    conversationId: String,
    onBackClick: () -> Unit = {},
    onVoiceCallClick: () -> Unit = {},
    onVideoCallClick: () -> Unit = {},
    onMoreClick: () -> Unit = {},
    viewModel: ConversationViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val items by viewModel.messages.collectAsStateWithLifecycle()
    val olderState by viewModel.olderState.collectAsStateWithLifecycle()
    val typingLabel by viewModel.typingLabel.collectAsStateWithLifecycle()


    val isRemoved by viewModel.isRemoved.collectAsStateWithLifecycle()

    // NEW: the other user (or someone in the group) is typing right now.
    // Hidden once you've been removed from the group.
    val isTyping = !isRemoved && typingLabel != null

    // Real conversations use the loaded title. Sample IDs ("rahul", ...) fall
    // back to the old lookup. While loading, show nothing rather than flicker.
    val contactName = uiState.title
        ?: if (uiState.isLoading) "" else getContactName(conversationId)

    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.errors.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    var messageText by remember(conversationId) {
        mutableStateOf("")
    }
//------------------------------
    var actionTarget by remember(conversationId) { mutableStateOf<MessageUiModel?>(null) }

    actionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            containerColor = QevinColors.ElevatedSurface,
            titleContentColor = QevinColors.TextPrimary,
            textContentColor = QevinColors.TextSecondary,
            title = { Text("Delete message?") },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            viewModel.hideMessage(target.id)
                            actionTarget = null
                        }
                    ) { Text("Delete for me", color = QevinColors.Lavender) }

                    if (target.canDelete) {
                        TextButton(
                            onClick = {
                                viewModel.deleteMessage(target.id)
                                actionTarget = null
                            }
                        ) { Text("Delete for everyone", color = QevinColors.Lavender) }
                    }

                    TextButton(onClick = { actionTarget = null }) {
                        Text("Cancel", color = QevinColors.TextSecondary)
                    }
                }
            },
            confirmButton = {}
        )
    }

    //---------------------------------------------------
    var showVerify by remember(conversationId) { mutableStateOf(false) }

    if (showVerify) {
        SafetyNumberDialog(
            contactName = contactName,
            onDismiss = { showVerify = false }
        )
    }

    //-----------------------------------

    val listState = rememberLazyListState()
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)

    // The first batch of messages jumps straight to the newest one.
    var didInitialScroll by remember(conversationId) { mutableStateOf(false) }
    val lastKey = items.lastOrNull()?.key

    // Runs when the newest row changes. Loading older messages adds rows at
    // the top, so it does not trigger this and never moves you to the bottom.
    LaunchedEffect(lastKey) {
        if (items.isEmpty()) return@LaunchedEffect

        if (!didInitialScroll) {
            listState.scrollToItem(items.lastIndex)
            didInitialScroll = true
            return@LaunchedEffect
        }

        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        val sentByMe = (items.last() as? ChatItem.Bubble)?.message?.isSent == true

        // Follow new messages only for your own, or when already near the
        // bottom, so reading history isn't interrupted.
        if (sentByMe || lastVisible >= items.lastIndex - 2) {
            listState.animateScrollToItem(items.lastIndex)
        }
    }

    // NEW: when the typing bubble appears, keep it in view, but only if you
    // are already near the bottom so reading history isn't interrupted.
    LaunchedEffect(isTyping) {
        if (!isTyping || !didInitialScroll || items.isEmpty()) return@LaunchedEffect

        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        if (lastVisible >= items.lastIndex - 2) {
            // The typing bubble is the row right after the last message.
            listState.animateScrollToItem(items.size)
        }
    }

    // Scroll to the newest message when the keyboard opens
    LaunchedEffect(imeBottom > 0) {
        if (imeBottom > 0 && items.isNotEmpty()) {
            listState.animateScrollToItem(items.lastIndex)
        }
    }

    // Load older messages when the top of the list is reached.
    LaunchedEffect(didInitialScroll) {
        if (!didInitialScroll) return@LaunchedEffect

        snapshotFlow {
            listState.firstVisibleItemIndex <= 3 && olderState == OlderState.AVAILABLE
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { viewModel.loadOlder() }
    }

    val scope = rememberCoroutineScope()

    // True when you have scrolled well away from the newest message.
    val showJumpToLatest by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index
            didInitialScroll &&
                    lastVisible != null &&
                    lastVisible < info.totalItemsCount - 3
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(QevinColors.Background)
    ) {
        ChatWallpaper()

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                ChatHeader(
                    contactName = contactName,
                    initials = uiState.initials,
                    photoUrl = uiState.photoUrl,
                    isGroup = uiState.isGroup,
                    isOnline = uiState.isOnline,
                    statusLabel = if (isRemoved) null else typingLabel ?: uiState.statusLabel,
                    isTyping = isTyping,
                    onBackClick = onBackClick,
                    onVoiceCallClick = onVoiceCallClick,
                    onVideoCallClick = onVideoCallClick,
                    onMoreClick = { if (uiState.isGroup && !isRemoved) onMoreClick() },
                    onVerifyClick = { showVerify = true }
                )
            },
            bottomBar = {
                if (isRemoved) {
                    RemovedNotice(onBackClick = onBackClick)
                } else {
                    MessageComposer(
                        value = messageText,
                        onValueChange = {
                            if (it.length <= 4000) {
                                messageText = it
                                viewModel.onTextChanged(it)
                            }
                        },
                        onSendClick = {
                            val trimmedMessage = messageText.trim()
                            if (trimmedMessage.isNotEmpty()) {
                                // The sent message appears through the live list.
                                viewModel.sendMessage(trimmedMessage)
                                messageText = ""
                            }
                        }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(
                        horizontal = 12.dp,
                        vertical = 12.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = items,
                        key = { it.key }
                    ) { item ->
                        when (item) {
                            is ChatItem.DateHeader -> DateSeparator(label = item.label)
                            is ChatItem.Bubble ->
                                if (item.message.isSystem) {
                                    SystemNotice(
                                        text = item.message.text,
                                        onLongPress = { actionTarget = item.message }
                                    )
                                } else {
                                    ChatMessageBubble(
                                        message = item.message,
                                        onRetry = viewModel::retry,
                                        onDiscard = viewModel::discard,
                                        onLongPress = { actionTarget = item.message }
                                    )
                                }
                        }
                    }

                    // NEW: "other user is typing" bubble at the end of the list.
                    if (isTyping) {
                        item(key = "typing-indicator") {
                            TypingBubble(label = typingLabel)
                        }
                    }
                }

                when (olderState) {
                    OlderState.LOADING -> OlderMessagesPill(
                        text = "Loading earlier messages…",
                        showSpinner = true,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )

                    OlderState.FAILED -> OlderMessagesPill(
                        text = "Couldn't load earlier messages. Tap to retry",
                        showSpinner = false,
                        onClick = viewModel::loadOlder,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )

                    else -> Unit
                }

                if (showJumpToLatest && items.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 12.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(QevinColors.ElevatedSurface.copy(alpha = 0.95f))
                            .clickable {
                                scope.launch { listState.animateScrollToItem(items.lastIndex) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Jump to latest message",
                            tint = QevinColors.Lavender,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                if (items.isEmpty() && !uiState.isLoading && !isRemoved) {
                    Text(
                        text = "No messages yet.\nSay hello 👋",
                        color = QevinColors.TextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }
    }
}

// Fallback for local sample IDs only. Real conversations use the loaded title.
private fun getContactName(conversationId: String): String {
    return when (conversationId.lowercase()) {
        "rahul" -> "Rahul Sharma"
        "priya" -> "Priya Deshmukh"
        "dev-team" -> "Dev Team"
        "family" -> "Family Group"
        "aman" -> "Aman Patil"
        else -> "QEVIN Contact"
    }
}

@Composable
private fun ChatHeader(
    contactName: String,
    initials: String,
    photoUrl: String?,
    isGroup: Boolean,
    isOnline: Boolean,
    statusLabel: String?,
    isTyping: Boolean = false,
    onBackClick: () -> Unit,
    onVoiceCallClick: () -> Unit,
    onVideoCallClick: () -> Unit,
    onMoreClick: () -> Unit,
    onVerifyClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(QevinColors.Background.copy(alpha = 0.95f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = QevinColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                QevinColors.Lavender,
                                QevinColors.PrimaryDark
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                // Always drawn. A loaded photo covers it; a missing or failed
                // photo leaves this fallback showing.
                if (isGroup) {
                    Icon(
                        imageVector = Icons.Outlined.Groups,
                        contentDescription = "Group",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        text = initials.ifEmpty { contactName.take(1).uppercase() },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                if (!photoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = photoUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = contactName,
                    color = QevinColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (statusLabel != null) {
                    Spacer(modifier = Modifier.height(1.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isOnline) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(QevinColors.Success)
                            )

                            Spacer(modifier = Modifier.width(4.dp))
                        }

                        // NEW: while someone is typing, show only the wave
                        // (no "typing…" text). Otherwise show the normal status.
                        if (isTyping) {
                            QevinMessageWave(
                                barCount = 5,
                                barWidth = 2.dp,
                                spacing = 2.dp,
                                maxHeight = 12.dp,
                                durationMs = 1000
                            )
                        } else {
                            Text(
                                text = statusLabel,
                                color = QevinColors.TextSecondary,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = onVoiceCallClick,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Call,
                    contentDescription = "Voice Call",
                    tint = QevinColors.TextPrimary,
                    modifier = Modifier.size(17.dp)
                )
            }

            IconButton(
                onClick = onVideoCallClick,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = "Video Call",
                    tint = QevinColors.TextPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }

            var menuOpen by remember { mutableStateOf(false) }

            Box {
                IconButton(
                    onClick = { if (isGroup) onMoreClick() else menuOpen = true },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "More Options",
                        tint = QevinColors.TextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = QevinColors.ElevatedSurface
                ) {
                    DropdownMenuItem(
                        text = { Text("Verify encryption", color = QevinColors.TextPrimary) },
                        onClick = {
                            menuOpen = false
                            onVerifyClick()
                        }
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(QevinColors.Divider.copy(alpha = 0.5f))
        )
    }
}
//------------------

// NEW: received-style bubble that holds the typing wave.
@Composable
private fun TypingBubble(label: String?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Row(
            modifier = Modifier
                .clip(
                    RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 14.dp,
                        bottomStart = 4.dp,
                        bottomEnd = 14.dp
                    )
                )
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            QevinColors.ReceivedMessage,
                            QevinColors.SurfaceVariant
                        )
                    )
                )
                .padding(horizontal = 16.dp, vertical = 11.dp)
                .semantics { contentDescription = label ?: "Typing" },
            verticalAlignment = Alignment.CenterVertically
        ) {
            QevinMessageWave(
                barCount = 5,
                barWidth = 3.dp,
                spacing = 3.dp,
                maxHeight = 18.dp
            )
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ChatMessageBubble(
    message: MessageUiModel,
    onRetry: (String) -> Unit,
    onDiscard: (String) -> Unit,
    onLongPress: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isSent) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .clip(
                    RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 14.dp,
                        bottomStart = if (message.isSent) 14.dp else 4.dp,
                        bottomEnd = if (message.isSent) 4.dp else 14.dp
                    )
                )
                .background(
                    if (message.isSent) {
                        Brush.linearGradient(
                            colors = listOf(
                                QevinColors.Primary,
                                QevinColors.PrimaryDark
                            )
                        )
                    } else {
                        Brush.linearGradient(
                            colors = listOf(
                                QevinColors.ReceivedMessage,
                                QevinColors.SurfaceVariant
                            )
                        )
                    }
                )
                .then(
                    if (message.canDelete || message.canHideForMe) {
                        Modifier.combinedClickable(
                            onClick = {},
                            onLongClick = onLongPress
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 11.dp, vertical = 8.dp)
        ) {
            // Group chats: who sent this received message.
            if (message.senderName != null) {
                Text(
                    text = message.senderName,
                    color = QevinColors.Lavender,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))
            }

            Text(
                text = message.text,
                color = Color.White.copy(alpha = if (message.isDeleted) 0.65f else 1f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontStyle = if (message.isDeleted) FontStyle.Italic else FontStyle.Normal
            )

            Spacer(modifier = Modifier.height(3.dp))

            Row(
                modifier = Modifier.align(Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = message.timeLabel,
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 9.sp
                )

                if (message.isSent && !message.isDeleted){
                    Spacer(modifier = Modifier.width(4.dp))

                    when (message.status) {
                        MessageStatus.PENDING -> Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "Sending",
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(10.dp)
                        )

                        MessageStatus.SENT -> Icon(
                            imageVector = Icons.Rounded.Done,
                            contentDescription = "Sent",
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(13.dp)
                        )

                        MessageStatus.READ -> Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = "Read",
                            tint = ReadTickColor,
                            modifier = Modifier.size(13.dp)
                        )

                        MessageStatus.FAILED -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Not sent",
                            tint = FailedColor,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }

            if (message.status == MessageStatus.FAILED) {
                Spacer(modifier = Modifier.height(4.dp))

                if (message.failureText != null) {
                    Text(
                        text = message.failureText,
                        color = FailedColor,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        textAlign = TextAlign.End,
                        modifier = Modifier.align(Alignment.End)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                Row(
                    modifier = Modifier.align(Alignment.End),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Not sent",
                        color = FailedColor,
                        fontSize = 11.sp
                    )
                    Text(
                        text = "Retry",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onRetry(message.id) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    Text(
                        text = "Discard",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onDiscard(message.id) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

// Light red that stays readable on the violet bubble.
private val FailedColor = Color(0xFFFFB4AB)
private val ReadTickColor = QevinColors.Info

//----------------------------------------

@Composable
private fun MessageComposer(
    value: String,
    onValueChange: (String) -> Unit,
    onSendClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        QevinColors.Background.copy(alpha = 0.98f)
                    )
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(QevinColors.SurfaceVariant)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.SentimentSatisfiedAlt,
                contentDescription = "Emoji",
                tint = QevinColors.Lavender,
                modifier = Modifier
                    .size(22.dp)
                    .clickable { }
            )

            Spacer(modifier = Modifier.width(10.dp))

            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                maxLines = 4,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 14.sp,
                    lineHeight = 19.sp
                ),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences
                ),
                cursorBrush = Brush.verticalGradient(
                    colors = listOf(
                        QevinColors.Lavender,
                        QevinColors.Primary
                    )
                ),
                decorationBox = { innerTextField ->
                    Box {
                        if (value.isEmpty()) {
                            Text(
                                text = "Type a message...",
                                color = QevinColors.TextSecondary,
                                fontSize = 14.sp
                            )
                        }
                        innerTextField()
                    }
                }
            )

            Spacer(modifier = Modifier.width(10.dp))

            Icon(
                imageVector = Icons.Outlined.AttachFile,
                contentDescription = "Attach file",
                tint = QevinColors.Lavender,
                modifier = Modifier
                    .size(22.dp)
                    .clickable { }
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            QevinColors.PurpleGlow,
                            QevinColors.PrimaryDark
                        )
                    )
                )
                .clickable(onClick = onSendClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Send,
                contentDescription = "Send",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ChatWallpaper() {
    Canvas(
        modifier = Modifier.fillMaxSize()
    ) {
        // 1. Immersive Deep Space / Cyberpunk Gradient
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    QevinColors.Background,
                    Color(0xFF0C052B),
                    Color(0xFF1B0B4C),
                    Color(0xFF08021A)
                )
            )
        )

        // 2. Holographic HUD / Radar Circles (Background Sci-Fi Accents)
        val hudCenter = Offset(size.width * 0.85f, size.height * 0.25f)
        drawCircle(
            color = QevinColors.Lavender.copy(alpha = 0.08f),
            radius = size.width * 0.3f,
            center = hudCenter,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = QevinColors.Lavender.copy(alpha = 0.04f),
            radius = size.width * 0.45f,
            center = hudCenter,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.5.dp.toPx())
        )

        // 3. Connected Data Nodes (Futuristic Constellation)
        val nodes = listOf(
            Offset(size.width * 0.15f, size.height * 0.18f),
            Offset(size.width * 0.35f, size.height * 0.12f),
            Offset(size.width * 0.65f, size.height * 0.22f),
            Offset(size.width * 0.85f, size.height * 0.35f),
            Offset(size.width * 0.25f, size.height * 0.38f),
            Offset(size.width * 0.50f, size.height * 0.45f)
        )

        // Draw connecting matrix lines
        for (i in 0 until nodes.size - 1) {
            drawLine(
                color = QevinColors.Lavender.copy(alpha = 0.15f),
                start = nodes[i],
                end = nodes[i + 1],
                strokeWidth = 1.dp.toPx()
            )
        }

        // Draw the glowing nodes
        nodes.forEach { node ->
            drawCircle(
                color = QevinColors.Lavender.copy(alpha = 0.3f),
                radius = 4.dp.toPx(),
                center = node
            )
            drawCircle(
                color = QevinColors.Lavender.copy(alpha = 0.9f),
                radius = 1.5.dp.toPx(),
                center = node
            )
        }

        // 4. Futuristic Abstract Wave Terrain 1 (Midground Cyber Wave)
        val cyberWave1 = Path().apply {
            moveTo(0f, size.height * 0.70f)
            cubicTo(
                size.width * 0.3f, size.height * 0.62f,
                size.width * 0.7f, size.height * 0.78f,
                size.width, size.height * 0.68f
            )
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }

        drawPath(
            path = cyberWave1,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF321A7A).copy(alpha = 0.7f),
                    Color(0xFF130638).copy(alpha = 0.9f)
                )
            )
        )

        // 5. Futuristic Abstract Wave Terrain 2 (Foreground Neon Horizon)
        val cyberWave2 = Path().apply {
            moveTo(0f, size.height * 0.84f)
            cubicTo(
                size.width * 0.25f, size.height * 0.92f,
                size.width * 0.75f, size.height * 0.78f,
                size.width, size.height * 0.88f
            )
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }

        drawPath(
            path = cyberWave2,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF24105D),
                    QevinColors.Background
                )
            )
        )

        // 6. Glowing Horizon Energy Line
        val horizonLine = Path().apply {
            moveTo(0f, size.height * 0.84f)
            cubicTo(
                size.width * 0.25f, size.height * 0.92f,
                size.width * 0.75f, size.height * 0.78f,
                size.width, size.height * 0.88f
            )
        }

        drawPath(
            path = horizonLine,
            color = QevinColors.Lavender.copy(alpha = 0.6f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
        )
    }
}

@Composable
private fun DateSeparator(label: String) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = QevinColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(QevinColors.SurfaceVariant.copy(alpha = 0.7f))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun OlderMessagesPill(
    text: String,
    showSpinner: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(QevinColors.ElevatedSurface.copy(alpha = 0.95f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showSpinner) {
            CircularProgressIndicator(
                color = QevinColors.Lavender,
                strokeWidth = 2.dp,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }

        Text(
            text = text,
            color = QevinColors.TextPrimary,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun RemovedNotice(onBackClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(QevinColors.Background.copy(alpha = 0.98f))
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "You were removed from this group.\nYou can't send or read messages anymore.",
            color = QevinColors.TextSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Go back",
            color = QevinColors.Lavender,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onBackClick)
                .padding(horizontal = 16.dp, vertical = 6.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SystemNotice(
    text: String,
    onLongPress: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = QevinColors.TextSecondary,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .clip(RoundedCornerShape(12.dp))
                .background(QevinColors.ElevatedSurface.copy(alpha = 0.7f))
                .combinedClickable(onClick = {}, onLongClick = onLongPress)
                .padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
}