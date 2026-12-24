package com.personal.aiassistant.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        ReminderEntity::class,
        PendingActionEntity::class,
        WorkerRunEntity::class,
        MemoryEntity::class,
        WatchEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun reminderDao(): ReminderDao
    abstract fun pendingActionDao(): PendingActionDao
    abstract fun workerRunDao(): WorkerRunDao
    abstract fun memoryDao(): MemoryDao
    abstract fun watchDao(): WatchDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        /** Adds memory + proactive watch tables without touching existing chats/reminders. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `memories` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`content` TEXT NOT NULL, " +
                        "`sourceConversationId` INTEGER, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memories_updatedAt` ON `memories` (`updatedAt`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `watches` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`topic` TEXT NOT NULL, " +
                        "`details` TEXT NOT NULL, " +
                        "`eventAt` INTEGER, " +
                        "`location` TEXT NOT NULL, " +
                        "`url` TEXT NOT NULL, " +
                        "`instruction` TEXT NOT NULL, " +
                        "`checkIntervalMinutes` INTEGER NOT NULL, " +
                        "`nextCheckAt` INTEGER, " +
                        "`lastCheckedAt` INTEGER, " +
                        "`lastUpdate` TEXT NOT NULL, " +
                        "`eventNotified` INTEGER NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`conversationId` INTEGER, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_watches_status` ON `watches` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_watches_eventAt` ON `watches` (`eventAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_watches_nextCheckAt` ON `watches` (`nextCheckAt`)")
            }
        }

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "assistant.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
    }
}
