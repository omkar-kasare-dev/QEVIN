package com.example.qevin.presentation.search

data class DeviceContactUi(
    val key: String,
    // Name exactly as saved on the phone.
    val name: String,
    val initials: String,
    val phoneLabel: String,
    val isRegistered: Boolean,
    // Set only for registered contacts.
    val conversationId: String?,
    val username: String?,
    val photoUrl: String?,
    // Set only for contacts that can be invited.
    val invitePhone: String?
)