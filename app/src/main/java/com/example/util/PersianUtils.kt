package com.example.util

import androidx.compose.ui.graphics.Color
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

data class JalaliDate(
    val year: Int,
    val month: Int,
    val day: Int,
    val dayOfWeek: Int,
    val hour: Int,
    val minute: Int
) {
    val monthName: String
        get() = MONTH_NAMES.getOrElse(month - 1) { "" }

    val weekdayFull: String
        get() = when (dayOfWeek) {
            Calendar.SATURDAY -> "شنبه"
            Calendar.SUNDAY -> "یکشنبه"
            Calendar.MONDAY -> "دوشنبه"
            Calendar.TUESDAY -> "سه‌شنبه"
            Calendar.WEDNESDAY -> "چهارشنبه"
            Calendar.THURSDAY -> "پنج‌شنبه"
            Calendar.FRIDAY -> "جمعه"
            else -> ""
        }

    val weekdayShort: String
        get() = when (dayOfWeek) {
            Calendar.SATURDAY -> "ش"
            Calendar.SUNDAY -> "ی"
            Calendar.MONDAY -> "د"
            Calendar.TUESDAY -> "س"
            Calendar.WEDNESDAY -> "چ"
            Calendar.THURSDAY -> "پ"
            Calendar.FRIDAY -> "ج"
            else -> ""
        }

    val dayKey: String get() = "$year-$month-$day"

    companion object {
        private val MONTH_NAMES = listOf(
            "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
            "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
        )
    }
}

sealed class EtaDisplay {
    data class Active(val minutes: String, val rawText: String) : EtaDisplay()
    data class OutOfService(val serviceStartTime: String) : EtaDisplay()

    /** The bus is at (or one minute from) the stop: no number, only the words. */
    object Arriving : EtaDisplay()

    object None : EtaDisplay()
}

object PersianUtils {

    private val PERSIAN_DIGITS = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    private val ARABIC_DIGITS = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')

    /**
     * Converts any ASCII or Arabic-Indic digits to Persian digits
     */
    fun toPersianDigits(input: Any?): String {
        if (input == null) return ""
        val str = input.toString()
        val builder = StringBuilder(str.length)
        for (ch in str) {
            when (ch) {
                in '0'..'9' -> builder.append(PERSIAN_DIGITS[ch - '0'])
                in '٠'..'٩' -> builder.append(PERSIAN_DIGITS[ch - '٠'])
                else -> builder.append(ch)
            }
        }
        return builder.toString()
    }

    /**
     * Converts any Persian or Arabic-Indic digits to ASCII '0'..'9'
     */
    fun toAsciiDigits(input: String): String {
        val builder = StringBuilder(input.length)
        for (ch in input) {
            val persianIdx = PERSIAN_DIGITS.indexOf(ch)
            val arabicIdx = if (persianIdx < 0) ARABIC_DIGITS.indexOf(ch) else -1
            when {
                persianIdx >= 0 -> builder.append(('0'.code + persianIdx).toChar())
                arabicIdx >= 0 -> builder.append(('0'.code + arabicIdx).toChar())
                else -> builder.append(ch)
            }
        }
        return builder.toString()
    }

    /**
     * Formats distance with meter / kilometer in Persian
     */
    fun formatDistance(meters: Double): String {
        return if (meters < 1000) {
            val m = meters.toInt()
            "${toPersianDigits(m)} متر"
        } else {
            val km = meters / 1000.0
            val formatted = String.format(Locale.US, "%.1f", km)
            "${toPersianDigits(formatted)} کیلومتر"
        }
    }

    /**
     * Normalizes text for search:
     * - unify Persian/Arabic digits -> ASCII digits
     * - unify 'ي' -> 'ی', 'ك' -> 'ک'
     * - unify 'ۀ' -> 'ه'
     * - strip diacritics (َ, ِ, ُ, ً, ٍ, ٌ, ْ, ّ)
     * - strip tatweel (ـ)
     * - ignore all spaces and punctuation
     */
    fun normalizeForSearch(text: String): String {
        var result = toAsciiDigits(text)
            .replace('ي', 'ی')
            .replace('ك', 'ک')
            .replace('ۀ', 'ه')
            .replace('ة', 'ه')
            .replace('آ', 'ا')
            .replace('إ', 'ا')
            .replace('أ', 'ا')
            .replace("ـ", "") // tatweel
            .replace(Regex("[\u064B-\u065F\u0670]"), "") // Arabic diacritics

        // Remove all whitespace and dashes/punctuations so "مسجدالمهدی" matches "مسجد المهدی"
        result = result.replace(Regex("[\\s\\-_/(),.]"), "")
        return result.lowercase()
    }

    /**
     * Extracts station code from pname: e.g. "مسجدالمهدی - کد ایستگاه : 2229"
     */
    fun extractStationCode(pname: String?): String? {
        if (pname.isNullOrBlank()) return null
        val normalized = toAsciiDigits(pname)
        val regex = Regex("کد\\s*ایستگاه\\s*[:：]\\s*(\\d+)")
        val match = regex.find(normalized)
        return match?.groupValues?.get(1)
    }

    /**
     * Parses ETA string according to requirements:
     * - If contains digits: extracts number e.g. "6 دقیقه" -> Active("6")
     * - If contains "شروع سرویس از XX:XX" or no digits -> OutOfService("۰۶:۰۰")
     */
    fun parseEta(rawEta: String?): EtaDisplay {
        if (rawEta.isNullOrBlank()) return EtaDisplay.None

        val asciiEta = toAsciiDigits(rawEta)

        // Check for out-of-service time pattern like "شروع سرویس از 06:00" or time "06:00"
        val timeRegex = Regex("(\\d{1,2}:\\d{2})")
        val timeMatch = timeRegex.find(asciiEta)
        if (asciiEta.contains("شروع") || asciiEta.contains("سرویس") && timeMatch != null) {
            val time = timeMatch?.value ?: "06:00"
            return EtaDisplay.OutOfService(toPersianDigits(time))
        }

        if (asciiEta.contains("کمتر") || asciiEta.contains("ثانیه") || asciiEta.contains("در حال ورود") || asciiEta.contains("ورود")) {
            return EtaDisplay.Arriving
        }

        // Extract Latin digits for active arrival
        val digitRegex = Regex("\\d+")
        val match = digitRegex.find(asciiEta)
        return if (match != null) {
            val minutesInt = match.value.toIntOrNull()
            // Anything <= 1 minute ("0", "0.5", "1 دقیقه") -> arriving at station
            if (minutesInt != null && minutesInt <= 1) EtaDisplay.Arriving
            else EtaDisplay.Active(minutes = toPersianDigits(match.value), rawText = rawEta)
        } else {
            // No ETA digits and not an overnight "شروع سرویس" notice -> waiting at origin
            EtaDisplay.None
        }
    }

    /**
     * Numeric ETA in minutes for active buses (0 when arriving now, null when out of service).
     */
    fun parseEtaMinutes(rawEta: String?): Int? {
        return when (val display = parseEta(rawEta)) {
            is EtaDisplay.Arriving -> 0
            is EtaDisplay.Active -> toAsciiDigits(display.minutes).toIntOrNull()
            else -> null
        }
    }

    /**
     * Generates a stable unique color for a transit line based on lineId
     */
    fun getLineColor(lineId: Int?): Color {
        if (lineId == null) return Color(0xFF2563EB)
        // Hash to hue between 0 and 360
        val hue = (abs(lineId.hashCode()) % 360).toFloat()
        return Color.hsl(hue = hue, saturation = 0.72f, lightness = 0.45f)
    }

    /**
     * Converts UTC epoch millis to a Jalali (Shamsi) calendar date in Asia/Tehran (+03:30).
     */
    fun toJalali(epochMillis: Long): JalaliDate {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran")).apply {
            timeInMillis = epochMillis
        }
        val gy = cal.get(Calendar.YEAR)
        val gm = cal.get(Calendar.MONTH) + 1
        val gd = cal.get(Calendar.DAY_OF_MONTH)
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)

        val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + (365 * gy) + ((gy2 + 3) / 4) - ((gy2 + 99) / 100) +
            ((gy2 + 399) / 400) + gd + gdm[gm - 1]
        var jy = -1595 + 33 * (days / 12053)
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm: Int
        val jd: Int
        if (days < 186) {
            jm = 1 + days / 31
            jd = 1 + (days % 31)
        } else {
            jm = 7 + (days - 186) / 30
            jd = 1 + (days - 186) % 30
        }
        return JalaliDate(jy, jm, jd, dayOfWeek, hour, minute)
    }

    fun formatJalaliDateTime(epochMillis: Long): String {
        val j = toJalali(epochMillis)
        val hh = j.hour.toString().padStart(2, '0')
        val mm = j.minute.toString().padStart(2, '0')
        return toPersianDigits("${j.day} ${j.monthName} • $hh:$mm")
    }
}
