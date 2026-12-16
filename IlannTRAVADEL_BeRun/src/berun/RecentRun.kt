package berun

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/* ---------- Carte « Dernières courses » avec formulaire intégré ---------- */

@Composable
fun RecentRunsCard(
    runs: List<Run>,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var previousSize by remember { mutableStateOf(runs.size) }

    // Les plus récentes d'abord, quel que soit l'ordre de la liste reçue
    val sortedRuns = remember(runs) { runs.sortedByDescending { it.date } }
    val visibleRuns = if (expanded) sortedRuns else sortedRuns.take(3)

    // Course ajoutée hors des 3 plus récentes : on déplie la liste pour qu'elle soit visible
    LaunchedEffect(runs.size) {
        if (runs.size > previousSize) {
            val added = runs.maxByOrNull { it.id }
            if (added != null && added !in sortedRuns.take(3)) expanded = true
        }
        previousSize = runs.size
    }

    SectionCard(title = "Dernières courses", modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            visibleRuns.forEach { run ->
                OutlinedCard(Modifier.fillMaxWidth().height(64.dp)) {
                    Box(
                        Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text("${run.titre} · ${run.type.label()} · ${run.date} · ${run.distanceKm} km · ${run.paceLabel}")
                    }
                }
            }

            if (sortedRuns.size > 3) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Afficher moins" else "Afficher plus (${sortedRuns.size - 3})")
                }
            }

            OutlinedButton(onClick = onAddClick) { Text("Ajouter une course") }
        }
    }
}

/* ---------- Formulaire d'ajout d'une course (intégré à la carte) ---------- */

@Composable
fun AddRunForm(
    nextId: Int,
    onSave: (Run) -> Unit,
    onCancel: () -> Unit,
) {
    var titre by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var distance by remember { mutableStateOf("") }
    var duration by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(SessionType.ENDURANCE) }

    val dateValue = parseDate(date)
    val distanceValue = distance.replace(',', '.').toDoubleOrNull()
    val durationValue = duration.toIntOrNull()

    val titreOk = titre.isNotBlank()
    val dateOk = dateValue != null && !dateValue.isAfter(LocalDate.now())
    val distanceOk = distanceValue != null && distanceValue in 0.1..300.0
    val durationOk = durationValue != null && durationValue in 1..1440

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = titre,
            onValueChange = { titre = it },
            label = { Text("Titre (obligatoire)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        SessionTypePicker(label = "Type de course", selected = type, onSelect = { type = it })
        OutlinedTextField(
            value = date,
            onValueChange = { date = it },
            label = { Text("Date") },
            isError = !dateOk,
            supportingText = {
                Text(if (dateOk) "Format aaaa-mm-jj" else "Date invalide ou dans le futur (aaaa-mm-jj)")
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = distance,
            onValueChange = { distance = it },
            label = { Text("Distance (km)") },
            isError = distance.isNotEmpty() && !distanceOk,
            supportingText = { if (distance.isNotEmpty() && !distanceOk) Text("Entre 0,1 et 300") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = duration,
            onValueChange = { duration = it },
            label = { Text("Durée (minutes)") },
            isError = duration.isNotEmpty() && !durationOk,
            supportingText = { if (duration.isNotEmpty() && !durationOk) Text("Nombre entier de minutes, par exemple 55") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note de ressenti (facultatif)") },
            modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onCancel) { Text("Annuler") }
            Button(
                enabled = titreOk && dateOk && distanceOk && durationOk,
                onClick = {
                    if (dateValue != null && distanceValue != null && durationValue != null) {
                        onSave(Run(nextId, titre.trim(), dateValue, distanceValue, durationValue, note.trim(), type))
                    }
                },
            ) { Text("Enregistrer la course") }
        }
    }
}