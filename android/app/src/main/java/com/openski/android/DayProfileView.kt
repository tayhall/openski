package com.openski.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/**
 * Draws [DayProfile] points: runs in thick orange, lifts in thin blue, rests in thin grey, so the three differ in
 * weight as well as colour. A hole in the signal is left open.
 */
class DayProfileView(context: Context, private val points: List<ProfilePoint>) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val low = points.minOfOrNull { it.altM } ?: 0.0
    private val high = points.maxOfOrNull { it.altM } ?: 0.0

    init {
        contentDescription = "Height through the day, from ${low.toInt()} to ${high.toInt()} metres. Runs are the orange parts."
        isFocusable = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), Snow.dp(context, 140))

    override fun onDraw(canvas: Canvas) {
        val pad = Snow.dp(context, 4).toFloat()
        val w = width - 2 * pad
        val h = height - 2 * pad
        // A flat day still gets a line in the middle rather than a division by nothing.
        val span = (high - low).coerceAtLeast(20.0)
        fun x(p: ProfilePoint) = pad + p.at * w
        fun y(p: ProfilePoint) = pad + (h * (1 - (p.altM - low) / span)).toFloat()
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            if (b.at - a.at > GAP) continue
            paint.color = when (b.kind) { SegmentKind.DESCENT -> Snow.ORANGE; SegmentKind.LIFT -> Snow.BLUE; else -> Snow.EDGE }
            paint.strokeWidth = Snow.dp(context, if (b.kind == SegmentKind.DESCENT) 4 else 2).toFloat()
            canvas.drawLine(x(a), y(a), x(b), y(b), paint)
        }
    }

    private companion object { const val GAP = 0.03f }
}
