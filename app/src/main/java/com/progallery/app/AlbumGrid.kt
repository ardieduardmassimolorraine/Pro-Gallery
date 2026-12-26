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

private class SquareBox(ctx: Context) : FrameLayout(ctx) {
    /** alto = ancho * shape */
    var shape = 1f
    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        super.onMeasure(w, MeasureSpec.makeMeasureSpec((width * shape).toInt(), MeasureSpec.EXACTLY))
    }
}

/** Una carpeta, en cualquiera de sus cuatro diseños. */
private class AlbumCell(ctx: Context, private val style: Int) : LinearLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private fun px(v: Float) = (v * d).toInt()
    private val box = SquareBox(ctx)
    private val cover = ImageView(ctx)
    private val pin = ImageView(ctx)
    private val name = TextView(ctx)
    private val count = TextView(ctx)

    init {
        val list = style == ALBUM_LIST
        orientation = if (list) HORIZONTAL else VERTICAL
        if (list) gravity = Gravity.CENTER_VERTICAL
        setPadding(px(5f), px(5f), px(5f), px(if (style == ALBUM_CARDS) 5f else 9f))
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        cover.setBackgroundColor(0xFF17171A.toInt())
        box.addView(cover, FrameLayout.LayoutParams(-1, -1))
        pin.setImageResource(R.drawable.ic_pin)
        pin.setPadding(px(5f), px(5f), px(5f), px(5f))
        pin.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
        box.addView(pin, FrameLayout.LayoutParams(px(if (list) 20f else 26f), px(if (list) 20f else 26f), Gravity.TOP or Gravity.END).apply { setMargins(0, px(6f), px(6f), 0) })
        addView(box, if (list) LayoutParams(px(72f), -2) else LayoutParams(-1, -2))

        name.apply { setTextColor(0xFFF7F7F9.toInt()); typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        count.apply { setTextColor(if (style == ALBUM_CARDS) 0xFFD5D5DA.toInt() else 0xFFA2A2AA.toInt()); maxLines = 1 }
        val text = LinearLayout(ctx).apply { orientation = VERTICAL }
        if (style == ALBUM_CIRCLES) { name.gravity = Gravity.CENTER; count.gravity = Gravity.CENTER }
        text.addView(name, LayoutParams(-1, -2)); text.addView(count, LayoutParams(-1, -2))
        when (style) {
            // el nombre va escrito sobre la portada
            ALBUM_CARDS -> {
                box.addView(View(ctx).apply {
                    background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xE6000000.toInt(), 0x00000000, 0x00000000))
                }, FrameLayout.LayoutParams(-1, -1))
                text.setPadding(px(12f), 0, px(10f), px(10f))
                box.addView(text, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            }
            ALBUM_LIST -> { text.setPadding(px(16f), 0, 0, 0); addView(text, LayoutParams(0, -2, 1f)) }
            else -> { text.setPadding(px(4f), px(6f), px(4f), 0); addView(text, LayoutParams(-1, -2)) }
        }
    }

    fun bind(a: Album, pinned: Boolean, columns: Int) {
        val round = style == ALBUM_CIRCLES
        val radius = d * when (style) {
            ALBUM_LIST -> 16f
            else -> listOf(24f, 20f, 16f, 12f)[(columns - 2).coerceIn(0, 3)]
        }
        box.shape = if (style == ALBUM_CARDS) (if (columns <= 2) 1.18f else 1.3f) else 1f
        box.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                if (round) outline.setOval(0, 0, view.width, view.height) else outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
        box.clipToOutline = !round
        cover.outlineProvider = box.outlineProvider
        cover.clipToOutline = true
        box.invalidateOutline()
        cover.invalidateOutline()
        cover.loadThumb(a.cover)
        pin.visibility = if (pinned) View.VISIBLE else View.GONE
        name.text = a.name
        name.textSize = if (style == ALBUM_LIST) 17f else if (columns <= 2) 15f else if (columns == 3) 13f else 11f
        count.text = if (columns <= 3) "${a.items.size} " + tr("items", "elementos") else "${a.items.size}"
        count.textSize = if (columns <= 3) 12f else 10f
        contentDescription = "album " + a.name
    }
}

/** Álbumes en cuadrícula nativa: pellizca para poner 2, 3, 4 o 5 por fila. */
@SuppressLint("ViewConstructor", "NotifyDataSetChanged", "ClickableViewAccessibility")
class AlbumGrid(ctx: Context) : FrameLayout(ctx) {
    val list = RecyclerView(ctx)
    var onOpen: (Album) -> Unit = {}
    var onLong: (Album) -> Unit = {}
    var onColumns: (Int) -> Unit = {}
    var onSwipe: (Int) -> Unit = {}
    private var albums: List<Album> = emptyList()
    private var pinned: Set<String> = emptySet()
    private var columns = 0
    private var accent = 0
    private var style = ALBUM_CARDS
    private val topContent = mutableStateOf<(@Composable () -> Unit)?>(null)
    fun setTop(content: @Composable () -> Unit) { topContent.value = content }

    private class Holder(v: View) : RecyclerView.ViewHolder(v)

    private val adapter = object : RecyclerView.Adapter<Holder>() {
        // el primero es el selector de diseño con los álbumes inteligentes
        override fun getItemCount() = albums.size + 1
        override fun getItemViewType(position: Int) = if (position == 0) -1 else style
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            if (viewType == -1) {
                val top = ComposeView(context).apply {
                    layoutParams = RecyclerView.LayoutParams(-1, -2)
                    tag = "top"
                    setContent { topContent.value?.invoke() }
                }
                return Holder(top)
            }
            val v = AlbumCell(context, viewType).apply { layoutParams = RecyclerView.LayoutParams(-1, -2); isClickable = true }
            val h = Holder(v)
            v.setOnClickListener { albums.getOrNull(h.bindingAdapterPosition - 1)?.let(onOpen) }
            v.setOnLongClickListener {
                val a = albums.getOrNull(h.bindingAdapterPosition - 1) ?: return@setOnLongClickListener false
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onLong(a)
                true
            }
            return h
        }
        override fun onBindViewHolder(h: Holder, position: Int) {
            if (position == 0) return
            val a = albums[position - 1]
            (h.itemView as AlbumCell).bind(a, a.dir in pinned, columns)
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
    // sin "zoom con doble toque": al deslizar rápido varias veces se confundía y frenaba la lista
    init { pinch.isQuickScaleEnabled = false }
    private var swiping = false
    private var multi = false
    private var onTop = false

    init {
        val d = resources.displayMetrics.density
        list.adapter = adapter
        list.itemAnimator = null
        list.clipToPadding = false
        list.isNestedScrollingEnabled = false
        list.setItemViewCacheSize(16)
        list.setPadding((8 * d).toInt(), 0, (8 * d).toInt(), (110 * d).toInt())
        list.setBackgroundColor(Color.TRANSPARENT)
        addView(list, LayoutParams(-1, -1))
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val d = resources.displayMetrics.density
        pinch.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; swiping = false; multi = false
                // la fila de álbumes inteligentes se desliza sola
                onTop = list.findChildViewUnder(e.x, e.y)?.tag == "top"
            }
            MotionEvent.ACTION_POINTER_DOWN -> { multi = true; cancelList(e) }
            MotionEvent.ACTION_MOVE -> if (!multi && !swiping && !onTop && list.scrollState == RecyclerView.SCROLL_STATE_IDLE &&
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

    fun show(newAlbums: List<Album>, newPinned: Set<String>, newColumns: Int, newAccent: Int, newStyle: Int) {
        val changed = newAlbums !== albums || newPinned != pinned || newAccent != accent
        val relayout = newColumns != columns || newStyle != style
        albums = newAlbums; pinned = newPinned; accent = newAccent; style = newStyle
        if (relayout) {
            val first = (list.layoutManager as? GridLayoutManager)?.findFirstVisibleItemPosition() ?: 0
            columns = newColumns
            list.layoutManager = GridLayoutManager(context, newColumns).apply {
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int) = if (position == 0) newColumns else 1
                }
            }
            if (first > 0) list.scrollToPosition(first)
        }
        if (changed || relayout) adapter.notifyDataSetChanged()
    }
}
