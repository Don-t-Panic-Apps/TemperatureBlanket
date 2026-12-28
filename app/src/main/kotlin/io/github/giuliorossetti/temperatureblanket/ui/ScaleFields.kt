package io.github.giuliorossetti.temperatureblanket.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.giuliorossetti.temperatureblanket.R
import io.github.giuliorossetti.temperatureblanket.core.BandEditor
import io.github.giuliorossetti.temperatureblanket.core.Bands
import io.github.giuliorossetti.temperatureblanket.core.ColorRamp
import io.github.giuliorossetti.temperatureblanket.core.Palette
import io.github.giuliorossetti.temperatureblanket.core.ScaleDefinition
import io.github.giuliorossetti.temperatureblanket.core.ScaleType

/** Copia modificabile della scala: i numeri restano testo finché non si conferma. */
data class ScaleDraft(
    val type: ScaleType,
    val boundaries: List<String>,
    val colors: List<Int>,
    val years: String,
    val window: String,
) {
    constructor(definition: ScaleDefinition) : this(
        definition.type,
        definition.boundaries.map(Texts::number),
        definition.colors,
        definition.historyYears.toString(),
        definition.windowDays.toString(),
    )

    fun toDefinition() = ScaleDefinition(
        type,
        boundaries.map { Texts.parseNumber(it) ?: Double.NaN },
        colors,
        years.trim().toIntOrNull() ?: 0,
        window.trim().toIntOrNull() ?: -1,
    )

    /** Applica una modifica alle fasce, se i limiti sono numeri validi e il risultato è ammesso. */
    fun edit(change: (ScaleDefinition) -> ScaleDefinition?): ScaleDraft? {
        val definition = toDefinition()
        if (definition.boundaries.any(Double::isNaN)) return null
        val edited = change(definition) ?: return null
        return copy(boundaries = edited.boundaries.map(Texts::number), colors = edited.colors)
    }

    /** Cambiando tipo si riparte dalle fasce in uso o predefinite, mantenendo la palette scelta. */
    fun withType(type: ScaleType, active: ScaleDefinition?): ScaleDraft {
        val base = active?.takeIf { it.type == type } ?: ScaleDefinition.preset(type)
        val ramp = ColorRamp.of(colors) ?: return ScaleDraft(base)
        return ScaleDraft(base.copy(colors = ramp.colors(base.colors.size)))
    }
}

/** Tipo, palette, fasce e storico: gli stessi campi per creare e per modificare una scala. */
@Composable
fun ScaleFields(draft: ScaleDraft, active: ScaleDefinition?, onChange: (ScaleDraft) -> Unit) {
    val absolute = draft.type == ScaleType.ABSOLUTE
    Section("Scala dei colori") {
        Choices(ScaleType.entries, draft.type, Texts::scaleType) {
            if (it != draft.type) onChange(draft.withType(it, active))
        }
        Muted(
            if (absolute) "Fasce fisse in °C, uguali tutto l'anno."
            else "Ogni giorno è confrontato con i giorni vicini degli anni passati, nella stessa località.",
        )
    }
    RampSection(draft, onChange)
    BandsSection(draft, onChange)
    if (absolute) UniformSection(draft, onChange) else HistorySection(draft, onChange)
}

@Composable
private fun RampSection(draft: ScaleDraft, onChange: (ScaleDraft) -> Unit) = Section("Palette") {
    val selected = ColorRamp.of(draft.colors)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = 2,
    ) {
        for (ramp in ColorRamp.entries) {
            val chosen = ramp == selected
            val shape = RoundedCornerShape(12.dp)
            val scheme = MaterialTheme.colorScheme
            Column(
                Modifier.weight(1f).clip(shape)
                    .border(if (chosen) BorderStroke(2.dp, scheme.primary) else BorderStroke(1.dp, scheme.outlineVariant), shape)
                    .selectable(chosen, role = Role.RadioButton) {
                        onChange(draft.copy(colors = ramp.colors(draft.colors.size)))
                    }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(4.dp))) {
                    ramp.colors(draft.colors.size).forEach {
                        Spacer(Modifier.weight(1f).fillMaxHeight().background(Color(it)))
                    }
                }
                Text(ramp.label, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    if (selected == null) Muted("Colori personalizzati. Scegliendo una palette vengono sostituiti.")
}

@Composable
private fun BandsSection(draft: ScaleDraft, onChange: (ScaleDraft) -> Unit) = Section("${draft.colors.size} fasce") {
    var editing by remember { mutableStateOf<Int?>(null) }
    val absolute = draft.type == ScaleType.ABSOLUTE
    Muted(
        "Tocca un gomitolo per cambiargli colore. Ogni limite appartiene alla fascia che lo segue" +
            if (absolute) "." else "; i percentili vanno da 0 a 100.",
    )
    AddBand("Aggiungi fascia più fredda", draft.edit(BandEditor::addBelow), onChange)
    draft.colors.forEachIndexed { index, color ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            YarnBall(
                color, "${index + 1}",
                Modifier.size(48.dp).clickable(role = Role.Button) { editing = index }
                    .semantics { contentDescription = "Cambia il colore della fascia ${index + 1}" },
            )
            if (index == 0) {
                Text("Sotto il primo limite", Modifier.weight(1f))
            } else {
                OutlinedTextField(
                    draft.boundaries[index - 1],
                    { text ->
                        onChange(draft.copy(boundaries = draft.boundaries.toMutableList().also { it[index - 1] = text }))
                    },
                    Modifier.weight(1f),
                    label = { Text(if (absolute) "Da (°C)" else "Dal percentile") },
                    singleLine = true,
                    isError = Texts.parseNumber(draft.boundaries[index - 1]) == null,
                )
            }
            BandMenu(index, draft, onChange)
        }
    }
    AddBand("Aggiungi fascia più calda", draft.edit(BandEditor::addAbove), onChange)
    if (draft.colors.size == Bands.MAX_BANDS) Muted("Hai raggiunto il massimo di ${Bands.MAX_BANDS} fasce.")
    TextButton({ onChange(ScaleDraft(ScaleDefinition.preset(draft.type))) }) { Text("Ripristina predefinite") }

    editing?.let { index ->
        ColorDialog(draft.colors[index], onDismiss = { editing = null }) { chosen ->
            onChange(draft.copy(colors = draft.colors.toMutableList().also { it[index] = chosen }))
            editing = null
        }
    }
}

@Composable
private fun AddBand(label: String, result: ScaleDraft?, onChange: (ScaleDraft) -> Unit) = OutlinedButton(
    { result?.let(onChange) }, Modifier.fillMaxWidth(), enabled = result != null,
) { Text(label) }

@Composable
private fun BandMenu(index: Int, draft: ScaleDraft, onChange: (ScaleDraft) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    ActionIcon(R.drawable.ic_more, "Azioni per la fascia ${index + 1}") { open = true }
    DropdownMenu(open, { open = false }) {
        @Composable
        fun entry(label: String, result: ScaleDraft?) = DropdownMenuItem(
            text = { Text(label) },
            enabled = result != null,
            onClick = {
                open = false
                result?.let(onChange)
            },
        )
        entry("Dividi in due", draft.edit { BandEditor.split(it, index) })
        entry("Togli fascia", draft.edit { BandEditor.remove(it, index) })
    }
}

@Composable
private fun UniformSection(draft: ScaleDraft, onChange: (ScaleDraft) -> Unit) = Section("Fasce della stessa ampiezza") {
    var from by remember { mutableStateOf("0") }
    var to by remember { mutableStateOf("35") }
    var width by remember { mutableStateOf("5") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(from, { from = it }, Modifier.weight(1f), label = { Text("Da °C") }, singleLine = true)
        OutlinedTextField(to, { to = it }, Modifier.weight(1f), label = { Text("A °C") }, singleLine = true)
        OutlinedTextField(width, { width = it }, Modifier.weight(1f), label = { Text("Ogni") }, singleLine = true)
    }
    val result = BandEditor.uniform(
        draft.toDefinition(),
        Texts.parseNumber(from) ?: Double.NaN, Texts.parseNumber(to) ?: Double.NaN, Texts.parseNumber(width) ?: Double.NaN,
    )
    OutlinedButton(
        { result?.let { onChange(draft.copy(boundaries = it.boundaries.map(Texts::number), colors = it.colors)) } },
        enabled = result != null,
    ) { Text(if (result == null) "Genera fasce" else "Genera ${result.colors.size} fasce") }
    Muted(
        if (result == null) "Servono un intervallo valido e al massimo ${Bands.MAX_BANDS} fasce."
        else "Sostituisce le fasce attuali, comprese le due estreme aperte.",
    )
}

@Composable
private fun HistorySection(draft: ScaleDraft, onChange: (ScaleDraft) -> Unit) = Section("Storico di confronto") {
    val numeric = KeyboardOptions(keyboardType = KeyboardType.Number)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            draft.years, { onChange(draft.copy(years = it)) }, Modifier.weight(1f),
            label = { Text("Anni") }, singleLine = true, keyboardOptions = numeric,
        )
        OutlinedTextField(
            draft.window, { onChange(draft.copy(window = it)) }, Modifier.weight(1f),
            label = { Text("± giorni") }, singleLine = true, keyboardOptions = numeric,
        )
    }
}

private val swatches: List<Int> = Palette.coldToWarm(9) + ColorRamp.RAINBOW.colors(7) + listOf(
    "#4B2E83", "#7B5EA7", "#1B7F79", "#5FB49C", "#8A9A5B", "#7A4B2A", "#F2A7B5", "#FFFFFF", "#9AA5B1", "#2B2F36",
).mapNotNull(Palette::fromHex)

@Composable
private fun ColorDialog(initial: Int, onDismiss: () -> Unit, onChoose: (Int) -> Unit) {
    var text by remember { mutableStateOf(Palette.toHex(initial)) }
    val parsed = Palette.fromHex(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Colore della fascia") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    swatches.forEach { color ->
                        YarnBall(
                            color, if (color == parsed) "✓" else "",
                            Modifier.size(40.dp).clickable(role = Role.Button) { text = Palette.toHex(color) }
                                .semantics { contentDescription = Palette.toHex(color) },
                        )
                    }
                }
                OutlinedTextField(
                    text, { text = it }, label = { Text("Codice esadecimale") }, singleLine = true, isError = parsed == null,
                )
            }
        },
        confirmButton = { TextButton({ parsed?.let(onChoose) }, enabled = parsed != null) { Text("Usa") } },
        dismissButton = { TextButton(onDismiss) { Text("Annulla") } },
    )
}
