package berun

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.io.File
import java.time.LocalDate
import kotlinx.io.files.Path
import org.maplibre.compose.map.DefaultMapRuntime
import org.maplibre.compose.desktop.ProvideMapPresentationHost
import org.maplibre.compose.desktop.rememberAwtComposeMapPresentationHost
import kotlin.text.format

/* ---------- Navigation ---------- */

enum class Destination(val label: String) {
    Accueil("Accueil"),
    MaSemaine("Ma semaine"),
    Itineraire("Générer un itinéraire"),
    Journal("Journal de bord"),
    Profil("Profil"),
    Parametres("Paramètres"),
}

/* ---------- Point d'entrée desktop ---------- */

fun main() {
    // À faire AVANT l'affichage de la première carte
    val dossier = File(System.getProperty("user.home"), ".berun").apply { mkdirs() }
    DefaultMapRuntime.configure {
        cacheFile = Path(File(dossier, "carte-cache.db").absolutePath)
    }

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "RunCoach – maquette",
            state = rememberWindowState(size = DpSize(1280.dp, 800.dp)),
        ) {
            // La carte dessine avec le contexte graphique de la fenêtre
            ProvideMapPresentationHost(rememberAwtComposeMapPresentationHost(window)) {
                AppTheme { MainScreen() }
            }
        }
    }
}

/* ---------- Écran principal : sidebar + contenu ---------- */

@Composable
fun MainScreen() {
    var current by remember { mutableStateOf(Destination.Accueil) }
    var runs by remember { mutableStateOf(sampleRuns) }
    var profil by remember { mutableStateOf(sampleProfil) }
    var addingRun by remember { mutableStateOf(false) }
    var sessions by remember { mutableStateOf(samplePlannedSessions) }
    var editingDay by remember { mutableStateOf<LocalDate?>(null) }
    val scope = rememberCoroutineScope()
    val routeState = remember {
        RouteState(scope, System.getenv("ORS_API_KEY")) { endurancePace(profil) }
    }
    val mapMemory = remember { MapMemory() }

    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            Sidebar(current = current, onSelect = { current = it })

            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                when (current) {
                    Destination.Accueil -> HomeContent(
                        runs = runs,
                        sessions = sessions,
                        weekStart = sampleWeekStart,
                        onAddRunClick = { addingRun = true },
                        onGenerateRouteClick = { current = Destination.Itineraire },
                    )
                    Destination.Itineraire -> RouteScreen(
                        state = routeState,
                        mapMemory = mapMemory,
                        sessions = sessions,
                        onAttachRoute = { day, path ->
                            sessions = sessions.map { if (it.day == day) it.copy(gpxPath = path) else it }
                        },
                    )
                    Destination.MaSemaine -> WeekScreen(
                        sessions = sessions,
                        weekStart = sampleWeekStart,
                        onSessionsChange = { newSessions ->
                            sessions = newSessions
                            runs = syncRunDates(runs, newSessions)   // une séance faite déplacée emmène sa course
                        },
                        onEditDay = { editingDay = it },
                        onShowRoute = { file ->
                            routeState.importGpx(file)
                            current = Destination.Itineraire
                        },
                    )
                    Destination.Journal -> JournalScreen(
                        runs = runs,
                        onRunChange = { changed -> runs = runs.map { if (it.id == changed.id) changed else it } },
                        onAddRunClick = { addingRun = true },
                    )
                    Destination.Profil -> ProfilScreen(
                        profil = profil,
                        onSave = { profil = it },
                    )
                    else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("${current.label} : à venir")
                    }
                }
            }
        }

        // Pop-up au premier plan : le reste de la page reste visible derrière
        if (addingRun) {
            PopupCard(title = "Ajouter une course", onDismiss = { addingRun = false }) {
                AddRunForm(
                    nextId = (runs.maxOfOrNull { it.id } ?: 0) + 1,
                    onSave = { run ->
                        runs = (runs + run).sortedByDescending { r -> r.date }
                        addingRun = false
                    },
                    onCancel = { addingRun = false },
                )
            }
        }

        // Pop-up de modification de la séance d'un jour (double-clic sur un jour de « Ma semaine »)
        editingDay?.let { day ->
            PopupCard(title = "Séance du ${dayLabel(day)}", onDismiss = { editingDay = null }) {
                val existing = sessions.find { it.day == day }
                SessionForm(
                    existing = existing,
                    day = day,
                    linkedRun = existing?.runId?.let { id -> runs.find { it.id == id } },
                    onSave = { session, performed ->
                        val (newRuns, newSessions) = applySessionSave(runs, sessions, day, session, performed)
                        runs = newRuns
                        sessions = newSessions
                        editingDay = null
                    },
                    onDelete = {
                        sessions = sessions.filter { it.day != day }
                        editingDay = null
                    },
                    onCancel = { editingDay = null },
                )
            }
        }
    }
}

/* ---------- Conteneur 1 : barre latérale ---------- */

@Composable
fun Sidebar(current: Destination, onSelect: (Destination) -> Unit) {
    PermanentDrawerSheet(Modifier.width(240.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "RunCoach",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(16.dp),
            )
            Destination.entries.forEach { dest ->
                NavigationDrawerItem(
                    label = { Text(dest.label) },
                    selected = dest == current,
                    onClick = { onSelect(dest) },
                )
            }
        }
    }
}

/* ---------- Page Accueil ---------- */

@Composable
fun HomeContent(
    runs: List<Run>,
    sessions: List<PlannedSession>,
    weekStart: LocalDate,
    onAddRunClick: () -> Unit,
    onGenerateRouteClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(35.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Conteneur 2 : en-tête
        HomeHeader(onGenerateRouteClick)

        // Conteneurs 3 + 4 : séance suggérée (large) | résumé de la semaine (étroit)
        Row(
            Modifier.fillMaxWidth().height(280.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            SuggestedSessionCard(Modifier.weight(2f).fillMaxHeight())
            WeekSummaryCard(stats = weekStats(runs, sessions, weekStart), modifier = Modifier.weight(1f).fillMaxHeight())
        }

        // Conteneur 5 : bandeau des 7 jours de la semaine
        WeekStripCard(sessions = sessions, weekStart = weekStart, modifier = Modifier.fillMaxWidth())

        // Conteneur 6 : dernières courses

        RecentRunsCard(runs = runs, onAddClick = onAddRunClick, modifier = Modifier.fillMaxWidth())

    }
}

/* ---------- Conteneur 2 : en-tête ---------- */

@Composable
fun HomeHeader(onGenerateRouteClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text("Bonjour", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Voici ta semaine en un coup d'œil",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(onClick = onGenerateRouteClick) {
            Text("Générer un itinéraire")
        }
    }
}

/* ---------- Conteneur 3 : séance suggérée ---------- */

@Composable
fun SuggestedSessionCard(modifier: Modifier = Modifier) {
    SectionCard(title = "Séance suggérée", modifier = modifier) {
        PlaceholderBox("Type de séance, distance, allure cible, boutons « Voir l'itinéraire » / « Marquer faite »")
    }
}

/* ---------- Conteneur 4 : résumé de la semaine ---------- */

@Composable
fun WeekSummaryCard(stats: WeekStats, modifier: Modifier = Modifier) {
    SectionCard(title = "Résumé de la semaine", modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("%.1f km".format(stats.km), style = MaterialTheme.typography.headlineMedium)

            if (stats.plannedKm > 0) {
                LinearProgressIndicator(
                    progress = { (stats.km / stats.plannedKm).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "sur %.1f km prévus".format(stats.plannedKm),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val courses = if (stats.runCount > 1) "courses" else "course"
            Text("${stats.runCount} $courses · %d h %02d".format(stats.totalMin / 60, stats.totalMin % 60))
            Text(
                "Allure moyenne : " + (stats.avgPaceMinPerKm?.let { "${formatPace(it)} /km" } ?: "–"),
            )
            Text("Plan : ${stats.doneSessions} / ${stats.plannedSessions} séances faites")
        }
    }
}

/* ---------- Conteneur 5 : bandeau semaine ---------- */

@Composable
fun WeekStripCard(
    sessions: List<PlannedSession>,
    weekStart: LocalDate,
    modifier: Modifier = Modifier,
) {
    SectionCard(title = "Ma semaine", modifier = modifier) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            (0..6).map { weekStart.plusDays(it.toLong()) }.forEach { day ->
                val session = sessions.find { it.day == day }
                OutlinedCard(Modifier.weight(1f).height(110.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(dayLabel(day), fontWeight = FontWeight.Bold)
                        if (session == null) {
                            Text(
                                "Repos",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Spacer(
                                    Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(session.type.color()),
                                )
                                Text(session.type.label(), style = MaterialTheme.typography.bodySmall)
                            }
                            Text("${session.targetKm} km", style = MaterialTheme.typography.bodySmall)
                            if (session.done) Text("Faite ✓", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

/* ---------- Conteneur 6 : dernières courses → voir RecentRun.kt ---------- */

/* ---------- Briques réutilisables ---------- */

@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.animateContentSize(animationSpec = tween(250)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** Carte en pop-up : fond assombri, le reste de la page reste visible derrière. Échap ou clic à côté = fermer. */
@Composable
fun PopupCard(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    // Animation d'ouverture : le fond s'assombrit et la carte grossit
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val t by animateFloatAsState(if (shown) 1f else 0f, animationSpec = tween(220), label = "popup")

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f * t))
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    onDismiss()
                    true
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier
                .width(520.dp)
                .heightIn(max = 720.dp)
                .graphicsLayer {
                    scaleX = 0.9f + 0.1f * t
                    scaleY = 0.9f + 0.1f * t
                    alpha = t
                }
                // absorbe les clics pour ne pas fermer la pop-up quand on clique dedans
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                content()
            }
        }
    }
}

@Composable
fun PlaceholderBox(hint: String) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(top = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        OutlinedCard(
            Modifier.fillMaxWidth().fillMaxHeight(),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}