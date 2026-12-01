package com.drscan.offline

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "scans")
data class ScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val patientId: String,
    val patientName: String,
    val age: Int?,
    val timestamp: Long,
    val grade: Int,
    val confidence: Float,
    val probabilities: String,
    val referable: Boolean,
    val recommendation: String,
    val explanation: String,
    val quality: String,
    val qualityReason: String,
    val originalPath: String,
    val heatmapPath: String,
)

@Dao
interface ScanDao {
    @Insert suspend fun insert(scan: ScanEntity): Long
    @Query("SELECT * FROM scans ORDER BY timestamp DESC") fun observeAll(): Flow<List<ScanEntity>>
    @Query("SELECT * FROM scans WHERE id = :id") suspend fun byId(id: Long): ScanEntity?
    @Query("DELETE FROM scans WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM scans") suspend fun deleteAll()
}

@Database(entities = [ScanEntity::class], version = 1, exportSchema = false)
abstract class ScanDatabase : RoomDatabase() {
    abstract fun scans(): ScanDao
    companion object {
        @Volatile private var instance: ScanDatabase? = null
        fun get(context: Context): ScanDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context, ScanDatabase::class.java, "drscan_history.db").build().also { instance = it }
        }
    }
}
