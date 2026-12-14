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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.qevin.core.designsystem.color.QevinColors
import com.example.qevin.presentation.home.ErrorState
import com.example.qevin.presentation.home.LoadingState

@Composable
fun AddMembersScreen(
    onBackClick: () -> Unit = {},
    onAdded: () -> Unit = {},
    viewModel: AddMembersViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                AddMembersEvent.Added -> onAdded()
                is AddMembersEvent.Error ->
                    Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    val selectedIds = remember(uiState.selected) { uiState.selected.map { it.uid }.toSet() }
    val canAdd = uiState.selected.isNotEmpty() && !uiState.isAdding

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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .background(QevinColors.Background.copy(alpha = 0.95f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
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
                            text = "Add members",
                            color = QevinColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    InputBox(
                        value = query,
                        onValueChange = {
                            query = it
                            viewModel.onQueryChange(it)
                        },
                        placeholder = "Search name, @username or number...",
                        leading = Icons.Rounded.Search,
                        onClear = {
                            query = ""
                            viewModel.onQueryChange("")
                        }
                    )

                    if (uiState.selected.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(items = uiState.selected, key = { it.uid }) { member ->
                                SelectedChip(
                                    member = member,
                                    onRemove = { viewModel.toggle(member) }
                                )
                            }
                        }
                    }
                }
            },
            bottomBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Button(
                        onClick = viewModel::add,
                        enabled = canAdd,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = QevinColors.Primary)
                    ) {
                        if (uiState.isAdding) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Text(
                                text = if (uiState.selected.isEmpty()) {
                                    "Add to group"
                                } else {
                                    "Add to group (${uiState.selected.size})"
                                },
                                fontWeight = FontWeight.Bold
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
                    uiState.contactsLoading && !uiState.isSearchMode -> LoadingState()

                    uiState.isSearching && uiState.candidates.isEmpty() -> LoadingState()

                    uiState.searchFailed -> ErrorState(
                        message = "Couldn't search right now. Check your connection.",
                        onRetryClick = { viewModel.onQueryChange(query) }
                    )

                    uiState.candidates.isEmpty() -> if (uiState.isSearchMode || query.isNotBlank()) {
                        InfoState(
                            icon = Icons.Outlined.SearchOff,
                            title = "No users found",
                            subtitle = "Check the spelling, or try their username. " +
                                    "People already in the group are not listed."
                        )
                    } else {
                        InfoState(
                            icon = Icons.Outlined.PeopleOutline,
                            title = "Add people",
                            subtitle = "Search by name, @username or number to add members."
                        )
                    }

                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item(key = "header") {
                            Text(
                                text = if (uiState.isSearchMode) "Search results" else "Your contacts",
                                color = QevinColors.Lavender,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 8.dp, bottom = 2.dp)
                            )
                        }
                        items(items = uiState.candidates, key = { it.uid }) { member ->
                            MemberRow(
                                member = member,
                                isSelected = member.uid in selectedIds,
                                onClick = { viewModel.toggle(member) }
                            )
                        }
                    }
                }
            }
        }
    }
}