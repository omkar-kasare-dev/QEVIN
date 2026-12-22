package com.example.qevin.domain.model

sealed interface SafetyNumberResult {
    /** [digits] is 60 digits, no spaces. */
    class Ready(val digits: String, val isVerified: Boolean) : SafetyNumberResult
    data object NotAvailable : SafetyNumberResult
    data object EncryptionNotReady : SafetyNumberResult
    data object ContactHasNoKey : SafetyNumberResult
    data object ContactKeyInvalid : SafetyNumberResult
    data object NetworkError : SafetyNumberResult
    data object Failed : SafetyNumberResult
}