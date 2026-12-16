package berun

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.text.format

/* ---------- Page « Générer un itinéraire » : critères à gauche, carte à droite ---------- */

@Composable
fun RouteScreen(
    state: RouteState,
    mapMemory: MapMemory,
    sessions: List<PlannedSession>,
    onAttachRoute: (LocalDate, String) -> Unit,
) {
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Générer un itinéraire", style = MaterialTheme.typography.headlineSmall)
            SessionShortcuts(state, sessions)
            CriteriaForm(state)
            GenerationStatus(state)
            state.shown?.let {
                ProposalCard(state, it)
                AttachToSession(state, sessions, onAttachRoute)
            }
            TextButton(
                onClick = { chooseGpx(save = false)?.let(state::importGpx) },
                enabled = !state.loading,
            ) { Text("Importer un GPX") }
        }

        RouteMap(
            route = state.shown,
            start = state.start,
            memory = mapMemory,
            onClick = { if (!state.loading) state.start = it },
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
}

/** Un clic reprend les critères d'une séance de la semaine qui reste à faire */
@Composable
private fun SessionShortcuts(state: RouteState, sessions: List<PlannedSession>) {
    val todo = sessions.filter { !it.done }.sortedBy { it.day }
    if (todo.isEmpty()) return

    Column {
        Text("Partir d'une séance prévue", style = MaterialTheme.typography.labelLarge)
        todo.forEach { session ->
            FilterChip(
                selected = state.objectif == Objectif.DISTANCE && state.distanceText == session.targetKm.toString() &&
                    state.fewTurns == (session.type == SessionType.SEUIL),
                onClick = { state.prefill(session) },
                enabled = !state.loading,
                label = { Text("${dayLabel(session.day)} · ${session.type.label()} · ${session.targetKm} km") },
            )
        }
    }
}

@Composable
private fun CriteriaForm(state: RouteState) {
    val start = state.start
    Text("Départ", style = MaterialTheme.typography.labelLarge)
    Text(
        if (start == null) "Clique sur la carte pour placer le départ."
        else "%.4f, %.4f · clique ailleurs pour le déplacer".format(start.lat, start.lon),
        style = MaterialTheme.typography.bodyMedium,
    )

    // Entrée lance la génération depuis les deux champs
    val enter = KeyboardActions(onDone = { state.generate() })
    val options = KeyboardOptions(imeAction = ImeAction.Done)

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Objectif.DISTANCE to "Distance", Objectif.DUREE to "Durée").forEach { (value, label) ->
            FilterChip(
                selected = state.objectif == value,
                onClick = { state.objectif = value },
                enabled = !state.loading,
                label = { Text(label) },
            )
        }
    }

    val byTime = state.objectif == Objectif.DUREE
    val km = state.distanceKm
    OutlinedTextField(
        value = if (byTime) state.durationText else state.distanceText,
        onValueChange = { if (byTime) state.durationText = it else state.distanceText = it },
        label = { Text(if (byTime) "Durée (minutes)" else "Distance (km)") },
        isError = km == null,
        supportingText = {
            when {
                byTime && km != null -> Text("≈ %.1f km en footing à %s /km".format(km, formatPace(state.pace)))
                byTime -> Text("Minutes entières, soit entre 1 et 50 km")
                km == null -> Text("Entre 1 et 50")
            }
        },
        enabled = !state.loading,
        singleLine = true,
        keyboardOptions = options,
        keyboardActions = enter,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = state.ascentText,
        onValueChange = { state.ascentText = it },
        label = { Text("Dénivelé positif (m), facultatif") },
        isError = !state.ascentValid,
        supportingText = {
            Text(if (state.ascentValid) "Approximatif : la boucle la plus proche est retenue" else "Entier entre 0 et 3000")
        },
        enabled = !state.loading,
        singleLine = true,
        keyboardOptions = options,
        keyboardActions = enter,
        modifier = Modifier.fillMaxWidth(),
    )

    FilterChip(
        selected = state.fewTurns,
        onClick = { state.fewTurns = !state.fewTurns },
        enabled = !state.loading,
        label = { Text("Peu de virages") },
    )

    Button(
        onClick = state::generate,
        enabled = state.hasApiKey && state.request != null && !state.loading,
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Générer une boucle") }
}

@Composable
private fun GenerationStatus(state: RouteState) {
    if (!state.hasApiKey) {
        Text(
            "Génération indisponible : définis la variable d'environnement ORS_API_KEY, puis relance " +
                "l'application. L'import GPX fonctionne sans clé.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (state.loading) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Recherche de boucles…", Modifier.weight(1f).padding(top = 12.dp))
            TextButton(onClick = state::cancel) { Text("Annuler") }
        }
    }
    state.message?.let {
        Text(
            it.text,
            style = MaterialTheme.typography.bodySmall,
            color = if (it.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
    }
}

/** Le parcours affiché : chiffres obtenus, écart à la demande, actions */
@Composable
private fun ProposalCard(state: RouteState, parcours: Parcours) {
    val wanted = state.generatedFor
    val generated = wanted != null

    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (generated) "Proposition ${state.index + 1} sur ${state.proposals.size}" else parcours.name,
                style = MaterialTheme.typography.titleMedium,
            )
            val gapKm = wanted?.let { " (%+.1f km)".format(parcours.distanceM / 1000 - it.distanceKm) } ?: ""
            Text("Distance : %.1f km".format(parcours.distanceM / 1000) + gapKm)

            val ascent = parcours.ascentM?.roundToInt()
            val gapAscent = if (ascent != null && wanted?.ascentM != null) " (%+d m)".format(ascent - wanted.ascentM) else ""
            Text("D+ : " + (ascent?.let { "$it m$gapAscent" } ?: "inconnu"))
            val turns = remember(parcours) { turnsPerKm(parcours.points) }
            Text("Virages : %.1f par km".format(turns))
            Text("Durée estimée : %.0f min en footing".format(parcours.distanceM / 1000 * state.pace))

            if (generated) {
                val outdated = state.request != wanted
                if (outdated) {
                    Text("Critères modifiés : relance la génération.", style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = { chooseGpx(save = true)?.let(state::save) },
                    enabled = !state.loading,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Garder ce parcours") }
                OutlinedButton(
                    onClick = state::nextProposal,
                    enabled = !outdated && !state.loading,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Autre proposition") }
            }
        }
    }
}

/** Relie le parcours affiché à une séance de la semaine */
@Composable
private fun AttachToSession(
    state: RouteState,
    sessions: List<PlannedSession>,
    onAttachRoute: (LocalDate, String) -> Unit,
) {
    if (sessions.isEmpty()) return
    var open by remember { mutableStateOf(false) }

    Box {
        OutlinedButton(
            onClick = { open = true },
            enabled = !state.loading,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Associer à une séance") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            sessions.sortedBy { it.day }.forEach { session ->
                val replaces = if (session.gpxPath != null) " (remplace l'itinéraire)" else ""
                DropdownMenuItem(
                    text = { Text("${dayLabel(session.day)} · ${session.type.label()}$replaces") },
                    onClick = {
                        open = false
                        val folder = File(System.getProperty("user.home"), ".berun/parcours")
                        // L'heure rend le nom unique : une ancienne trace n'est jamais écrasée
                        val name = "seance-${session.day}-${System.currentTimeMillis()}"
                        state.attach(folder, name, dayLabel(session.day)) { onAttachRoute(session.day, it) }
                    },
                )
            }
        }
    }
}

/** Sélecteur de fichiers du système ; null si l'utilisateur annule */
fun chooseGpx(save: Boolean): File? {
    val dialog = FileDialog(
        null as Frame?,
        if (save) "Garder le parcours" else "Importer un GPX",
        if (save) FileDialog.SAVE else FileDialog.LOAD,
    )
    dialog.file = if (save) "parcours.gpx" else "*.gpx"   // filtre sous Windows
    if (!save) dialog.setFilenameFilter { _, name -> name.endsWith(".gpx", ignoreCase = true) }
    dialog.isVisible = true                               // bloque jusqu'à la fermeture
    return dialog.files.firstOrNull()
}
