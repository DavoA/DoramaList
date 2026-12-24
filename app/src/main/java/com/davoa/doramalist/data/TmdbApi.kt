@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.davoa.doramalist.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import okhttp3.Cache
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class ApiException(message: String, val needsKey: Boolean = false) : Exception(message)

fun Throwable.userMessage(): String = when (this) {
    is ApiException -> message.orEmpty()
    is IOException -> "Нет связи с базой дорам. Проверь интернет и попробуй ещё раз."
    else -> "Что-то пошло не так: ${message ?: javaClass.simpleName}"
}

class TmdbApi(context: Context, private val keyProvider: suspend () -> String) {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    private val client = OkHttpClient.Builder()
        .cache(Cache(File(context.cacheDir, "tmdb"), 30L * 1024 * 1024))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private suspend fun raw(path: String, params: Map<String, String>, keyOverride: String? = null): String {
        val key = (keyOverride ?: keyProvider()).trim()
        if (key.isEmpty()) throw ApiException("Нужен бесплатный ключ TMDB", needsKey = true)
        // Длинный ключ это токен v4, короткий это ключ v3.
        val isToken = key.length > 60
        val url = "https://api.themoviedb.org/3/$path".toHttpUrl().newBuilder().apply {
            addQueryParameter("language", "ru-RU")
            params.forEach { (k, v) -> addQueryParameter(k, v) }
            if (!isToken) addQueryParameter("api_key", key)
        }.build()
        val request = Request.Builder().url(url).header("Accept", "application/json").apply {
            if (isToken) header("Authorization", "Bearer $key")
        }.build()

        return runInterruptible(Dispatchers.IO) {
            client.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> response.body?.string().orEmpty()
                    response.code == 401 -> throw ApiException("TMDB не принял ключ. Проверь его в настройках.", true)
                    response.code == 404 -> throw ApiException("В базе такого нет")
                    response.code == 429 -> throw ApiException("Слишком много запросов, подожди минутку")
                    else -> throw ApiException("База дорам ответила ошибкой ${response.code}")
                }
            }
        }
    }

    private suspend inline fun <reified T> get(path: String, vararg params: Pair<String, String>): T =
        json.decodeFromString<T>(raw(path, params.toMap()))

    /** null, если ключ рабочий, иначе текст ошибки. */
    suspend fun checkKey(key: String): String? = try {
        raw("configuration", emptyMap(), key)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.userMessage()
    }

    suspend fun discover(
        country: String,
        sort: SortBy = SortBy.POPULAR,
        genre: Int? = null,
        year: Int? = null,
        page: Int = 1,
        from: LocalDate? = null,
        to: LocalDate? = null,
        minVotes: Int = 0,
        ascendingDate: Boolean = false,
    ): TvPage {
        val p = linkedMapOf(
            "with_origin_country" to country,
            "sort_by" to if (ascendingDate) "first_air_date.asc" else sort.api,
            "with_type" to "2|4",
            "without_genres" to "16,99,10763,10764,10767",
            "page" to page.toString(),
        )
        genre?.let { p["with_genres"] = it.toString() }
        year?.let { p["first_air_date_year"] = it.toString() }
        from?.let { p["first_air_date.gte"] = it.toString() }
        to?.let { p["first_air_date.lte"] = it.toString() }
        if (minVotes > 0) p["vote_count.gte"] = minVotes.toString()
        return get("discover/tv", *p.toList().toTypedArray())
    }

    suspend fun search(query: String, page: Int): TvPage =
        get("search/tv", "query" to query, "page" to page.toString())

    suspend fun details(id: Int): TvDetails = get(
        "tv/$id",
        "append_to_response" to "aggregate_credits,recommendations,videos,translations,watch/providers",
        "include_video_language" to "ru,en,ko,null",
    )

    suspend fun season(id: Int, number: Int): SeasonDetails = get("tv/$id/season/$number")

    suspend fun person(id: Int): Person = get("person/$id", "append_to_response" to "tv_credits")
}
