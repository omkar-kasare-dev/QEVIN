package com.example.qevin.data.repository

import com.example.qevin.data.remote.FirestoreGroupDataSource
import com.example.qevin.domain.repository.GroupRepository
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GroupRepositoryImpl @Inject constructor(
    private val dataSource: FirestoreGroupDataSource
) : GroupRepository {

    override suspend fun createGroup(
        name: String,
        creatorUid: String,
        memberUids: Collection<String>
    ): Result<String> =
        safeResult { dataSource.createGroup(name, creatorUid, memberUids) }

    override suspend fun renameGroup(
        conversationId: String,
        newName: String
    ): Result<Unit> =
        safeResult { dataSource.renameGroup(conversationId, newName) }

    override suspend fun leaveGroup(
        conversationId: String,
        uid: String
    ): Result<Unit> =
        safeResult { dataSource.leaveGroup(conversationId, uid) }

    override suspend fun makeAdmin(
        conversationId: String,
        memberUid: String,
        actorUid: String
    ): Result<Unit> =
        safeResult { dataSource.makeAdmin(conversationId, memberUid, actorUid) }

    override suspend fun removeMember(
        conversationId: String,
        memberUid: String,
        actorUid: String
    ): Result<Unit> =
        safeResult { dataSource.removeMember(conversationId, memberUid, actorUid) }

    override suspend fun addMembers(
        conversationId: String,
        memberUids: Collection<String>,
        actorUid: String
    ): Result<Unit> =
        safeResult { dataSource.addMembers(conversationId, memberUids, actorUid) }

    private suspend fun <T> safeResult(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Result.failure(exception)
        }
}