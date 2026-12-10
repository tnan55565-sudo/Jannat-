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

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // "user" or "jannat"
    val text: String,
    val actionLabel: String? = null,
    val actionSuccess: Boolean = true,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "voice_shortcuts")
data class VoiceShortcutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val triggerPhrase: String,
    val commandPrompt: String,
    val description: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC, id ASC")
    fun observeAllMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun getRecentMessages(limit: Int = 10): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface VoiceShortcutDao {
    @Query("SELECT * FROM voice_shortcuts ORDER BY createdAt DESC, id DESC")
    fun observeAllShortcuts(): Flow<List<VoiceShortcutEntity>>

    @Query("SELECT * FROM voice_shortcuts")
    suspend fun getAllShortcuts(): List<VoiceShortcutEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShortcut(shortcut: VoiceShortcutEntity): Long

    @Query("DELETE FROM voice_shortcuts WHERE id = :id")
    suspend fun deleteShortcut(id: Long)
}

@Database(
    entities = [ChatMessageEntity::class, VoiceShortcutEntity::class],
    version = 1,
    exportSchema = false
)
abstract class JannatDatabase : RoomDatabase() {
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun voiceShortcutDao(): VoiceShortcutDao

    companion object {
        @Volatile
        private var INSTANCE: JannatDatabase? = null

        fun getInstance(context: Context): JannatDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    JannatDatabase::class.java,
                    "jannat_assistant.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
