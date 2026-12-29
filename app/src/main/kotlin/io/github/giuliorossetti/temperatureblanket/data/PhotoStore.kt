package io.github.giuliorossetti.temperatureblanket.data

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Foto dei ricordi, copiate nello spazio privato dell'app: l'originale può anche sparire. */
class PhotoStore(private val context: Context) {
    val folder: File get() = File(context.filesDir, "photos").apply { mkdirs() }

    fun file(name: String): File? = if (isValid(name)) File(folder, name).takeIf(File::exists) else null

    /** Copia ridotta e raddrizzata, senza posizione né altri metadati. Null se non è un'immagine leggibile. */
    suspend fun add(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val bitmap = read(uri) ?: return@withContext null
            val name = "${UUID.randomUUID()}.jpg"
            File(folder, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            name
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    @SuppressLint("ExifInterface") // Quella di sistema legge gli stream da API 24, più che sufficiente qui.
    private fun read(uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val longest = max(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null
        val options = BitmapFactory.Options().apply {
            while (longest / (inSampleSize.coerceAtLeast(1) * 2) >= MAX_SIDE) inSampleSize = inSampleSize.coerceAtLeast(1) * 2
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val turn = resolver.openInputStream(uri)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
        val scale = (MAX_SIDE.toFloat() / max(decoded.width, decoded.height)).coerceAtMost(1f)
        val matrix = Matrix().apply {
            postScale(
                (decoded.width * scale).roundToInt().coerceAtLeast(1).toFloat() / decoded.width,
                (decoded.height * scale).roundToInt().coerceAtLeast(1).toFloat() / decoded.height,
            )
            postRotate(turn)
        }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }

    /** Elimina i file che nessun ricordo usa più. */
    suspend fun prune(used: Set<String>) = withContext(Dispatchers.IO) {
        folder.listFiles().orEmpty().filter { it.name !in used }.forEach { it.delete() }
    }

    companion object {
        private const val MAX_SIDE = 1600
        private val pattern = Regex("[0-9a-f-]{36}\\.jpg")

        /** Solo nomi creati dall'app: una copia di sicurezza alterata non può scrivere altrove. */
        fun isValid(name: String): Boolean = pattern.matches(name)
    }
}
