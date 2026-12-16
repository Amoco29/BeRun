package berun

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Message affiché sous les boutons */
data class RouteMessage(val text: String, val isError: Boolean = false)

/** Le coureur exprime son objectif en distance ou en temps */
enum class Objectif { DISTANCE, DUREE }

/** Allure de footing (milieu de la zone 2 du profil), en min/km */
fun endurancePace(profil: Profil): Double =
    profil.zonesAllure.getOrNull(1)?.let { (it.pace1 + it.pace2) / 2 } ?: 6.0

/**
 * État de la page « Générer un itinéraire ». Créé dans MainScreen pour que le parcours,
 * les critères et une génération en cours survivent à un changement de page.
 */
class RouteState(
    private val scope: CoroutineScope,
    apiKey: String?,
    private val currentPace: () -> Double,   // lu à chaque fois : suit les modifications du profil
) {

    private val client = apiKey?.takeIf { it.isNotBlank() }?.let { OrsClient(it.trim()) }
    val hasApiKey = client != null

    // Saisie brute des critères
    var start by mutableStateOf<GeoPoint?>(null)
    var distanceText by mutableStateOf("10")
    var ascentText by mutableStateOf("")
    var objectif by mutableStateOf(Objectif.DISTANCE)
    var durationText by mutableStateOf("45")
    var fewTurns by mutableStateOf(false)

    val pace: Double get() = currentPace()

    /** Distance visée, saisie directement ou déduite de la durée ; null si hors de 1 à 50 km */
    val distanceKm: Double?
        get() = when (objectif) {
            Objectif.DISTANCE -> distanceText.replace(',', '.').toDoubleOrNull()
            Objectif.DUREE -> durationText.trim().toIntOrNull()?.let { it / pace }
        }?.takeIf { it in 1.0..50.0 }
    val ascentValid: Boolean get() = ascentText.isBlank() || ascentText.trim().toIntOrNull() in 0..3000

    /** null tant que la saisie ne permet pas de générer */
    val request: LoopRequest?
        get() {
            val s = start ?: return null
            val d = distanceKm ?: return null
            if (!ascentValid) return null
            return LoopRequest(s, d, ascentText.trim().toIntOrNull(), fewTurns)
        }

    var loading by mutableStateOf(false)
        private set
    var message by mutableStateOf<RouteMessage?>(null)
        private set

    /** Parcours dessiné sur la carte */
    var shown by mutableStateOf<Parcours?>(null)
        private set

    // Propositions reçues pour la demande [generatedFor]
    var proposals by mutableStateOf<List<Parcours>>(emptyList())
        private set
    var index by mutableStateOf(0)
        private set
    var generatedFor by mutableStateOf<LoopRequest?>(null)
        private set

    private var nextSeed = 1
    private var job: Job? = null

    /** Reprend les critères d'une séance prévue ; en seuil, on évite aussi les virages */
    fun prefill(session: PlannedSession) {
        objectif = Objectif.DISTANCE
        distanceText = session.targetKm.toString()
        fewTurns = session.type == SessionType.SEUIL
    }

    fun generate() {
        val wanted = request ?: return
        val ors = client ?: return
        if (loading) return
        loading = true
        message = null
        val seed = nextSeed
        nextSeed += 5
        job = scope.launch {
            try {
                when (val result = ors.generateLoops(wanted, seed)) {
                    is LoopResult.Found -> {
                        proposals = result.loops
                        index = 0
                        generatedFor = wanted
                        shown = result.loops.first()
                    }
                    LoopResult.NoResult -> message = RouteMessage(
                        "Aucune boucle trouvée. Déplace le départ vers une rue ou change la distance.",
                        isError = true,
                    )
                    is LoopResult.Failure -> message = RouteMessage(result.message, isError = true)
                }
            } finally {
                // Après « Annuler » puis « Générer », l'ancienne tâche ne doit pas arrêter la nouvelle
                if (job === coroutineContext[Job]) loading = false
            }
        }
    }

    fun cancel() {
        job?.cancel()
        loading = false
        message = RouteMessage("Génération annulée.")
    }

    /** Montre d'abord les boucles déjà reçues (économise le quota), puis en demande de nouvelles */
    fun nextProposal() {
        message = null
        if (index + 1 < proposals.size) {
            index++
            shown = proposals[index]
        } else {
            generate()
        }
    }

    fun importGpx(file: File) {
        if (loading) cancel()   // sinon la génération en cours remplacerait la trace demandée
        message = null
        scope.launch {
            try {
                val parcours = withContext(Dispatchers.IO) { readGpx(file) }
                shown = parcours
                proposals = emptyList()
                generatedFor = null
                message = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                message = RouteMessage(e.message ?: "Fichier GPX invalide.", isError = true)
            } catch (e: IOException) {
                message = RouteMessage("Lecture impossible. Vérifie que le fichier existe encore.", isError = true)
            }
        }
    }

    /**
     * Enregistre le parcours affiché dans [folder], puis donne le chemin à [onAttached]
     * pour le relier à une séance.
     */
    fun attach(folder: File, fileName: String, sessionLabel: String, onAttached: (String) -> Unit) {
        val parcours = shown ?: return
        scope.launch {
            message = try {
                val target = File(folder, "$fileName.gpx")
                withContext(Dispatchers.IO) {
                    folder.mkdirs()
                    writeGpx(target, parcours.copy(name = fileName))
                }
                onAttached(target.absolutePath)
                RouteMessage("Parcours associé à la séance du $sessionLabel.")
            } catch (e: IOException) {
                RouteMessage("Association impossible : le parcours n'a pas pu être enregistré.", isError = true)
            }
        }
    }

    /** « Garder ce parcours » : l'enregistre dans un fichier GPX */
    fun save(file: File) {
        val parcours = shown ?: return
        val target = if (file.extension.equals("gpx", ignoreCase = true)) file else File(file.path + ".gpx")
        scope.launch {
            message = try {
                withContext(Dispatchers.IO) { writeGpx(target, parcours.copy(name = target.nameWithoutExtension)) }
                RouteMessage("Parcours enregistré dans ${target.absolutePath}")
            } catch (e: IOException) {
                RouteMessage("Enregistrement impossible. Choisis un autre dossier.", isError = true)
            }
        }
    }
}
