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
        YarnStashEntity::class,
        DayMemoryEntity::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun calendars(): CalendarDao
    abstract fun weather(): WeatherDao

    companion object {
        const val VERSION = 5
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

        /** Aggiunge disegni, scorta e ricordi. */
        private val addPatternsAndMemories = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `blanket` ADD COLUMN `pattern` TEXT NOT NULL DEFAULT 'ROWS'")
                db.execSQL("ALTER TABLE `blanket` ADD COLUMN `squareCm` INTEGER NOT NULL DEFAULT 10")
                db.execSQL("ALTER TABLE `history_day` ADD COLUMN `min` REAL")
                db.execSQL("ALTER TABLE `history_day` ADD COLUMN `max` REAL")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `yarn_stash` (`calendarId` INTEGER NOT NULL, `color` INTEGER NOT NULL, " +
                        "`balls` INTEGER NOT NULL, PRIMARY KEY(`calendarId`, `color`), " +
                        "FOREIGN KEY(`calendarId`) REFERENCES `calendar`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `day_memory` (`calendarId` INTEGER NOT NULL, `date` INTEGER NOT NULL, " +
                        "`note` TEXT NOT NULL, `photo` TEXT, PRIMARY KEY(`calendarId`, `date`), " +
                        "FOREIGN KEY(`calendarId`) REFERENCES `calendar`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
            }
        }

        /** Aggiunge sciarpe, cappellini, schemi propri, righe settimanali e campione. */
        private val addModels = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `blanket` ADD COLUMN `model` TEXT NOT NULL DEFAULT 'BLANKET'")
                db.execSQL("ALTER TABLE `blanket` ADD COLUMN `cadence` TEXT NOT NULL DEFAULT 'DAY'")
                for (column in listOf("swatchStitches", "swatchRows")) db.execSQL("ALTER TABLE `blanket` ADD COLUMN `$column` REAL")
                for (column in listOf("customStitches", "customRows")) db.execSQL("ALTER TABLE `blanket` ADD COLUMN `$column` INTEGER")
            }
        }

        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME).addMigrations(addBlanket, addShades, addPatternsAndMemories, addModels).build()
    }
}
