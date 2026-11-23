package com.autonoumus.ai.aitutormathhelpertimeline.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.dao.ConversationDao
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.dao.MessageDao
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.entity.ConversationEntity
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.entity.MessageEntity

@Database(
    entities = [ConversationEntity::class, MessageEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao

    companion object {
        /** Must match the file name in res/xml backup rules. */
        const val NAME = "chat_history.db"

        /** v2: each message keeps its photo and document name, so History shows the whole chat. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN imagePath TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN fileName TEXT")
            }
        }
    }
}
