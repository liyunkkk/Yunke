package io.github.mangi.eta.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.serialization.Serializable

/**
 * Mind 后台脉搏（阶段 2a，会话-only）采集水位线。
 *
 * 每行对应一个助手在一个会话上已成功处理到的消息位置。只在整轮脉搏
 * 写卷成功（或确认无新信号）后才推进；模型调用失败、写卷冲突或预算
 * 不足时不推进，下一轮会重新采集同一批信号，不丢不重。
 *
 * [lastMessageId] 与 [lastSortIndex] 双记：消息被编辑/删除导致 sort_index
 * 漂移时，采集侧以消息 id 重新定位，定位不到才回退 sort_index。
 */
@Serializable
@Entity(
    tableName = "mind_pulse_watermarks",
    primaryKeys = ["assistant_id", "conversation_id"],
    indices = [Index(value = ["assistant_id"])],
)
internal data class MindPulseWatermarkEntity(
    @ColumnInfo(name = "assistant_id") val assistantId: String,
    @ColumnInfo(name = "conversation_id") val conversationId: String,
    @ColumnInfo(name = "last_message_id") val lastMessageId: String,
    @ColumnInfo(name = "last_sort_index") val lastSortIndex: Int,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/**
 * Mind 遗忘墓碑（阶段 2a 补表）。
 *
 * 阶段 1 的墓碑只落在卷目录 `mind/tombstones.json`；脉搏接入后同步一份
 * 到 Room，采集与写卷前按指纹拦截，避免把用户 forget 过的内容从会话
 * 信号里重新学回。指纹为无明文 SHA-256（见 MindVaultRepository），
 * [scope] 与文件版一致：topic / item_text / brief。
 */
@Serializable
@Entity(
    tableName = "mind_tombstones",
    primaryKeys = ["assistant_id", "fingerprint"],
    indices = [Index(value = ["assistant_id", "expires_at"])],
)
internal data class MindTombstoneEntity(
    @ColumnInfo(name = "assistant_id") val assistantId: String,
    val fingerprint: String,
    val scope: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "expires_at") val expiresAt: Long,
)

@Dao
internal interface MindPulseDao {
    @Query(
        "SELECT * FROM mind_pulse_watermarks WHERE assistant_id = :assistantId",
    )
    suspend fun watermarks(assistantId: String): List<MindPulseWatermarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatermarks(rows: List<MindPulseWatermarkEntity>)

    @Query("DELETE FROM mind_pulse_watermarks WHERE assistant_id = :assistantId")
    suspend fun deleteWatermarks(assistantId: String)

    @Query(
        "SELECT * FROM mind_tombstones WHERE assistant_id = :assistantId AND expires_at > :nowMs",
    )
    suspend fun activeTombstones(assistantId: String, nowMs: Long): List<MindTombstoneEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTombstones(rows: List<MindTombstoneEntity>)

    @Query("DELETE FROM mind_tombstones WHERE expires_at <= :nowMs")
    suspend fun pruneExpiredTombstones(nowMs: Long)

    @Query("DELETE FROM mind_tombstones WHERE assistant_id = :assistantId")
    suspend fun deleteTombstones(assistantId: String)

    // ── 备份 ──────────────────────────────────────────────────────────────

    @Query("SELECT * FROM mind_pulse_watermarks")
    suspend fun allWatermarks(): List<MindPulseWatermarkEntity>

    @Query("SELECT * FROM mind_tombstones")
    suspend fun allTombstones(): List<MindTombstoneEntity>

    @Query("DELETE FROM mind_pulse_watermarks")
    suspend fun deleteAllWatermarks()

    @Query("DELETE FROM mind_tombstones")
    suspend fun deleteAllTombstones()
}
