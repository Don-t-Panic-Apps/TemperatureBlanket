package io.github.giuliorossetti.temperatureblanket.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.Instant
import java.time.LocalDate

class Converters {
    @TypeConverter fun dateToLong(value: LocalDate?): Long? = value?.toEpochDay()
    @TypeConverter fun longToDate(value: Long?): LocalDate? = value?.let(LocalDate::ofEpochDay)
    @TypeConverter fun instantToLong(value: Instant?): Long? = value?.toEpochMilli()
    @TypeConverter fun longToInstant(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)
    @TypeConverter fun doublesToText(value: List<Double>): String = value.joinToString(";")
    @TypeConverter fun textToDoubles(value: String): List<Double> =
        if (value.isEmpty()) emptyList() else value.split(';').map(String::toDouble)
    @TypeConverter fun colorsToText(value: List<Int>): String = value.joinToString(";")
    @TypeConverter fun textToColors(value: String): List<Int> =
        if (value.isEmpty()) emptyList() else value.split(';').map(String::toInt)
}

@Database(
    entities = [
        LocationEntity::class,
        CalendarEntity::class,
        ScaleEntity::class,
        ScaleThresholdEntity::class,
        HistoryDayEntity::class,
        HourlyEntity::class,
        DayAcquisitionEntity::class,
        DayStatisticsEntity::class,
        DayMarkEntity::class,
        BlanketEntity::class,
        YarnShadeEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun calendars(): CalendarDao
    abstract fun weather(): WeatherDao

    companion object {
        const val NAME = "blanket.db"

        /** Aggiunge le misure della coperta; i calendari esistenti restano intatti. */
        private val addBlanket = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(
                "CREATE TABLE IF NOT EXISTS `blanket` (`calendarId` INTEGER NOT NULL, `widthCm` INTEGER NOT NULL, " +
                    "`rowsPerDay` INTEGER NOT NULL, `weight` TEXT NOT NULL, `technique` TEXT NOT NULL, " +
                    "`ballMetres` INTEGER NOT NULL, `sampleRowMetres` REAL, PRIMARY KEY(`calendarId`), " +
                    "FOREIGN KEY(`calendarId`) REFERENCES `calendar`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
        }

        /** Aggiunge le tinte dei filati in commercio. */
        private val addShades = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(
                "CREATE TABLE IF NOT EXISTS `yarn_shade` (`calendarId` INTEGER NOT NULL, `color` INTEGER NOT NULL, " +
                    "`brand` TEXT NOT NULL, `line` TEXT NOT NULL, `shade` TEXT NOT NULL, `shadeColor` INTEGER NOT NULL, " +
                    "`url` TEXT NOT NULL, PRIMARY KEY(`calendarId`, `color`), " +
                    "FOREIGN KEY(`calendarId`) REFERENCES `calendar`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
        }

        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME).addMigrations(addBlanket, addShades).build()
    }
}
