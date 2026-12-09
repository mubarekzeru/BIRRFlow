package com.example.calendar

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Exact, mathematically verified Ethiopian <-> Gregorian calendar conversion engine
 * based on Julian Day Number (JDN) arithmetic (Ethiopic Epoch JDN = 1723856).
 *
 * Ethiopian leap years occur every 4 years when (ethYear + 1) % 4 == 0 (i.e. ethYear % 4 == 3),
 * giving Pagume (month 13) 6 days instead of 5.
 * Never approximates dates or alters original calendar meaning.
 */
data class EthiopicDate(
    val year: Int,
    val month: Int, // 1..13 (Meskerem..Pagume)
    val day: Int    // 1..30 (or 1..5 / 1..6 for Pagume)
) : Comparable<EthiopicDate> {
    override fun compareTo(other: EthiopicDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    fun formatAmharic(): String = "${EthiopianCalendar.monthNameAmharic(month)} $day, $year ዓ.ም"
    fun formatEnglish(): String = "${EthiopianCalendar.monthNameEnglish(month)} $day, $year E.C."
    fun formatShort(): String = String.format(Locale.US, "%04d-%02d-%02d E.C.", year, month, day)
}

data class GregorianDate(
    val year: Int,
    val month: Int, // 1..12
    val day: Int    // 1..31
) : Comparable<GregorianDate> {
    override fun compareTo(other: GregorianDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    fun formatDisplay(): String {
        val monthName = GregorianMonths.getOrElse(month - 1) { "M$month" }
        return "$monthName $day, $year"
    }

    fun formatIso(): String = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    companion object {
        private val GregorianMonths = listOf(
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
        )
    }
}

object EthiopianCalendar {
    // JDN offset for the Ethiopic Calendar epoch (August 29, 8 CE Julian = JDN 1724221; formula offset 1723856)
    private const val JD_EPOCH_OFFSET_AMETE_MIHRET = 1723856L

    val amharicMonths: List<String> = listOf(
        "መስከረም", // 1
        "ጥቅምት",   // 2
        "ኅዳር",    // 3
        "ታኅሣሥ",   // 4
        "ጥር",     // 5
        "የካቲት",   // 6
        "መጋቢት",   // 7
        "ሚያዝያ",   // 8
        "ግንቦት",   // 9
        "ሰኔ",     // 10
        "ሐምሌ",    // 11
        "ነሐሴ",    // 12
        "ጳጉሜ"     // 13
    )

    val englishMonths: List<String> = listOf(
        "Meskerem",
        "Tikimt",
        "Hidar",
        "Tahsas",
        "Tir",
        "Yekatit",
        "Megabit",
        "Miyazya",
        "Ginbot",
        "Sene",
        "Hamle",
        "Nehase",
        "Pagume"
    )

    private val monthAliases: Map<String, Int> = mapOf(
        "መስከረም" to 1, "meskerem" to 1, "meskerm" to 1,
        "ጥቅምት" to 2, "tikimt" to 2, "tikemt" to 2, "teqemt" to 2,
        "ኅዳር" to 3, "ህዳር" to 3, "hidar" to 3, "hedar" to 3,
        "ታኅሣሥ" to 4, "ታህሳስ" to 4, "ታህሣሥ" to 4, "tahsas" to 4, "tahesas" to 4,
        "ጥር" to 5, "tir" to 5, "ter" to 5,
        "የካቲት" to 6, "yekatit" to 6,
        "መጋቢት" to 7, "megabit" to 7,
        "ሚያዝያ" to 8, "ሚያዚያ" to 8, "miyazya" to 8, "miazia" to 8, "miyazia" to 8,
        "ግንቦት" to 9, "ginbot" to 9, "genbot" to 9,
        "ሰኔ" to 10, "sene" to 10,
        "ሐምሌ" to 11, "ሀምሌ" to 11, "hamle" to 11,
        "ነሐሴ" to 12, "ነሀሴ" to 12, "nehase" to 12, "nehasie" to 12,
        "ጳጉሜ" to 13, "ጳጉሜን" to 13, "pagume" to 13, "pagumen" to 13
    )

    fun isEthiopicLeapYear(ethYear: Int): Boolean = Math.floorMod(ethYear + 1, 4) == 0

    fun daysInEthiopicMonth(ethYear: Int, ethMonth: Int): Int = when (ethMonth) {
        in 1..12 -> 30
        13 -> if (isEthiopicLeapYear(ethYear)) 6 else 5
        else -> throw IllegalArgumentException("Invalid Ethiopian month: $ethMonth")
    }

    fun monthNameAmharic(month: Int): String =
        amharicMonths.getOrElse(month - 1) { "ወር $month" }

    fun monthNameEnglish(month: Int): String =
        englishMonths.getOrElse(month - 1) { "Month $month" }

    fun monthLabelBilingual(month: Int): String =
        "${monthNameAmharic(month)} (${monthNameEnglish(month)})"

    /**
     * Parses an Ethiopian month name in Amharic or English (including common spelling variations).
     */
    fun parseMonthName(raw: String): Int? {
        val cleaned = raw.trim().lowercase(Locale.US)
        if (cleaned.isEmpty()) return null
        monthAliases[cleaned]?.let { return it }
        // Check contains match for headers like "መስከረም 2019"
        for ((alias, monthNum) in monthAliases) {
            if (cleaned.contains(alias)) return monthNum
        }
        return null
    }

    /**
     * Converts a Gregorian date to Julian Day Number (Fliegel-Van Flandern exact formula).
     */
    fun gregorianToJdn(year: Int, month: Int, day: Int): Long {
        val a = (14 - month) / 12
        val y = year + 4800 - a
        val m = month + 12 * a - 3
        return day.toLong() +
            (153L * m + 2L) / 5L +
            365L * y +
            y / 4L -
            y / 100L +
            y / 400L -
            32045L
    }

    /**
     * Converts a Julian Day Number to GregorianDate.
     */
    fun jdnToGregorian(jdn: Long): GregorianDate {
        val a = jdn + 32044L
        val b = (4L * a + 3L) / 146097L
        val c = a - (146097L * b) / 4L
        val d = (4L * c + 3L) / 1461L
        val e = c - (1461L * d) / 4L
        val m = (5L * e + 2L) / 153L

        val day = (e - (153L * m + 2L) / 5L + 1L).toInt()
        val month = (m + 3L - 12L * (m / 10L)).toInt()
        val year = (100L * b + d - 4800L + m / 10L).toInt()
        return GregorianDate(year, month, day)
    }

    /**
     * Converts an EthiopicDate to Julian Day Number.
     */
    fun ethiopicToJdn(year: Int, month: Int, day: Int): Long {
        require(month in 1..13) { "Ethiopian month must be 1..13, got $month" }
        val maxDay = daysInEthiopicMonth(year, month)
        require(day in 1..maxDay) { "Ethiopian day must be 1..$maxDay for $year-$month, got $day" }
        return JD_EPOCH_OFFSET_AMETE_MIHRET +
            365L +
            365L * (year - 1) +
            Math.floorDiv(year, 4) +
            30L * month +
            day - 31L
    }

    /**
     * Converts a Julian Day Number to EthiopicDate.
     */
    fun jdnToEthiopic(jdn: Long): EthiopicDate {
        val r = Math.floorMod(jdn - JD_EPOCH_OFFSET_AMETE_MIHRET, 1461L)
        val n = Math.floorMod(r, 365L) + 365L * (r / 1460L)
        val year = (4L * Math.floorDiv(jdn - JD_EPOCH_OFFSET_AMETE_MIHRET, 1461L) +
            r / 365L -
            r / 1460L).toInt()
        val month = (n / 30L + 1L).toInt()
        val day = (Math.floorMod(n, 30L) + 1L).toInt()
        return EthiopicDate(year, month, day)
    }

    fun gregorianToEthiopic(year: Int, month: Int, day: Int): EthiopicDate =
        jdnToEthiopic(gregorianToJdn(year, month, day))

    fun gregorianToEthiopic(date: GregorianDate): EthiopicDate =
        gregorianToEthiopic(date.year, date.month, date.day)

    fun ethiopicToGregorian(year: Int, month: Int, day: Int): GregorianDate =
        jdnToGregorian(ethiopicToJdn(year, month, day))

    fun ethiopicToGregorian(date: EthiopicDate): GregorianDate =
        ethiopicToGregorian(date.year, date.month, date.day)

    fun fromEpochMillis(epochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): EthiopicDate {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = epochMillis }
        return gregorianToEthiopic(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun gregorianFromEpochMillis(epochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): GregorianDate {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = epochMillis }
        return GregorianDate(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun ethiopicToEpochMillis(
        ethYear: Int,
        ethMonth: Int,
        ethDay: Int,
        hourOfDay: Int = 12,
        minute: Int = 0,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val greg = ethiopicToGregorian(ethYear, ethMonth, ethDay)
        val cal = Calendar.getInstance(timeZone).apply {
            set(Calendar.YEAR, greg.year)
            set(Calendar.MONTH, greg.month - 1)
            set(Calendar.DAY_OF_MONTH, greg.day)
            set(Calendar.HOUR_OF_DAY, hourOfDay)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun todayEthiopic(): EthiopicDate = fromEpochMillis(System.currentTimeMillis())

    fun todayGregorian(): GregorianDate = gregorianFromEpochMillis(System.currentTimeMillis())

    fun formatDateForSystem(
        epochMillis: Long,
        useEthiopian: Boolean,
        ethYear: Int? = null,
        ethMonth: Int? = null,
        ethDay: Int? = null,
        preferAmharic: Boolean = true
    ): String {
        return if (useEthiopian) {
            val eth = if (ethYear != null && ethMonth != null && ethDay != null && ethYear > 0 && ethMonth in 1..13 && ethDay in 1..30) {
                EthiopicDate(ethYear, ethMonth, ethDay)
            } else {
                fromEpochMillis(epochMillis)
            }
            if (preferAmharic) eth.formatAmharic() else eth.formatEnglish()
        } else {
            gregorianFromEpochMillis(epochMillis).formatDisplay()
        }
    }
}
