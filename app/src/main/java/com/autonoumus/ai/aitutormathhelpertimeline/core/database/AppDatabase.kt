package com.autonoumus.ai.aitutormathhelpertimeline.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.dao.ConversationDao
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.dao.MessageDao
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.entity.ConversationEntity
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.entity.MessageEntity

@Database(
    entities = [ConversationEntity::class, MessageEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao

    companion object {
        /** Must match the file name in res/xml backup rules. */
        const val NAME = "chat_history.db"
    }
}
