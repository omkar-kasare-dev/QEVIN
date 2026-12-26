package com.example.qevin.presentation.search

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContactPhone
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.qevin.core.designsystem.color.QevinColors
import com.example.qevin.presentation.home.ErrorState
import com.example.qevin.presentation.home.LoadingState
import com.example.qevin.presentation.home.avatarColorFor

private const val INVITE_TEXT = "Join me on QEVIN! Let's chat there."

/**
 * @param onResultClick receives the direct conversation ID of a registered contact.
 */
@Composable
fun SearchScreen(
    onBackClick: () -> Unit = {},
    onResultClick: (conversationId: String) -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val blockedChatIds by viewModel.blockedChatIds.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }

    fun hasPermission() = ContextCompat.checkSelfPermission(
        context, Manifest.permission.READ_CONTACTS
    ) == PackageManager.PERMISSION_GRANTED

    var permissionGranted by remember { mutableStateOf(hasPermission()) }
    // True once the user denied the system prompt in this session.
    var permissionDenied by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        permissionDenied = !granted
    }

    // Returning from system settings may have granted it.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        permissionGranted = hasPermission()
    }

    LaunchedEffect(permissionGranted) {
        if (permissionGranted) viewModel.ensureSynced()
    }

    val filtered = remember(query, uiState.contacts) {
        val term = query.trim()
        val digits = term.filter { it.isDigit() }
        if (term.isBlank()) {
            uiState.contacts
        } else {
            uiState.contacts.filter { contact ->
                contact.name.contains(term, ignoreCase = true) ||
                        (digits.length >= 3 && contact.phoneLabel.contains(digits))
            }
        }
    }
    val onQevin = filtered.filter { it.isRegistered && it.conversationId !in blockedChatIds }
    val toInvite = filtered.filterNot { it.isRegistered }

    LaunchedEffect(query) { viewModel.onQueryChange(query) }

    val people by viewModel.people.collectAsStateWithLifecycle()
    val searchingPeople = query.trim().removePrefix("@").trim().length >= 2
    // Registered contacts already appear in their own section.
    val contactChatIds = remember(onQevin) { onQevin.mapNotNull { it.conversationId }.toSet() }
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val chatIds = remember(chats) {
        chats.map {
            it.conversationId
        }.toSet()
    }

    val messageHits by viewModel.messageHits.collectAsStateWithLifecycle()

    val newPeople = people.results.filter {
        it.conversationId !in contactChatIds &&
                it.conversationId !in chatIds &&
                it.conversationId !in blockedChatIds
    }
    val contactsShown = onQevin.filter { it.conversationId !in chatIds }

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

                    Spacer(modifier = Modifier.width(6.dp))

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(QevinColors.SurfaceVariant)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = QevinColors.Lavender,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            textStyle = TextStyle(color = QevinColors.TextPrimary, fontSize = 13.sp),
                            cursorBrush = SolidColor(QevinColors.Lavender),
                            decorationBox = { inner ->
                                Box {
                                    if (query.isEmpty()) {
                                        Text(
                                            text = "Search people and contacts...",
                                            color = QevinColors.TextSecondary,
                                            fontSize = 13.sp
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(24.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = "Clear",
                                    tint = QevinColors.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        if (query.isBlank() && recent.isNotEmpty()) {
                            RecentSearchesBar(
                                terms = recent,
                                onTermClick = { query = it },
                                onRemoveClick = viewModel::removeRecent,
                                onClearAll = viewModel::clearRecent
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
                when {

                    searchingPeople -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        //------------------
                        if (chats.isNotEmpty()) {
                            item(key = "header_chats") {
                                SectionHeader("Chats (${chats.size})")
                            }
                            items(items = chats, key = { "chat_${it.conversationId}" }) { chat ->
                                ChatRow(
                                    chat = chat,
                                    onClick = {
                                        viewModel.rememberSearch(query)
                                        onResultClick(chat.conversationId)
                                    }
                                )
                            }
                        }

                        //-------------

                        if (messageHits.isNotEmpty()) {
                            item(key = "header_messages") {
                                SectionHeader("Messages (${messageHits.size})")
                            }
                            items(items = messageHits, key = { it.key }) { hit ->
                                ChatRow(
                                    chat = hit.chat,
                                    // Not added to Recent: message words can be private.
                                    onClick = { onResultClick(hit.chat.conversationId) }
                                )
                            }
                        }
                        //-------------
                        if (newPeople.isNotEmpty()) {
                            item(key = "header_people") {
                                SectionHeader("People on QEVIN (${newPeople.size})")
                            }
                            items(items = newPeople, key = { "p_${it.uid}" }) { person ->
                                PersonRow(
                                    person = person,
                                    onClick = {
                                        viewModel.rememberSearch(query)
                                        onResultClick(person.conversationId)
                                    }
                                )
                            }
                        }

                        if (contactsShown.isNotEmpty()) {
                            item(key = "header_registered") {
                                SectionHeader("Your contacts on QEVIN (${contactsShown.size})")
                            }
                            items(items = contactsShown, key = { it.key }) { contact ->
                                ContactRow(
                                    contact = contact,
                                    onClick = {
                                        viewModel.rememberSearch(query)
                                        contact.conversationId?.let(onResultClick)
                                    }
                                )
                            }
                        }

                        if (toInvite.isNotEmpty()) {
                            item(key = "header_invite") {
                                SectionHeader("Invite to QEVIN (${toInvite.size})")
                            }
                            items(items = toInvite, key = { it.key }) { contact ->
                                ContactRow(
                                    contact = contact,
                                    onClick = {},
                                    onInviteClick = {
                                        contact.invitePhone?.let { phone -> sendInvite(context, phone) }
                                    }
                                )
                            }
                        }

                        when (people.status) {
                            PeopleStatus.SEARCHING, PeopleStatus.IDLE ->
                                item(key = "status") { SearchStatusLine("Searching…") }

                            PeopleStatus.FAILED ->
                                item(key = "status") {
                                    SearchStatusLine("Couldn't search people. Check your connection.")
                                }

                            PeopleStatus.DONE ->
                                if (chats.isEmpty() && messageHits.isEmpty() && newPeople.isEmpty() &&
                                    contactsShown.isEmpty() && toInvite.isEmpty()
                                ) {
                                    item(key = "status") { SearchStatusLine("No matches.") }
                                }
                        }
                    }


                    !permissionGranted -> InfoState(
                        icon = Icons.Outlined.ContactPhone,
                        title = "Find friends on QEVIN",
                        subtitle = if (permissionDenied) {
                            "Contacts access is off. Allow it to see who is on QEVIN and invite the rest. " +
                                    "If the prompt doesn't appear, enable it in Settings."
                        } else {
                            "Allow access to your contacts to see who is already on QEVIN and invite the rest. " +
                                    "Contacts are only used to find matches and aren't stored."
                        },
                        actionLabel = "Allow contacts",
                        onActionClick = {
                            permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        },
                        secondaryLabel = if (permissionDenied) "Open Settings" else null,
                        onSecondaryClick = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                            )
                        }
                    )

                    uiState.status == SyncStatus.IDLE ||
                            uiState.status == SyncStatus.SYNCING -> LoadingState()

                    uiState.status == SyncStatus.ERROR -> ErrorState(
                        message = uiState.errorMessage.orEmpty(),
                        onRetryClick = viewModel::sync
                    )

                    uiState.contacts.isEmpty() -> InfoState(
                        icon = Icons.Outlined.ContactPhone,
                        title = "No contacts found",
                        subtitle = "Contacts with phone numbers saved on this device will appear here."
                    )

                    filtered.isEmpty() -> InfoState(
                        icon = Icons.Outlined.SearchOff,
                        title = "No matches",
                        subtitle = "None of your contacts match that."
                    )

                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (onQevin.isNotEmpty()) {
                            item(key = "header_registered") {
                                SectionHeader("On QEVIN (${onQevin.size})")
                            }
                            items(items = onQevin, key = { it.key }) { contact ->
                                ContactRow(
                                    contact = contact,
                                    onClick = {
                                        contact.conversationId?.let(onResultClick)
                                    }
                                )
                            }
                        }

                        if (toInvite.isNotEmpty()) {
                            item(key = "header_invite") {
                                SectionHeader("Invite to QEVIN (${toInvite.size})")
                            }
                            items(items = toInvite, key = { it.key }) { contact ->
                                ContactRow(
                                    contact = contact,
                                    onClick = {},
                                    onInviteClick = {
                                        contact.invitePhone?.let { phone ->
                                            sendInvite(context, phone)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun sendInvite(context: android.content.Context, phone: String) {
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone")).apply {
        putExtra("sms_body", INVITE_TEXT)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No messaging app available.", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        color = QevinColors.Lavender,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun ContactRow(
    contact: DeviceContactUi,
    onClick: () -> Unit,
    onInviteClick: (() -> Unit)? = null
) {
    val baseColor = avatarColorFor(contact.key)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (contact.isRegistered) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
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
            // Always drawn. A loaded photo covers it; a missing or failed
            // photo leaves the initials showing.
            Text(
                text = contact.initials,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            if (!contact.photoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = contact.photoUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = contact.name,
                color = QevinColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = if (contact.isRegistered) {
                    contact.username?.let { "On QEVIN · @$it" } ?: "On QEVIN"
                } else {
                    contact.phoneLabel
                },
                color = QevinColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!contact.isRegistered && onInviteClick != null) {
            Spacer(modifier = Modifier.width(8.dp))

            OutlinedButton(
                onClick = onInviteClick,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Text(
                    text = "Invite",
                    color = QevinColors.Lavender,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun InfoState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onActionClick: () -> Unit = {},
    secondaryLabel: String? = null,
    onSecondaryClick: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(QevinColors.ElevatedSurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = QevinColors.Lavender,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = title,
                color = QevinColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = subtitle,
                color = QevinColors.TextSecondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )

            if (actionLabel != null) {
                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = onActionClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = QevinColors.Primary)
                ) {
                    Text(text = actionLabel, fontWeight = FontWeight.Bold)
                }
            }

            if (secondaryLabel != null) {
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = onSecondaryClick,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(text = secondaryLabel, color = QevinColors.Lavender)
                }
            }
        }
    }
}