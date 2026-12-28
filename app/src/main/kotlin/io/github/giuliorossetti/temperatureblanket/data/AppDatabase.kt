package io.github.giuliorossetti.temperatureblanket.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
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
    ],
    version = 1,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun calendars(): CalendarDao
    abstract fun weather(): WeatherDao

    companion object {
        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "blanket.db").build()
    }
}
