package com.example.qevin.data.repository

import com.example.qevin.data.remote.FirestoreBlockDataSource
import com.example.qevin.domain.repository.BlockRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BlockRepositoryImpl @Inject constructor(
    private val dataSource: FirestoreBlockDataSource
) : BlockRepository {

    override fun observeBlocked(uid: String): Flow<Set<String>> =
        dataSource.observeBlocked(uid).distinctUntilChanged()

    override suspend fun block(myUid: String, otherUid: String): Result<Unit> =
        safeResult { dataSource.block(myUid, otherUid) }

    override suspend fun unblock(myUid: String, otherUid: String): Result<Unit> =
        safeResult { dataSource.unblock(myUid, otherUid) }

    private suspend fun <T> safeResult(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Result.failure(exception)
        }
}