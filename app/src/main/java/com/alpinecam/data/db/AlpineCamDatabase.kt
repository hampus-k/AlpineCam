package com.alpinecam.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        RacerEntity::class,
        GroupEntity::class,
        RacerGroupCrossRef::class,
        SessionEntity::class,
        ParticipantEntity::class,
        ClipEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AlpineCamDatabase : RoomDatabase() {
    abstract fun racerDao(): RacerDao
    abstract fun sessionDao(): SessionDao
    abstract fun clipDao(): ClipDao

    companion object {
        fun build(context: Context): AlpineCamDatabase =
            Room.databaseBuilder(context, AlpineCamDatabase::class.java, "alpinecam.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()

        /** Version 2: koppling till SSLK Pass och YouTube-länk på klipp. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `racers` ADD COLUMN `sslkId` TEXT")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_racers_sslkId` ON `racers` (`sslkId`)")
                db.execSQL("ALTER TABLE `sessions` ADD COLUMN `sslkSessionId` TEXT")
                db.execSQL("ALTER TABLE `sessions` ADD COLUMN `sslkSessionTitle` TEXT")
                db.execSQL("ALTER TABLE `clips` ADD COLUMN `youtubeId` TEXT")
                db.execSQL("ALTER TABLE `clips` ADD COLUMN `sslkVideoId` TEXT")
                db.execSQL("ALTER TABLE `clips` ADD COLUMN `sslkNeedsUpdate` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Version 3: återupptagbar uppladdning till YouTube. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `clips` ADD COLUMN `youtubeUploadUri` TEXT")
            }
        }

        /** Version 4: kommande pass hämtas från SSLK Pass. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sessions` ADD COLUMN `startTime` TEXT")
                db.execSQL("ALTER TABLE `sessions` ADD COLUMN `sslkImported` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sessions` ADD COLUMN `participantsEdited` INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
