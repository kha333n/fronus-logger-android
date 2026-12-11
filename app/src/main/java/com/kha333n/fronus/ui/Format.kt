package com.kha333n.fronus.ui

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** The inverter's time zone: every time and day in the app is shown in it. */
val ZONE: ZoneId = ZoneId.of("Asia/Karachi")

private val grouping = NumberFormat.getIntegerInstance(Locale.US)
private fun fmt(pattern: String, v: Double) = String.format(Locale.US, pattern, v)

/** Power split into number and unit: 640 W, 1.24 kW, 12.4 kW. */
fun powerParts(w: Double?): Pair<String, String> = when {
    w == null -> "–" to "W"
    abs(w) < 1000 -> grouping.format(w.roundToLong()) to "W"
    abs(w) < 10_000 -> fmt("%.2f", w / 1000) to "kW"
    else -> fmt("%.1f", w / 1000) to "kW"
}

fun watts(w: Double?): String = powerParts(w).let { (n, u) -> "$n $u" }

/** kW with two decimals for chart readouts. */
fun kw(w: Double?): String = if (w == null) "–" else fmt("%.2f", w / 1000) + " kW"

fun kwhNum(v: Double?): String = when {
    v == null -> "–"
    abs(v) >= 1000 -> grouping.format(v.roundToLong())
    abs(v) >= 100 -> fmt("%.0f", v)
    else -> fmt("%.1f", v)
}

fun kwh(v: Double?): String = kwhNum(v) + " kWh"

fun one(v: Double?, unit: String = ""): String = if (v == null) "–" else fmt("%.1f", v) + unit
fun whole(v: Double?, unit: String = ""): String = if (v == null) "–" else grouping.format(v.roundToLong()) + unit
fun pct(v: Double?): String = whole(v, "%")

fun currencySymbol(currency: String?): String = when (currency) {
    null, "", "PKR" -> "Rs"
    else -> currency
}

fun money(v: Double?, currency: String?): String =
    if (v == null) "–" else "${currencySymbol(currency)} " + grouping.format(v.roundToLong())

/** A unit price: Rs 54, Rs 54.5. */
fun price(v: Double?, currency: String?): String =
    if (v == null) "–" else "${currencySymbol(currency)} " + plainNumber(v)

fun plainNumber(v: Double): String =
    BigDecimal(v).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

fun ageText(sec: Long): String = when {
    sec < 5 -> "just now"
    sec < 60 -> "$sec s ago"
    sec < 3600 -> "${sec / 60} min ago"
    sec < 86_400 -> "${sec / 3600} h ago"
    else -> "${sec / 86_400} d ago"
}

fun durationText(sec: Long): String = when {
    sec < 60 -> "under a minute"
    sec < 3600 -> "${sec / 60} min"
    sec < 86_400 -> "${sec / 3600} h ${(sec % 3600) / 60} m"
    else -> "${sec / 86_400} d ${(sec % 86_400) / 3600} h"
}

fun hhmm(ts: Long): String = Instant.ofEpochSecond(ts).atZone(ZONE).format(DateTimeFormatter.ofPattern("HH:mm"))

fun shortDate(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.US))

/** Today / Yesterday / Tue 9 Dec. */
fun dayName(d: LocalDate): String {
    val today = LocalDate.now(ZONE)
    return when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> if (d.year == today.year) shortDate(d) else d.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.US))
    }
}

fun dateOf(ts: Long): LocalDate = Instant.ofEpochSecond(ts).atZone(ZONE).toLocalDate()

fun modeName(mode: String?): String = when (mode) {
    "L" -> "Grid (line mode)"
    "B" -> "Battery"
    "S" -> "Standby"
    "F" -> "Fault"
    "P" -> "Power on"
    "H" -> "Power saving"
    "D" -> "Shut down"
    null -> "–"
    else -> mode
}
