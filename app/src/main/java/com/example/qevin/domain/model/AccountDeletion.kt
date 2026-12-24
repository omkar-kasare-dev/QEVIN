package com.example.qevin.domain.model

enum class DeletionStep {
    STOPPING_SENDS, LEAVING_GROUPS, REMOVING_ONLINE_DATA, REMOVING_ACCOUNT, CLEANING_PHONE
}

enum class DeletionFailure { OFFLINE, PERMISSION, REQUIRES_RECENT_LOGIN, NOT_SIGNED_IN, BUSY, UNKNOWN }

sealed interface PasswordCheck {
    data object Ok : PasswordCheck
    data object WrongPassword : PasswordCheck
    data object NoPassword : PasswordCheck
    data object Offline : PasswordCheck
    data object TooManyAttempts : PasswordCheck
    data object Failed : PasswordCheck
}

sealed interface DeletionResult {
    data object Done : DeletionResult
    class Failed(val step: DeletionStep, val reason: DeletionFailure) : DeletionResult
}