package com.example.qevin.domain.repository

import com.example.qevin.domain.model.ThemeMode
import kotlinx.coroutines.flow.StateFlow

/** A setting for the whole phone, not for one account. */
interface ThemeRepository {
    val mode: StateFlow<ThemeMode>
    fun setMode(mode: ThemeMode)
}