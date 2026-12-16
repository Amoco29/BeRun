package berun

import java.time.LocalDate
import kotlin.math.roundToInt

enum class SessionType { ENDURANCE, SEUIL, SORTIE_LONGUE }

/** 5.5 -> "5:30" (min/km décimal -> min:sec) */
fun formatPace(minPerKm: Double): String {
    val totalSec = (minPerKm * 60).roundToInt()
    return "%d:%02d".format(totalSec / 60, totalSec % 60)
}

data class Run(
    val id: Int,
    val titre: String,
    val date: LocalDate,
    val distanceKm: Double,
    val durationMin: Int,
    val note: String = "",
    val type: SessionType = SessionType.ENDURANCE,
    // Détails ajoutés par le coureur dans le journal de bord
    val ressenti: Int? = null,        // 1 (très mauvais) à 5 (excellent)
    val effort: Int? = null,          // 1 (très facile) à 10 (maximal)
    val chaussures: String = "",
    val imagePath: String? = null,    // image du parcours choisie sur le disque
) {
    val paceMinPerKm: Double get() = durationMin / distanceKm
    val paceLabel: String get() = "${formatPace(paceMinPerKm)} /km"
}

data class PlannedSession(
    val day: LocalDate,
    val type: SessionType,
    val description: String,
    val targetKm: Double,
    val done: Boolean = false,
    val locked: Boolean = false,
    val runId: Int? = null,   // course créée quand la séance est faite
    val gpxPath: String? = null,   // itinéraire prévu pour la séance
)

/** Bornes en min/km (décimal) : pace1 = côté lent, pace2 = côté rapide */
data class ZoneAllure(
    val pace1: Double,
    val pace2: Double,
)

data class ZoneFc(
    val fc1: Int,
    val fc2: Int,
)

data class Profil(
    val name: String,
    val age: Int,
    val palmares: List<PersonalRecord>,
    val zonesAllure: List<ZoneAllure>,
    val zonesFc: List<ZoneFc>,
    val vma: Double,
)

data class PersonalRecord(
    val id: Int,
    val label: String,        // "10 km"
    val distanceKm: Double,
    val timeSec: Int,
    val date: LocalDate,
    val lieu: String = "",
) {
    val paceMinPerKm: Double get() = timeSec / 60.0 / distanceKm
    val paceLabel: String get() = "${formatPace(paceMinPerKm)} /km"
}

/* ---------- Utilitaires temps / date ---------- */

/** pace(5, 30) -> 5.5 (min/km décimal) */
fun pace(min: Int, sec: Int): Double = min + sec / 60.0

/** 2315 -> "38:35", 5158 -> "1:25:58" */
fun formatDuration(totalSec: Int): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** "38:35" ou "1:25:58" -> secondes ; null si le texte est invalide */
fun parseDuration(text: String): Int? {
    val parts = text.trim().split(":").map { it.toIntOrNull() ?: return null }
    if (parts.any { it < 0 }) return null
    return when (parts.size) {
        2 -> if (parts[1] in 0..59) parts[0] * 60 + parts[1] else null
        3 -> if (parts[1] in 0..59 && parts[2] in 0..59) parts[0] * 3600 + parts[1] * 60 + parts[2] else null
        else -> null
    }
}

/** "2026-04-05" -> LocalDate ; null si invalide */
fun parseDate(text: String): LocalDate? =
    runCatching { LocalDate.parse(text.trim()) }.getOrNull()

/** Échange les séances de deux jours (un jour sans séance = repos). */
fun swapDays(sessions: List<PlannedSession>, a: LocalDate, b: LocalDate): List<PlannedSession> {
    val sa = sessions.find { it.day == a }
    val sb = sessions.find { it.day == b }
    val others = sessions.filter { it.day != a && it.day != b }
    return others + listOfNotNull(sa?.copy(day = b), sb?.copy(day = a))
}

/** Ce que le coureur a réellement fait quand il coche « Séance faite » */
data class Performed(val distanceKm: Double, val durationMin: Int)

/**
 * Enregistre une séance et garde les courses cohérentes :
 * - « faite » : crée la course à la date de la séance (ou met à jour celle déjà liée)
 * - « plus faite » : supprime la course liée
 */
fun applySessionSave(
    runs: List<Run>,
    sessions: List<PlannedSession>,
    day: LocalDate,
    session: PlannedSession,
    performed: Performed?,
): Pair<List<Run>, List<PlannedSession>> {
    val oldRunId = sessions.find { it.day == day }?.runId
    val titre = session.description.ifBlank { session.type.label() }

    val (newRuns, runId) = when {
        performed != null && oldRunId != null && runs.any { it.id == oldRunId } ->
            runs.map {
                if (it.id == oldRunId) {
                    it.copy(
                        titre = titre,
                        date = day,
                        distanceKm = performed.distanceKm,
                        durationMin = performed.durationMin,
                        type = session.type,
                    )
                } else it
            } to oldRunId
        performed != null -> {
            val id = (runs.maxOfOrNull { it.id } ?: 0) + 1
            (runs + Run(id, titre, day, performed.distanceKm, performed.durationMin, type = session.type)) to id
        }
        oldRunId != null -> runs.filter { it.id != oldRunId } to null
        else -> runs to null
    }

    return newRuns.sortedByDescending { it.date } to
            (sessions.filter { it.day != day } + session.copy(runId = runId))
}

/** Quand une séance faite change de jour (glisser-déposer), sa course la suit */
fun syncRunDates(runs: List<Run>, sessions: List<PlannedSession>): List<Run> =
    runs.map { r -> sessions.find { it.runId == r.id }?.let { r.copy(date = it.day) } ?: r }
        .sortedByDescending { it.date }

/** Chiffres du « Résumé de la semaine » */
data class WeekStats(
    val km: Double,
    val runCount: Int,
    val totalMin: Int,
    val avgPaceMinPerKm: Double?,
    val plannedKm: Double,
    val doneSessions: Int,
    val plannedSessions: Int,
)

fun weekStats(runs: List<Run>, sessions: List<PlannedSession>, weekStart: LocalDate): WeekStats {
    val weekEnd = weekStart.plusDays(6)
    val weekRuns = runs.filter { !it.date.isBefore(weekStart) && !it.date.isAfter(weekEnd) }
    val km = weekRuns.sumOf { it.distanceKm }
    val totalMin = weekRuns.sumOf { it.durationMin }
    return WeekStats(
        km = km,
        runCount = weekRuns.size,
        totalMin = totalMin,
        avgPaceMinPerKm = if (km > 0) totalMin / km else null,
        plannedKm = sessions.sumOf { it.targetKm },
        doneSessions = sessions.count { it.done },
        plannedSessions = sessions.size,
    )
}

/* ---------- Journal de bord ---------- */

/** Un critère à null n'est pas appliqué. Les bornes sont incluses. */
data class RunFilter(
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val minKm: Double? = null,
    val maxKm: Double? = null,
    val type: SessionType? = null,
)

fun filterRuns(runs: List<Run>, f: RunFilter): List<Run> =
    runs.filter { r ->
        (f.from == null || !r.date.isBefore(f.from)) &&
            (f.to == null || !r.date.isAfter(f.to)) &&
            (f.minKm == null || r.distanceKm >= f.minKm) &&
            (f.maxKm == null || r.distanceKm <= f.maxKm) &&
            (f.type == null || r.type == f.type)
    }.sortedByDescending { it.date }

/** Lundi de la semaine qui contient la date */
fun mondayOf(date: LocalDate): LocalDate = date.minusDays(date.dayOfWeek.value - 1L)

/* ---------- Données fictives ---------- */

val sampleRuns = listOf(
    Run(1, "Brest", LocalDate.of(2026, 12, 3), 8.61, 49),
    Run(2, "Brest", LocalDate.of(2026, 12, 2), 5.29, 34),
    Run(3, "Brest", LocalDate.of(2026, 11, 30), 13.61, 72),
    Run(4, "Trail Saint-Renan", LocalDate.of(2026, 11, 22), 23.82, 131, type = SessionType.SORTIE_LONGUE),
    Run(5, "Brest", LocalDate.of(2026, 11, 19), 17.69, 88),
)


val sampleRecords = listOf(
    PersonalRecord(1, "10 km", 10.0, 38 * 60 + 35, LocalDate.of(2026, 4, 5), "Landerneau"),
)

// Semaine d'exemple : du lundi 30 novembre au dimanche 6 décembre 2026
val sampleWeekStart: LocalDate = LocalDate.of(2026, 11, 30)

val samplePlannedSessions = listOf(
    PlannedSession(LocalDate.of(2026, 11, 30), SessionType.ENDURANCE, "Footing 45'", 8.0),
    PlannedSession(LocalDate.of(2026, 12, 1), SessionType.ENDURANCE, "Footing facile", 10.0),
    PlannedSession(LocalDate.of(2026, 12, 3), SessionType.SEUIL, "2x(7x300)", 12.0),
    PlannedSession(LocalDate.of(2026, 12, 5), SessionType.SORTIE_LONGUE, "5/4/1/4/1/5/2", 22.0),
)

val sampleProfil = Profil(
    name = "Ilann",
    age = 22,
    palmares = sampleRecords,
    zonesAllure = listOf(
        ZoneAllure(pace(6, 30), pace(5, 5)),   // Z1 récupération
        ZoneAllure(pace(5, 5), pace(4, 30)),   // Z2 endurance fondamentale
        ZoneAllure(pace(4, 30), pace(4, 5)),   // Z3 tempo
        ZoneAllure(pace(4, 5), pace(3, 50)),   // Z4 seuil (allure seuil COROS : 3:57)
        ZoneAllure(pace(3, 50), pace(3, 25)),  // Z5 VO2max / VMA
    ),
    zonesFc = listOf(                          // placeholders : FC max inconnue
        ZoneFc(120, 135),
        ZoneFc(135, 150),
        ZoneFc(150, 162),
        ZoneFc(162, 174),
        ZoneFc(174, 188),
    ),
    vma = 18.6,                                // estimation : VO2max 65 / 3,5
)