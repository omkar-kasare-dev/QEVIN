package com.example.qevin.domain.repository

import kotlinx.coroutines.flow.StateFlow
/*
/** A setting for the whole phone. */
interface AppLockRepository {
    val enabled: StateFlow<Boolean>
    val locked: StateFlow<Boolean>
    fun setEnabled(enabled: Boolean)
    fun unlock()
    fun onBackground()
    fun onForeground()
}

 */

/** A setting for the whole phone. */
interface AppLockRepository {
    val enabled: StateFlow<Boolean>
    val locked: StateFlow<Boolean>
    fun setEnabled(enabled: Boolean)
    fun unlock()
    fun onBackground()
}