package com.example.qevin.presentation.search

data class ChatResultUi(
    val conversationId: String,
    val name: String,
    val initials: String,
    val subtitle: String?,
    val photoUrl: String?,
    val isGroup: Boolean,
    val lastActivityAt: Long,
    // What the search matches on, lowercase. Not shown.
    val searchText: String
)