package com.alpinecam.data.youtube

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Resultatet av en begäran om åtkomst till YouTube. */
sealed interface YouTubeAuthResult {
    data class Token(val accessToken: String) : YouTubeAuthResult
    /** Användaren behöver godkänna i Googles dialog (bara möjligt när appen är öppen). */
    data class NeedsConsent(val pendingIntent: PendingIntent) : YouTubeAuthResult
}

/**
 * Åtkomst till YouTube med Google Identity Services (AuthorizationClient). Behörigheten är bara
 * `youtube.upload`. Åtkomsttoken gäller en timme; en ny hämtas utan dialog så länge användaren
 * inte har tagit bort appens åtkomst i sitt Google-konto.
 */
object YouTubeAuth {
    const val SCOPE = "https://www.googleapis.com/auth/youtube.upload"

    private fun request() = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(SCOPE)))
        .build()

    suspend fun authorize(context: Context): YouTubeAuthResult {
        val result = Identity.getAuthorizationClient(context).authorize(request()).await()
        return toResult(result)
    }

    /** Läser resultatet från Googles dialog. Kastar ApiException om användaren avbröt. */
    fun fromIntent(context: Context, data: Intent?): YouTubeAuthResult =
        toResult(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))

    /** Tar bort en token som YouTube inte godtog, så att nästa begäran hämtar en ny. */
    suspend fun clearToken(context: Context, token: String) {
        runCatching {
            Identity.getAuthorizationClient(context)
                .clearToken(ClearTokenRequest.builder().setToken(token).build())
                .await()
        }
    }

    private fun toResult(r: AuthorizationResult): YouTubeAuthResult {
        val pending = r.pendingIntent
        if (r.hasResolution() && pending != null) return YouTubeAuthResult.NeedsConsent(pending)
        val token = r.accessToken ?: throw IllegalStateException("Google gav ingen åtkomst till YouTube")
        return YouTubeAuthResult.Token(token)
    }
}

suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}
