package com.davoa.doramalist.data

import android.system.ErrnoException
import android.system.Os
import java.io.File
import java.util.Locale

/** Реально занятое место: недокачанное видео числится полным размером, но занимает меньше. */
fun diskUsage(dir: File): Long = dir.walkBottomUp().filter { it.isFile }.sumOf {
    try {
        Os.stat(it.path).st_blocks * 512
    } catch (e: ErrnoException) {
        0L // Файл удалили, пока считали.
    }
}

fun formatSize(bytes: Long): String {
    val mb = bytes / 1_048_576.0
    return if (mb >= 1024) String.format(Locale("ru"), "%.1f ГБ", mb / 1024) else String.format(Locale("ru"), "%.0f МБ", mb)
}
