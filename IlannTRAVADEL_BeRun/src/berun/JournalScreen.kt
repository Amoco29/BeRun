package berun

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.jetbrains.skia.Image as SkiaImage

private val longDate = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH)
private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)
private val ressentiLabels = listOf("Très mauvais", "Mauvais", "Moyen", "Bon", "Excellent")

/* ---------- Page « Journal de bord » ---------- */

@Composable
fun JournalScreen(
    runs: List<Run>,
    onRunChange: (Run) -> Unit,
    onAddRunClick: () -> Unit,
) {
    // Saisie brute des filtres : un champ vide ou invalide n'est pas appliqué
    var from by remember { mutableStateOf("") }
    var to by remember { mutableStateOf("") }
    var minKm by remember { mutableStateOf("") }
    var maxKm by remember { mutableStateOf("") }
    var type by remember { mutableStateOf<SessionType?>(null) }
    var selectedId by remember { mutableStateOf<Int?>(null) }

    val filter = RunFilter(parseDate(from), parseDate(to), parseKm(minKm), parseKm(maxKm), type)
    val shown = filterRuns(runs, filter)
    val selected = shown.find { it.id == selectedId }
    val filtering = from.isNotEmpty() || to.isNotEmpty() || minKm.isNotEmpty() || maxKm.isNotEmpty() || type != null

    fun resetFilters() {
        from = ""; to = ""; minKm = ""; maxKm = ""; type = null
    }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Journal de bord", style = MaterialTheme.typography.headlineMedium)
            Button(onClick = onAddRunClick) { Text("Ajouter une course") }
        }

        WeekStatsBar(runs)

        // Filtres
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterField("Du", "aaaa-mm-jj", from, { from = it }, from.isNotEmpty() && filter.from == null)
            FilterField("Au", "aaaa-mm-jj", to, { to = it }, to.isNotEmpty() && filter.to == null)
            FilterField("Km min", "ex. 5", minKm, { minKm = it }, minKm.isNotEmpty() && filter.minKm == null)
            FilterField("Km max", "ex. 15", maxKm, { maxKm = it }, maxKm.isNotEmpty() && filter.maxKm == null)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = type == null, onClick = { type = null }, label = { Text("Tous les types") })
            SessionType.entries.forEach { t ->
                FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label()) })
            }
            if (filtering) TextButton(onClick = ::resetFilters) { Text("Réinitialiser") }
            Spacer(Modifier.weight(1f))
            Text("${shown.size} / ${runs.size} séances", style = MaterialTheme.typography.bodySmall)
        }

        // Liste à gauche, détail de la séance choisie à droite
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (shown.isEmpty()) {
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(if (runs.isEmpty()) "Aucune séance pour l'instant" else "Aucune séance ne correspond aux filtres")
                    if (filtering) TextButton(onClick = ::resetFilters) { Text("Réinitialiser les filtres") }
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shown, key = { it.id }) { run ->
                        RunRow(run, isSelected = run.id == selectedId, onClick = { selectedId = run.id })
                    }
                }
            }

            if (selected != null) {
                // key : l'état interne du panneau repart à zéro quand on change de séance
                key(selected.id) {
                    RunDetail(selected, onChange = onRunChange, onClose = { selectedId = null })
                }
            }
        }
    }
}

private fun parseKm(text: String): Double? = text.replace(',', '.').toDoubleOrNull()

@Composable
private fun FilterField(
    label: String,
    hint: String,
    value: String,
    onChange: (String) -> Unit,
    error: Boolean,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(hint) },
        isError = error,
        singleLine = true,
        modifier = Modifier.width(150.dp),
    )
}

/* ---------- Petite zone de statistiques par semaine ---------- */

@Composable
private fun WeekStatsBar(runs: List<Run>) {
    // Au départ : la semaine de la course la plus récente
    var weekStart by remember { mutableStateOf(mondayOf(runs.maxOfOrNull { it.date } ?: LocalDate.now())) }
    val stats = weekStats(runs, emptyList(), weekStart)

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { weekStart = weekStart.minusWeeks(1) }) { Text("‹ Préc.") }
                Text(
                    "${weekStart.format(shortDate)} – ${weekStart.plusDays(6).format(shortDate)}",
                    fontWeight = FontWeight.Medium,
                )
                TextButton(onClick = { weekStart = weekStart.plusWeeks(1) }) { Text("Suiv. ›") }
            }
            Spacer(Modifier.weight(1f))
            Stat("Volume", "%.1f km".format(stats.km))
            Stat("Séances", "${stats.runCount}")
            Stat("Allure moyenne", stats.avgPaceMinPerKm?.let { "${formatPace(it)} /km" } ?: "–")
            Spacer(Modifier.width(8.dp))
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

/* ---------- Une ligne de la liste ---------- */

@Composable
private fun RunRow(run: Run, isSelected: Boolean, onClick: () -> Unit) {
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(120.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            if (isSelected) 2.dp else 1.dp,
            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            Modifier.fillMaxSize().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RouteImage(run.imagePath, Modifier.size(width = 156.dp, height = 104.dp), emptyText = "Parcours")

            Column(Modifier.weight(1f)) {
                Text(run.titre, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Spacer(Modifier.size(10.dp).clip(CircleShape).background(run.type.color()))
                    Text("${run.type.label()} · ${run.date.format(shortDate)}", style = MaterialTheme.typography.bodySmall)
                }
                run.ressenti?.let {
                    Text(
                        "Ressenti : ${ressentiLabels[it - 1]}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text("%.2f km".format(run.distanceKm), fontWeight = FontWeight.Medium)
                Text(run.paceLabel, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/* ---------- Détail d'une séance : chaque modification est enregistrée aussitôt ---------- */

@Composable
private fun RunDetail(run: Run, onChange: (Run) -> Unit, onClose: () -> Unit) {
    var imageError by remember { mutableStateOf(false) }

    Card(
        Modifier.width(380.dp).fillMaxHeight(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(run.titre, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onClose) { Text("Fermer") }
            }
            Text("${run.date.format(longDate)} · ${run.type.label()}", style = MaterialTheme.typography.bodySmall)

            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Stat("Distance", "%.2f km".format(run.distanceKm))
                Stat("Durée", formatDuration(run.durationMin * 60))
                Stat("Allure", run.paceLabel)
            }

            RouteImage(run.imagePath, Modifier.fillMaxWidth().height(180.dp), emptyText = "Aucune image du parcours")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val file = pickImageFile() ?: return@OutlinedButton
                    imageError = decodeImage(file) == null
                    if (!imageError) onChange(run.copy(imagePath = file.absolutePath))
                }) { Text(if (run.imagePath == null) "Ajouter une image" else "Changer l'image") }
                if (run.imagePath != null) {
                    TextButton(onClick = { onChange(run.copy(imagePath = null)) }) { Text("Retirer") }
                }
            }
            if (imageError) {
                Text(
                    "Image illisible : choisis un fichier PNG ou JPEG",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Text("Ressenti", style = MaterialTheme.typography.labelLarge)
            ChoiceScale(values = 1..5, selected = run.ressenti, onSelect = { onChange(run.copy(ressenti = it)) })
            Text(
                run.ressenti?.let { ressentiLabels[it - 1] } ?: "1 = très mauvais, 5 = excellent",
                style = MaterialTheme.typography.bodySmall,
            )

            Text("Effort perçu", style = MaterialTheme.typography.labelLarge)
            ChoiceScale(values = 1..5, selected = run.effort, onSelect = { onChange(run.copy(effort = it)) })
            ChoiceScale(values = 6..10, selected = run.effort, onSelect = { onChange(run.copy(effort = it)) })
            Text("1 = très facile, 10 = maximal", style = MaterialTheme.typography.bodySmall)

            OutlinedTextField(
                value = run.chaussures,
                onValueChange = { onChange(run.copy(chaussures = it)) },
                label = { Text("Chaussures") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = run.note,
                onValueChange = { onChange(run.copy(note = it)) },
                label = { Text("Notes sur la séance") },
                placeholder = { Text("Sensations, météo, douleurs…") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Échelle de boutons ; recliquer sur la valeur choisie l'efface */
@Composable
private fun ChoiceScale(values: IntRange, selected: Int?, onSelect: (Int?) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { v ->
            FilterChip(
                selected = selected == v,
                onClick = { onSelect(if (selected == v) null else v) },
                label = { Text("$v") },
            )
        }
    }
}

/* ---------- Image du parcours (miniature et grand format) ---------- */

@Composable
private fun RouteImage(path: String?, modifier: Modifier, emptyText: String) {
    // Lecture du fichier hors du thread d'affichage
    val bitmap by produceState<ImageBitmap?>(null, path) {
        value = null
        value = path?.let { withContext(Dispatchers.IO) { decodeImage(File(it)) } }
    }

    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.outlineVariant),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(image, contentDescription = "Image du parcours", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(emptyText, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** null si le fichier n'existe plus ou n'est pas une image */
private fun decodeImage(file: File): ImageBitmap? =
    runCatching { SkiaImage.makeFromEncoded(file.readBytes()).toComposeImageBitmap() }.getOrNull()

/** Sélecteur de fichiers du système ; null si l'utilisateur annule */
private fun pickImageFile(): File? {
    val dialog = FileDialog(null as Frame?, "Choisir une image du parcours", FileDialog.LOAD)
    dialog.file = "*.png;*.jpg;*.jpeg"   // filtre sous Windows
    dialog.setFilenameFilter { _, name -> name.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg") }
    dialog.isVisible = true              // bloque jusqu'à la fermeture
    return dialog.files.firstOrNull()
}
