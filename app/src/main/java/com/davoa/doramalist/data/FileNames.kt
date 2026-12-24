package com.davoa.doramalist.data

/** Что удалось понять из имени файла. episode = 0 значит «не распознано». */
data class ParsedName(val season: Int, val episode: Int, val dub: String)

object FileNames {
    private val noise = listOf(
        Regex("""\b\d{3,4}\s*[xх]\s*\d{3,4}\b""", RegexOption.IGNORE_CASE),
        Regex("""\b\d{3,4}[pр]\b""", RegexOption.IGNORE_CASE),
        Regex("""\b[hx]\s?26[45]\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(10|8)\s?bit\b""", RegexOption.IGNORE_CASE),
        Regex("""\b[2458]k\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(19|20)\d{2}\b"""),
    )
    private val seasonEpisode = Regex("""(?<![a-z])s(\d{1,2})\s*e(\d{1,3})""", RegexOption.IGNORE_CASE)
    private val outOf = Regex("""(?<!\d)(\d{1,3})\s*(?:из|of)\s*\d{1,3}""", RegexOption.IGNORE_CASE)
    private val before = Regex("""(?<!\d)(\d{1,3})\s*-?\s*(?:я|ая)?\s*сери""", RegexOption.IGNORE_CASE)
    private val after = Regex(
        """(?<!\p{L})(?:серия|сер|эпизод|episode|ep|e)\s*[#№-]?\s*(\d{1,3})(?!\d)""", RegexOption.IGNORE_CASE,
    )
    private val number = Regex("""(?<![\d\p{L}])\d{1,3}(?![\d\p{L}])""")
    private val seasonBefore = Regex("""(?<!\d)(\d{1,2})\s*-?\s*(?:й)?\s*сезон""", RegexOption.IGNORE_CASE)
    private val seasonAfter = Regex("""(?:сезон|season)\s*(\d{1,2})(?!\d)""", RegexOption.IGNORE_CASE)
    private val timestamp = Regex("""\d{4}-\d{2}-\d{2}|\d{8}""")
    private val brackets = Regex("""[\[(]([^\])]*)[\])]""")

    private val studios = linkedMapOf(
        "софтбокс" to "SoftBox",
        "softbox" to "SoftBox",
        "дублик" to "DubLik",
        "dublik" to "DubLik",
        "steponee" to "STEPonee",
        "hdrezka" to "HDrezka",
        "green tea" to "Green Tea",
        "дубляж" to "Дубляж",
        "оригинал" to "Оригинал",
        "субтитры" to "Субтитры",
    )

    fun parse(fileName: String): ParsedName = parseText(fileName.substringBeforeLast('.'))

    /** То же самое для подписи к видео, где расширения нет. */
    fun parseText(raw: String): ParsedName {
        // Telegram называет видео датой: video_2026-12-24_09-12-01. Номера серии там нет.
        val dated = timestamp.containsMatchIn(raw)
        val dub = dub(raw)
        var name = raw.replace('_', ' ').replace('.', ' ')
        noise.forEach { name = name.replace(it, " ") }

        seasonEpisode.find(name)?.let {
            return ParsedName(it.groupValues[1].toInt().coerceAtLeast(1), it.groupValues[2].toInt(), dub)
        }
        val season = (seasonBefore.find(name) ?: seasonAfter.find(name))?.groupValues?.get(1)?.toInt() ?: 1
        val explicit = (outOf.find(name) ?: before.find(name) ?: after.find(name))?.groupValues?.get(1)?.toInt()
        val withoutSeason = name.replace(seasonBefore, " ").replace(seasonAfter, " ")
        val episode = explicit
            ?: if (dated) 0 else number.findAll(withoutSeason).lastOrNull()?.value?.toInt() ?: 0
        return ParsedName(season.coerceAtLeast(1), episode, dub)
    }

    private fun dub(raw: String): String {
        val lower = raw.lowercase().replace('_', ' ')
        studios.entries.firstOrNull { it.key in lower }?.let { return it.value }
        return brackets.findAll(raw).map { it.groupValues[1].trim() }
            .firstOrNull { it.length in 3..30 && it.none(Char::isDigit) }.orEmpty()
    }

    fun normalize(text: String): String =
        text.lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() }
}
