package berun

import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/* ---------- Demande et résultat ---------- */

data class LoopRequest(
    val start: GeoPoint,
    val distanceKm: Double,
    val ascentM: Int?,
    val fewTurns: Boolean = false,
)

sealed interface LoopResult {
    /** Boucles classées de la plus proche à la moins proche des critères */
    data class Found(val loops: List<Parcours>) : LoopResult
    data object NoResult : LoopResult
    data class Failure(val message: String) : LoopResult
}

/** Écart relatif aux critères : plus c'est petit, mieux c'est */
fun loopScore(loop: Parcours, request: LoopRequest): Double {
    val targetM = request.distanceKm * 1000
    var score = abs(loop.distanceM - targetM) / targetM
    val wanted = request.ascentM
    val got = loop.ascentM
    if (wanted != null && got != null) score += abs(got - wanted) / max(wanted, 50)
    // 2 virages de plus par km pèsent autant que 10 % d'écart sur la distance
    if (request.fewTurns) score += turnsPerKm(loop.points) / 20
    return score
}

/* ---------- Format des échanges avec OpenRouteService ---------- */

fun orsBody(request: LoopRequest, seed: Int): String = buildJsonObject {
    putJsonArray("coordinates") {
        addJsonArray { add(request.start.lon); add(request.start.lat) }
    }
    put("elevation", true)
    putJsonObject("options") {
        putJsonObject("round_trip") {
            put("length", (request.distanceKm * 1000).toInt())
            put("points", 4)
            put("seed", seed)
        }
    }
}.toString()

/** Réponse GeoJSON -> parcours ; null si elle ne contient pas de boucle exploitable */
fun parseOrsLoop(body: String): Parcours? {
    val feature = Json.parseToJsonElement(body).jsonObject["features"]?.jsonArray?.firstOrNull()?.jsonObject
        ?: return null
    val coordinates = feature["geometry"]?.jsonObject?.get("coordinates")?.jsonArray ?: return null
    val points = coordinates.map { c ->
        val values = c.jsonArray.map { it.jsonPrimitive.doubleOrNull ?: return null }
        if (values.size < 2) return null
        GeoPoint(lat = values[1], lon = values[0], ele = values.getOrNull(2))
    }
    if (points.size < 2) return null

    val properties = feature["properties"] as? JsonObject
    val distance = (properties?.get("summary") as? JsonObject)?.number("distance") ?: trackLength(points)
    val ascent = properties?.number("ascent") ?: totalAscent(points)
    return Parcours("Boucle", points, distance, ascent)
}

private fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

/** Code d'erreur interne d'ORS, s'il y en a un */
private fun orsErrorCode(body: String): Int? = runCatching {
    Json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("code")?.jsonPrimitive?.intOrNull
}.getOrNull()

/* ---------- Appels réseau ---------- */

private const val ORS_URL = "https://api.heigit.org/openrouteservice/v2/directions/foot-walking/geojson"

class OrsClient(private val apiKey: String, private val url: String = ORS_URL) {

    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

    private class NoRoute : Exception()
    private class ApiError(message: String) : Exception(message)

    /**
     * Génère plusieurs boucles (ORS ne permet pas de demander un dénivelé : on en génère
     * plusieurs et on classe). Annuler la coroutine interrompt la requête en cours.
     */
    suspend fun generateLoops(request: LoopRequest, firstSeed: Int): LoopResult {
        // Plus de choix quand il faut départager sur le dénivelé ou les virages
        val count = if (request.ascentM == null && !request.fewTurns) 3 else 5
        val loops = mutableListOf<Parcours>()
        var error: String? = null

        for (seed in firstSeed until firstSeed + count) {
            try {
                loops += fetchLoop(request, seed)
            } catch (e: NoRoute) {
                continue   // cette direction ne donne rien, une autre peut marcher
            } catch (e: ApiError) {
                error = e.message
                break      // clé, quota, serveur : inutile d'insister
            } catch (e: IOException) {
                error = "Connexion à OpenRouteService impossible. Vérifie ta connexion Internet, puis réessaie."
                break
            } catch (e: IllegalArgumentException) {
                error = "Réponse d'OpenRouteService illisible. Réessaie dans un instant."
                break
            }
        }

        return when {
            loops.isNotEmpty() -> LoopResult.Found(loops.sortedBy { loopScore(it, request) })
            error != null -> LoopResult.Failure(error)
            else -> LoopResult.NoResult
        }
    }

    private suspend fun fetchLoop(request: LoopRequest, seed: Int): Parcours {
        val httpRequest = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(30))
            .header("Authorization", apiKey)
            .header("Content-Type", "application/json; charset=utf-8")
            .header("Accept", "application/geo+json")
            .POST(HttpRequest.BodyPublishers.ofString(orsBody(request, seed)))
            .build()

        // Hors du thread d'interface, et interruptible par « Annuler »
        val response = runInterruptible(Dispatchers.IO) {
            http.send(httpRequest, HttpResponse.BodyHandlers.ofString())
        }

        val status = response.statusCode()
        if (status == 200) return parseOrsLoop(response.body()) ?: throw NoRoute()
        // 2009 : pas de route trouvée ; 2010 : aucun chemin près du départ
        if (orsErrorCode(response.body()) in setOf(2009, 2010)) throw NoRoute()
        throw ApiError(
            when (status) {
                401 -> "Clé refusée. Vérifie la variable ORS_API_KEY, puis relance l'application."
                403 -> "Accès refusé : clé invalide ou quota du jour atteint."
                429 -> "Trop de demandes. Patiente une minute, puis réessaie."
                else -> "OpenRouteService a répondu une erreur ($status). Réessaie plus tard."
            },
        )
    }
}
