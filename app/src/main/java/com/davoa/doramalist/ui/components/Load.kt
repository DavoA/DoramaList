package com.davoa.doramalist.ui.components

import com.davoa.doramalist.data.ApiException
import com.davoa.doramalist.data.userMessage
import kotlinx.coroutines.CancellationException

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Failed(val message: String, val needsKey: Boolean) : Load<Nothing>
    data class Ready<T>(val data: T) : Load<T>
}

suspend fun <T> loadCatching(block: suspend () -> T): Load<T> = try {
    Load.Ready(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Load.Failed(e.userMessage(), (e as? ApiException)?.needsKey == true)
}
