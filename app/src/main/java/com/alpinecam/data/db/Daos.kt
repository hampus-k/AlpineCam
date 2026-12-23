package com.alpinecam.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.alpinecam.domain.ClipStatus
import kotlinx.coroutines.flow.Flow

@Dao
abstract class RacerDao {
    @Query("SELECT * FROM racers ORDER BY lastName COLLATE NOCASE, firstName COLLATE NOCASE")
    abstract fun observeAll(): Flow<List<RacerEntity>>

    @Query("SELECT * FROM racers ORDER BY lastName COLLATE NOCASE, firstName COLLATE NOCASE")
    abstract suspend fun getAll(): List<RacerEntity>

    @Query("SELECT * FROM racers WHERE archived = 0 ORDER BY lastName COLLATE NOCASE, firstName COLLATE NOCASE")
    abstract suspend fun getActive(): List<RacerEntity>

    @Query("SELECT * FROM racers WHERE id = :id")
    abstract suspend fun get(id: Long): RacerEntity?

    @Query("SELECT * FROM racers WHERE sslkId IS NOT NULL")
    abstract suspend fun getSslkRacers(): List<RacerEntity>

    @Insert
    abstract suspend fun insert(racer: RacerEntity): Long

    @Update
    abstract suspend fun update(racer: RacerEntity)

    @Query("SELECT * FROM ski_groups ORDER BY name COLLATE NOCASE")
    abstract fun observeGroups(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM ski_groups ORDER BY name COLLATE NOCASE")
    abstract suspend fun getGroups(): List<GroupEntity>

    @Insert
    abstract suspend fun insertGroup(group: GroupEntity): Long

    @Update
    abstract suspend fun updateGroup(group: GroupEntity)

    @Delete
    abstract suspend fun deleteGroup(group: GroupEntity)

    @Query("SELECT COUNT(*) FROM racer_groups WHERE groupId = :groupId")
    abstract suspend fun memberCount(groupId: Long): Int

    @Query("SELECT * FROM racer_groups")
    abstract fun observeMemberships(): Flow<List<RacerGroupCrossRef>>

    @Query("SELECT * FROM racer_groups")
    abstract suspend fun getMemberships(): List<RacerGroupCrossRef>

    @Query("SELECT racerId FROM racer_groups WHERE groupId = :groupId")
    abstract suspend fun racerIdsInGroup(groupId: Long): List<Long>

    @Query("DELETE FROM racer_groups WHERE racerId = :racerId")
    abstract suspend fun clearMemberships(racerId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertMemberships(refs: List<RacerGroupCrossRef>)

    @Transaction
    open suspend fun setGroups(racerId: Long, groupIds: Collection<Long>) {
        clearMemberships(racerId)
        insertMemberships(groupIds.map { RacerGroupCrossRef(racerId, it) })
    }
}

@Dao
abstract class SessionDao {
    @Query(
        """
        SELECT s.*,
          (SELECT COUNT(*) FROM clips c WHERE c.sessionId = s.id AND c.status != 'RECORDING') AS clipCount,
          (SELECT COUNT(*) FROM participants p WHERE p.sessionId = s.id) AS participantCount
        FROM sessions s
        ORDER BY s.date DESC, s.id DESC
        """
    )
    abstract fun observeWithCounts(): Flow<List<SessionWithCounts>>

    @Query("SELECT * FROM sessions WHERE id = :id")
    abstract fun observe(id: Long): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE id = :id")
    abstract suspend fun get(id: Long): SessionEntity?

    @Query("SELECT id FROM sessions")
    abstract suspend fun getIds(): List<Long>

    @Query("SELECT * FROM sessions WHERE sslkSessionId IS NOT NULL")
    abstract suspend fun getSslkLinked(): List<SessionEntity>

    @Insert
    abstract suspend fun insert(session: SessionEntity): Long

    @Update
    abstract suspend fun update(session: SessionEntity)

    @Query("DELETE FROM sessions WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query(
        """
        SELECT r.*, p.startOrder AS startOrder FROM participants p
        JOIN racers r ON r.id = p.racerId
        WHERE p.sessionId = :sessionId
        ORDER BY p.startOrder, r.lastName COLLATE NOCASE, r.firstName COLLATE NOCASE
        """
    )
    abstract fun observeParticipants(sessionId: Long): Flow<List<ParticipantRacer>>

    @Query("SELECT * FROM participants WHERE sessionId = :sessionId ORDER BY startOrder")
    abstract suspend fun getParticipants(sessionId: Long): List<ParticipantEntity>

    @Query("DELETE FROM participants WHERE sessionId = :sessionId")
    abstract suspend fun clearParticipants(sessionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertParticipants(participants: List<ParticipantEntity>)

    @Transaction
    open suspend fun replaceParticipants(sessionId: Long, participants: List<ParticipantEntity>) {
        clearParticipants(sessionId)
        insertParticipants(participants)
    }
}

@Dao
abstract class ClipDao {
    @Query("SELECT * FROM clips WHERE sessionId = :sessionId AND status != 'RECORDING' ORDER BY startedAt")
    abstract fun observeForSession(sessionId: Long): Flow<List<ClipEntity>>

    @Query("SELECT * FROM clips WHERE sessionId = :sessionId ORDER BY startedAt")
    abstract suspend fun getForSession(sessionId: Long): List<ClipEntity>

    @Query("SELECT * FROM clips WHERE id = :id")
    abstract suspend fun get(id: Long): ClipEntity?

    @Query("SELECT * FROM clips WHERE id = :id")
    abstract fun observe(id: Long): Flow<ClipEntity?>

    @Query("SELECT * FROM clips WHERE status = :status")
    abstract suspend fun getByStatus(status: ClipStatus): List<ClipEntity>

    @Query("SELECT COUNT(*) FROM clips WHERE sessionId = :sessionId")
    abstract suspend fun countForSession(sessionId: Long): Int

    @Insert
    abstract suspend fun insert(clip: ClipEntity): Long

    @Update
    abstract suspend fun update(clip: ClipEntity)

    @Query("DELETE FROM clips WHERE id = :id")
    abstract suspend fun delete(id: Long)
}

@Dao
abstract class AnalysisDao {
    @Query("SELECT * FROM analyses WHERE clipId = :clipId ORDER BY createdAt, id")
    abstract fun observeForClip(clipId: Long): Flow<List<AnalysisEntity>>

    @Query("SELECT DISTINCT a.clipId FROM analyses a JOIN clips c ON c.id = a.clipId WHERE c.sessionId = :sessionId")
    abstract fun observeAnalyzedClipIds(sessionId: Long): Flow<List<Long>>

    @Query("SELECT * FROM analyses WHERE clipId = :clipId")
    abstract suspend fun getForClip(clipId: Long): List<AnalysisEntity>

    @Query("SELECT a.* FROM analyses a JOIN clips c ON c.id = a.clipId WHERE c.sessionId = :sessionId")
    abstract suspend fun getForSession(sessionId: Long): List<AnalysisEntity>

    @Query("SELECT a.* FROM analyses a JOIN clips c ON c.id = a.clipId WHERE c.sessionId = :sessionId")
    abstract fun observeForSession(sessionId: Long): Flow<List<AnalysisEntity>>

    @Query("SELECT * FROM analyses WHERE id = :id")
    abstract suspend fun get(id: Long): AnalysisEntity?

    @Insert
    abstract suspend fun insert(analysis: AnalysisEntity): Long

    @Update
    abstract suspend fun update(analysis: AnalysisEntity)

    @Query("DELETE FROM analyses WHERE id = :id")
    abstract suspend fun delete(id: Long)

    /** Returnerar 0 om analysen har raderats under tiden. */
    @Query("UPDATE analyses SET sslkId = :sslkId, sslkSent = :sent WHERE id = :id")
    abstract suspend fun setPublished(id: Long, sslkId: String?, sent: String?): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertDeletion(deletion: SslkDeletionEntity)

    @Query("SELECT * FROM sslk_deletions")
    abstract suspend fun getDeletions(): List<SslkDeletionEntity>

    @Query("SELECT COUNT(*) FROM sslk_deletions WHERE sessionId = :sessionId")
    abstract fun observeDeletionCount(sessionId: Long): Flow<Int>

    @Query("DELETE FROM sslk_deletions WHERE sslkId = :sslkId")
    abstract suspend fun clearDeletion(sslkId: String)
}
