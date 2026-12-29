package com.progallery.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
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
import androidx.recyclerview.widget.RecyclerView

/** tipo de celda para los álbumes en grande (fijados) del diseño "Cine" */
private const val BANNER = 100

private fun View.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

private fun View.rounded(radius: Float) {
    val r = radius * resources.displayMetrics.density
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, r)
    }
    clipToOutline = true
    invalidateOutline()
}

/** las [n] fotos más recientes de la carpeta que no son la portada (sin ordenar toda la carpeta) */
private fun recent(a: Album, n: Int): List<Media> {
    val top = ArrayList<Media>(n + 1)
    for (m in a.items) {
        if (m.path == a.cover.path) continue
        if (top.size == n && m.date <= top[n - 1].date) continue
        var i = top.size
        while (i > 0 && top[i - 1].date < m.date) i--
        top.add(i, m)
        if (top.size > n) top.removeAt(n)
    }
    return top
}

private fun pinBadge(ctx: Context, p: Palette) = ImageView(ctx).apply {
    setImageResource(R.drawable.ic_pin)
    setPadding(dp(5f), dp(5f), dp(5f), dp(5f))
    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
}

private class SquareBox(ctx: Context) : FrameLayout(ctx) {
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w), MeasureSpec.EXACTLY))
}

/**
 * Tres fotos encajadas como en una sala de exposición. [wide]: la grande a la izquierda y dos a la derecha;
 * si no, la grande arriba y dos debajo.
 */
private class Mosaic(ctx: Context, private val wide: Boolean, p: Palette) : ViewGroup(ctx) {
    val images = List(3) { ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(p.card); addView(this) } }
    private var count = 3

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val height = (width * if (wide) 0.6f else 1.16f).toInt()
        setMeasuredDimension(width, height)
        images.forEachIndexed { i, v ->
            val r = spot(i, width, height)
            v.measure(MeasureSpec.makeMeasureSpec(r[2] - r[0], MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(r[3] - r[1], MeasureSpec.EXACTLY))
        }
    }

    private fun spot(i: Int, w: Int, h: Int): IntArray {
        val gap = dp(2f)
        if (count == 1) return intArrayOf(0, 0, w, h)
        return if (wide) {
            val split = w * 2 / 3
            val mid = if (count == 2) h else h / 2
            when (i) {
                0 -> intArrayOf(0, 0, split - gap, h)
                1 -> intArrayOf(split, 0, w, if (count == 2) h else mid - gap / 2)
                else -> intArrayOf(split, mid + gap / 2, w, h)
            }
        } else {
            val split = h * 2 / 3
            val mid = if (count == 2) w else w / 2
            when (i) {
                0 -> intArrayOf(0, 0, w, split - gap)
                1 -> intArrayOf(0, split, if (count == 2) w else mid - gap / 2, h)
                else -> intArrayOf(mid + gap / 2, split, w, h)
            }
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        images.forEachIndexed { i, v ->
            val s = spot(i, r - l, b - t)
            v.layout(s[0], s[1], s[2], s[3])
        }
    }

    fun show(a: Album) {
        val more = recent(a, 2)
        count = 1 + more.size
        images.forEachIndexed { i, v -> v.visibility = if (i < count) View.VISIBLE else View.GONE }
        requestLayout()
        images[0].loadThumb(a.cover, if (wide) 720 else THUMB, if (wide) 640 else THUMB)
        more.forEachIndexed { i, m -> images[i + 1].loadThumb(m) }
    }
}

/** Un álbum fijado, a lo ancho: tres fotos y el nombre escrito encima. */
private class Banner(ctx: Context, p: Palette) : FrameLayout(ctx) {
    private val box = FrameLayout(ctx)
    private val mosaic = Mosaic(ctx, true, p)
    private val name = TextView(ctx)
    private val count = TextView(ctx)
    private val pin = pinBadge(ctx, p)

    init {
        setPadding(dp(5f), dp(4f), dp(5f), dp(8f))
        box.addView(mosaic, LayoutParams(-1, -2))
        box.addView(View(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xD9000000.toInt(), 0x00000000, 0x00000000))
        }, LayoutParams(-1, -1))
        val text = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18f), 0, dp(18f), dp(14f)) }
        name.apply { setTextColor(Color.WHITE); textSize = 22f; typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        count.apply { setTextColor(0xFFE0E0E4.toInt()); textSize = 13f; maxLines = 1 }
        text.addView(name); text.addView(count)
        box.addView(text, LayoutParams(-1, -2, Gravity.BOTTOM))
        box.addView(pin, LayoutParams(dp(28f), dp(28f), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(10f), dp(10f), 0) })
        box.rounded(26f)
        addView(box, LayoutParams(-1, -2))
    }

    fun bind(a: Album, pinned: Boolean) {
        mosaic.show(a)
        name.text = a.name
        count.text = countLabel(a.items.size)
        pin.visibility = if (pinned) View.VISIBLE else View.GONE
        contentDescription = "album " + a.name
    }
}

/** Una carpeta: mosaico ("Cine"), portada o fila de lista. */
private class AlbumCell(ctx: Context, private val style: Int, p: Palette) : LinearLayout(ctx) {
    private val box: FrameLayout = if (style == ALBUM_CINE) FrameLayout(ctx) else SquareBox(ctx)
    private val mosaic = if (style == ALBUM_CINE) Mosaic(ctx, false, p) else null
    private val cover = if (mosaic == null) ImageView(ctx) else null
    private val pin = pinBadge(ctx, p)
    private val name = TextView(ctx)
    private val count = TextView(ctx)

    init {
        val list = style == ALBUM_LIST
        orientation = if (list) HORIZONTAL else VERTICAL
        if (list) gravity = Gravity.CENTER_VERTICAL
        if (list) setPadding(dp(8f), dp(6f), dp(8f), dp(6f)) else setPadding(dp(5f), dp(4f), dp(5f), dp(10f))
        if (mosaic != null) box.addView(mosaic, FrameLayout.LayoutParams(-1, -2))
        if (cover != null) {
            cover.scaleType = ImageView.ScaleType.CENTER_CROP
            cover.setBackgroundColor(p.card)
            box.addView(cover, FrameLayout.LayoutParams(-1, -1))
        }
        val badge = if (list) 20f else 24f
        box.addView(pin, FrameLayout.LayoutParams(dp(badge), dp(badge), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(6f), dp(6f), 0) })
        addView(box, if (list) LayoutParams(dp(72f), -2) else LayoutParams(-1, -2))

        name.apply {
            setTextColor(p.ink); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        count.apply { setTextColor(p.muted); maxLines = 1 }
        val text = LinearLayout(ctx).apply { orientation = VERTICAL }
        text.addView(name, LayoutParams(-1, -2)); text.addView(count, LayoutParams(-1, -2))
        if (list) { text.setPadding(dp(16f), 0, 0, 0); addView(text, LayoutParams(0, -2, 1f)) }
        else { text.setPadding(dp(3f), dp(7f), dp(3f), 0); addView(text, LayoutParams(-1, -2)) }
    }

    fun bind(a: Album, pinned: Boolean, columns: Int) {
        val radius = when (style) {
            ALBUM_LIST -> 16f
            ALBUM_CINE -> 20f
            else -> listOf(20f, 16f, 13f, 10f)[(columns - 2).coerceIn(0, 3)]
        }
        box.rounded(radius)
        mosaic?.show(a)
        cover?.loadThumb(a.cover)
        pin.visibility = if (pinned) View.VISIBLE else View.GONE
        name.text = a.name
        name.textSize = if (style == ALBUM_LIST) 17f else if (style == ALBUM_CINE || columns <= 2) 15f else if (columns == 3) 13f else 12f
        count.text = if (style != ALBUM_COVERS || columns <= 3) countLabel(a.items.size) else "${a.items.size}"
        count.textSize = if (style == ALBUM_COVERS && columns > 3) 11f else 12f
        contentDescription = "album " + a.name
    }
}

/** Álbumes en cuadrícula nativa. En "Portadas" se pellizca para poner 2, 3, 4 o 5 por fila. */
@SuppressLint("ViewConstructor", "NotifyDataSetChanged", "ClickableViewAccessibility")
class AlbumGrid(ctx: Context) : FrameLayout(ctx) {
    val list = RecyclerView(ctx)
    var onOpen: (Album) -> Unit = {}
    var onLong: (Album) -> Unit = {}
    var onColumns: (Int) -> Unit = {}
    var onSwipe: (Int) -> Unit = {}
    var palette = paletteOf(0)
    private var albums: List<Album> = emptyList()
    private var pinned: Set<String> = emptySet()
    private var columns = 0
    private var style = ALBUM_CINE
    /** cuántos van a lo ancho (diseño "Cine") */
    private var banners = 0
    private val topContent = mutableStateOf<(@Composable () -> Unit)?>(null)
    fun setTop(content: @Composable () -> Unit) { topContent.value = content }
    /** 1 si arriba van los botones de diseño */
    private var bar = 1
    fun showTop(on: Boolean) {
        val next = if (on) 1 else 0
        if (next == bar) return
        bar = next
        adapter.notifyDataSetChanged()
        list.scrollToPosition(0)
    }

    private class Holder(v: View) : RecyclerView.ViewHolder(v)

    private val adapter = object : RecyclerView.Adapter<Holder>() {
        // el primero es el selector de diseño (si está activado)
        override fun getItemCount() = albums.size + bar
        override fun getItemViewType(position: Int) = when {
            position < bar -> -1
            position - bar < banners -> BANNER
            else -> style
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            if (viewType == -1) {
                val top = ComposeView(context).apply {
                    layoutParams = RecyclerView.LayoutParams(-1, -2)
                    setContent { topContent.value?.invoke() }
                }
                return Holder(top)
            }
            val v: View = if (viewType == BANNER) Banner(context, palette) else AlbumCell(context, viewType, palette)
            v.layoutParams = RecyclerView.LayoutParams(-1, -2)
            v.isClickable = true
            val h = Holder(v)
            v.setOnClickListener { albums.getOrNull(h.bindingAdapterPosition - bar)?.let(onOpen) }
            v.setOnLongClickListener {
                val a = albums.getOrNull(h.bindingAdapterPosition - bar) ?: return@setOnLongClickListener false
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onLong(a)
                true
            }
            return h
        }
        override fun onBindViewHolder(h: Holder, position: Int) {
            if (position < bar) return
            val a = albums[position - bar]
            val v = h.itemView
            if (v is Banner) v.bind(a, a.dir in pinned) else (v as AlbumCell).bind(a, a.dir in pinned, columns)
        }
    }

    private val pinch = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        var acc = 1f
        override fun onScale(d: ScaleGestureDetector): Boolean {
            acc *= d.scaleFactor
            if (acc > 1.2f) { onColumns(columns - 1); acc = 1f } else if (acc < 0.83f) { onColumns(columns + 1); acc = 1f }
            return true
        }
    })
    private var downX = 0f
    private var downY = 0f
    private var swiping = false
    private var multi = false

    init {
        // sin "zoom con doble toque": al deslizar rápido varias veces se confundía y frenaba la lista
        pinch.isQuickScaleEnabled = false
        list.adapter = adapter
        list.itemAnimator = null
        list.clipToPadding = false
        list.isNestedScrollingEnabled = false
        list.setItemViewCacheSize(12)
        list.setPadding(dp(7f), 0, dp(7f), dp(110f))
        list.setBackgroundColor(Color.TRANSPARENT)
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) = ImageIndex.touched()
        })
        addView(list, LayoutParams(-1, -1))
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val d = resources.displayMetrics.density
        pinch.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; swiping = false; multi = false }
            MotionEvent.ACTION_POINTER_DOWN -> { multi = true; cancelList(e) }
            MotionEvent.ACTION_MOVE -> if (!multi && !swiping && list.scrollState == RecyclerView.SCROLL_STATE_IDLE &&
                kotlin.math.abs(e.x - downX) > 48 * d && kotlin.math.abs(e.x - downX) > kotlin.math.abs(e.y - downY) * 2.2f
            ) { swiping = true; cancelList(e) }
            MotionEvent.ACTION_UP -> if (swiping) {
                swiping = false
                if (kotlin.math.abs(e.x - downX) > 72 * d) onSwipe(if (e.x < downX) 1 else -1)
                return true
            }
        }
        return if (swiping || multi) true else super.dispatchTouchEvent(e)
    }

    private fun cancelList(e: MotionEvent) {
        val c = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
        super.dispatchTouchEvent(c)
        c.recycle()
    }

    fun firstVisible(): Int = ((list.layoutManager as? GridLayoutManager)?.findFirstVisibleItemPosition() ?: 0).coerceAtLeast(0)
    fun restore(position: Int) { if (position > 0) list.scrollToPosition(position) }

    fun show(newAlbums: List<Album>, newPinned: Set<String>, newColumns: Int, newStyle: Int) {
        val changed = newAlbums !== albums || newPinned != pinned
        val relayout = newColumns != columns || newStyle != style || (changed && newStyle == ALBUM_CINE)
        albums = newAlbums; pinned = newPinned; style = newStyle
        // en "Cine" van a lo ancho los fijados; si no hay ninguno, el primero
        banners = if (style != ALBUM_CINE || albums.isEmpty()) 0
        else albums.takeWhile { it.dir in pinned }.size.coerceAtLeast(1)
        if (relayout) {
            val first = (list.layoutManager as? GridLayoutManager)?.findFirstVisibleItemPosition() ?: 0
            columns = newColumns
            list.layoutManager = GridLayoutManager(context, newColumns).apply {
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int) = if (position < bar + banners) newColumns else 1
                }
            }
            if (first > 0) list.scrollToPosition(first)
        }
        if (changed || relayout) adapter.notifyDataSetChanged()
    }
}
