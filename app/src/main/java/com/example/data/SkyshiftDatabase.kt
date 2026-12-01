package com.example.data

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
import com.example.model.AircraftType
import com.example.model.DifficultyTier
import com.example.model.PerformanceQuality
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "pilot_profile")
data class LocalPilotProfileEntity(
    @PrimaryKey val profileId: String = "local_pilot",
    val callsign: String = "Commander",
    val personalMaxDifficulty: String = DifficultyTier.NORMAL.name,
    val selectedAircraft: String = AircraftType.STARSHIP_ENTERPRISE.id,
    val totalKills: Int = 0,
    val totalScore: Int = 0,
    val matchesPlayed: Int = 0,
    val performanceQuality: String = PerformanceQuality.HIGH.name,
    val voiceVolume: Float = 0.85f,
    val sfxVolume: Float = 0.75f,
    val musicVolume: Float = 0.40f
)

@Entity(tableName = "match_history")
data class LocalMatchRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val arena: String,
    val mode: String,
    val aircraft: String,
    val team: String,
    val kills: Int,
    val deaths: Int,
    val score: Int,
    val difficulty: String,
    val playedAtMs: Long = System.currentTimeMillis()
)

@Dao
interface PilotDao {
    @Query("SELECT * FROM pilot_profile WHERE profileId = 'local_pilot' LIMIT 1")
    fun observeProfile(): Flow<LocalPilotProfileEntity?>

    @Query("SELECT * FROM pilot_profile WHERE profileId = 'local_pilot' LIMIT 1")
    suspend fun getProfileOnce(): LocalPilotProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: LocalPilotProfileEntity)

    @Query("SELECT * FROM match_history ORDER BY playedAtMs DESC LIMIT 30")
    fun observeMatches(): Flow<List<LocalMatchRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMatch(record: LocalMatchRecordEntity)
}

@Database(
    entities = [LocalPilotProfileEntity::class, LocalMatchRecordEntity::class],
    version = 1,
    exportSchema = false
)
abstract class SkyshiftDatabase : RoomDatabase() {
    abstract fun pilotDao(): PilotDao

    companion object {
        @Volatile
        private var INSTANCE: SkyshiftDatabase? = null

        fun getInstance(context: Context): SkyshiftDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SkyshiftDatabase::class.java,
                    "skyshift_arena_vi.db"
                ).build().also { INSTANCE = it }
            }
    }
}
