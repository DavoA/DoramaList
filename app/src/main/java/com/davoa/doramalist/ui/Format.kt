package com.davoa.doramalist.ui

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

private val ru = Locale("ru")
private val short = DateTimeFormatter.ofPattern("d MMMM", ru)
private val full = DateTimeFormatter.ofPattern("d MMMM yyyy", ru)

fun parseDate(value: String?): LocalDate? = try {
    if (value.isNullOrBlank()) null else LocalDate.parse(value)
} catch (e: DateTimeParseException) {
    null
}

fun formatDate(value: String?): String? = parseDate(value)?.let {
    it.format(if (it.year == LocalDate.now().year) short else full)
}

/** plural(3, "серия", "серии", "серий") = "3 серии" */
fun plural(n: Int, one: String, few: String, many: String): String {
    val word = when {
        n % 100 in 11..14 -> many
        n % 10 == 1 -> one
        n % 10 in 2..4 -> few
        else -> many
    }
    return "$n $word"
}
