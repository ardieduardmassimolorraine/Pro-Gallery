package com.progallery.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private class Feat(val icon: ImageVector, val en: String, val es: String, val moreEn: String, val moreEs: String)

private class Chapter(val en: String, val es: String, val from: Color, val to: Color, val feats: List<Feat>)

private val CHAPTERS = listOf(
    Chapter(
        "Moving around", "Cómo moverte", Color(0xFF1D4ED8), Color(0xFF3B82C4),
        listOf(
            Feat(Icons.Default.SpaceDashboard, "The bar at the bottom", "La barra de abajo", "Gallery, videos, albums, favorites and vault. You can also swipe sideways.", "Galería, videos, álbumes, favoritos y bóveda. También puedes deslizar de lado."),
            Feat(Icons.Default.GridView, "Change the look", "Cambia el diseño", "Cinema, grid, mosaic or list: one touch, right above the bar.", "Cine, cuadros, mosaico o lista: un toque, justo sobre la barra."),
            Feat(Icons.Default.Pinch, "Pinch with two fingers", "Pellizca con dos dedos", "Bigger or smaller photos and albums.", "Fotos y álbumes más grandes o más chicos."),
            Feat(Icons.Default.AutoAwesomeMotion, "Organize by swiping", "Organiza deslizando", "Left deletes, right keeps, or drop it on a folder.", "Izquierda elimina, derecha conserva, o suéltala en una carpeta."),
            Feat(Icons.Default.MoreHoriz, "Hold an album", "Mantén pulsado un álbum", "Pin it, hide it, move everything or delete it.", "Fíjalo, ocúltalo, mueve todo o elimínalo.")
        )
    ),
    Chapter(
        "Videos, like a pro", "Videos como los pro", Color(0xFF5B3DF5), Color(0xFFB13DD6),
        listOf(
            Feat(Icons.Default.ClosedCaption, "Subtitles and audio tracks", "Subtítulos y pistas de audio", "Loads your .srt, .vtt or .ass and switches language.", "Carga tu .srt, .vtt o .ass y cambia de idioma."),
            Feat(Icons.Default.ZoomIn, "Zoom with two fingers", "Zoom con dos dedos", "Then lock the frame so the video doesn't move.", "Y fija el encuadre para que no se mueva."),
            Feat(Icons.Default.Swipe, "Gestures", "Gestos", "Left: brightness. Right: volume. Bottom: move in time. Hold: 2×.", "Izquierda: brillo. Derecha: volumen. Abajo: tiempo. Mantén: 2×."),
            Feat(Icons.Default.PictureInPictureAlt, "Mini player", "Mini pantalla", "Keeps the shape of the video, vertical too.", "Con la forma del video, también vertical."),
            Feat(Icons.Default.PhotoCamera, "Save any frame", "Guarda cualquier cuadro", "And it remembers where you left long videos.", "Y recuerda dónde dejaste los videos largos.")
        )
    ),
    Chapter(
        "A photo studio inside", "Un estudio de fotos dentro", Color(0xFFE8456B), Color(0xFFF58A3C),
        listOf(
            Feat(Icons.Default.AutoAwesome, "Filters and fine adjustments", "Filtros y ajustes finos", "You see every change instantly. One touch removes them all.", "Cada cambio se ve al instante. Un toque los quita todos."),
            Feat(Icons.Default.AutoAwesomeMosaic, "Join photos", "Unir fotos", "Strips without cropping, or grids with up to 9.", "Tiras sin recortar, o cuadros de hasta 9."),
            Feat(Icons.Default.TextFields, "Text with your fingers", "Texto con los dedos", "Move, stretch and turn it.", "Muévelo, agrándalo y gíralo."),
            Feat(Icons.Default.BlurOn, "Draw and hide", "Dibuja y tapa", "Arrows, marker and a brush that pixelates faces or data.", "Flechas, resaltador y un pincel que pixela caras o datos."),
            Feat(Icons.Default.PhotoSizeSelectLarge, "Exact size", "Tamaño exacto", "Resize to the pixels you need.", "Cambia a los píxeles que necesites.")
        )
    ),
    Chapter(
        "Order in seconds", "Orden en segundos", Color(0xFF0E8F6E), Color(0xFF2AA8C4),
        listOf(
            Feat(Icons.Default.TouchApp, "Hold and drag to select", "Mantén y arrastra para elegir", "Drop them on a folder to move them.", "Suéltalas en una carpeta para moverlas."),
            Feat(Icons.Default.PushPin, "Pin folders and videos", "Fija carpetas y videos", "Yours always come first.", "Lo tuyo siempre aparece primero."),
            Feat(Icons.Default.PhotoAlbum, "Choose every cover", "Elige cada portada", "And go back to automatic whenever you like.", "Y vuelve a la automática cuando quieras."),
            Feat(Icons.Default.Search, "Search by colour, month or name", "Busca por color, mes o nombre", "Finds it in a moment.", "Lo encuentra al momento."),
            Feat(Icons.Default.ContentCopy, "Duplicates and heavy files", "Duplicados y archivos pesados", "Free up space safely: there is a trash.", "Libera espacio sin miedo: hay papelera.")
        )
    ),
    Chapter(
        "Yours, and private", "Tuya y privada", Color(0xFF23252E), Color(0xFF4A4E63),
        listOf(
            Feat(Icons.Default.Lock, "Hidden vault", "Bóveda oculta", "The Vault button in the bottom bar. PIN or fingerprint.", "El botón Bóveda de la barra de abajo. PIN o huella."),
            Feat(Icons.Default.Wallpaper, "Photo and video wallpapers", "Fondos de foto y de video", "Home, lock screen or both.", "Inicio, bloqueo o ambos."),
            Feat(Icons.Default.Computer, "Connect to your computer", "Conecta con tu computadora", "Over your Wi-Fi, no cables.", "Por tu Wi-Fi, sin cables."),
            Feat(Icons.Default.CloudOff, "Nothing leaves your phone", "Nada sale de tu teléfono", "No accounts, no ads, no paid version.", "Sin cuentas, sin anuncios, sin versión de pago.")
        )
    )
)

/** La primera vez (y desde Ajustes): todo lo que se puede hacer, y el tema y el idioma a gusto. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TourScreen(vm: GalleryVM) = GalleryTheme(THEME_DARK) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { TourPages(vm) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TourPages(vm: GalleryVM) {
    val pages = CHAPTERS.size + 1
    val pager = rememberPagerState { pages }
    val scope = rememberCoroutineScope()

    BackHandler { if (pager.currentPage > 0) scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } else vm.finishTour() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(false to "English", true to "Español").forEach { (es, name) ->
                val on = Lang.es == es
                Text(
                    name, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(CircleShape).background(if (on) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                        .clickable { vm.updateSpanish(es) }.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { vm.finishTour() }) { Text(tr("Skip", "Saltar")) }
        }

        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
            if (page < CHAPTERS.size) ChapterPage(CHAPTERS[page], page == 0) else ThemePage(vm)
        }

        val last = pager.currentPage == pages - 1
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            repeat(pages) { i ->
                Box(
                    Modifier.height(8.dp).width(if (i == pager.currentPage) 24.dp else 8.dp).clip(CircleShape)
                        .background(if (i == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                )
            }
        }
        Button(
            onClick = { if (last) vm.finishTour() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp).height(56.dp), shape = RoundedCornerShape(18.dp)
        ) {
            Text(if (last) tr("Start", "Empezar") else tr("Next", "Siguiente"), fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ChapterPage(c: Chapter, first: Boolean) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(c.from.copy(alpha = 0.55f), c.to.copy(alpha = 0.25f)))).padding(22.dp)
        ) {
            Text(if (first) tr("Welcome to Pro Gallery", "Bienvenido a Pro Gallery") else "Pro Gallery", color = Color(0xD9FFFFFF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(tr(c.en, c.es), Modifier.padding(top = 8.dp), color = Color.White, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Black)
        }
        c.feats.forEach { f ->
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    Icon(f.icon, null, Modifier.size(27.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(tr(f.en, f.es), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(tr(f.moreEn, f.moreEs), fontSize = 13.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ThemePage(vm: GalleryVM) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(tr("Make it yours", "Hazla tuya"), Modifier.padding(top = 14.dp), fontSize = 30.sp, fontWeight = FontWeight.Black)
        Text(
            tr("Pick a look. You can change it any time in Settings.", "Elige un estilo. Puedes cambiarlo cuando quieras en Ajustes."),
            Modifier.padding(top = 6.dp, bottom = 16.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ThemePicker(vm)
        Spacer(Modifier.height(12.dp))
    }
}

/** Claro u oscuro: dos tarjetas grandes que muestran cómo queda. */
@Composable
fun ThemePicker(vm: GalleryVM) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppThemes.forEachIndexed { i, t ->
            val on = vm.themeIndex == i
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "theme " + t.name }
                    .clip(RoundedCornerShape(22.dp)).background(t.bg)
                    .border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else Color(0x40808088), RoundedCornerShape(22.dp))
                    .clickable { vm.updateTheme(i) }.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally
            ) {
                repeat(2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(3) { Box(Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(8.dp)).background(t.surface)) }
                    }
                }
                Box(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape).background(t.surface)) {
                    Box(Modifier.align(Alignment.Center).width(34.dp).height(8.dp).clip(CircleShape).background(t.accent))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (on) Icon(Icons.Default.CheckCircle, null, Modifier.padding(end = 6.dp).size(18.dp), tint = t.accent)
                    Text(t.name, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
