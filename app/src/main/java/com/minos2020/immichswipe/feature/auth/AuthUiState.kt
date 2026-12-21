package com.minos2020.immichswipe.feature.auth

sealed class AuthError {
    object EmptyFields : AuthError()
    object Dns : AuthError()
    object Timeout : AuthError()
    object Refused : AuthError()
    object Auth : AuthError()
    object Forbidden : AuthError()
    object NotFound : AuthError()
    object Ssl : AuthError()
    data class Server(val code: Int) : AuthError()
    data class Unknown(val message: String?) : AuthError()
}

data class AuthUiState(
    val baseUrl: String = "",
    val apiKey: String = "",
    val isLoading: Boolean = false,
    val error: AuthError? = null,
    val success: Boolean = false,
    // --- OAuth / OIDC (ex: Authentik) ---
    // Le serveur a annoncé OAuth activé via /api/server/features
    val oauthAvailable: Boolean = false,
    // Libellé du bouton OAuth configuré côté serveur (sinon libellé par défaut)
    val oauthButtonLabel: String? = null,
    // Une requête OAuth (authorize ou callback) est en cours
    val isOAuthLoading: Boolean = false,
    // URL d'autorisation à ouvrir dans le navigateur (consommée par l'écran)
    val browserUrl: String? = null
)
