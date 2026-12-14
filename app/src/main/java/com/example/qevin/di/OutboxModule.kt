package com.example.qevin.di

import android.content.Context
import androidx.room.Room
import com.example.qevin.data.outbox.HiddenMessageDao
import com.example.qevin.data.outbox.OutboxDao
import com.example.qevin.data.outbox.OutboxDatabase
import com.example.qevin.data.outbox.OutboxMigrations
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object OutboxModule {

    @Provides
    @Singleton
    fun provideOutboxDatabase(
        @ApplicationContext context: Context
    ): OutboxDatabase =
        Room.databaseBuilder(context, OutboxDatabase::class.java, "qevin_outbox.db")
            .addMigrations(*OutboxMigrations.ALL)
            .build()

    @Provides
    fun provideOutboxDao(database: OutboxDatabase): OutboxDao =
        database.outboxDao()

    @Provides
    fun provideHiddenMessageDao(database: OutboxDatabase): HiddenMessageDao =
        database.hiddenMessageDao()
}