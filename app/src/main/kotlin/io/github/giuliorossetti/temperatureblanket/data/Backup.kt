package io.github.giuliorossetti.temperatureblanket.data

import io.github.giuliorossetti.temperatureblanket.core.t
import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Copia di sicurezza in un file ZIP: `backup.json` con le tabelle e le foto dei ricordi.
 *
 * Restano fuori le temperature orarie e lo storico degli anni passati, che si riscaricano da sé.
 */
class Backup(
    private val db: AppDatabase,
    private val photos: PhotoStore,
    private val repository: CalendarRepository,
    private val clock: Clock,
) {
    suspend fun export(output: OutputStream) = withContext(Dispatchers.IO) {
        val tables = db.withTransaction {
            JSONObject().apply { TABLES.forEach { put(it, dump(it)) } }
        }
        val json = JSONObject().put("format", FORMAT).put("schema", AppDatabase.VERSION)
            .put("createdAt", clock.instant().toString()).put("tables", tables)
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(JSON))
            zip.write(json.toString().toByteArray())
            zip.closeEntry()
            for (name in repository.photos()) {
                val file = photos.file(name) ?: continue
                zip.putNextEntry(ZipEntry(PHOTOS + name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private fun dump(table: String): JSONArray = db.openHelper.writableDatabase.query("SELECT * FROM `$table`").use { cursor ->
        JSONArray().apply {
            while (cursor.moveToNext()) {
                put(
                    JSONObject().apply {
                        for (i in 0 until cursor.columnCount) {
                            val value: Any = when (cursor.getType(i)) {
                                Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                                Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i)
                                Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(i)
                                else -> cursor.getString(i)
                            }
                            put(cursor.getColumnName(i), value)
                        }
                    },
                )
            }
        }
    }

    /**
     * Sostituisce tutto con il contenuto della copia. Se qualcosa non torna, i dati attuali restano intatti.
     */
    suspend fun restore(input: InputStream) = withContext(Dispatchers.IO) {
        val added = mutableListOf<File>()
        try {
            val tables = unpack(input, added)
            db.withTransaction {
                val sql = db.openHelper.writableDatabase
                TABLES.reversed().forEach { sql.execSQL("DELETE FROM `$it`") }
                for (table in TABLES) {
                    val columns = sql.query("PRAGMA table_info(`$table`)").use { cursor ->
                        val name = cursor.getColumnIndexOrThrow("name")
                        buildSet { while (cursor.moveToNext()) add(cursor.getString(name)) }
                    }
                    val rows = tables.optJSONArray(table) ?: continue
                    for (i in 0 until rows.length()) {
                        sql.insert(table, SQLiteDatabase.CONFLICT_ABORT, values(rows.getJSONObject(i), columns))
                    }
                }
                verify()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val used = repository.photos()
            added.filter { it.name !in used }.forEach { it.delete() }
            throw e as? BackupException ?: BackupException(t("Il file non è una copia di sicurezza leggibile.", "I can't read this file as a backup."), e)
        }
        photos.prune(repository.photos())
    }

    /** Rilegge tutto come farebbe l'app: un valore incomprensibile annulla il ripristino. */
    private suspend fun verify() {
        val dao = db.calendars()
        dao.allLocations().forEach { it.zone }
        dao.allThresholds()
        dao.allDays()
        dao.allStatistics()
        val ids = dao.allCalendars().onEach { it.period }.mapTo(HashSet()) { it.id }
        val problem = dao.allScales().firstNotNullOfOrNull { it.definition.problem() }
            ?: dao.allBlankets().firstNotNullOfOrNull { it.toSpec().problem() }
        if (problem != null || dao.allScales().any { it.calendarId !in ids }) throw BackupException(t("La copia è danneggiata.", "The backup is damaged."))
    }

    private fun unpack(input: InputStream, added: MutableList<File>): JSONObject {
        var json: JSONObject? = null
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val photo = entry.name.removePrefix(PHOTOS)
                if (entry.name == JSON) {
                    json = JSONObject(String(zip.readLimited(MAX_JSON)))
                } else if (entry.name.startsWith(PHOTOS) && PhotoStore.isValid(photo)) {
                    val file = File(photos.folder, photo)
                    val bytes = zip.readLimited(MAX_PHOTO)
                    if (!file.exists()) {
                        added += file
                        file.writeBytes(bytes)
                    }
                }
            }
        }
        val content = json?.takeIf { it.optString("format") == FORMAT }
            ?: throw BackupException(t("Questo file non è una copia di Temperature Blanket.", "This file isn't a Temperature Blanket backup."))
        if (content.getInt("schema") > AppDatabase.VERSION) {
            throw BackupException(t("La copia viene da una versione più recente: aggiorna prima l'app.", "The backup comes from a newer version: update the app first."))
        }
        return content.getJSONObject("tables")
    }

    private fun values(row: JSONObject, columns: Set<String>) = ContentValues().apply {
        for (key in row.keys()) {
            if (key !in columns) continue
            when (val value = row.get(key)) {
                JSONObject.NULL -> putNull(key)
                is Int -> put(key, value)
                is Long -> put(key, value)
                is Number -> put(key, value.toDouble())
                else -> put(key, value.toString())
            }
        }
    }

    private fun InputStream.readLimited(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16_384)
        while (true) {
            val count = read(buffer)
            if (count < 0) return output.toByteArray()
            output.write(buffer, 0, count)
            if (output.size() > limit) throw IOException("Voce troppo grande")
        }
    }

    private companion object {
        const val FORMAT = "temperature-blanket"
        const val JSON = "backup.json"
        const val PHOTOS = "photos/"
        const val MAX_JSON = 64 * 1024 * 1024
        const val MAX_PHOTO = 16 * 1024 * 1024

        /** Ordine di inserimento: prima le tabelle a cui le altre fanno riferimento. */
        val TABLES = listOf(
            "location", "calendar", "scale", "scale_threshold", "day_acquisition", "day_statistics", "day_mark",
            "blanket", "yarn_shade", "yarn_stash", "day_memory",
        )
    }
}
