package berun

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.maplibre.compose.camera.CameraFit
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.value.LineCap
import org.maplibre.compose.expressions.value.LineJoin
import org.maplibre.compose.interaction.ClickResult
import org.maplibre.compose.interaction.MapInteractions
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.LineLayer
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.util.DpPadding
import org.maplibre.spatialk.geojson.BoundingBox
import org.maplibre.spatialk.geojson.Position

private const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
private val Brest = GeoPoint(48.3904, -4.4861)

/** Dernière vue de la carte, pour la retrouver en revenant sur la page */
class MapMemory {
    var camera: CameraPosition? = null
    var fitted: Parcours? = null
}

private fun GeoPoint.toPosition() = Position(longitude = lon, latitude = lat)

/**
 * Seul fichier qui dépend de MapLibre : le reste de l'application ne manipule que
 * GeoPoint et Parcours.
 */
@Composable
fun RouteMap(
    route: Parcours?,
    start: GeoPoint?,
    memory: MapMemory,
    onClick: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentRoute by rememberUpdatedState(route)
    val currentStart by rememberUpdatedState(start)

    val mapState = rememberMapState(
        baseStyle = BaseStyle.Uri(STYLE_URL),
        initialCameraPosition = memory.camera ?: CameraPosition(center = Brest.toPosition(), zoom = 12.0),
    ) {
        // Les sources existent toujours : seules leurs données changent
        val line = rememberGeoJsonSource(
            GeoJsonData.JsonString(lineGeoJson(currentRoute?.points.orEmpty())),
        )
        LineLayer(
            id = "parcours",
            source = line,
            color = const(Color(0xFF1B2C6B)),
            width = const(5.dp),
            cap = const(LineCap.Round),
            join = const(LineJoin.Round),
        )
        val departure = rememberGeoJsonSource(GeoJsonData.JsonString(pointGeoJson(currentStart)))
        CircleLayer(
            id = "depart",
            source = departure,
            color = const(Color(0xFFE65100)),
            radius = const(9.dp),
            strokeColor = const(Color.White),
            strokeWidth = const(3.dp),
        )
    }

    // Cadre un nouveau parcours une seule fois
    LaunchedEffect(route) {
        if (route != null && route !== memory.fitted) {
            val box = emprise(route.points)
            mapState.animateCameraToBounds(
                boundingBox = BoundingBox(
                    southwest = Position(longitude = box.west, latitude = box.south),
                    northeast = Position(longitude = box.east, latitude = box.north),
                ),
                fit = CameraFit(fitPadding = DpPadding(left = 48.dp, top = 48.dp, right = 48.dp, bottom = 48.dp)),
            )
            memory.fitted = route
        }
    }

    DisposableEffect(mapState) {
        onDispose { memory.camera = mapState.cameraPosition }
    }

    MaplibreMap(
        modifier = modifier,
        state = mapState,
        interactions = MapInteractions {
            callbacks {
                click {
                    onEvent { event ->
                        event.position?.let { currentOnClick(GeoPoint(it.latitude, it.longitude)) }
                        ClickResult.Consume
                    }
                }
            }
        },
    )
}
