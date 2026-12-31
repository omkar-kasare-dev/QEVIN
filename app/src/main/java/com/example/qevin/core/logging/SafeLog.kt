package com.example.qevin.core.logging

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestoreException

/** Logs a fixed description, the exception class and any Firestore code. */
fun logSafely(tag: String, what: String, error: Throwable) {
    val code = (error as? FirebaseFirestoreException)?.code
    val suffix = code?.let { " ($it)" }.orEmpty()
    Log.w(tag, "$what: ${error.javaClass.simpleName}$suffix")
}