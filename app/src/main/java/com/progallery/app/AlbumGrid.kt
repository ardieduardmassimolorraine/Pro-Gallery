package com.progallery.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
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
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

private class SquareBox(ctx: Context) : FrameLayout(ctx) {
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, w)
}

private class AlbumCell(ctx: Context) : LinearLayout(ctx) {
    val box = SquareBox(ctx)
    val cover = ImageView(ctx)
    val pin = TextView(ctx)
    val name = TextView(ctx)
    val count = TextView(ctx)
    private val d = ctx.resources.displayMetrics.density

    init {
        orientation = VERTICAL
        setPadding((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (8 * d).toInt())
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        box.addView(cover, FrameLayout.LayoutParams(-1, -1))
        pin.apply { text = "📌"; textSize = 13f; gravity = Gravity.CENTER }
        box.addView(pin, FrameLayout.LayoutParams((28 * d).toInt(), (28 * d).toInt(), Gravity.TOP or Gravity.END).apply { setMargins(0, (8 * d).toInt(), (8 * d).toInt(), 0) })
        addView(box, LayoutParams(-1, -2))
        name.apply { setTextColor(0xFFF7F2F4.toInt()); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding((4 * d).toInt(), (6 * d).toInt(), 0, 0) }
        count.apply { setTextColor(0xFFA9A0AC.toInt()); maxLines = 1; setPadding((4 * d).toInt(), 0, 0, 0) }
        addView(name); addView(count)
    }

    fun bind(a: Album, pinned: Boolean, columns: Int, accent: Int) {
        val radius = d * listOf(30f, 26f, 18f, 14f)[(columns - 2).coerceIn(0, 3)]
        box.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
        box.clipToOutline = true
        box.foreground = GradientDrawable().apply { cornerRadius = radius; setStroke((1.4f * d).toInt(), accent) }
        box.invalidateOutline()
        cover.loadThumb(a.cover)
        pin.visibility = if (pinned) View.VISIBLE else View.GONE
        pin.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xCC000000.toInt()); setStroke((1 * d).toInt(), accent) }
        name.text = a.name
        name.textSize = if (columns <= 2) 15f else if (columns == 3) 13f else 11f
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

    private class Holder(v: View) : RecyclerView.ViewHolder(v)

    private val adapter = object : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = albums.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val v = AlbumCell(context).apply { layoutParams = RecyclerView.LayoutParams(-1, -2); isClickable = true }
            val h = Holder(v)
            v.setOnClickListener { albums.getOrNull(h.bindingAdapterPosition)?.let(onOpen) }
            v.setOnLongClickListener {
                val a = albums.getOrNull(h.bindingAdapterPosition) ?: return@setOnLongClickListener false
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onLong(a)
                true
            }
            return h
        }
        override fun onBindViewHolder(h: Holder, position: Int) {
            val a = albums[position]
            (h.itemView as AlbumCell).bind(a, a.dir in pinned, columns, accent)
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

    fun show(newAlbums: List<Album>, newPinned: Set<String>, newColumns: Int, newAccent: Int) {
        val changed = newAlbums !== albums || newPinned != pinned || newAccent != accent
        val relayout = newColumns != columns
        albums = newAlbums; pinned = newPinned; accent = newAccent
        if (relayout) {
            val first = (list.layoutManager as? GridLayoutManager)?.findFirstVisibleItemPosition() ?: 0
            columns = newColumns
            list.layoutManager = GridLayoutManager(context, newColumns)
            if (first > 0) list.scrollToPosition(first)
        }
        if (changed || relayout) adapter.notifyDataSetChanged()
    }
}
