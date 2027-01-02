package com.openski.android

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** The season dashboard at the top of the Progress tab: totals, bests and one row per day. Snow look. */
object SeasonCards {
    private fun date(ms: Long) = SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(ms))
    private fun whole(v: Double) = NumberFormat.getIntegerInstance().format(v.roundToInt())
    private fun metres(m: Double?) = if (m == null) "–" else "${whole(m)} m"

    fun add(column: LinearLayout, context: Context, season: SeasonStats, openDay: (String?) -> Unit) {
        fun t(text: String, type: Snow.Type = Snow.Type.BODY, tint: Int = Snow.INK) = Snow.text(context, text, type, tint)
        fun dp(v: Int) = Snow.dp(context, v)
        column.add(t("Your season", Snow.Type.HERO), bottom = 4)
        column.add(t("Every ski day tracked on this phone, from its GPS. Not yet checked on snow.", Snow.Type.CAPTION, Snow.INK_SOFT), bottom = 12)

        if (season.days == 0) {
            val empty = Snow.card(context, 20)
            empty.add(t("No runs yet", Snow.Type.TITLE))
            empty.add(t("Start a ski day at the top of your first run. Speed, distance and height skied appear here.", Snow.Type.BODY, Snow.INK_SOFT), top = 6)
            empty.add(Snow.button(context, "Open ski day", Snow.ButtonKind.SECONDARY) { openDay(null) }, top = 14)
            column.add(empty, bottom = 24)
            return
        }

        fun tile(value: String, label: String) = Snow.card(context, 16).apply {
            add(t(value, Snow.Type.DISPLAY))
            add(t(label, Snow.Type.CAPTION, Snow.INK_SOFT))
            contentDescription = "$value $label"
            isFocusable = true
        }
        fun pair(left: View, right: View) = LinearLayout(context).apply {
            addView(left, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(6) })
            addView(right, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(6) })
        }
        column.add(pair(tile("${season.days}", if (season.days == 1) "day" else "days"),
            tile("${season.runs}", if (season.runs == 1) "run" else "runs")), bottom = 12)
        column.add(pair(tile(metres(season.descendedM), "skied down" + season.daysWithoutHeight.let {
            if (it == 0 || season.descendedM == null) "" else " · $it ${if (it == 1) "day" else "days"} without height" }),
            tile(SkiDayText.distance(season.distanceM), "distance skied")), bottom = 12)

        val bests = Snow.card(context, 18)
        bests.add(t("Bests", Snow.Type.TITLE))
        fun best(label: String, value: String, record: Best) {
            val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(48) }
            val words = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            words.add(t(label, Snow.Type.STRONG))
            words.add(t(date(record.startedAtMs) + (record.run?.let { " · run $it" } ?: ""), Snow.Type.CAPTION, Snow.INK_SOFT))
            row.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(t(value, Snow.Type.DISPLAY, Snow.ORANGE_TEXT))
            row.isFocusable = true
            row.setOnClickListener { openDay(record.dayId) }
            bests.add(row, top = 10)
        }
        season.topSpeed?.let { best("Top speed", SkiDayText.speed(it.value), it) }
        season.longestRun?.let { best("Longest run", SkiDayText.distance(it.value), it) }
        season.biggestDay?.let { best("Biggest day", metres(it.value), it) }
        column.add(bests, bottom = 12)

        val days = Snow.card(context, 18)
        days.add(t("Days", Snow.Type.TITLE))
        // The card stays readable on one screen; older days are on the ski day screen.
        season.rows.take(SHOWN_DAYS).forEach { d ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56)
                isFocusable = true
                setOnClickListener { openDay(d.id) }
            }
            row.add(t("${date(d.startedAtMs)}  ›", Snow.Type.STRONG))
            row.add(t("${d.runs} ${if (d.runs == 1) "run" else "runs"} · ${metres(d.descendedM)} · ${SkiDayText.distance(d.distanceM)} · " +
                "top ${SkiDayText.speed(d.topSpeedMps)}", Snow.Type.BODY, Snow.INK_SOFT))
            days.add(row, top = 8)
        }
        column.add(days, bottom = 28)
    }

    private const val SHOWN_DAYS = 14
}
