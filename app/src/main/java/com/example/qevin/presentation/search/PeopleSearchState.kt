package com.example.qevin.presentation.search


enum class PeopleStatus { IDLE, SEARCHING, DONE, FAILED }

data class PersonResultUi(
    val uid: String,
    val name: String,
    val initials: String,
    val username: String?,
    val photoUrl: String?,
    val conversationId: String
)

data class PeopleSearchUiState(
    val status: PeopleStatus = PeopleStatus.IDLE,
    val results: List<PersonResultUi> = emptyList()
)