package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.t
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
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
import io.github.giuliorossetti.temperatureblanket.core.ColorNames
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

/**
 * Palette e significato dei colori, uguali per creare e per modificare.
 *
 * @param open mostra subito le regolazioni fascia per fascia
 */
@Composable
fun ScaleFields(draft: ScaleDraft, active: ScaleDefinition?, open: Boolean, onChange: (ScaleDraft) -> Unit) {
    val absolute = draft.type == ScaleType.ABSOLUTE
    RampSection(draft, onChange)
    Section(t("Come scelgo il colore di un giorno?", "How shall I pick a day's colour?")) {
        Choices(ScaleType.entries, draft.type, Texts::scaleType) {
            if (it != draft.type) onChange(draft.withType(it, active))
        }
        Muted(
            if (absolute) t("Freddo è blu, caldo è rosso: il lavoro racconta le stagioni.", "Cold is blue, warm is red: your project tells the story of the seasons.")
            else t("Un gennaio mite diventa caldo, un luglio fresco diventa freddo: il lavoro racconta le sorprese.", "A mild January turns warm, a cool July turns cold: your project tells the story of the surprises."),
        )
    }
    Tucked(t("Regola i colori uno per uno", "Adjust the colours one by one"), open) {
        BandsSection(draft, onChange)
        if (absolute) UniformSection(draft, onChange) else HistorySection(draft, onChange)
    }
}

@Composable
private fun RampSection(draft: ScaleDraft, onChange: (ScaleDraft) -> Unit) = Section(t("Scegli i gomitoli", "Choose your balls of yarn")) {
    val selected = ColorRamp.of(draft.colors)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = 2,
    ) {
        for (ramp in ColorRamp.entries) {
            val chosen = ramp == selected
            val shape = RoundedCornerShape(24.dp)
            val scheme = MaterialTheme.colorScheme
            Column(
                Modifier.weight(1f).clip(shape)
                    .background(if (chosen) scheme.primaryContainer else scheme.surfaceContainerLow)
                    .then(if (chosen) Modifier.stitched(scheme.primary) else Modifier)
                    .selectable(chosen, role = Role.RadioButton) {
                        onChange(draft.copy(colors = ramp.colors(draft.colors.size)))
                    }
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth().height(44.dp).clip(CircleShape).drawKnitOver()) {
                    ramp.colors(draft.colors.size).forEach {
                        Spacer(Modifier.weight(1f).fillMaxHeight().background(Color(it)))
                    }
                }
                Text(ramp.label, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    if (selected == null) Muted(t("Questi colori li hai scelti tu. Se tocchi un gruppo li sostituisco.", "You picked these colours yourself. If you tap a group, I'll replace them."))
}

@Composable
private fun BandsSection(draft: ScaleDraft, onChange: (ScaleDraft) -> Unit) = Section(t("${draft.colors.size} colori", "${draft.colors.size} colours")) {
    var editing by remember { mutableStateOf<Int?>(null) }
    val absolute = draft.type == ScaleType.ABSOLUTE
    Muted(
        if (absolute) t("Tocca un gomitolo per cambiarlo. Accanto trovi i gradi da cui comincia.", "Tap a ball to change it. Next to it are the degrees where it starts.")
        else t("Tocca un gomitolo per cambiarlo. Accanto trovi il percentile da cui comincia, fra 0 e 100: 50 è un giorno normale.", "Tap a ball to change it. Next to it is the percentile where it starts, from 0 to 100: 50 is an ordinary day."),
    )
    AddBand(t("Aggiungi un colore più freddo", "Add a colder colour"), draft.edit(BandEditor::addBelow), onChange)
    val names = remember(draft.colors) { ColorNames.of(draft.colors) }
    draft.colors.forEachIndexed { index, color ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            YarnBall(
                color, "",
                Modifier.size(52.dp).clickable(role = Role.Button) { editing = index }
                    .semantics { contentDescription = t("Cambia ${names[index]}", "Change ${names[index]}") },
            )
            if (index == 0) {
                Text(t("${Texts.capitalize(names[0])}, tutto quello che sta sotto", "${Texts.capitalize(names[0])}, everything below"), Modifier.weight(1f))
            } else {
                SoftField(
                    draft.boundaries[index - 1],
                    { text ->
                        onChange(draft.copy(boundaries = draft.boundaries.toMutableList().also { it[index - 1] = text }))
                    },
                    t("${Texts.capitalize(names[index])}, da", "${Texts.capitalize(names[index])}, from"),
                    Modifier.weight(1f),
                    isError = Texts.parseNumber(draft.boundaries[index - 1]) == null,
                )
            }
            BandMenu(index, names[index], draft, onChange)
        }
    }
    AddBand(t("Aggiungi un colore più caldo", "Add a warmer colour"), draft.edit(BandEditor::addAbove), onChange)
    if (draft.colors.size == Bands.MAX_BANDS) Muted(t("Più di ${Bands.MAX_BANDS} colori diventano difficili da distinguere.", "More than ${Bands.MAX_BANDS} colours are hard to tell apart."))
    TextButton({ onChange(ScaleDraft(ScaleDefinition.preset(draft.type))) }) { Text(t("Torna a quelli di partenza", "Back to the original ones")) }

    editing?.let { index ->
        ColorDialog(draft.colors[index], onDismiss = { editing = null }) { chosen ->
            onChange(draft.copy(colors = draft.colors.toMutableList().also { it[index] = chosen }))
            editing = null
        }
    }
}

@Composable
private fun AddBand(label: String, result: ScaleDraft?, onChange: (ScaleDraft) -> Unit) = SoftButton(label, Modifier.fillMaxWidth(), enabled = result != null) {
    result?.let(onChange)
}

@Composable
private fun BandMenu(index: Int, name: String, draft: ScaleDraft, onChange: (ScaleDraft) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    ActionIcon(R.drawable.ic_more, t("Altro su $name", "More about $name")) { open = true }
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
        entry(t("Dividi in due", "Split in two"), draft.edit { BandEditor.split(it, index) })
        entry(t("Togli", "Remove"), draft.edit { BandEditor.remove(it, index) })
    }
}

@Composable
private fun UniformSection(draft: ScaleDraft, onChange: (ScaleDraft) -> Unit) = Section(t("Falli tutti uguali", "Make them all equal")) {
    var from by remember { mutableStateOf("0") }
    var to by remember { mutableStateOf("35") }
    var width by remember { mutableStateOf("5") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SoftField(from, { from = it }, t("Da", "From"), Modifier.weight(1f))
        SoftField(to, { to = it }, "A", Modifier.weight(1f))
        SoftField(width, { width = it }, t("Ogni", "Every"), Modifier.weight(1f))
    }
    val result = BandEditor.uniform(
        draft.toDefinition(),
        Texts.parseNumber(from) ?: Double.NaN, Texts.parseNumber(to) ?: Double.NaN, Texts.parseNumber(width) ?: Double.NaN,
    )
    SoftButton(if (result == null) t("Prepara i colori", "Get the colours ready") else t("Prepara ${result.colors.size} colori", "Get ${result.colors.size} colours ready"), enabled = result != null) {
        result?.let { onChange(draft.copy(boundaries = it.boundaries.map(Texts::number), colors = it.colors)) }
    }
    Muted(
        if (result == null) t("Scrivi i gradi dal più freddo al più caldo, per non più di ${Bands.MAX_BANDS} colori.", "Write the degrees from the coldest to the warmest, for no more than ${Bands.MAX_BANDS} colours.")
        else t("Un colore ogni tanti gradi, al posto di quelli di adesso.", "One colour every so many degrees, instead of the ones you have now."),
    )
}

@Composable
private fun HistorySection(draft: ScaleDraft, onChange: (ScaleDraft) -> Unit) = Section(t("Che cosa è il solito?", "What does “usual” mean?")) {
    val numeric = KeyboardOptions(keyboardType = KeyboardType.Number)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SoftField(draft.years, { onChange(draft.copy(years = it)) }, t("Anni passati", "Past years"), Modifier.weight(1f), keyboard = numeric)
        SoftField(draft.window, { onChange(draft.copy(window = it)) }, t("Giorni vicini", "Days around it"), Modifier.weight(1f), keyboard = numeric)
    }
    Muted(t("Confronto ogni giorno con quelli dello stesso periodo negli anni passati.", "I compare each day with the same time of year in the past."))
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
        title = { Text(t("Che colore ci mettiamo?", "Which colour goes here?")) },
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
                SoftField(text, { text = it }, t("O scrivi un codice colore", "Or type a colour code"), isError = parsed == null)
            }
        },
        confirmButton = { TextButton({ parsed?.let(onChoose) }, enabled = parsed != null) { Text(t("Questo", "This one")) } },
        dismissButton = { TextButton(onDismiss) { Text(t("Annulla", "Cancel")) } },
    )
}
