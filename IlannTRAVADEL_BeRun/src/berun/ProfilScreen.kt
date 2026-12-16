package berun

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically

/* ---------- Page Profil ---------- */

@Composable
fun ProfilScreen(profil: Profil, onSave: (Profil) -> Unit) {
    var editing by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Profil", style = MaterialTheme.typography.headlineMedium)
            if (!editing) {
                Button(onClick = { editing = true }) { Text("Modifier") }
            }
        }

        AnimatedContent(targetState = editing, label = "profil") { isEditing ->
            if (isEditing) {
                ProfilEditCard(
                    profil = profil,
                    onSave = { onSave(it); editing = false },
                    onCancel = { editing = false },
                )
            } else {
                IdentityCard(profil)
            }
        }

        ZonesAllureCard(
            zones = profil.zonesAllure,
            onSave = { onSave(profil.copy(zonesAllure = it)) },
        )
        ZonesFcCard(profil.zonesFc)
        PalmaresCard(
            records = profil.palmares,
            onAdd = { onSave(profil.copy(palmares = profil.palmares + it)) },
        )
    }
}

/* ---------- Mode lecture ---------- */

@Composable
fun IdentityCard(profil: Profil) {
    SectionCard(title = "Identité", modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Nom : ${profil.name}")
            Text("Âge : ${profil.age} ans")
            Text("VMA : ${profil.vma} km/h")
        }
    }
}

@Composable
fun ZonesAllureCard(zones: List<ZoneAllure>, onSave: (List<ZoneAllure>) -> Unit) {
    var editing by remember { mutableStateOf(false) }

    SectionCard(title = "Zones d'allure", modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (editing) {
                ZonesAllureEditor(
                    zones = zones,
                    onSave = { onSave(it); editing = false },
                    onCancel = { editing = false },
                )
            } else {
                zones.forEachIndexed { i, z ->
                    Text("Z${i + 1} : ${formatPace(z.pace1)} → ${formatPace(z.pace2)} /km")
                }
                OutlinedButton(onClick = { editing = true }) { Text("Modifier les zones") }
            }
        }
    }
}

/** Édition des zones : allures saisies en m:ss (ex. 4:30), converties en min/km décimal à l'enregistrement */
@Composable
fun ZonesAllureEditor(
    zones: List<ZoneAllure>,
    onSave: (List<ZoneAllure>) -> Unit,
    onCancel: () -> Unit,
) {
    // Brouillons de texte : les zones réelles ne changent qu'au clic sur « Enregistrer »
    val slow = remember { mutableStateListOf<String>().apply { addAll(zones.map { formatPace(it.pace1) }) } }
    val fast = remember { mutableStateListOf<String>().apply { addAll(zones.map { formatPace(it.pace2) }) } }

    val slowValues = slow.map { parseDuration(it)?.div(60.0) }
    val fastValues = fast.map { parseDuration(it)?.div(60.0) }

    val rowErrors = zones.indices.map { i ->
        val s = slowValues[i]
        val f = fastValues[i]
        when {
            s == null || f == null -> "Format m:ss, par exemple 4:30"
            f <= 0.0 || s <= f -> "L'allure lente doit être plus lente que la rapide"
            else -> null
        }
    }
    // Une zone plus rapide ne doit pas empiéter sur la précédente (valeur lente ≤ valeur rapide de la zone d'avant)
    val overlapOk = zones.indices.all { i ->
        if (i == 0) true else {
            val s = slowValues[i]
            val prevFast = fastValues[i - 1]
            s == null || prevFast == null || s <= prevFast
        }
    }
    val canSave = rowErrors.all { it == null } && overlapOk

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        zones.indices.forEach { i ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Z${i + 1}")
                    OutlinedTextField(
                        value = slow[i],
                        onValueChange = { slow[i] = it },
                        label = { Text("Lente (/km)") },
                        isError = rowErrors[i] != null,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = fast[i],
                        onValueChange = { fast[i] = it },
                        label = { Text("Rapide (/km)") },
                        isError = rowErrors[i] != null,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                rowErrors[i]?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (!overlapOk) {
            Text(
                "Les zones se chevauchent : la zone suivante doit commencer là où la précédente se termine ou plus vite",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onCancel) { Text("Annuler") }
            Button(
                enabled = canSave,
                onClick = {
                    onSave(zones.indices.map { i -> ZoneAllure(slowValues[i]!!, fastValues[i]!!) })
                },
            ) { Text("Enregistrer les zones") }
        }
    }
}

@Composable
fun ZonesFcCard(zones: List<ZoneFc>) {
    SectionCard(title = "Zones de fréquence cardiaque", modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            zones.forEachIndexed { i, z ->
                Text("Z${i + 1} : ${z.fc1} → ${z.fc2} bpm")
            }
        }
    }
}

/* ---------- Carte Palmarès (records personnels) ---------- */

@Composable
fun PalmaresCard(records: List<PersonalRecord>, onAdd: (PersonalRecord) -> Unit) {
    var adding by remember { mutableStateOf(false) }

    SectionCard(title = "Palmarès", modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (records.isEmpty() && !adding) {
                Text("Aucun record pour l'instant")
            }

            records.sortedBy { it.distanceKm }.forEach { r ->
                val lieu = if (r.lieu.isNotBlank()) " · ${r.lieu}" else ""
                Text("${r.label} · ${formatDuration(r.timeSec)} · ${r.paceLabel} · ${r.date}$lieu")
            }

            AnimatedVisibility(
                visible = adding,
                enter = expandVertically(tween(250)) + fadeIn(tween(250)),
                exit = shrinkVertically(tween(200)) + fadeOut(tween(200)),
            ) {
                RecordForm(
                    nextId = (records.maxOfOrNull { it.id } ?: 0) + 1,
                    onSave = { onAdd(it); adding = false },
                    onCancel = { adding = false },
                )
            }
            if (!adding) {
                OutlinedButton(onClick = { adding = true }) { Text("Ajouter un record") }
            }
        }
    }
}

@Composable
fun RecordForm(nextId: Int, onSave: (PersonalRecord) -> Unit, onCancel: () -> Unit) {
    var distance by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var lieu by remember { mutableStateOf("") }

    val distanceValue = distance.replace(',', '.').toDoubleOrNull()
    val timeValue = parseDuration(time)
    val dateValue = parseDate(date)

    val distanceOk = distanceValue != null && distanceValue in 0.1..300.0
    val timeOk = timeValue != null && timeValue > 0
    val dateOk = dateValue != null && !dateValue.isAfter(LocalDate.now())

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            value = time,
            onValueChange = { time = it },
            label = { Text("Temps") },
            isError = time.isNotEmpty() && !timeOk,
            supportingText = { Text("Format mm:ss ou h:mm:ss, par exemple 38:35") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = date,
            onValueChange = { date = it },
            label = { Text("Date") },
            isError = !dateOk,
            supportingText = { Text(if (dateOk) "Format aaaa-mm-jj" else "Date invalide ou dans le futur (aaaa-mm-jj)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = lieu,
            onValueChange = { lieu = it },
            label = { Text("Lieu ou course (facultatif)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onCancel) { Text("Annuler") }
            Button(
                enabled = distanceOk && timeOk && dateOk,
                onClick = {
                    if (distanceValue != null && timeValue != null && dateValue != null) {
                        val label = if (distanceValue % 1.0 == 0.0) "${distanceValue.toInt()} km" else "$distanceValue km"
                        onSave(PersonalRecord(nextId, label, distanceValue, timeValue, dateValue, lieu.trim()))
                    }
                },
            ) { Text("Enregistrer le record") }
        }
    }
}

/* ---------- Mode édition ---------- */

@Composable
fun ProfilEditCard(
    profil: Profil,
    onSave: (Profil) -> Unit,
    onCancel: () -> Unit,
) {
    // Brouillon local : le profil réel n'est modifié qu'au clic sur « Enregistrer »
    var name by remember { mutableStateOf(profil.name) }
    var age by remember { mutableStateOf(profil.age.toString()) }
    var vma by remember { mutableStateOf(profil.vma.toString()) }

    val ageValue = age.toIntOrNull()
    val vmaValue = vma.replace(',', '.').toDoubleOrNull()

    val nameOk = name.isNotBlank()
    val ageOk = ageValue != null && ageValue in 10..100
    val vmaOk = vmaValue != null && vmaValue in 8.0..30.0

    SectionCard(title = "Modifier mon profil", modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nom") },
                isError = !nameOk,
                supportingText = { if (!nameOk) Text("Le nom ne peut pas être vide") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = age,
                onValueChange = { age = it },
                label = { Text("Âge") },
                isError = !ageOk,
                supportingText = { if (!ageOk) Text("Entre 10 et 100") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = vma,
                onValueChange = { vma = it },
                label = { Text("VMA (km/h)") },
                isError = !vmaOk,
                supportingText = { if (!vmaOk) Text("Entre 8 et 30") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onCancel) { Text("Annuler") }
                Button(
                    enabled = nameOk && ageOk && vmaOk,
                    onClick = {
                        if (ageValue != null && vmaValue != null) {
                            onSave(profil.copy(name = name.trim(), age = ageValue, vma = vmaValue))
                        }
                    },
                ) { Text("Enregistrer") }
            }
        }
    }
}