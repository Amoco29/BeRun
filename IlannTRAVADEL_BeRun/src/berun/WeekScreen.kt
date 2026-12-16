package berun

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import java.io.File
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* ---------- Libellés et couleurs des types de séance ---------- */

fun SessionType.label(): String = when (this) {
    SessionType.ENDURANCE -> "Endurance"
    SessionType.SEUIL -> "Seuil"
    SessionType.SORTIE_LONGUE -> "Sortie longue"
}

// La couleur n'est jamais seule : le libellé texte est toujours affiché à côté
fun SessionType.color(): Color = when (this) {
    SessionType.ENDURANCE -> Color(0xFF2E7D32)
    SessionType.SEUIL -> Color(0xFFE65100)
    SessionType.SORTIE_LONGUE -> Color(0xFF1B2C6B)
}

/** "Lun. 30" */
fun dayLabel(day: LocalDate): String =
    day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.FRENCH).replaceFirstChar { it.uppercase() } + " ${day.dayOfMonth}"

// Hauteur fixe : permet de retrouver la ligne sous le pointeur par simple calcul
private val RowHeight = 72.dp
private val RowGap = 8.dp

private enum class RowHighlight { None, Target, Blocked }

/* ---------- Page « Ma semaine » ---------- */

@Composable
fun WeekScreen(
    sessions: List<PlannedSession>,
    weekStart: LocalDate,
    onSessionsChange: (List<PlannedSession>) -> Unit,
    onEditDay: (LocalDate) -> Unit,
    onShowRoute: (File) -> Unit,
) {
    var editMode by remember { mutableStateOf(false) }
    var dragIndex by remember { mutableStateOf<Int?>(null) }
    var dragY by remember { mutableStateOf(0f) }
    var message by remember { mutableStateOf<String?>(null) }

    val days = remember(weekStart) { (0..6).map { weekStart.plusDays(it.toLong()) } }
    val density = LocalDensity.current
    val pitchPx = with(density) { (RowHeight + RowGap).toPx() }
    val rowPx = with(density) { RowHeight.toPx() }

    // Ligne sous une coordonnée verticale de la liste (null si on est dans l'espace entre deux lignes)
    fun rowAt(y: Float): Int? {
        val i = (y / pitchPx).toInt()
        return if (y >= 0f && i in 0..6 && y - i * pitchPx <= rowPx) i else null
    }

    // Pourquoi un déplacement est refusé (null = autorisé)
    fun problem(from: Int, to: Int): String? {
        if (from == to) return null
        if (sessions.find { it.day == days[to] }?.locked == true) return "Cette séance est verrouillée"
        return null
    }

    fun finishDrag() {
        val from = dragIndex
        if (from != null) {
            val to = (from + (dragY / pitchPx).roundToInt()).coerceIn(0, 6)
            val p = problem(from, to)
            if (to != from && p == null) {
                onSessionsChange(swapDays(sessions, days[from], days[to]))
                message = null
            } else if (p != null) {
                message = p
            }
        }
        dragIndex = null
        dragY = 0f
    }

    val di = dragIndex
    val ti = if (di != null) (di + (dragY / pitchPx).roundToInt()).coerceIn(0, 6) else null
    val liveProblem = if (di != null && ti != null) problem(di, ti) else null
    val banner = liveProblem ?: message

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Ma semaine", style = MaterialTheme.typography.headlineMedium)
            if (editMode) {
                Button(onClick = { editMode = false; dragIndex = null; dragY = 0f; message = null }) { Text("Terminer") }
            } else {
                OutlinedButton(onClick = { editMode = true }) { Text("Éditer") }
            }
        }

        Text(
            if (editMode) "Glisse une ligne par sa poignée pour déplacer la séance sur un autre jour. Double-clic pour modifier."
            else "Double-clic sur un jour pour modifier sa séance. « Éditer » active le glisser-déposer.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (banner != null) {
            Text(banner, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }

        Column(
            Modifier
                .fillMaxWidth()
                // Double-clic : modifier la séance du jour (toujours actif)
                .pointerInput(days) {
                    detectTapGestures(onDoubleTap = { offset ->
                        rowAt(offset.y)?.let { onEditDay(days[it]) }
                    })
                }
                // Glisser-déposer : seulement en mode édition
                .pointerInput(editMode, sessions) {
                    if (editMode) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val i = rowAt(offset.y)
                                val locked = i != null && sessions.find { it.day == days[i] }?.locked == true
                                if (i != null && !locked) {
                                    dragIndex = i
                                    dragY = 0f
                                    message = null
                                }
                            },
                            onDrag = { change, amount ->
                                val i = dragIndex
                                if (i != null) {
                                    change.consume()
                                    dragY = (dragY + amount.y).coerceIn(-i * pitchPx, (6 - i) * pitchPx)
                                }
                            },
                            onDragEnd = { finishDrag() },
                            onDragCancel = { dragIndex = null; dragY = 0f },
                        )
                    }
                },
            verticalArrangement = Arrangement.spacedBy(RowGap),
        ) {
            days.forEachIndexed { i, day ->
                val highlight = when {
                    di != null && ti != null && i == ti && ti != di ->
                        if (liveProblem == null) RowHighlight.Target else RowHighlight.Blocked
                    else -> RowHighlight.None
                }
                DayRow(
                    day = day,
                    session = sessions.find { it.day == day },
                    editMode = editMode,
                    dragging = i == di,
                    offsetY = if (i == di) dragY else 0f,
                    highlight = highlight,
                    onEdit = { onEditDay(day) },
                    onShowRoute = onShowRoute,
                )
            }
        }
    }
}

/* ---------- Une ligne = un jour ---------- */

@Composable
private fun DayRow(
    day: LocalDate,
    session: PlannedSession?,
    editMode: Boolean,
    dragging: Boolean,
    offsetY: Float,
    highlight: RowHighlight,
    onEdit: () -> Unit,
    onShowRoute: (File) -> Unit,
) {
    val borderColor = when (highlight) {
        RowHighlight.Target -> MaterialTheme.colorScheme.primary
        RowHighlight.Blocked -> MaterialTheme.colorScheme.error
        RowHighlight.None -> MaterialTheme.colorScheme.outlineVariant
    }
    val locked = session?.locked == true

    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .height(RowHeight)
            .zIndex(if (dragging) 1f else 0f)
            .offset { IntOffset(0, offsetY.roundToInt()) }
            .shadow(if (dragging) 8.dp else 0.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(if (highlight == RowHighlight.None) 1.dp else 2.dp, borderColor),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (editMode) {
                Text(
                    "≡",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (locked) 0.35f else 1f),
                )
            }

            Text(dayLabel(day), Modifier.width(80.dp), fontWeight = FontWeight.Bold)

            if (session == null) {
                Text(
                    "Repos",
                    Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Spacer(
                    Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(session.type.color()),
                )
                Column(Modifier.weight(1f)) {
                    Text("${session.type.label()} · ${session.targetKm} km", fontWeight = FontWeight.Medium)
                    if (session.description.isNotBlank()) {
                        Text(
                            session.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (session.done) Text("Faite ✓", style = MaterialTheme.typography.bodySmall)
                if (session.locked) Text("Verrouillée", style = MaterialTheme.typography.bodySmall)
            }

            session?.gpxPath?.let { path ->
                TextButton(onClick = { onShowRoute(File(path)) }) { Text("Voir l'itinéraire") }
            }

            // Alternative au double-clic, utilisable au clavier
            TextButton(onClick = onEdit) { Text(if (session == null) "Ajouter" else "Modifier") }
        }
    }
}

/** Choix du type (endurance / seuil / sortie longue), partagé par le formulaire de séance et de course */
@Composable
fun SessionTypePicker(
    label: String,
    selected: SessionType,
    onSelect: (SessionType) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SessionType.entries.forEach { t ->
                Row(
                    Modifier.selectable(selected = selected == t, role = Role.RadioButton, onClick = { onSelect(t) }),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    RadioButton(selected = selected == t, onClick = null)
                    Text(t.label())
                }
            }
        }
    }
}

/* ---------- Formulaire de séance (affiché dans la pop-up) ---------- */

@Composable
fun SessionForm(
    existing: PlannedSession?,
    day: LocalDate,
    linkedRun: Run?,
    onSave: (PlannedSession, Performed?) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    var type by remember { mutableStateOf(existing?.type ?: SessionType.ENDURANCE) }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var km by remember { mutableStateOf(existing?.targetKm?.toString() ?: "") }
    var done by remember { mutableStateOf(existing?.done ?: false) }
    var locked by remember { mutableStateOf(existing?.locked ?: false) }
    var actualKm by remember { mutableStateOf(linkedRun?.distanceKm?.toString() ?: "") }
    var actualMin by remember { mutableStateOf(linkedRun?.durationMin?.toString() ?: "") }

    var gpxPath by remember { mutableStateOf(existing?.gpxPath) }
    var gpxError by remember { mutableStateOf<String?>(null) }
    var gpxChecking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Le fichier est vérifié dès qu'il est joint, pas au moment de l'afficher
    fun attachGpx(file: File) {
        gpxChecking = true
        gpxError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { readGpx(file) } }
            result.onSuccess { gpxPath = file.absolutePath }
            result.onFailure {
                gpxError = if (it is IllegalArgumentException) it.message else "Lecture impossible. Choisis un autre fichier."
            }
            gpxChecking = false
        }
    }

    val kmValue = km.replace(',', '.').toDoubleOrNull()
    val kmOk = kmValue != null && kmValue in 0.1..100.0

    // Si la séance est faite, on demande ce qui a été réellement couru
    val actualKmValue = actualKm.replace(',', '.').toDoubleOrNull()
    val actualMinValue = actualMin.toIntOrNull()
    val actualKmOk = actualKmValue != null && actualKmValue in 0.1..300.0
    val actualMinOk = actualMinValue != null && actualMinValue in 1..1440
    val doneOk = !done || (actualKmOk && actualMinOk)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SessionTypePicker(label = "Type de séance", selected = type, onSelect = { type = it })

        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Description (facultatif)") },
            supportingText = { Text("Par exemple 2x(7x300) ou Footing 45'") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = km,
            onValueChange = { km = it },
            label = { Text("Distance cible (km)") },
            isError = km.isNotEmpty() && !kmOk,
            supportingText = { if (km.isNotEmpty() && !kmOk) Text("Entre 0,1 et 100") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            Modifier.toggleable(
                value = done,
                role = Role.Checkbox,
                onValueChange = {
                    done = it
                    if (it && actualKm.isBlank()) actualKm = km   // reprend la distance cible
                },
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(checked = done, onCheckedChange = null)
            Text("Séance faite")
        }
        AnimatedVisibility(
            visible = done,
            enter = expandVertically(tween(250)) + fadeIn(tween(250)),
            exit = shrinkVertically(tween(200)) + fadeOut(tween(200)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Cette séance sera ajoutée à tes dernières courses, à la date du jour choisi",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = actualKm,
                    onValueChange = { actualKm = it },
                    label = { Text("Distance réalisée (km)") },
                    isError = !actualKmOk,
                    supportingText = { if (!actualKmOk) Text("Entre 0,1 et 300") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = actualMin,
                    onValueChange = { actualMin = it },
                    label = { Text("Durée réalisée (minutes)") },
                    isError = !actualMinOk,
                    supportingText = { if (!actualMinOk) Text("Nombre entier de minutes, par exemple 55") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Text("Itinéraire", style = MaterialTheme.typography.labelLarge)
        gpxPath?.let { Text(File(it).name, style = MaterialTheme.typography.bodySmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { chooseGpx(save = false)?.let { attachGpx(it) } },
                enabled = !gpxChecking,
            ) { Text(if (gpxPath == null) "Joindre un GPX" else "Changer de GPX") }
            if (gpxPath != null) {
                TextButton(onClick = { gpxPath = null; gpxError = null }) { Text("Retirer") }
            }
        }
        gpxError?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        Row(
            Modifier.toggleable(value = locked, role = Role.Checkbox, onValueChange = { locked = it }),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(checked = locked, onCheckedChange = null)
            Text("Verrouillée (ne peut pas être déplacée)")
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (existing != null) {
                TextButton(onClick = onDelete) {
                    Text("Passer en repos", color = MaterialTheme.colorScheme.error)
                }
            } else {
                Spacer(Modifier.width(1.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onCancel) { Text("Annuler") }
                Button(
                    enabled = kmOk && doneOk && !gpxChecking,
                    onClick = {
                        if (kmValue != null) {
                            val performed = if (done && actualKmValue != null && actualMinValue != null) {
                                Performed(actualKmValue, actualMinValue)
                            } else null
                            onSave(
                                PlannedSession(day, type, description.trim(), kmValue, done, locked, gpxPath = gpxPath),
                                performed,
                            )
                        }
                    },
                ) { Text("Enregistrer") }
            }
        }
    }
}