package com.feature.clocktower.store

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.feature.clocktower.engine.ClocktowerSnapshot
import com.feature.clocktower.engine.ClocktowerTable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "clocktower_games")
data class ClocktowerGameEntity(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val finished: Boolean,
    val day: Int,
    val phase: String,
    val winner: String?,
    val playerCount: Int,
    val withHuman: Boolean,
    val snapshot: String,
)

data class ClocktowerGameSummary(
    val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val finished: Boolean,
    val day: Int,
    val phase: String,
    val winner: String?,
    val playerCount: Int,
    val withHuman: Boolean,
)

@Dao
interface ClocktowerGameDao {
    @Query(
        "SELECT id, createdAt, updatedAt, finished, day, phase, winner, playerCount, withHuman " +
            "FROM clocktower_games ORDER BY updatedAt DESC",
    )
    suspend fun summaries(): List<ClocktowerGameSummary>

    @Query("SELECT * FROM clocktower_games WHERE id = :id")
    suspend fun byId(id: String): ClocktowerGameEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ClocktowerGameEntity)

    @Query("DELETE FROM clocktower_games WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM clocktower_games WHERE finished = 1")
    suspend fun deleteFinished()
}

interface ClocktowerGameStore {
    suspend fun save(
        id: String,
        table: ClocktowerTable,
        createdAt: Long,
        customPrompt: String? = null,
        limitName: String = "STANDARD",
        thinkingOff: Set<Int> = emptySet(),
    )

    suspend fun load(id: String): ClocktowerSnapshot?
    suspend fun summaries(): List<ClocktowerGameSummary>
    suspend fun delete(id: String)
    suspend fun deleteFinished()
}

@Database(entities = [ClocktowerGameEntity::class], version = 1, exportSchema = false)
abstract class ClocktowerDatabase : RoomDatabase() {
    abstract fun dao(): ClocktowerGameDao

    companion object {
        @Volatile
        private var instance: ClocktowerDatabase? = null

        fun get(context: Context): ClocktowerDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ClocktowerDatabase::class.java,
                    "clocktower.db",
                ).build().also { instance = it }
            }
    }
}

class ClocktowerStore(context: Context) : ClocktowerGameStore {
    private val dao = ClocktowerDatabase.get(context).dao()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun save(
        id: String,
        table: ClocktowerTable,
        createdAt: Long,
        customPrompt: String?,
        limitName: String,
        thinkingOff: Set<Int>,
    ) {
        val hasHuman = table.game.players.any { it.isHuman }
        val encoded = withContext(Dispatchers.Default) {
            val snap = ClocktowerSnapshot(
                table = table,
                customPrompt = customPrompt,
                limitName = limitName,
                thinkingOff = thinkingOff,
                hasHuman = hasHuman,
            )
            json.encodeToString(snap)
        }
        dao.upsert(
            ClocktowerGameEntity(
                id = id,
                createdAt = createdAt,
                updatedAt = System.currentTimeMillis(),
                finished = table.game.isFinished,
                day = table.game.day,
                phase = table.game.phase.name,
                winner = table.game.winner?.name,
                playerCount = table.game.players.size,
                withHuman = hasHuman,
                snapshot = encoded,
            ),
        )
    }

    override suspend fun load(id: String): ClocktowerSnapshot? {
        val entity = dao.byId(id) ?: return null
        return withContext(Dispatchers.Default) {
            runCatching { json.decodeFromString<ClocktowerSnapshot>(entity.snapshot) }.getOrNull()
        }
    }

    override suspend fun summaries(): List<ClocktowerGameSummary> = dao.summaries()
    override suspend fun delete(id: String) = dao.delete(id)
    override suspend fun deleteFinished() = dao.deleteFinished()
}
