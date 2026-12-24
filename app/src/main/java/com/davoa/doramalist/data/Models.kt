package com.davoa.doramalist.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TvPage(val page: Int = 1, val results: List<TvItem> = emptyList(), val totalPages: Int = 1)

@Serializable
data class TvItem(
    val id: Int = 0,
    val name: String = "",
    val originalName: String = "",
    val overview: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val firstAirDate: String? = null,
    val voteAverage: Double = 0.0,
    val voteCount: Int = 0,
    val popularity: Double = 0.0,
    val genreIds: List<Int> = emptyList(),
    val originCountry: List<String> = emptyList(),
    val character: String? = null,
) {
    val year: String get() = firstAirDate.orEmpty().take(4)
}

@Serializable
data class Genre(val id: Int = 0, val name: String = "")

@Serializable
data class Network(val name: String = "")

@Serializable
data class SeasonInfo(
    val seasonNumber: Int = 0,
    val episodeCount: Int = 0,
    val name: String = "",
)

@Serializable
data class GuestStar(
    val id: Int = 0,
    val name: String = "",
    val character: String = "",
    val profilePath: String? = null,
)

@Serializable
data class Episode(
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val name: String = "",
    val overview: String = "",
    val airDate: String? = null,
    val runtime: Int? = null,
    val stillPath: String? = null,
    val guestStars: List<GuestStar> = emptyList(),
)

@Serializable
data class SeasonDetails(val episodes: List<Episode> = emptyList())

@Serializable
data class Role(val character: String = "")

@Serializable
data class CastMember(
    val id: Int = 0,
    val name: String = "",
    val profilePath: String? = null,
    val roles: List<Role> = emptyList(),
)

@Serializable
data class Credits(val cast: List<CastMember> = emptyList())

@Serializable
data class Video(
    val key: String = "",
    val site: String = "",
    val type: String = "",
    @SerialName("iso_639_1") val lang: String? = null,
)

@Serializable
data class Videos(val results: List<Video> = emptyList())

@Serializable
data class TranslationData(val name: String = "", val overview: String = "")

@Serializable
data class Translation(
    @SerialName("iso_639_1") val lang: String = "",
    val data: TranslationData = TranslationData(),
)

@Serializable
data class Translations(val translations: List<Translation> = emptyList())

@Serializable
data class Provider(val providerId: Int = 0, val providerName: String = "")

@Serializable
data class CountryProviders(
    val link: String = "",
    val flatrate: List<Provider> = emptyList(),
    val free: List<Provider> = emptyList(),
    val ads: List<Provider> = emptyList(),
) {
    val names: List<String> get() = (flatrate + free + ads).map { it.providerName }.distinct()
}

@Serializable
data class WatchProviders(val results: Map<String, CountryProviders> = emptyMap())

@Serializable
data class TvDetails(
    val id: Int = 0,
    val name: String = "",
    val originalName: String = "",
    val overview: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val firstAirDate: String? = null,
    val voteAverage: Double = 0.0,
    val voteCount: Int = 0,
    val status: String = "",
    val genres: List<Genre> = emptyList(),
    val networks: List<Network> = emptyList(),
    val originCountry: List<String> = emptyList(),
    val numberOfEpisodes: Int = 0,
    val seasons: List<SeasonInfo> = emptyList(),
    val lastEpisodeToAir: Episode? = null,
    val nextEpisodeToAir: Episode? = null,
    val aggregateCredits: Credits = Credits(),
    val recommendations: TvPage = TvPage(),
    val videos: Videos = Videos(),
    val translations: Translations = Translations(),
    @SerialName("watch/providers") val providers: WatchProviders = WatchProviders(),
) {
    val year: String get() = firstAirDate.orEmpty().take(4)

    private val english: TranslationData?
        get() = translations.translations.firstOrNull { it.lang == "en" }?.data

    val englishName: String get() = english?.name.orEmpty()

    /** Русское описание есть не у всех, тогда показываем английское. */
    val bestOverview: String get() = overview.ifBlank { english?.overview.orEmpty() }

    val realSeasons: List<SeasonInfo>
        get() = seasons.filter { it.seasonNumber > 0 && it.episodeCount > 0 }

    val airedEpisodes: Int
        get() {
            val last = lastEpisodeToAir ?: return 0
            val before = realSeasons.filter { it.seasonNumber < last.seasonNumber }.sumOf { it.episodeCount }
            return before + last.episodeNumber
        }

    val trailerKey: String?
        get() {
            val yt = videos.results.filter { it.site == "YouTube" }
            return (yt.firstOrNull { it.type == "Trailer" } ?: yt.firstOrNull())?.key
        }
}

@Serializable
data class PersonCredits(val cast: List<TvItem> = emptyList())

@Serializable
data class Person(
    val id: Int = 0,
    val name: String = "",
    val birthday: String? = null,
    val deathday: String? = null,
    val biography: String = "",
    val profilePath: String? = null,
    val placeOfBirth: String? = null,
    val alsoKnownAs: List<String> = emptyList(),
    val tvCredits: PersonCredits = PersonCredits(),
)

enum class WatchStatus(val title: String) {
    WATCHING("Смотрю"),
    PLANNED("Буду смотреть"),
    COMPLETED("Посмотрел"),
    ON_HOLD("Отложил"),
    DROPPED("Бросил"),
}

enum class Country(val code: String, val title: String) {
    KR("KR", "Корея"),
    CN("CN", "Китай"),
    JP("JP", "Япония"),
    TW("TW", "Тайвань"),
    TH("TH", "Таиланд"),
}

val asianCountries = setOf("KR", "CN", "JP", "TW", "TH", "HK", "PH", "VN", "SG", "MY", "ID")

fun countryTitle(code: String): String =
    Country.entries.firstOrNull { it.code == code }?.title ?: code

val dramaGenres = listOf(
    Genre(18, "Драма"),
    Genre(35, "Комедия"),
    Genre(80, "Криминал"),
    Genre(9648, "Детектив"),
    Genre(10765, "Фэнтези и НФ"),
    Genre(10759, "Экшен"),
    Genre(10751, "Семейное"),
    Genre(10768, "Война и политика"),
)

enum class SortBy(val api: String, val title: String) {
    POPULAR("popularity.desc", "Популярные"),
    RATING("vote_average.desc", "По оценке"),
    NEW("first_air_date.desc", "Новые"),
}

fun posterUrl(path: String?, size: String = "w342"): String? =
    path?.let { "https://image.tmdb.org/t/p/$size$it" }
