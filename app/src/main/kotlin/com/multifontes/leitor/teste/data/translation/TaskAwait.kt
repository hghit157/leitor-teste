// Ponte Play Services Task -> corrotina (função 1 da 1.4.0).
//
// O projeto NÃO tem kotlinx-coroutines-play-services (só
// kotlinx-coroutines-android), por isso o await() das Task do ML Kit é
// feito à mão aqui, sem dependência nova. Um ficheiro só, usado pelo
// ModelDownloader e pelo Translator.
package com.multifontes.leitor.teste.data.translation

import com.google.android.gms.tasks.Task
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Suspende até a Task concluir. Se a corrotina for cancelada, a Task
 * continua (o ML Kit não permite cancelar downloads/traduções a meio);
 * o resultado é ignorado nesse caso.
 */
internal suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { result ->
        if (continuation.isActive) {
            continuation.resume(result)
        }
    }
    addOnFailureListener { error ->
        if (continuation.isActive) {
            continuation.resumeWithException(error)
        }
    }
}
