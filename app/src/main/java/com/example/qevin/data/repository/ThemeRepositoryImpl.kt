package com.example.qevin.data.repository

import android.content.Context
import com.example.qevin.domain.model.ThemeMode
import com.example.qevin.domain.repository.ThemeRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ThemeRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context
) : ThemeRepository {

    private val prefs = context.getSharedPreferences("qevin_theme", Context.MODE_PRIVATE)

    private val _mode = MutableStateFlow(
        ThemeMode.entries.firstOrNull { it.name == prefs.getString(KEY_MODE, null) }
            ?: ThemeMode.DARK
    )
    override val mode: StateFlow<ThemeMode> = _mode.asStateFlow()

    override fun setMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
        _mode.value = mode
    }

    private companion object {
        const val KEY_MODE = "mode"
    }
}