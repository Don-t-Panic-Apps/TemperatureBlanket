package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.t
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import io.github.giuliorossetti.temperatureblanket.data.DayMemoryEntity
import io.github.giuliorossetti.temperatureblanket.data.PhotoStore
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Una nota e una foto da legare al giorno: la coperta diventa anche un diario. */
@Composable
fun MemoryEditor(date: LocalDate, memory: DayMemoryEntity?, model: CalendarViewModel) {
    // Il testo vive qui mentre si scrive; il salvataggio segue con un attimo di ritardo.
    var note by rememberSaveable(date) { mutableStateOf(memory?.note.orEmpty()) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let { model.addPhoto(date, it) } }
    Section(t("Un ricordo di questo giorno", "A memory of this day")) {
        SoftField(
            note,
            {
                note = it
                model.setNote(date, it)
            },
            t("Prima neve, una visita, un pensiero", "First snow, a visit, a thought"), Modifier.fillMaxWidth(), lines = 5,
        )
        memory?.photo?.let { Photo(it, model.photos, Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(24.dp))) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton(if (memory?.photo == null) t("Aggiungi una foto", "Add a photo") else t("Cambia foto", "Change photo")) {
                picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
            }
            if (memory?.photo != null) SoftButton(t("Togli", "Remove")) { model.removePhoto(date) }
        }
    }
}

@Composable
fun Photo(name: String, store: PhotoStore, modifier: Modifier) {
    val image by produceState<ImageBitmap?>(null, name) {
        value = withContext(Dispatchers.IO) { store.file(name)?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        image?.let { Image(it, t("Foto del ricordo", "Photo of the memory"), Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
fun MonthMemories(view: CalendarView, month: YearMonth, store: PhotoStore, onSelect: (LocalDate) -> Unit) {
    val memories = view.memories.values.filter { YearMonth.from(it.date) == month }.sortedBy { it.date }
    if (memories.isEmpty()) return
    Section(t("Ricordi di questo mese", "This month's memories")) {
        memories.forEach { memory ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable(role = Role.Button) { onSelect(memory.date) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                memory.photo?.let { Photo(it, store, Modifier.size(72.dp).clip(RoundedCornerShape(16.dp))) }
                Column(Modifier.weight(1f)) {
                    Text(Texts.dayMonth(memory.date), style = MaterialTheme.typography.titleMedium)
                    if (memory.note.isNotBlank()) Text(memory.note, maxLines = 3, overflow = TextOverflow.Clip)
                }
            }
        }
    }
}
