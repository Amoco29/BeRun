package berun

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/* ---------- Points et parcours ---------- */

data class GeoPoint(val lat: Double, val lon: Double, val ele: Double? = null)

/** Un parcours : trace GPX importée ou boucle générée */
data class Parcours(
    val name: String,
    val points: List<GeoPoint>,
    val distanceM: Double,
    val ascentM: Double?,   // null : le fichier ne contient pas d'altitude
)

/** Distance à vol d'oiseau en mètres (formule de haversine) */
fun distanceBetween(a: GeoPoint, b: GeoPoint): Double {
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * 6_371_000.0 * asin(min(1.0, sqrt(h)))
}

fun trackLength(points: List<GeoPoint>): Double =
    points.zipWithNext { a, b -> distanceBetween(a, b) }.sum()

/**
 * Dénivelé positif. Les variations sous [seuilM] sont ignorées : l'altitude GPS est bruitée,
 * et tout additionner surestimerait beaucoup le D+.
 */
fun totalAscent(points: List<GeoPoint>, seuilM: Double = 3.0): Double? {
    val altitudes = points.mapNotNull { it.ele }
    if (altitudes.size < 2) return null
    var reference = altitudes.first()
    var total = 0.0
    for (alt in altitudes) {
        if (abs(alt - reference) >= seuilM) {
            if (alt > reference) total += alt - reference
            reference = alt
        }
    }
    return total
}

/** Rectangle qui contient tous les points, pour cadrer la carte */
data class Emprise(val west: Double, val south: Double, val east: Double, val north: Double)

fun emprise(points: List<GeoPoint>) = Emprise(
    west = points.minOf { it.lon },
    south = points.minOf { it.lat },
    east = points.maxOf { it.lon },
    north = points.maxOf { it.lat },
)

/* ---------- Virages ---------- */

/** Indices des points qui restent quand on ignore les écarts inférieurs à [toleranceM] (Douglas-Peucker) */
private fun simplify(xy: List<Pair<Double, Double>>, toleranceM: Double): List<Int> {
    val keep = sortedSetOf(0, xy.lastIndex)
    val todo = ArrayDeque(listOf(0 to xy.lastIndex))
    while (todo.isNotEmpty()) {
        val (first, last) = todo.removeLast()
        val (ax, ay) = xy[first]
        val dx = xy[last].first - ax
        val dy = xy[last].second - ay
        val length2 = dx * dx + dy * dy
        var worst = -1
        var worstDistance = toleranceM
        for (i in first + 1 until last) {
            val (px, py) = xy[i]
            val t = if (length2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / length2).coerceIn(0.0, 1.0)
            val d = hypot(px - ax - t * dx, py - ay - t * dy)
            if (d > worstDistance) { worst = i; worstDistance = d }
        }
        if (worst >= 0) {
            keep += worst
            todo += first to worst
            todo += worst to last
        }
    }
    return keep.toList()
}

/**
 * Nombre de virages d'au moins 45° par kilomètre. Les petites irrégularités du tracé sont
 * ignorées, et deux changements de cap à moins de 30 m comptent comme un seul virage.
 */
fun turnsPerKm(points: List<GeoPoint>): Double {
    val length = trackLength(points)
    if (points.size < 3 || length == 0.0) return 0.0

    // Projection locale en mètres, suffisante à l'échelle d'une sortie
    val kx = 111_320.0 * cos(Math.toRadians(points.first().lat))
    val xy = points.map { it.lon * kx to it.lat * 110_540.0 }
    val v = simplify(xy, 10.0).map { xy[it] }

    fun heading(i: Int) = Math.toDegrees(atan2(v[i + 1].second - v[i].second, v[i + 1].first - v[i].first))

    var turns = 0
    var angle = 0.0
    for (i in 1 until v.lastIndex) {
        angle += (heading(i) - heading(i - 1) + 540) % 360 - 180   // écart signé entre -180 et 180
        val nextIsClose = i + 1 < v.lastIndex && hypot(v[i + 1].first - v[i].first, v[i + 1].second - v[i].second) < 30
        if (!nextIsClose) {
            if (abs(angle) >= 45) turns++
            angle = 0.0
        }
    }
    return turns / (length / 1000)
}

/* ---------- GeoJSON (attention : longitude AVANT latitude) ---------- */

const val EMPTY_GEOJSON = """{"type":"FeatureCollection","features":[]}"""

fun lineGeoJson(points: List<GeoPoint>): String {
    if (points.size < 2) return EMPTY_GEOJSON
    val coords = points.joinToString(",") { "[${it.lon},${it.lat}]" }
    return """{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[$coords]}}"""
}

fun pointGeoJson(point: GeoPoint?): String =
    if (point == null) EMPTY_GEOJSON
    else """{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${point.lon},${point.lat}]}}"""
