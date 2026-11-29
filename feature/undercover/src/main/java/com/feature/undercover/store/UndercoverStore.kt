package com.feature.undercover.store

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
import com.feature.undercover.engine.UndercoverTable
import com.feature.undercover.engine.persistence.UndercoverSnapshot
import com.feature.undercover.game.SELF_PLAYER_ID
import com.feature.undercover.game.SpeechLength
import com.feature.undercover.game.TurnLimit

@Entity(tableName = "undercover_games")
data class UndercoverGameEntity(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val finished: Boolean,
    val round: Int,
    val phase: String,
    val winner: String?,
    val playerCount: Int,
    val withHuman: Boolean,
    val civilianWord: String,
    val undercoverWord: String,
    val snapshot: String,
)

data class UndercoverGameSummary(
    val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val finished: Boolean,
    val round: Int,
    val phase: String,
    val winner: String?,
    val playerCount: Int,
    val withHuman: Boolean,
    val civilianWord: String,
    val undercoverWord: String,
)

@Dao
interface UndercoverGameDao {

    @Query(
        "SELECT id, createdAt, updatedAt, finished, round, phase, winner, playerCount, withHuman, civilianWord, undercoverWord " +
            "FROM undercover_games ORDER BY updatedAt DESC"
    )
    suspend fun summaries(): List<UndercoverGameSummary>

    @Query("SELECT * FROM undercover_games WHERE id = :id")
    suspend fun byId(id: String): UndercoverGameEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: UndercoverGameEntity)

    @Query("DELETE FROM undercover_games WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM undercover_games WHERE finished = 1")
    suspend fun deleteFinished()
}

interface UndercoverGameStore {
    suspend fun save(
        id: String,
        table: UndercoverTable,
        createdAt: Long,
        speechLength: SpeechLength = SpeechLength.STANDARD,
        turnLimit: TurnLimit = TurnLimit.STANDARD,
        customPrompt: String? = null,
    )

    suspend fun load(id: String): UndercoverSnapshot?

    suspend fun summaries(): List<UndercoverGameSummary>

    suspend fun delete(id: String)

    suspend fun deleteFinished()
}

@Database(entities = [UndercoverGameEntity::class], version = 1, exportSchema = false)
abstract class UndercoverDatabase : RoomDatabase() {
    abstract fun gameDao(): UndercoverGameDao

    companion object {
        private const val DB_NAME = "undercover.db"

        @Volatile
        private var instance: UndercoverDatabase? = null

        fun get(context: Context): UndercoverDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    UndercoverDatabase::class.java,
                    DB_NAME,
                ).build().also { instance = it }
            }
    }
}

class UndercoverStore(
    private val dao: UndercoverGameDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : UndercoverGameStore {

    constructor(context: Context) : this(UndercoverDatabase.get(context).gameDao())

    override suspend fun save(
        id: String,
        table: UndercoverTable,
        createdAt: Long,
        speechLength: SpeechLength,
        turnLimit: TurnLimit,
        customPrompt: String?,
    ) {
        dao.upsert(
            UndercoverGameEntity(
                id = id,
                createdAt = createdAt,
                updatedAt = clock(),
                finished = table.game.isFinished,
                round = table.game.round,
                phase = table.game.phase.name,
                winner = table.game.winner?.name,
                playerCount = table.game.players.size,
                withHuman = table.game.players.any { it.id == SELF_PLAYER_ID },
                civilianWord = table.game.civilianWord,
                undercoverWord = table.game.undercoverWord,
                snapshot = UndercoverSnapshot.encode(table, speechLength, turnLimit, customPrompt),
            )
        )
    }

    override suspend fun load(id: String): UndercoverSnapshot? =
        dao.byId(id)?.let { UndercoverSnapshot.decode(it.snapshot) }

    override suspend fun summaries(): List<UndercoverGameSummary> = dao.summaries()

    override suspend fun delete(id: String) = dao.delete(id)

    override suspend fun deleteFinished() = dao.deleteFinished()
}
