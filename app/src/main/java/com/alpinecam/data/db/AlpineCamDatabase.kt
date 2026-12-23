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
        AnalysisEntity::class,
        SslkDeletionEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AlpineCamDatabase : RoomDatabase() {
    abstract fun racerDao(): RacerDao
    abstract fun sessionDao(): SessionDao
    abstract fun clipDao(): ClipDao
    abstract fun analysisDao(): AnalysisDao

    companion object {
        fun build(context: Context): AlpineCamDatabase =
            Room.databaseBuilder(context, AlpineCamDatabase::class.java, "alpinecam.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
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

        /** Version 5: åkaranalyser med text och stillbild. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `analyses` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`clipId` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `text` TEXT NOT NULL, " +
                        "`imageFile` TEXT, `positionMs` INTEGER, " +
                        "FOREIGN KEY(`clipId`) REFERENCES `clips`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_analyses_clipId` ON `analyses` (`clipId`)")
            }
        }

        /** Version 6: stillbilden utan ritningar och ritningarna var för sig, och beskärning. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `analyses` ADD COLUMN `baseImageFile` TEXT")
                db.execSQL("ALTER TABLE `analyses` ADD COLUMN `drawings` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `analyses` ADD COLUMN `crop` TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Version 7: analyser publiceras i SSLK Pass. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `analyses` ADD COLUMN `sslkId` TEXT")
                db.execSQL("ALTER TABLE `analyses` ADD COLUMN `sslkSent` TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sslk_deletions` (`sslkId` TEXT NOT NULL, " +
                        "`sessionId` INTEGER NOT NULL, PRIMARY KEY(`sslkId`))"
                )
            }
        }
    }
}
