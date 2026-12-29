package io.github.giuliorossetti.temperatureblanket

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.giuliorossetti.temperatureblanket.core.Aggregate
import io.github.giuliorossetti.temperatureblanket.core.DateRange
import io.github.giuliorossetti.temperatureblanket.core.Pattern
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.data.AppDatabase
import io.github.giuliorossetti.temperatureblanket.data.Backup
import io.github.giuliorossetti.temperatureblanket.data.BackupException
import io.github.giuliorossetti.temperatureblanket.data.CalendarRepository
import io.github.giuliorossetti.temperatureblanket.data.PhotoStore
import io.github.giuliorossetti.temperatureblanket.sync.SyncEngine
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupTest {
    private val clock = MutableClock(Instant.parse("2026-12-28T12:00:00Z"))
    private val db = inMemoryDatabase()
    private val other = inMemoryDatabase()
    private val repository = CalendarRepository(db, clock)
    private val photos = PhotoStore(ApplicationProvider.getApplicationContext())
    private val backup = Backup(db, photos, repository, clock)
    private val day = LocalDate.of(2026, 12, 10)
    private val photo = "123e4567-e89b-12d3-a456-426614174000.jpg"

    @After
    fun close() {
        db.close()
        other.close()
    }

    private suspend fun seed(): Long {
        val id = repository.create(
            FakeWeather.PISA, DateRange(LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 31)),
            Aggregate.IQR_MEAN, ScaleDefinition.percentilePreset.copy(historyYears = 2), "Nonna Ada",
        )
        SyncEngine(db, FakeWeather(clock), clock).sync(id)
        repository.markThrough(id, day)
        repository.setBlanket(id, repository.observe(id).first()!!.blanket.copy(pattern = Pattern.SQUARES, sampleRowMetres = 2.5))
        repository.setStash(id, repository.observe(id).first()!!.rows.first().color!!, 4)
        File(photos.folder, photo).writeBytes(byteArrayOf(1, 2, 3))
        repository.setMemory(id, day, "Prima neve ❄ “bella”", photo)
        return id
    }

    private suspend fun export() = ByteArrayOutputStream().also { backup.export(it) }.toByteArray()

    private suspend fun fails(target: Backup, bytes: ByteArray) {
        try {
            target.restore(bytes.inputStream())
        } catch (_: BackupException) {
            return
        }
        fail("Il ripristino doveva fallire")
    }

    @Test
    fun `la copia ripristina tutto su un altro telefono`() = runBlocking {
        val id = seed()
        val original = repository.observe(id).first()!!
        val bytes = export()
        photos.prune(emptySet())

        val elsewhere = CalendarRepository(other, clock)
        Backup(other, photos, elsewhere, clock).restore(bytes.inputStream())
        assertEquals(original, elsewhere.observe(id).first())
        assertTrue(photos.file(photo)!!.readBytes().contentEquals(byteArrayOf(1, 2, 3)))
        // E si può continuare: nuovi id non si scontrano con quelli ripristinati.
        assertTrue(
            elsewhere.create(FakeWeather.PISA, DateRange(day, day), Aggregate.MEAN, ScaleDefinition.absolutePreset) > id,
        )
    }

    @Test
    fun `un file sbagliato lascia intatti i dati`() = runBlocking {
        val id = seed()
        val original = repository.observe(id).first()!!
        val good = export()
        fails(backup, "non sono uno zip".toByteArray())
        fails(backup, good.copyOf(good.size / 3))
        fails(backup, edited(good) { it.replace("\"SQUARES\"", "\"SPIRALE\"") })
        fails(backup, edited(good) { it.replace("\"schema\":${AppDatabase.VERSION}", "\"schema\":99") })
        assertEquals(original, repository.observe(id).first())
        assertTrue(photos.file(photo) != null)
    }

    @Test
    fun `i nomi delle foto non possono uscire dalla cartella`() {
        assertTrue(PhotoStore.isValid(photo))
        assertFalse(PhotoStore.isValid("../databases/blanket.db"))
        assertFalse(PhotoStore.isValid("../$photo"))
    }

    private fun edited(zip: ByteArray, change: (String) -> String): ByteArray {
        val output = ByteArrayOutputStream()
        ZipInputStream(zip.inputStream()).use { input ->
            ZipOutputStream(output).use { target ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    target.putNextEntry(ZipEntry(entry.name))
                    val bytes = input.readBytes()
                    target.write(if (entry.name == "backup.json") change(String(bytes)).toByteArray() else bytes)
                    target.closeEntry()
                }
            }
        }
        return output.toByteArray()
    }
}
