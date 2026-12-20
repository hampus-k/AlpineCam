package com.alpinecam.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        RacerEntity::class,
        GroupEntity::class,
        RacerGroupCrossRef::class,
        SessionEntity::class,
        ParticipantEntity::class,
        ClipEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AlpineCamDatabase : RoomDatabase() {
    abstract fun racerDao(): RacerDao
    abstract fun sessionDao(): SessionDao
    abstract fun clipDao(): ClipDao

    companion object {
        fun build(context: Context): AlpineCamDatabase =
            Room.databaseBuilder(context, AlpineCamDatabase::class.java, "alpinecam.db").build()
    }
}
