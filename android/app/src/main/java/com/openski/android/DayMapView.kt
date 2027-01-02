package com.openski.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/**
 * The day's track over the downloaded pistes. Pistes are thin and pale in their colours, lifts dashed, and the skier's
 * own runs are thick orange on top, so what was skied stands out from what is there.
 */
class DayMapView(context: Context, private val fixes: List<GpsFix>, private val spans: List<ProfileSpan>,
                 private val ways: List<ResortWay>) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val dash = DashPathEffect(floatArrayOf(Snow.dp(context, 6).toFloat(), Snow.dp(context, 5).toFloat()), 0f)
    private var map: DayMap? = null

    init {
        contentDescription = "Map of where you went, north at the top. Runs are the thick orange lines."
        isFocusable = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), Snow.dp(context, 300))

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val pad = Snow.dp(context, 10)
        map = DayMap.build(fixes, spans, ways, (w - 2 * pad).toFloat(), (h - 2 * pad).toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        val m = map ?: return
        val pad = Snow.dp(context, 10).toFloat()
        canvas.clipRect(0, 0, width, height)
        canvas.translate(pad, pad)
        fun line(points: List<MapPoint>, color: Int, widthDp: Int) {
            if (points.size < 2) return
            val path = Path()
            path.moveTo(points[0].x, points[0].y)
            for (i in 1 until points.size) path.lineTo(points[i].x, points[i].y)
            paint.color = color
            paint.strokeWidth = Snow.dp(context, widthDp).toFloat()
            canvas.drawPath(path, paint)
        }
        m.ways.forEach { w ->
            paint.pathEffect = if (w.lift) dash else null
            val color = if (w.lift) Snow.EDGE else when (w.difficulty) {
                "novice", "easy" -> Snow.BLUE
                "intermediate" -> Snow.RED
                "advanced", "expert", "freeride" -> Snow.INK
                else -> Snow.GLACIER_DEEP
            }
            line(w.points, (color and 0x00FFFFFF) or (0x80 shl 24), if (w.lift) 2 else 3)
        }
        paint.pathEffect = null
        // Runs last, so a lift line ridden beside them never hides what was skied.
        // Over a piste map a solid blue lift would read as a blue piste, so ridden lifts go dark and dashed there.
        val mapped = m.ways.isNotEmpty()
        m.track.filter { it.kind != SegmentKind.DESCENT }.forEach {
            val lift = it.kind == SegmentKind.LIFT
            paint.pathEffect = if (lift && mapped) dash else null
            line(it.points, if (!lift) Snow.EDGE else if (mapped) Snow.INK else Snow.BLUE, 2)
        }
        paint.pathEffect = null
        m.track.filter { it.kind == SegmentKind.DESCENT }.forEach { line(it.points, Snow.ORANGE, 4) }
    }
}
