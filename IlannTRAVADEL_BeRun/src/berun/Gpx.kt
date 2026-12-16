package berun

import java.io.File
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.SAXException

/* ---------- Lecture GPX ---------- */

/**
 * Lit une trace (<trkpt>) ou, à défaut, un itinéraire (<rtept>).
 * Lève IllegalArgumentException avec un message affichable si le fichier ne convient pas.
 */
fun parseGpx(input: InputStream, defaultName: String): Parcours {
    val factory = DocumentBuilderFactory.newInstance()
    // Un GPX n'a pas besoin de DTD : on la refuse (protection contre les attaques XXE)
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    val document = try {
        factory.newDocumentBuilder().parse(input)
    } catch (e: SAXException) {
        throw IllegalArgumentException("Ce fichier n'est pas un GPX lisible.")
    }

    var nodes = document.getElementsByTagName("trkpt")
    if (nodes.length == 0) nodes = document.getElementsByTagName("rtept")

    val points = (0 until nodes.length).mapNotNull { i ->
        val node = nodes.item(i) as Element
        val lat = node.getAttribute("lat").toDoubleOrNull()
        val lon = node.getAttribute("lon").toDoubleOrNull()
        if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) null
        else GeoPoint(lat, lon, node.getElementsByTagName("ele").item(0)?.textContent?.trim()?.toDoubleOrNull())
    }
    require(points.size >= 2) { "Aucune trace trouvée dans ce fichier." }

    return Parcours(defaultName, points, trackLength(points), totalAscent(points))
}

fun readGpx(file: File): Parcours = file.inputStream().use { parseGpx(it, file.nameWithoutExtension) }

/* ---------- Écriture GPX ---------- */

private fun escapeXml(text: String) =
    text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

fun toGpx(parcours: Parcours): String = buildString {
    appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
    appendLine("""<gpx version="1.1" creator="BeRun" xmlns="http://www.topografix.com/GPX/1/1">""")
    appendLine("  <trk><name>${escapeXml(parcours.name)}</name><trkseg>")
    parcours.points.forEach { p ->
        val ele = p.ele?.let { "<ele>$it</ele>" } ?: ""
        appendLine("""    <trkpt lat="${p.lat}" lon="${p.lon}">$ele</trkpt>""")
    }
    appendLine("  </trkseg></trk>")
    appendLine("</gpx>")
}

fun writeGpx(file: File, parcours: Parcours) = file.writeText(toGpx(parcours), Charsets.UTF_8)
