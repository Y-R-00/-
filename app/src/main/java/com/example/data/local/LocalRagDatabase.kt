package com.example.data.local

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
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "rag_chunks")
data class RagChunkEntity(
    @PrimaryKey(autoGenerate = true) val chunkId: Long = 0,
    val kbId: String,
    val documentName: String,
    val chunkIndex: Int,
    val content: String,
    val tokenCount: Int,
    val vectorJson: String,
    val createdAtMs: Long
)

@Entity(tableName = "rag_documents")
data class RagDocumentEntity(
    @PrimaryKey(autoGenerate = true) val docId: Long = 0,
    val kbId: String,
    val fileName: String,
    val mimeType: String,
    val charCount: Int,
    val chunkCount: Int,
    val rawContentPreview: String,
    val createdAtMs: Long
)

@Entity(tableName = "app_logs")
data class AppLogEntity(
    @PrimaryKey(autoGenerate = true) val logId: Long = 0,
    val level: String,
    val tag: String,
    val message: String,
    val timestampMs: Long
)

@Dao
interface RagDao {
    @Query("SELECT * FROM rag_documents WHERE kbId = :kbId ORDER BY createdAtMs DESC")
    fun observeDocuments(kbId: String): Flow<List<RagDocumentEntity>>

    @Query("SELECT * FROM rag_documents")
    suspend fun getAllDocuments(): List<RagDocumentEntity>

    @Query("SELECT * FROM rag_chunks WHERE kbId = :kbId ORDER BY chunkIndex ASC")
    suspend fun getChunksForKb(kbId: String): List<RagChunkEntity>

    @Query("SELECT * FROM rag_chunks")
    suspend fun getAllChunks(): List<RagChunkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(doc: RagDocumentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<RagChunkEntity>)

    @Query("DELETE FROM rag_chunks WHERE kbId = :kbId")
    suspend fun deleteChunksForKb(kbId: String)

    @Query("DELETE FROM rag_documents WHERE kbId = :kbId")
    suspend fun deleteDocumentsForKb(kbId: String)

    @Query("DELETE FROM rag_chunks WHERE kbId = :kbId AND documentName = :docName")
    suspend fun deleteChunksForDoc(kbId: String, docName: String)

    @Query("DELETE FROM rag_documents WHERE kbId = :kbId AND fileName = :docName")
    suspend fun deleteDocumentByName(kbId: String, docName: String)

    @Insert
    suspend fun insertLog(log: AppLogEntity)

    @Query("SELECT * FROM app_logs ORDER BY timestampMs DESC LIMIT 120")
    fun observeLogs(): Flow<List<AppLogEntity>>

    @Query("DELETE FROM app_logs")
    suspend fun clearLogs()
}

@Database(
    entities = [RagChunkEntity::class, RagDocumentEntity::class, AppLogEntity::class],
    version = 1,
    exportSchema = false
)
abstract class LocalRagDatabase : RoomDatabase() {
    abstract fun ragDao(): RagDao

    companion object {
        @Volatile
        private var INSTANCE: LocalRagDatabase? = null

        fun getInstance(context: Context): LocalRagDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LocalRagDatabase::class.java,
                    "glock_yousivar_rag.db"
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
