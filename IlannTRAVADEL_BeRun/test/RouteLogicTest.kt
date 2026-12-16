package berun

import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteLogicTest {

    private val gpx = """<?xml version="1.0"?><gpx><trk><trkseg>
        <trkpt lat="48.39" lon="-4.49"><ele>10</ele></trkpt>
        <trkpt lat="48.40" lon="-4.49"><ele>30</ele></trkpt>
        <trkpt lat="48.40" lon="-4.48"><ele>20</ele></trkpt>
    </trkseg></trk></gpx>"""

    private fun parse(text: String) = parseGpx(text.byteInputStream(), "essai")

    @Test
    fun litUneTraceGpx() {
        val parcours = parse(gpx)
        assertEquals(3, parcours.points.size)
        assertEquals(20.0, parcours.ascentM)
        assertTrue(parcours.distanceM in 1800.0..1900.0)
    }

    @Test
    fun refuseUnFichierSansTraceOuIllisible() {
        assertFailsWith<IllegalArgumentException> { parse("<gpx></gpx>") }
        assertFailsWith<IllegalArgumentException> { parse("bonjour") }
    }

    @Test
    fun leGpxEnregistreSeRelit() {
        val parcours = parse(gpx).copy(name = "Tour <du> port & retour")
        assertEquals(parcours.points, parse(toGpx(parcours)).points)
    }

    @Test
    fun geoJsonMetLaLongitudeAvant() {
        val json = lineGeoJson(listOf(GeoPoint(48.0, -4.0), GeoPoint(49.0, -5.0)))
        assertTrue("[[-4.0,48.0],[-5.0,49.0]]" in json)
        assertEquals(EMPTY_GEOJSON, lineGeoJson(emptyList()))
    }

    @Test
    fun litUneReponseOrs() {
        val body = """{"features":[{"geometry":{"coordinates":[[-4.49,48.39,10],[-4.48,48.40,25]]},
            "properties":{"summary":{"distance":1234.5},"ascent":15}}]}"""
        val loop = parseOrsLoop(body)!!
        assertEquals(GeoPoint(48.39, -4.49, 10.0), loop.points.first())
        assertEquals(1234.5, loop.distanceM)
        assertEquals(15.0, loop.ascentM)
        assertNull(parseOrsLoop("""{"features":[]}"""))
    }

    // Points espacés de quelques dizaines de mètres autour de Brest (est, nord en mètres)
    private fun point(x: Double, y: Double) = GeoPoint(48.39 + y / 110_540, -4.49 + x / (111_320 * 0.664))

    @Test
    fun compteLesVirages() {
        val droite = (0..40).map { point(it * 25.0, (it % 2) * 3.0) }          // léger bruit
        val coude = (0..20).map { point(it * 25.0, 0.0) } + (1..20).map { point(500.0, it * 25.0) }
        val coudeCoupe = (0..19).map { point(it * 25.0, 0.0) } + (1..20).map { point(490.0, it * 25.0) }
        val courbe = (0..360 step 2).map { point(1600 * cos(Math.toRadians(it * 1.0)), 1600 * sin(Math.toRadians(it * 1.0))) }
        assertEquals(0.0, turnsPerKm(droite))
        assertEquals(1.0, turnsPerKm(coude) * trackLength(coude) / 1000, 0.001)
        assertEquals(1.0, turnsPerKm(coudeCoupe) * trackLength(coudeCoupe) / 1000, 0.001)
        assertEquals(0.0, turnsPerKm(courbe))
    }

    @Test
    fun peuDeViragesFavoriseLeTraceDroit() {
        val droit = Parcours("a", (0..40).map { point(it * 25.0, 0.0) }, 10_000.0, null)
        val sinueux = Parcours("b", (0..40).map { point((it / 2) * 80.0, ((it + 1) / 2 % 2) * 80.0) }, 10_000.0, null)
        val request = LoopRequest(point(0.0, 0.0), 10.0, null, fewTurns = true)
        assertTrue(loopScore(droit, request) < loopScore(sinueux, request))
    }

    @Test
    fun classeParDistancePuisDenivele() {
        val request = LoopRequest(GeoPoint(48.0, -4.0), 10.0, 100)
        val proche = Parcours("a", emptyList(), 10_200.0, 110.0)
        val plate = Parcours("b", emptyList(), 10_000.0, 20.0)
        assertTrue(loopScore(proche, request) < loopScore(plate, request))
    }
}
