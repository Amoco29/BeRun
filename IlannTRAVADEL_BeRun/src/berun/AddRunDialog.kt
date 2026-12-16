package berun

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
fun AddRunDialog(
    nextId: Int,
    onSave: (Run) -> Unit,
    onDismiss: () -> Unit,
) {
    var titre by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var distance by remember { mutableStateOf("") }
    var duration by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    val dateValue = parseDate(date)
    val distanceValue = distance.replace(',', '.').toDoubleOrNull()
    val durationValue = duration.toIntOrNull()

    val titreOk = titre.isNotBlank()
    val dateOk = dateValue != null && !dateValue.isAfter(LocalDate.now())
    val distanceOk = distanceValue != null && distanceValue in 0.1..300.0
    val durationOk = durationValue != null && durationValue in 1..1440

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter une course") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = titre,
                    onValueChange = { titre = it },
                    label = { Text("Titre (obligatoire)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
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
            }
        },
        confirmButton = {
            Button(
                enabled = titreOk && dateOk && distanceOk && durationOk,
                onClick = {
                    if (dateValue != null && distanceValue != null && durationValue != null) {
                        onSave(Run(nextId, titre.trim(), dateValue, distanceValue, durationValue, note.trim()))
                    }
                },
            ) { Text("Enregistrer la course") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Annuler") }
        },
    )
}