package com.minos2020.immichswipe.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.minos2020.immichswipe.core.AppLogger
import com.minos2020.immichswipe.core.AuthType
import com.minos2020.immichswipe.core.SessionConfig
import com.minos2020.immichswipe.core.SessionManager
import com.minos2020.immichswipe.data.api.OAuthAuthorizeRequest
import com.minos2020.immichswipe.data.api.OAuthCallbackRequest
import com.minos2020.immichswipe.data.api.RetrofitFactory
import com.minos2020.immichswipe.data.oauth.OAuthCallbackBus
import com.minos2020.immichswipe.data.oauth.PkceUtil
import com.minos2020.immichswipe.data.repository.AuthRepository
import com.minos2020.immichswipe.data.repository.SessionRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** URI de redirection utilisé par les apps mobiles Immich (officiel comme fork). */
const val OAUTH_REDIRECT_URI = "app.immich:///oauth-callback"

/** Données en attente entre le départ du flow OAuth et le retour du navigateur. */
private data class PendingOAuth(
    val baseUrl: String,
    val state: String,
    val codeVerifier: String
)

/**
 * ViewModel gérant la logique de l'écran de connexion.
 * Il délègue les appels réseau au AuthRepository.
 * Gère aussi la connexion OAuth/OIDC (ex: Authentik) via le flow d'Immich.
 */
class AuthViewModel(
    private val sessionRepository: SessionRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var pendingOAuth: PendingOAuth? = null

    init {
        // On observe la session : si elle devient null (déconnexion),
        // on réinitialise l'état du formulaire de login.
        observeSessionReset()
        observeServerUrl()
        observeOAuthCallbacks()
    }

    private fun observeSessionReset() {
        viewModelScope.launch {
            sessionRepository.sessionConfig.collect { config ->
                if (config == null) {
                    resetState()
                }
            }
        }
    }

    /**
     * À chaque changement d'URL du serveur (stabilisée après une courte pause),
     * on interroge les endpoints publics du serveur pour savoir si OAuth est
     * activé et récupérer le libellé du bouton.
     */
    private fun observeServerUrl() {
        viewModelScope.launch {
            // On ne réagit qu'aux changements d'URL (pas aux autres mises à jour d'état),
            // avec un debounce pour ne pas sonder le serveur à chaque frappe.
            _uiState
                .map { normalizeUrl(it.baseUrl) ?: "" }
                .distinctUntilChanged()
                .collectLatest { url ->
                    if (url.isEmpty()) {
                        _uiState.value = _uiState.value.copy(
                            oauthAvailable = false,
                            oauthButtonLabel = null
                        )
                        return@collectLatest
                    }
                    delay(500) // debounce de saisie
                    checkServer(url)
                }
        }
    }

    /**
     * Reçoit les deep links "app.immich:///oauth-callback?..." relayés par la
     * MainActivity et termine le flow OAuth si un flow est en attente.
     */
    private fun observeOAuthCallbacks() {
        viewModelScope.launch {
            OAuthCallbackBus.callbackUrl.collect { url ->
                if (url != null && pendingOAuth != null) {
                    OAuthCallbackBus.consume()
                    completeOAuthLogin(url)
                }
            }
        }
    }

    fun onBaseUrlChange(value: String) {
        _uiState.value = _uiState.value.copy(baseUrl = value)
    }

    fun onApiKeyChange(value: String) {
        _uiState.value = _uiState.value.copy(apiKey = value)
    }

    /**
     * Remet l'état à zéro (utile après une déconnexion).
     */
    private fun resetState() {
        pendingOAuth = null
        _uiState.value = AuthUiState()
    }

    /**
     * Tente de connecter l'utilisateur avec une clé API.
     */
    fun login() {
        viewModelScope.launch {
            val baseUrl = _uiState.value.baseUrl.trim()
            val apiKey = _uiState.value.apiKey.trim()

            AppLogger.i("Auth", "Tentative de connexion à $baseUrl")

            // Validation basique
            if (baseUrl.isEmpty() || apiKey.isEmpty()) {
                _uiState.value = _uiState.value.copy(error = AuthError.EmptyFields)
                return@launch
            }

            _uiState.value = _uiState.value.copy(isLoading = true, error = null)

            try {
                // 1. On demande au Repository de vérifier les identifiants
                val user = authRepository.checkCredentials(baseUrl, apiKey)
                AppLogger.i("Auth", "Identifiants valides. Utilisateur: ${user.name} (${user.id})")

                // 2. Si on arrive ici, c'est que la connexion a réussi !
                val config = SessionConfig(baseUrl = baseUrl, apiKey = apiKey, userId = user.id)
                SessionManager.initialize(config)

                // 3. On sauvegarde la session
                sessionRepository.saveSession(baseUrl = baseUrl, token = apiKey, userId = user.id)

                _uiState.value = _uiState.value.copy(isLoading = false, success = true)

            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = mapError(e))
            }
        }
    }

    /**
     * Démarre le flow OAuth : génération du state + PKCE, demande de l'URL
     * d'autorisation au serveur, puis ouverture du navigateur (l'écran se
     * charge d'ouvrir l'URL exposée dans browserUrl).
     */
    fun startOAuth() {
        val baseUrl = normalizeUrl(_uiState.value.baseUrl) ?: return
        if (_uiState.value.isOAuthLoading) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isOAuthLoading = true, error = null)
            try {
                val state = PkceUtil.randomState()
                val codeVerifier = PkceUtil.randomCodeVerifier()
                val codeChallenge = PkceUtil.codeChallengeS256(codeVerifier)

                val tempConfig = SessionConfig(baseUrl = baseUrl, apiKey = "")
                val api = RetrofitFactory.create(tempConfig)

                AppLogger.i("Auth", "Début du flow OAuth vers $baseUrl")
                val response = api.oauthAuthorize(
                    OAuthAuthorizeRequest(
                        redirectUri = OAUTH_REDIRECT_URI,
                        state = state,
                        codeChallenge = codeChallenge
                    )
                )

                pendingOAuth = PendingOAuth(baseUrl, state, codeVerifier)
                _uiState.value = _uiState.value.copy(
                    isOAuthLoading = false,
                    browserUrl = response.url
                )
            } catch (e: Exception) {
                AppLogger.e("Auth", "Échec du démarrage OAuth : ${e.message}", e)
                pendingOAuth = null
                _uiState.value = _uiState.value.copy(isOAuthLoading = false, error = mapError(e))
            }
        }
    }

    /**
     * Le navigateur a renvoyé l'utilisateur vers app.immich:///oauth-callback.
     * On renvoie l'URL complète au serveur qui échange le code d'autorisation
     * contre un jeton de session Immich.
     */
    private fun completeOAuthLogin(callbackUrl: String) {
        val pending = pendingOAuth ?: return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isOAuthLoading = true, error = null)
            try {
                val tempConfig = SessionConfig(baseUrl = pending.baseUrl, apiKey = "")
                val api = RetrofitFactory.create(tempConfig)

                val login = api.oauthCallback(
                    OAuthCallbackRequest(
                        url = callbackUrl,
                        state = pending.state,
                        codeVerifier = pending.codeVerifier
                    )
                )
                AppLogger.i("Auth", "OAuth réussi. Utilisateur: ${login.name ?: login.userEmail} (${login.userId})")

                // Le jeton de session Immich s'utilise en "Authorization: Bearer"
                val config = SessionConfig(
                    baseUrl = pending.baseUrl,
                    apiKey = login.accessToken,
                    userId = login.userId,
                    authType = AuthType.OAUTH
                )
                SessionManager.initialize(config)
                sessionRepository.saveSession(
                    baseUrl = pending.baseUrl,
                    token = login.accessToken,
                    userId = login.userId,
                    authType = AuthType.OAUTH
                )

                pendingOAuth = null
                _uiState.value = _uiState.value.copy(isOAuthLoading = false, success = true)
            } catch (e: Exception) {
                AppLogger.e("Auth", "Échec du callback OAuth : ${e.message}", e)
                pendingOAuth = null
                _uiState.value = _uiState.value.copy(isOAuthLoading = false, error = mapError(e))
            }
        }
    }

    /**
     * Appelé par l'écran après avoir ouvert le navigateur, pour éviter de
     * rouvrir l'URL à chaque recomposition.
     */
    fun onBrowserUrlConsumed() {
        _uiState.value = _uiState.value.copy(browserUrl = null)
    }

    /**
     * Interroge /api/server/features et /api/server/config (endpoints publics)
     * pour activer le bouton OAuth et récupérer son libellé.
     */
    private suspend fun checkServer(url: String) {
        try {
            val tempConfig = SessionConfig(baseUrl = url, apiKey = "")
            val api = RetrofitFactory.create(tempConfig)
            val features = api.getServerFeatures()
            val config = try { api.getServerConfig() } catch (e: Exception) { null }
            _uiState.value = _uiState.value.copy(
                oauthAvailable = features.oauth,
                oauthButtonLabel = config?.oauthButtonText?.takeIf { it.isNotBlank() }
            )
        } catch (e: Exception) {
            // Serveur injoignable ou trop ancien : on masque simplement le bouton OAuth
            AppLogger.w("Auth", "Impossible de vérifier OAuth sur $url : ${e.message}")
            _uiState.value = _uiState.value.copy(oauthAvailable = false, oauthButtonLabel = null)
        }
    }

    private fun mapError(e: Exception): AuthError {
        return when (e) {
            is java.net.UnknownHostException -> AuthError.Dns
            is java.net.SocketTimeoutException -> AuthError.Timeout
            is java.net.ConnectException -> AuthError.Refused
            is retrofit2.HttpException -> {
                when (e.code()) {
                    401 -> AuthError.Auth
                    403 -> AuthError.Forbidden
                    404 -> AuthError.NotFound
                    else -> AuthError.Server(e.code())
                }
            }
            is javax.net.ssl.SSLHandshakeException -> AuthError.Ssl
            else -> AuthError.Unknown(e.localizedMessage)
        }
    }

    private fun normalizeUrl(raw: String): String? {
        var url = raw.trim()
        if (url.isEmpty()) return null
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://$url"
        }
        return url.trimEnd('/')
    }
}
