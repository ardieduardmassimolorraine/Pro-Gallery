package com.progallery.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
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
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.bumptech.glide.Glide
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

const val MODE_GRID = 0
const val MODE_MOSAIC = 1
const val MODE_LIST = 2

/** Grupo de recuerdos que se muestra arriba de la galería. */
data class Memory(val title: String, val items: List<Media>)

private sealed class Entry {
    class Memories(val list: List<Memory>) : Entry()
    class Header(val title: String, val from: Int, var count: Int) : Entry()
    class Item(val m: Media, val index: Int) : Entry()
}

private fun dayTitle(ms: Long): String {
    val now = Calendar.getInstance()
    val d = Calendar.getInstance().apply { timeInMillis = ms }
    fun same(a: Calendar) = a.get(Calendar.YEAR) == d.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR)
    if (same(now)) return "Hoy"
    now.add(Calendar.DAY_OF_YEAR, -1)
    if (same(now)) return "Ayer"
    val pattern = if (d.get(Calendar.YEAR) == Calendar.getInstance().get(Calendar.YEAR)) "EEEE d 'de' MMMM" else "d 'de' MMMM yyyy"
    return SimpleDateFormat(pattern, Locale("es")).format(Date(ms)).replaceFirstChar { it.uppercase() }
}

private fun View.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

private fun View.round(radius: Int) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius.toFloat())
    }
    clipToOutline = true
}

private fun pill(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }

/** Celda cuadrada o proporcional (mosaico). */
private class ThumbCell(ctx: Context) : FrameLayout(ctx) {
    var ratio = 1f
    val image = ImageView(ctx)
    private val badge = TextView(ctx)
    private val heart = TextView(ctx)
    private val veil = View(ctx)
    private val check = TextView(ctx)

    init {
        round(dp(10f))
        setBackgroundColor(0xFF1C181B.toInt())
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

    fun bind(m: Media, favorite: Boolean) {
        contentDescription = m.name
        badge.visibility = if (m.isVideo) View.VISIBLE else View.GONE
        if (m.isVideo) badge.text = "▶ " + if (m.duration > 0) fmtDuration(m.duration) else "video"
        heart.visibility = if (favorite) View.VISIBLE else View.GONE
        image.loadThumb(m)
    }

    fun select(selecting: Boolean, selected: Boolean, accent: Int) {
        veil.visibility = if (selected) View.VISIBLE else View.GONE
        check.visibility = if (selecting) View.VISIBLE else View.GONE
        check.text = if (selected) "✓" else ""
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

private class Holder(v: View) : RecyclerView.ViewHolder(v)

/** Galería fluida basada en RecyclerView: cuadrícula, mosaico o lista, pellizco, selección arrastrando y barra rápida. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility", "NotifyDataSetChanged")
class GalleryGrid(ctx: Context) : FrameLayout(ctx) {
    val list = RecyclerView(ctx)
    var onOpen: (Int) -> Unit = {}
    var onSelect: (Set<String>) -> Unit = {}
    var onColumns: (Int) -> Unit = {}
    var onMemory: (Memory) -> Unit = {}
    var accent: Int = 0xFFFF2D4F.toInt()

    private var entries: List<Entry> = emptyList()
    private var media: List<Media> = emptyList()
    private var memories: List<Memory> = emptyList()
    private var selected: Set<String> = emptySet()
    private var favorites: Set<String> = emptySet()
    private var mode = -1
    private var columns = 3
    private var headers = true

    private var dragAnchor = -1
    private var dragBase: Set<String> = emptySet()
    private var lastY = 0f
    private var lastX = 0f
    private val autoScroll = object : Runnable {
        override fun run() {
            if (dragAnchor < 0) return
            val edge = dp(90f)
            val dy = if (lastY > list.height - edge) dp(12f) else if (lastY < edge) -dp(12f) else 0
            if (dy != 0) { list.scrollBy(0, dy); extendSelection(lastX, lastY) }
            list.postOnAnimation(this)
        }
    }

    private val scroller = Scroller(ctx)

    private val adapter = object : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = entries.size
        override fun getItemViewType(position: Int) = when (entries[position]) {
            is Entry.Memories -> 3
            is Entry.Header -> 0
            is Entry.Item -> if (mode == MODE_LIST) 2 else 1
        }

        override fun onCreateViewHolder(parent: ViewGroup, type: Int): Holder {
            val v: View = when (type) {
                0 -> TextView(context).apply {
                    setTextColor(0xFFF7F2F4.toInt()); textSize = 15f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setPadding(dp(8f), dp(18f), dp(8f), dp(8f))
                }
                1 -> ThumbCell(context)
                2 -> ListRow(context)
                else -> memoriesView()
            }
            if (type == 1) v.layoutParams = RecyclerView.LayoutParams(-1, -2)
            if (type == 0 || type == 2) v.layoutParams = RecyclerView.LayoutParams(-1, -2)
            val h = Holder(v)
            if (type == 1 || type == 2) {
                v.setOnClickListener {
                    val e = entries.getOrNull(h.bindingAdapterPosition) as? Entry.Item ?: return@setOnClickListener
                    if (selected.isNotEmpty()) onSelect(toggle(e.m.path)) else onOpen(e.index)
                }
                v.setOnLongClickListener {
                    val pos = h.bindingAdapterPosition
                    val e = entries.getOrNull(pos) as? Entry.Item ?: return@setOnLongClickListener false
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    dragBase = selected
                    dragAnchor = pos
                    list.parent?.requestDisallowInterceptTouchEvent(true)
                    onSelect(selected + e.m.path)
                    list.postOnAnimation(autoScroll)
                    true
                }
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
            when (e) {
                is Entry.Header -> (h.itemView as TextView).text = e.title
                is Entry.Memories -> bindMemories(h.itemView as RecyclerView, e.list)
                is Entry.Item -> {
                    val m = e.m
                    val cell = if (mode == MODE_LIST) (h.itemView as ListRow).thumb else h.itemView as ThumbCell
                    cell.ratio = if (mode == MODE_MOSAIC && m.width > 0 && m.height > 0)
                        (m.height.toFloat() / m.width).coerceIn(0.65f, 1.6f) else 1f
                    cell.bind(m, m.path in favorites)
                    cell.select(selected.isNotEmpty(), m.path in selected, accent)
                    if (mode == MODE_LIST) {
                        val row = h.itemView as ListRow
                        row.contentDescription = m.name
                        row.title.text = m.name
                        row.sub.text = fmtSize(m.size) + "  ·  " + SimpleDateFormat("d MMM yyyy, HH:mm", Locale("es")).format(Date(m.date))
                    }
                }
            }
        }

        override fun onBindViewHolder(h: Holder, position: Int, payloads: MutableList<Any>) {
            val e = entries[position]
            if (payloads.isEmpty() || e !is Entry.Item) { onBindViewHolder(h, position); return }
            val cell = if (mode == MODE_LIST) (h.itemView as ListRow).thumb else h.itemView as ThumbCell
            cell.select(selected.isNotEmpty(), e.m.path in selected, accent)
        }

        override fun onViewRecycled(h: Holder) {
            val cell = (h.itemView as? ThumbCell) ?: (h.itemView as? ListRow)?.thumb ?: return
            try { Glide.with(cell.image).clear(cell.image) } catch (e: IllegalArgumentException) { }
        }
    }

    private fun toggle(p: String): Set<String> = if (p in selected) selected - p else selected + p

    init {
        list.adapter = adapter
        list.itemAnimator = null
        list.setItemViewCacheSize(24)
        list.clipToPadding = false
        list.overScrollMode = View.OVER_SCROLL_ALWAYS
        list.recycledViewPool.setMaxRecycledViews(1, 60)
        list.addItemDecoration(object : RecyclerView.ItemDecoration() {
            override fun getItemOffsets(out: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
                if (view is ThumbCell) { val g = dp(1.5f); out.set(g, g, g, g) }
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
        list.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                pinch.onTouchEvent(e)
                if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) dragAnchor = -1
                return dragAnchor >= 0 || e.pointerCount > 1
            }

            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
                pinch.onTouchEvent(e)
                if (dragAnchor >= 0 && e.actionMasked == MotionEvent.ACTION_MOVE) {
                    lastX = e.x; lastY = e.y
                    extendSelection(e.x, e.y)
                }
                if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) dragAnchor = -1
            }

            override fun onRequestDisallowInterceptTouchEvent(disallow: Boolean) {}
        })
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) = scroller.wake()
        })
        addView(list, LayoutParams(-1, -1))
        addView(scroller, LayoutParams(dp(34f), -1, Gravity.END))
        lastY = -1f
    }

    private fun extendSelection(x: Float, y: Float) {
        val child = list.findChildViewUnder(x, y) ?: return
        val pos = list.getChildAdapterPosition(child)
        if (pos < 0 || dragAnchor < 0) return
        val range = entries.subList(minOf(dragAnchor, pos), maxOf(dragAnchor, pos) + 1)
        val next = dragBase + range.filterIsInstance<Entry.Item>().map { it.m.path }
        if (next != selected) onSelect(next)
    }

    private fun memoriesView(): RecyclerView = RecyclerView(context).apply {
        layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
        layoutParams = RecyclerView.LayoutParams(-1, dp(188f))
        setPadding(dp(4f), dp(4f), dp(4f), 0)
        clipToPadding = false
        itemAnimator = null
    }

    private fun bindMemories(rv: RecyclerView, data: List<Memory>) {
        rv.adapter = object : RecyclerView.Adapter<Holder>() {
            override fun getItemCount() = data.size
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
                val card = FrameLayout(context).apply {
                    round(dp(18f))
                    layoutParams = RecyclerView.LayoutParams(dp(128f), -1).apply { setMargins(dp(4f), 0, dp(4f), 0) }
                }
                card.addView(ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }, LayoutParams(-1, -1))
                card.addView(View(context).apply {
                    background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xE6000000.toInt(), 0x00000000, 0x00000000))
                }, LayoutParams(-1, -1))
                card.addView(TextView(context).apply {
                    setTextColor(Color.WHITE); textSize = 14f; typeface = Typeface.DEFAULT_BOLD; maxLines = 2
                    setPadding(dp(12f), 0, dp(10f), dp(12f))
                }, LayoutParams(-1, -2, Gravity.BOTTOM))
                return Holder(card)
            }

            override fun onBindViewHolder(h: Holder, position: Int) {
                val card = h.itemView as FrameLayout
                val mem = data[position]
                (card.getChildAt(0) as ImageView).loadThumb(mem.items.first())
                (card.getChildAt(2) as TextView).text = mem.title
                card.setOnClickListener { onMemory(mem) }
            }
        }
    }

    fun show(
        newMedia: List<Media>, newMode: Int, newColumns: Int, newHeaders: Boolean,
        newSelected: Set<String>, newFavorites: Set<String>, newMemories: List<Memory>
    ) {
        val rebuild = newMedia !== media || newHeaders != headers || newMemories != memories || newMode != mode
        val relayout = newMode != mode || newColumns != columns
        val favChanged = newFavorites != favorites
        val selChanged = newSelected != selected
        media = newMedia; headers = newHeaders; memories = newMemories
        selected = newSelected; favorites = newFavorites
        val keep = firstVisible()
        mode = newMode; columns = newColumns
        if (rebuild) entries = build()
        if (relayout) applyLayout(keep)
        if (rebuild || relayout || favChanged) adapter.notifyDataSetChanged()
        else if (selChanged) adapter.notifyItemRangeChanged(0, entries.size, "sel")
        scroller.invalidate()
    }

    private fun build(): List<Entry> {
        val out = ArrayList<Entry>(media.size + 64)
        if (memories.isNotEmpty()) out.add(Entry.Memories(memories))
        var last = ""
        var header: Entry.Header? = null
        val cal = Calendar.getInstance()
        var lastDay = -1
        media.forEachIndexed { i, m ->
            if (headers) {
                cal.timeInMillis = m.date
                val day = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
                if (day != lastDay) {
                    lastDay = day
                    last = dayTitle(m.date)
                    header = Entry.Header(last, i, 0).also { out.add(it) }
                }
                header?.let { it.count++ }
            }
            out.add(Entry.Item(m, i))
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

        private fun showing() = entries.size > 45 && (dragging || System.currentTimeMillis() < visibleUntil)

        private fun thumbTop(): Float {
            val total = (list.computeVerticalScrollRange() - list.computeVerticalScrollExtent()).coerceAtLeast(1)
            val frac = (list.computeVerticalScrollOffset().toFloat() / total).coerceIn(0f, 1f)
            return dp(6f) + frac * (height - list.paddingBottom - dp(64f))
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
                    if (!showing() || e.y < t - dp(20f) || e.y > t + dp(76f)) return false
                    dragging = true
                    parent.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    val f = (e.y / (height - list.paddingBottom)).coerceIn(0f, 1f)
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
