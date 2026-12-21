package com.minos2020.immichswipe.data.oauth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Petit bus entre la MainActivity (qui reçoit le deep link
 * "app.immich:///oauth-callback?...") et l'AuthViewModel (qui consomme l'URL
 * pour terminer le flow OAuth).
 *
 * Un simple objet partagé suffit : le callback n'a de sens que pendant un flow
 * OAuth en cours, et l'écran de connexion est le seul consommateur possible.
 */
object OAuthCallbackBus {

    private val _callbackUrl = MutableStateFlow<String?>(null)
    val callbackUrl: StateFlow<String?> = _callbackUrl.asStateFlow()

    /**
     * Appelé par la MainActivity quand un deep link OAuth arrive
     * (au cold start via onCreate, ou à chaud via onNewIntent).
     */
    fun post(url: String) {
        _callbackUrl.value = url
    }

    /**
     * Consommé par l'AuthViewModel pour éviter de traiter deux fois la même URL.
     */
    fun consume(): String? {
        val url = _callbackUrl.value
        _callbackUrl.value = null
        return url
    }
}
