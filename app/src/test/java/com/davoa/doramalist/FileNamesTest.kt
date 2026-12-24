package com.davoa.doramalist

import com.davoa.doramalist.data.FileNames
import com.davoa.doramalist.data.ParsedName
import org.junit.Assert.assertEquals
import org.junit.Test

class FileNamesTest {
    private fun check(name: String, season: Int, episode: Int, dub: String = "") =
        assertEquals(name, ParsedName(season, episode, dub), FileNames.parse(name))

    @Test
    fun parsesRealisticNames() {
        check("Queen.of.Tears.S01E08.1080p.mkv", 1, 8)
        check("Если ты загадаешь желание 3 серия [SoftBox].mp4", 1, 3, "SoftBox")
        check("Королева слёз - 05 из 16 (Дублик).mp4", 1, 5, "DubLik")
        check("2 сезон 4 серия.mp4", 2, 4)
        check("Серия_12_720p.mp4", 1, 12)
        check("Drama ep07 2024.mkv", 1, 7)
        check("If You Wish Upon Me 02.mp4", 1, 2)
        check("video_2026-12-24_09-12-01.mp4", 1, 0)
        check("Загадай желание.mp4", 1, 0)
    }
}
