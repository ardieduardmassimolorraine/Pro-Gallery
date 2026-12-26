package com.progallery.app

import android.animation.ObjectAnimator
import android.animation.StateListAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.signature.ObjectKey
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.abs

const val MODE_GRID = 0
const val MODE_MOSAIC = 1
const val MODE_LIST = 2
/** tarjetas grandes (pestaña de videos) */
const val MODE_BIG = 3
/** "Cine": cuadrícula con una foto grande cada tanto */
const val MODE_CINE = 4

/** botones que van sobre la foto de portada */
const val HERO_SEARCH = 0
const val HERO_ORGANIZE = 1
const val HERO_VIEW = 2
const val HERO_SETTINGS = 3
/** mantener presionado el título: la bóveda */
const val HERO_VAULT = 4

/** Aspecto de la cuadrícula elegido en Ajustes. */
data class GridLook(val corner: Int = 1, val gap: Int = 1, val animations: Boolean = true, val sizes: Boolean = false)

private sealed class Entry {
    class Folders(val list: List<Album>) : Entry()
    class Header(val title: String, val from: Int, var count: Int) : Entry()
    class Item(val m: Media, val index: Int) : Entry()
    /** una foto grande (2×2) y las pequeñas que la acompañan: from = la grande */
    class Feature(val from: Int, val count: Int, val bigRight: Boolean) : Entry()
    class Hero(val title: String, val subtitle: String) : Entry()
    /** el selector de diseño */
    object Top : Entry()
}

/** Formatos de fecha reutilizados: crear uno por día congelaba las galerías grandes. */
private class DayTitles {
    private val long = SimpleDateFormat(if (Lang.es) "EEEE d 'de' MMMM" else "EEEE, MMMM d", Lang.locale)
    private val week = SimpleDateFormat("EEEE", Lang.locale)
    private val month = SimpleDateFormat(if (Lang.es) "d 'de' MMMM" else "MMMM d", Lang.locale)

    /** título grande y línea de debajo para la foto de portada */
    fun hero(d: Calendar, count: String): Pair<String, String> {
        val name = of(d)
        fun cap(s: String) = s.replaceFirstChar { it.uppercase() }
        return if (name == tr("Today", "Hoy") || name == tr("Yesterday", "Ayer")) name to cap(long.format(d.time)) + "  ·  " + count
        else {
            val year = if (d.get(Calendar.YEAR) == today.get(Calendar.YEAR)) "" else " ${d.get(Calendar.YEAR)}"
            cap(month.format(d.time)) to cap(week.format(d.time)) + year + "  ·  " + count
        }
    }

    private val today = Calendar.getInstance()
    private val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    private val near = SimpleDateFormat(if (Lang.es) "EEEE d 'de' MMMM" else "EEEE, MMMM d", Lang.locale)
    private val far = SimpleDateFormat(if (Lang.es) "d 'de' MMMM yyyy" else "MMMM d, yyyy", Lang.locale)

    fun of(d: Calendar): String {
        fun same(a: Calendar) = a.get(Calendar.YEAR) == d.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR)
        if (same(today)) return tr("Today", "Hoy")
        if (same(yesterday)) return tr("Yesterday", "Ayer")
        val f = if (d.get(Calendar.YEAR) == today.get(Calendar.YEAR)) near else far
        return f.format(d.time).replaceFirstChar { it.uppercase() }
    }
}

private fun View.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

/** sobre un color claro las letras van oscuras */
fun inkOn(color: Int): Int = if (Color.luminance(color) > 0.4f) Color.BLACK else Color.WHITE

private fun View.round(radius: Int) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius.toFloat())
    }
    clipToOutline = true
}

private fun pill(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }

private fun View.pressFeedback() {
    stateListAnimator = StateListAnimator().apply {
        addState(intArrayOf(android.R.attr.state_pressed), ObjectAnimator.ofFloat(null as View?, View.ALPHA, 0.7f).setDuration(60))
        addState(intArrayOf(), ObjectAnimator.ofFloat(null as View?, View.ALPHA, 1f).setDuration(140))
    }
}

/** Celda cuadrada o proporcional (mosaico). */
private open class ThumbCell(ctx: Context) : FrameLayout(ctx) {
    var ratio = 1f
    val image = ImageView(ctx)
    private val badge = TextView(ctx)
    private val heart = TextView(ctx)
    private val veil = View(ctx)
    private val check = TextView(ctx)

    fun corner(level: Int) = round(dp(listOf(0f, 10f, 20f)[level.coerceIn(0, 2)]))

    init {
        round(dp(10f))
        pressFeedback()
        setBackgroundColor(0xFF17171A.toInt())
        image.scaleType = ImageView.ScaleType.CENTER_CROP
        addView(image, LayoutParams(-1, -1))
        veil.setBackgroundColor(0x55000000)
        addView(veil, LayoutParams(-1, -1))
        badge.apply {
            setTextColor(Color.WHITE); textSize = 11f; typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(7f), dp(2f), dp(7f), dp(2f)); background = pill(0xB0000000.toInt(), 100f)
        }
        addView(badge, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(5f), 0, 0, dp(5f)) })
        heart.apply { text = "♥"; setTextColor(Color.WHITE); textSize = 14f; setShadowLayer(6f, 0f, 1f, Color.BLACK) }
        addView(heart, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(7f), dp(4f)) })
        check.apply { gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 13f; typeface = Typeface.DEFAULT_BOLD }
        addView(check, LayoutParams(dp(24f), dp(24f), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(6f), dp(6f), 0) })
    }

    fun bind(m: Media, favorite: Boolean, big: Boolean = false, showSize: Boolean = false, px: Int = THUMB, tall: Boolean = false) {
        contentDescription = m.name
        badge.visibility = if (!big && (m.isVideo || showSize)) View.VISIBLE else View.GONE
        if (showSize) badge.text = (if (m.isVideo) "▶ " else "") + fmtSize(m.size)
        else if (m.isVideo) badge.text = "▶ " + if (m.duration > 0) fmtDuration(m.duration) else "video"
        heart.visibility = if (favorite && !big) View.VISIBLE else View.GONE
        if (tall) image.loadThumb(m, 360, 522) else if (big) image.loadThumb(m, 512, 384) else image.loadThumb(m, px, px)
    }

    fun select(selecting: Boolean, selected: Boolean, accent: Int) {
        veil.visibility = if (selected) View.VISIBLE else View.GONE
        check.visibility = if (selecting) View.VISIBLE else View.GONE
        check.text = if (selected) "✓" else ""
        check.setTextColor(inkOn(accent))
        check.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (selected) accent else 0x55000000)
            setStroke(dp(1.5f), Color.WHITE)
        }
        val s = if (selected) 0.90f else 1f
        scaleX = s; scaleY = s
    }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        super.onMeasure(w, MeasureSpec.makeMeasureSpec((width * ratio).toInt(), MeasureSpec.EXACTLY))
    }
}

/** Tarjeta grande para la pestaña de videos. */
private class BigCell(ctx: Context) : FrameLayout(ctx) {
    val thumb = ThumbCell(ctx)
    private val title = TextView(ctx)
    private val sub = TextView(ctx)
    private val play = TextView(ctx)

    init {
        round(dp(20f))
        addView(thumb, LayoutParams(-1, -2))
        addView(View(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xE6000000.toInt(), 0x00000000, 0x00000000))
        }, LayoutParams(-1, -1))
        play.apply { text = "▶"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 18f }
        addView(play, LayoutParams(dp(54f), dp(54f), Gravity.CENTER))
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14f), 0, dp(14f), dp(10f)) }
        title.apply { setTextColor(Color.WHITE); textSize = 14f; typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE }
        sub.apply { setTextColor(0xFFD8D0DA.toInt()); textSize = 12f; maxLines = 1 }
        col.addView(title); col.addView(sub)
        addView(col, LayoutParams(-1, -2, Gravity.BOTTOM))
    }

    fun bind(m: Media, favorite: Boolean, columns: Int, accent: Int) {
        thumb.ratio = if (columns == 1) 0.5625f else 1.45f
        thumb.corner(0)
        thumb.bind(m, favorite, big = true, tall = columns > 1)
        contentDescription = m.name
        title.text = m.name
        title.visibility = if (columns < 3) View.VISIBLE else View.GONE
        sub.text = (if (favorite) "♥  " else "") + fmtDuration(m.duration) + "  ·  " + fmtSize(m.size)
        play.visibility = if (columns < 3) View.VISIBLE else View.GONE
        play.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x80000000.toInt()) }
        pressFeedback()
    }
}

private class ListRow(ctx: Context) : LinearLayout(ctx) {
    val thumb = ThumbCell(ctx)
    val title = TextView(ctx)
    val sub = TextView(ctx)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8f), dp(5f), dp(8f), dp(5f))
        addView(thumb, LayoutParams(dp(68f), -2))
        val col = LinearLayout(ctx).apply { orientation = VERTICAL; setPadding(dp(14f), 0, 0, 0) }
        title.apply { setTextColor(0xFFF7F2F4.toInt()); textSize = 15f; maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE }
        sub.apply { setTextColor(0xFFA99FA4.toInt()); textSize = 12f; maxLines = 1 }
        col.addView(title); col.addView(sub)
        addView(col, LayoutParams(0, -2, 1f))
    }
}

/** Foto grande de 2×2 con las pequeñas a un lado, alineada con las columnas normales. */
private class FeatureCell(ctx: Context) : ViewGroup(ctx) {
    var columns = 3
    var bigRight = false
    var inset = 0
    val cells = ArrayList<ThumbCell>()
    var from = 0

    fun setup(newColumns: Int, count: Int, right: Boolean, gap: Int, make: (ThumbCell) -> Unit) {
        columns = newColumns; bigRight = right; inset = gap
        while (cells.size < count) ThumbCell(context).also { make(it); cells.add(it); addView(it) }
        cells.forEachIndexed { i, c -> c.visibility = if (i < count) View.VISIBLE else View.GONE }
        requestLayout()
    }

    /** esquina (columna, fila, ancho en columnas) de la celda i */
    private fun spot(i: Int): Triple<Int, Int, Int> {
        if (i == 0) return Triple(if (bigRight) columns - 2 else 0, 0, 2)
        val side = columns - 2
        val k = i - 1
        return Triple((if (bigRight) 0 else 2) + k % side, k / side, 1)
    }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val cw = width / columns.toFloat()
        cells.forEachIndexed { i, c ->
            if (c.visibility == View.GONE) return@forEachIndexed
            val (col, _, span) = spot(i)
            val cwPx = ((col + span) * cw).toInt() - (col * cw).toInt() - inset * 2
            c.ratio = 1f
            c.measure(MeasureSpec.makeMeasureSpec(cwPx, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(cwPx, MeasureSpec.EXACTLY))
        }
        setMeasuredDimension(width, (cw * 2).toInt())
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val cw = (r - l) / columns.toFloat()
        cells.forEachIndexed { i, c ->
            if (c.visibility == View.GONE) return@forEachIndexed
            val (col, row, _) = spot(i)
            val x = (col * cw).toInt() + inset
            val y = (row * cw).toInt() + inset
            c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
        }
    }

    fun indexAt(x: Float, y: Float): Int {
        val i = cells.indexOfFirst { it.visibility == View.VISIBLE && x >= it.left && x < it.right && y >= it.top && y < it.bottom }
        return if (i < 0) -1 else from + i
    }
}

/** Oscurece arriba y abajo de la portada para que se lean las letras. */
private class Shade(ctx: Context) : View(ctx) {
    private val paint = Paint()
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        paint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(0x99000000.toInt(), 0x00000000, 0x00000000, 0xFF000000.toInt()),
            floatArrayOf(0f, 0.3f, 0.52f, 1f), Shader.TileMode.CLAMP
        )
    }
    override fun onDraw(c: Canvas) = c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
}

/** La foto más reciente a lo grande, con el nombre de la app y los botones encima. */
private class HeroCell(ctx: Context, onAction: (Int) -> Unit) : FrameLayout(ctx) {
    val image = ImageView(ctx)
    private val veil = View(ctx)
    private val top = LinearLayout(ctx)
    private val brand = TextView(ctx)
    private val title = TextView(ctx)
    private val sub = TextView(ctx)
    private val play = TextView(ctx)
    private val check = TextView(ctx)

    init {
        setBackgroundColor(0xFF121214.toInt())
        image.scaleType = ImageView.ScaleType.CENTER_CROP
        addView(image, LayoutParams(-1, -1))
        addView(Shade(ctx), LayoutParams(-1, -1))
        veil.setBackgroundColor(0x55000000)
        addView(veil, LayoutParams(-1, -1))

        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        brand.apply {
            text = "PRO GALLERY"; setTextColor(Color.WHITE); maxLines = 1; letterSpacing = 0.14f
            typeface = Typeface.create("sans-serif", Typeface.BOLD); setShadowLayer(8f, 0f, 1f, 0x99000000.toInt())
            gravity = Gravity.CENTER_VERTICAL
            setAutoSizeTextTypeUniformWithConfiguration(10, 19, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        // la entrada a la bóveda, a la vista de nadie
        brand.setOnLongClickListener { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onAction(HERO_VAULT); true }
        top.addView(brand, LinearLayout.LayoutParams(0, dp(30f), 1f))
        listOf(
            Triple(R.drawable.ic_search, tr("Search", "Buscar"), HERO_SEARCH),
            Triple(R.drawable.ic_organize, tr("Organize", "Organizar"), HERO_ORGANIZE),
            Triple(R.drawable.ic_view, tr("View", "Vista"), HERO_VIEW),
            Triple(R.drawable.ic_settings, tr("Settings", "Ajustes"), HERO_SETTINGS)
        ).forEach { (icon, label, action) ->
            val b = ImageView(ctx).apply {
                setImageResource(icon); scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x73000000) }
                contentDescription = label
                pressFeedback()
                setOnClickListener { onAction(action) }
            }
            top.addView(b, LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { marginStart = dp(5f) })
        }
        addView(top, LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(dp(18f), dp(8f), dp(12f), 0) })

        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        title.apply { setTextColor(Color.WHITE); textSize = 34f; typeface = Typeface.create("sans-serif", Typeface.BOLD); maxLines = 1; includeFontPadding = false }
        sub.apply { setTextColor(0xFFD8D8DC.toInt()); textSize = 14f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(5f), 0, 0) }
        col.addView(title); col.addView(sub)
        addView(col, LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(20f), 0, dp(52f), dp(6f)) })

        play.apply {
            text = "▶"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 22f
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x80000000.toInt()) }
        }
        addView(play, LayoutParams(dp(66f), dp(66f), Gravity.CENTER))
        check.apply { gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
        addView(check, LayoutParams(dp(30f), dp(30f), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(14f), dp(12f)) })
    }

    fun bind(m: Media, heading: String, detail: String, topInset: Int) {
        (top.layoutParams as LayoutParams).topMargin = topInset + dp(8f)
        title.text = heading
        sub.text = detail
        contentDescription = m.name
        play.visibility = if (m.isVideo) View.VISIBLE else View.GONE
        Glide.with(image).load(modelOf(m))
            .override(1080, 1188)
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .signature(ObjectKey("${m.path}:${m.size}:${m.date}"))
            .centerCrop()
            .into(image)
    }

    fun select(selecting: Boolean, selected: Boolean, accent: Int) {
        veil.visibility = if (selected) View.VISIBLE else View.GONE
        check.visibility = if (selecting) View.VISIBLE else View.GONE
        check.text = if (selected) "✓" else ""
        check.setTextColor(inkOn(accent))
        check.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (selected) accent else 0x55000000)
            setStroke(dp(1.5f), Color.WHITE)
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val screen = resources.displayMetrics.heightPixels
        val height = minOf((width * 1.05f).toInt(), (screen * 0.47f).toInt()).coerceAtLeast(dp(230f))
        super.onMeasure(w, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
    }
}

private class Holder(v: View) : RecyclerView.ViewHolder(v)

/** Galería fluida basada en RecyclerView: cuadrícula, mosaico o lista, pellizco, selección arrastrando y barra rápida. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility", "NotifyDataSetChanged")
class GalleryGrid(ctx: Context) : FrameLayout(ctx) {
    val list = RecyclerView(ctx)
    var onOpen: (Int) -> Unit = {}
    var onSelect: (Set<String>) -> Unit = {}
    var onColumns: (Int) -> Unit = {}
    var onFolder: (Album) -> Unit = {}
    var onFolderMenu: (Album) -> Unit = {}
    var onHero: (Int) -> Unit = {}
    /** deslizar en horizontal cambia de sección: +1 siguiente, -1 anterior */
    var onSwipe: ((Int) -> Unit)? = null
    /** en modo "elegir", un toque ya selecciona */
    var picking = false
    private var look = GridLook()
    var accent: Int = 0xFFFF2D4F.toInt()

    private var entries: List<Entry> = emptyList()
    private var media: List<Media> = emptyList()
    private var folders: List<Album> = emptyList()
    private var selected: Set<String> = emptySet()
    private var favorites: Set<String> = emptySet()
    private var mode = -1
    private var columns = 3
    private var headers = true
    private var hero = false
    private var topInset = 0
    private var pinned: Set<String> = emptySet()
    private var hasTop = false
    private val topContent = mutableStateOf<(@Composable () -> Unit)?>(null)

    // se compara con una copia corriente: leer el estado aquí haría que la pantalla se redibujara sin fin
    private var topRef: (@Composable () -> Unit)? = null
    fun setTop(content: (@Composable () -> Unit)?) {
        if (content === topRef) return
        topRef = content
        topContent.value = content
    }

    // selección arrastrando: se guarda el número de la foto donde empezó
    private var dragAnchor = -1
    private var dragBase: Set<String> = emptySet()
    private var dragRemoves = false
    private var dragMoved = false
    private var pressX = 0f
    private var pressY = 0f
    private var lastY = 0f
    private var lastX = 0f
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val autoScroll = object : Runnable {
        override fun run() {
            if (dragAnchor < 0) return
            // solo avanza si el dedo va hacia ese borde: pasar de lado cerca del borde no mueve la lista
            if (dragMoved) {
                val down = lastY > list.height - dp(140f) && lastY - pressY > dp(28f)
                val up = lastY < dp(96f) + topInset && pressY - lastY > dp(28f)
                val dy = if (down) dp(10f) else if (up) -dp(10f) else 0
                if (dy != 0) { list.scrollBy(0, dy); extendSelection(lastX, lastY) }
            }
            list.postOnAnimation(this)
        }
    }

    private fun startDrag(index: Int, removes: Boolean) {
        dragBase = selected
        dragAnchor = index
        dragRemoves = removes
        dragMoved = false
        lastX = pressX; lastY = pressY
        list.parent?.requestDisallowInterceptTouchEvent(true)
        list.postOnAnimation(autoScroll)
    }

    private fun tapItem(index: Int) {
        val m = media.getOrNull(index) ?: return
        if (picking || selected.isNotEmpty()) onSelect(toggle(m.path)) else onOpen(index)
    }

    private fun longItem(v: View, index: Int): Boolean {
        val m = media.getOrNull(index) ?: return false
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        startDrag(index, false)
        onSelect(selected + m.path)
        return true
    }

    private val scroller = Scroller(ctx)

    private val adapter = object : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = entries.size
        override fun getItemViewType(position: Int) = when (entries[position]) {
            is Entry.Folders -> 3
            is Entry.Header -> 0
            is Entry.Feature -> 5
            is Entry.Hero -> 6
            is Entry.Top -> 7
            is Entry.Item -> when (mode) { MODE_LIST -> 2; MODE_BIG -> 4; else -> 1 }
        }

        override fun onCreateViewHolder(parent: ViewGroup, type: Int): Holder {
            val v: View = when (type) {
                0 -> TextView(context).apply {
                    setTextColor(0xFFF5F5F7.toInt()); textSize = 17f
                    typeface = Typeface.create("sans-serif", Typeface.BOLD)
                    setPadding(dp(10f), dp(22f), dp(10f), dp(9f))
                }
                1 -> ThumbCell(context)
                2 -> ListRow(context)
                4 -> BigCell(context)
                5 -> FeatureCell(context)
                6 -> HeroCell(context) { onHero(it) }
                7 -> ComposeView(context).apply { setContent { topContent.value?.invoke() } }
                else -> foldersView()
            }
            if (type != 3) v.layoutParams = RecyclerView.LayoutParams(-1, -2)
            val h = Holder(v)
            if (type == 1 || type == 2 || type == 4) {
                v.setOnClickListener {
                    val e = entries.getOrNull(h.bindingAdapterPosition) as? Entry.Item ?: return@setOnClickListener
                    tapItem(e.index)
                }
                v.setOnLongClickListener {
                    val e = entries.getOrNull(h.bindingAdapterPosition) as? Entry.Item ?: return@setOnLongClickListener false
                    longItem(v, e.index)
                }
            }
            if (type == 6) {
                v.setOnClickListener { tapItem(0) }
                v.setOnLongClickListener { longItem(v, 0) }
            }
            if (type == 0) v.setOnClickListener {
                // tocar la fecha en modo selección marca todo el día
                val e = entries.getOrNull(h.bindingAdapterPosition) as? Entry.Header ?: return@setOnClickListener
                if (selected.isEmpty()) return@setOnClickListener
                val day = media.subList(e.from, e.from + e.count).map { it.path }
                onSelect(if (selected.containsAll(day)) selected - day.toSet() else selected + day)
            }
            return h
        }

        override fun onBindViewHolder(h: Holder, position: Int) {
            val e = entries[position]
            if (mode == MODE_MOSAIC) {
                h.itemView.layoutParams = StaggeredGridLayoutManager.LayoutParams(-1, h.itemView.layoutParams?.height ?: -2)
                    .apply { isFullSpan = e !is Entry.Item }
            }
            val selecting = picking || selected.isNotEmpty()
            when (e) {
                is Entry.Header -> (h.itemView as TextView).text = e.title
                is Entry.Folders -> bindFolders(h.itemView as RecyclerView, e.list)
                is Entry.Top -> {}
                is Entry.Hero -> {
                    val cell = h.itemView as HeroCell
                    val m = media[0]
                    cell.bind(m, e.title, e.subtitle, topInset)
                    cell.select(selecting, m.path in selected, accent)
                }
                is Entry.Feature -> {
                    val f = h.itemView as FeatureCell
                    f.from = e.from
                    f.setup(columns, e.count, e.bigRight, gapPx()) { c ->
                        c.setOnClickListener { tapItem(c.tag as Int) }
                        c.setOnLongClickListener { longItem(c, c.tag as Int) }
                    }
                    for (i in 0 until e.count) {
                        val m = media[e.from + i]
                        val c = f.cells[i]
                        c.tag = e.from + i
                        c.corner(look.corner)
                        c.bind(m, m.path in favorites, showSize = look.sizes, px = if (i == 0) 720 else THUMB)
                        c.select(selecting, m.path in selected, accent)
                    }
                }
                is Entry.Item -> {
                    val m = e.m
                    val cell = cellOf(h.itemView)!!
                    if (mode == MODE_BIG) (h.itemView as BigCell).bind(m, m.path in favorites, columns, accent)
                    else {
                        cell.ratio = if (mode == MODE_MOSAIC && m.width > 0 && m.height > 0)
                            (m.height.toFloat() / m.width).coerceIn(0.65f, 1.6f) else 1f
                        cell.corner(look.corner)
                        cell.bind(m, m.path in favorites, showSize = look.sizes && mode != MODE_LIST)
                    }
                    cell.select(selecting, m.path in selected, accent)
                    if (mode == MODE_LIST) {
                        val row = h.itemView as ListRow
                        row.contentDescription = m.name
                        row.title.text = m.name
                        row.sub.text = fmtSize(m.size) + "  ·  " + listDate.format(Date(m.date))
                    }
                }
            }
        }

        override fun onBindViewHolder(h: Holder, position: Int, payloads: MutableList<Any>) {
            if (payloads.isEmpty()) { onBindViewHolder(h, position); return }
            val selecting = picking || selected.isNotEmpty()
            when (val e = entries[position]) {
                is Entry.Item -> cellOf(h.itemView)?.select(selecting, e.m.path in selected, accent)
                is Entry.Hero -> (h.itemView as HeroCell).select(selecting, media[0].path in selected, accent)
                is Entry.Feature -> for (i in 0 until e.count) {
                    (h.itemView as FeatureCell).cells[i].select(selecting, media[e.from + i].path in selected, accent)
                }
                else -> {}
            }
        }

        override fun onViewRecycled(h: Holder) {
            val images = when (val v = h.itemView) {
                is FeatureCell -> v.cells.map { it.image }
                is HeroCell -> listOf(v.image)
                else -> listOfNotNull(cellOf(v)?.image)
            }
            images.forEach { try { Glide.with(it).clear(it) } catch (e: IllegalArgumentException) { } }
        }
    }

    private fun gapPx(): Int = dp(listOf(0f, 2f, 4f)[look.gap.coerceIn(0, 2)])

    private val listDate = SimpleDateFormat("d MMM yyyy, HH:mm", Lang.locale)

    private fun cellOf(v: View): ThumbCell? = (v as? ThumbCell) ?: (v as? ListRow)?.thumb ?: (v as? BigCell)?.thumb

    private fun toggle(p: String): Set<String> = if (p in selected) selected - p else selected + p

    init {
        list.adapter = adapter
        list.itemAnimator = null
        list.setItemViewCacheSize(24)
        list.clipToPadding = false
        list.isNestedScrollingEnabled = false
        list.overScrollMode = View.OVER_SCROLL_ALWAYS
        list.recycledViewPool.setMaxRecycledViews(1, 60)
        list.addItemDecoration(object : RecyclerView.ItemDecoration() {
            override fun getItemOffsets(out: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
                if (view is ThumbCell) { val g = gapPx(); out.set(g, g, g, g) }
                else if (view is BigCell) { out.set(dp(6f), dp(6f), dp(6f), dp(6f)) }
            }
        })
        val pinch = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            var acc = 1f
            override fun onScale(d: ScaleGestureDetector): Boolean {
                if (mode == MODE_LIST) return true
                acc *= d.scaleFactor
                if (acc > 1.25f) { onColumns(columns - 1); acc = 1f }
                else if (acc < 0.8f) { onColumns(columns + 1); acc = 1f }
                return true
            }
        })
        pinch.isQuickScaleEnabled = false
        list.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                pinch.onTouchEvent(e)
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { pressX = e.x; pressY = e.y }
                    // ya eligiendo: pasar el dedo de lado marca (o desmarca) sin mantener presionado
                    MotionEvent.ACTION_MOVE -> if (dragAnchor < 0 && (picking || selected.isNotEmpty()) && e.pointerCount == 1 &&
                        rv.scrollState == RecyclerView.SCROLL_STATE_IDLE &&
                        abs(e.x - pressX) > slop * 1.5f && abs(e.x - pressX) > abs(e.y - pressY) * 1.6f
                    ) {
                        val start = indexUnder(pressX, pressY)
                        if (start >= 0) {
                            startDrag(start, media[start].path in selected)
                            dragMoved = true
                            lastX = e.x; lastY = e.y
                            extendSelection(e.x, e.y)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragAnchor = -1
                }
                return dragAnchor >= 0 || e.pointerCount > 1
            }

            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
                pinch.onTouchEvent(e)
                if (dragAnchor >= 0 && e.actionMasked == MotionEvent.ACTION_MOVE) {
                    lastX = e.x; lastY = e.y
                    if (!dragMoved && (abs(e.x - pressX) > slop || abs(e.y - pressY) > slop)) dragMoved = true
                    if (dragMoved) extendSelection(e.x, e.y)
                }
                if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) dragAnchor = -1
            }

            override fun onRequestDisallowInterceptTouchEvent(disallow: Boolean) {}
        })
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                scroller.wake()
                preload(dy >= 0)
            }
        })
        addView(list, LayoutParams(-1, -1))
        addView(scroller, LayoutParams(dp(34f), -1, Gravity.END))
    }

    private var preloadedFrom = -1

    /** Pide por adelantado las miniaturas que vienen, para que al llegar ya estén. */
    private fun preload(down: Boolean) {
        if (mode == MODE_BIG || media.isEmpty()) return
        val pos = if (down) lastVisible() else firstVisible()
        val entry = entries.getOrNull(pos) ?: return
        val index = when (entry) { is Entry.Item -> entry.index; is Entry.Feature -> entry.from; is Entry.Header -> entry.from; else -> return }
        val bucket = index / 12
        if (bucket == preloadedFrom) return
        preloadedFrom = bucket
        val range = if (down) (index + 1)..minOf(index + 30, media.size - 1) else maxOf(index - 30, 0) until index
        val rm = Glide.with(this)
        for (i in range) thumbRequest(rm, media[i], THUMB, THUMB).preload(THUMB, THUMB)
    }

    private fun lastVisible(): Int = when (val l = list.layoutManager) {
        is LinearLayoutManager -> l.findLastVisibleItemPosition()
        is StaggeredGridLayoutManager -> l.findLastVisibleItemPositions(null).maxOrNull() ?: 0
        else -> 0
    }.coerceAtLeast(0)

    /** número de la foto que está bajo el dedo, o -1 */
    private fun indexUnder(x: Float, y: Float): Int {
        val child = list.findChildViewUnder(x, y) ?: return -1
        return when (val e = entries.getOrNull(list.getChildAdapterPosition(child))) {
            is Entry.Item -> e.index
            is Entry.Header -> e.from
            is Entry.Hero -> 0
            is Entry.Feature -> (child as FeatureCell).indexAt(x - child.left, y - child.top)
            else -> -1
        }
    }

    private fun extendSelection(x: Float, y: Float) {
        val i = indexUnder(x, y)
        if (i < 0 || dragAnchor < 0 || dragAnchor >= media.size) return
        val range = media.subList(minOf(dragAnchor, i), maxOf(dragAnchor, i) + 1).map { it.path }
        val next = if (dragRemoves) dragBase - range.toSet() else dragBase + range
        if (next != selected) onSelect(next)
    }

    private fun foldersView(): RecyclerView = RecyclerView(context).apply {
        layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
        layoutParams = RecyclerView.LayoutParams(-1, -2)
        setPadding(dp(10f), dp(12f), dp(10f), dp(14f))
        clipToPadding = false
        itemAnimator = null
        isNestedScrollingEnabled = false
        tag = "folders"
    }

    private fun bindFolders(rv: RecyclerView, data: List<Album>) {
        rv.adapter = object : RecyclerView.Adapter<Holder>() {
            override fun getItemCount() = data.size
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
                val item = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = RecyclerView.LayoutParams(dp(86f), -2)
                    pressFeedback()
                }
                val circle = FrameLayout(context)
                circle.addView(ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setBackgroundColor(0xFF17171A.toInt())
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) = outline.setOval(0, 0, view.width, view.height)
                    }
                    clipToOutline = true
                }, LayoutParams(dp(74f), dp(74f)))
                circle.addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_pin)
                    setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE); setStroke(dp(2f), Color.BLACK) }
                }, LayoutParams(dp(24f), dp(24f), Gravity.BOTTOM or Gravity.END))
                item.addView(circle, LinearLayout.LayoutParams(dp(74f), dp(74f)))
                item.addView(TextView(context).apply {
                    setTextColor(0xFFE4E4E8.toInt()); textSize = 12f; maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
                    setPadding(dp(3f), dp(7f), dp(3f), 0)
                }, LinearLayout.LayoutParams(-1, -2))
                return Holder(item)
            }

            override fun onBindViewHolder(h: Holder, position: Int) {
                val item = h.itemView as LinearLayout
                val a = data[position]
                val circle = item.getChildAt(0) as FrameLayout
                (circle.getChildAt(0) as ImageView).loadThumb(a.cover)
                circle.getChildAt(1).visibility = if (a.dir in pinned) View.VISIBLE else View.GONE
                (item.getChildAt(1) as TextView).text = a.name
                item.contentDescription = "folder " + a.name
                item.setOnClickListener { onFolder(a) }
                item.setOnLongClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onFolderMenu(a)
                    true
                }
            }
        }
    }

    // ---- deslizar en horizontal para cambiar de sección ----
    private var downX = 0f
    private var downY = 0f
    private var swiping = false
    private var canSwipe = false

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; swiping = false
                val under = list.findChildViewUnder(e.x, e.y)
                canSwipe = onSwipe != null && under?.tag != "folders" && e.x < width - dp(34f)
            }
            MotionEvent.ACTION_POINTER_DOWN -> canSwipe = false
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - downX
                val dy = e.y - downY
                if (!swiping && canSwipe && dragAnchor < 0 && selected.isEmpty() &&
                    kotlin.math.abs(dx) > dp(48f) && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 2.2f &&
                    list.scrollState == RecyclerView.SCROLL_STATE_IDLE
                ) {
                    swiping = true
                    val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                }
            }
            MotionEvent.ACTION_UP -> if (swiping) {
                swiping = false
                if (kotlin.math.abs(e.x - downX) > dp(72f)) onSwipe?.invoke(if (e.x < downX) 1 else -1)
                return true
            }
            MotionEvent.ACTION_CANCEL -> swiping = false
        }
        return if (swiping) true else super.dispatchTouchEvent(e)
    }

    fun show(
        newMedia: List<Media>, newMode: Int, newColumns: Int, newHeaders: Boolean,
        newSelected: Set<String>, newFavorites: Set<String>, newFolders: List<Album>, newLook: GridLook,
        newPinned: Set<String> = emptySet(), newHero: Boolean = false, newInset: Int = 0
    ) {
        val newTop = topRef != null
        val sameFolders = newFolders.size == folders.size && newFolders.indices.all { newFolders[it].dir == folders[it].dir }
        val rebuild = newMedia !== media || newHeaders != headers || !sameFolders || newMode != mode || newHero != hero || newTop != hasTop ||
            (newMode == MODE_CINE && newColumns != columns)
        val relayout = newMode != mode || newColumns != columns
        val restyle = newFavorites != favorites || newLook != look || newPinned != pinned || newInset != topInset
        val selChanged = newSelected != selected
        val first = mode < 0
        // al cambiar de diseño se vuelve a la misma foto, aunque cambie su posición en la lista
        val keepIndex = if (relayout && !first) mediaIndexAt(firstVisible()) else -1
        media = newMedia; headers = newHeaders; folders = newFolders
        selected = newSelected; favorites = newFavorites; look = newLook
        pinned = newPinned; hero = newHero; topInset = newInset
        mode = newMode; columns = newColumns; hasTop = newTop
        if (rebuild) entries = build()
        if (relayout) applyLayout(if (keepIndex > 0) positionOf(keepIndex) else 0)
        if (rebuild || relayout || restyle) { list.invalidateItemDecorations(); adapter.notifyDataSetChanged() }
        else if (selChanged) adapter.notifyItemRangeChanged(0, entries.size, "sel")
        if (first && look.animations) {
            list.alpha = 0f
            list.translationY = dp(24f).toFloat()
            list.animate().alpha(1f).translationY(0f).setDuration(220).start()
        }
        scroller.invalidate()
    }

    private fun mediaIndexAt(position: Int): Int {
        for (i in position until entries.size) when (val e = entries[i]) {
            is Entry.Item -> return e.index
            is Entry.Feature -> return e.from
            is Entry.Header -> return e.from
            is Entry.Hero -> return 0
            else -> {}
        }
        return 0
    }

    private fun positionOf(index: Int): Int = entries.indexOfFirst {
        (it is Entry.Item && it.index >= index) || (it is Entry.Feature && index < it.from + it.count)
    }.coerceAtLeast(0)

    private fun build(): List<Entry> {
        val out = ArrayList<Entry>(media.size + 64)
        val cal = Calendar.getInstance()
        val titles = DayTitles()
        fun dayOf(i: Int): Int {
            cal.timeInMillis = media[i].date
            return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
        }
        var heroDay = -1
        val start = if (hero && media.isNotEmpty()) 1 else 0
        if (start == 1) {
            heroDay = dayOf(0)
            var n = 1
            while (n < media.size && dayOf(n) == heroDay) n++
            val videos = (0 until n).count { media[it].isVideo }
            val count = when {
                videos == 0 -> "$n " + if (n == 1) tr("photo", "foto") else tr("photos", "fotos")
                else -> countLabel(n)
            }
            cal.timeInMillis = media[0].date
            val (title, sub) = titles.hero(cal, count)
            out.add(Entry.Hero(title, sub))
        }
        if (hasTop) out.add(Entry.Top)
        if (folders.isNotEmpty()) out.add(Entry.Folders(folders))

        var bigRight = false
        fun addItems(from: Int, until: Int) { for (i in from until until) out.add(Entry.Item(media[i], i)) }
        fun addGroup(from: Int, until: Int) {
            if (mode != MODE_CINE || columns < 3) { addItems(from, until); return }
            val size = 1 + (columns - 2) * 2
            var i = from
            while (until - i >= size) {
                out.add(Entry.Feature(i, size, bigRight))
                bigRight = !bigRight
                i += size
                // unas filas normales antes de la siguiente foto grande (siempre completas)
                val rows = minOf(4, (until - i) / columns) * columns
                addItems(i, i + rows)
                i += rows
            }
            addItems(i, until)
        }

        if (!headers) addGroup(start, media.size)
        else {
            var i = start
            while (i < media.size) {
                val day = dayOf(i)
                var j = i + 1
                while (j < media.size && dayOf(j) == day) j++
                // el día de la portada ya está anunciado arriba
                if (day != heroDay) {
                    cal.timeInMillis = media[i].date
                    out.add(Entry.Header(titles.of(cal), i, j - i))
                }
                addGroup(i, j)
                i = j
            }
        }
        return out
    }

    private fun applyLayout(keep: Int) {
        list.layoutManager = when (mode) {
            MODE_MOSAIC -> StaggeredGridLayoutManager(columns.coerceAtLeast(2), StaggeredGridLayoutManager.VERTICAL)
            MODE_LIST -> LinearLayoutManager(context)
            else -> GridLayoutManager(context, columns).apply {
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int) = if (entries.getOrNull(position) is Entry.Item) 1 else spanCount
                }.apply { isSpanIndexCacheEnabled = true }
                initialPrefetchItemCount = columns * 3
            }
        }
        if (keep > 0) list.scrollToPosition(keep)
    }

    fun firstVisible(): Int = when (val l = list.layoutManager) {
        is LinearLayoutManager -> l.findFirstVisibleItemPosition()
        is StaggeredGridLayoutManager -> l.findFirstVisibleItemPositions(null).minOrNull() ?: 0
        else -> 0
    }.coerceAtLeast(0)

    fun restore(position: Int) { if (position > 0) list.scrollToPosition(position) }

    /** Barra lateral para recorrer miles de fotos, con la fecha al lado del dedo. */
    private inner class Scroller(ctx: Context) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var dragging = false
        private var visibleUntil = 0L
        private val hide = Runnable { invalidate() }

        fun wake() {
            visibleUntil = System.currentTimeMillis() + 1200
            removeCallbacks(hide); postDelayed(hide, 1250)
            invalidate()
        }

        // empieza debajo de los botones de la portada: antes les robaba el toque
        private fun trackTop() = (topInset + dp(72f)).toFloat()

        private fun showing() = media.size > 60 && (dragging || System.currentTimeMillis() < visibleUntil) && !(hero && firstVisible() == 0)

        private fun thumbTop(): Float {
            val total = (list.computeVerticalScrollRange() - list.computeVerticalScrollExtent()).coerceAtLeast(1)
            val frac = (list.computeVerticalScrollOffset().toFloat() / total).coerceIn(0f, 1f)
            return trackTop() + frac * (height - list.paddingBottom - dp(64f) - trackTop())
        }

        override fun onDraw(c: Canvas) {
            if (!showing()) return
            paint.color = accent
            val top = thumbTop()
            val w = dp(if (dragging) 9f else 5f).toFloat()
            c.drawRoundRect(RectF(width - w - dp(3f), top, width - dp(3f).toFloat(), top + dp(56f)), w, w, paint)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val t = thumbTop()
                    if (!showing() || e.y < t - dp(8f) || e.y > t + dp(64f)) return false
                    dragging = true
                    parent.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    val f = ((e.y - trackTop()) / (height - list.paddingBottom - trackTop())).coerceIn(0f, 1f)
                    val pos = (f * (entries.size - 1)).toInt()
                    when (val l = list.layoutManager) {
                        is LinearLayoutManager -> l.scrollToPositionWithOffset(pos, 0)
                        is StaggeredGridLayoutManager -> l.scrollToPositionWithOffset(pos, 0)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { dragging = false; wake() }
            }
            invalidate()
            return true
        }
    }
}
