package com.example.qevin.presentation.search

data class SearchUiState(
    val status: SyncStatus = SyncStatus.IDLE,
    val contacts: List<DeviceContactUi> = emptyList(),
    val errorMessage: String? = null
)