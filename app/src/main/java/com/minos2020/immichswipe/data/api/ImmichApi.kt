package com.minos2020.immichswipe.data.api

import com.google.gson.annotations.SerializedName
import com.minos2020.immichswipe.domain.model.Album
import com.minos2020.immichswipe.domain.model.Asset
import com.minos2020.immichswipe.domain.model.User
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.Path
import retrofit2.http.POST
import retrofit2.http.PUT

interface ImmichApi {

    @GET("api/users/me")
    suspend fun getCurrentUser(): User

    @GET("api/albums")
    suspend fun getAlbums(): List<Album>

    @GET("api/albums")
    suspend fun getAlbumsForAsset(@retrofit2.http.Query("assetId") assetId: String): List<Album>

//    @GET("api/albums/{id}")
//    suspend fun getAlbumInfo(@Path("id") albumId: String): AlbumWithAssets

    // Endpoints API v4 (serveur Immich >= v3.2.0) : le filtre est porté par l'objet `filter`,
    // les anciens champs de premier niveau (albumIds, visibility, page, ...) sont dépréciés.
    @POST("api/search/metadata")
    suspend fun searchAssets(@Body request: MetadataSearchRequest): SearchResponse

    @POST("api/search/statistics")
    suspend fun getSearchStatistics(@Body request: StatisticsSearchRequest): SearchStatisticsResponse

    @GET("api/assets/{id}")
    suspend fun getAssetDetail(@Path("id") assetId: String): Asset

    @GET("api/assets/{id}/original")
    @retrofit2.http.Streaming
    suspend fun downloadAsset(@Path("id") assetId: String): retrofit2.Response<okhttp3.ResponseBody>

    /**
     * Supprime une liste d'assets (les déplace vers la corbeille).
     * Retourne 204 No Content en cas de succès.
     */
    @HTTP(method = "DELETE", path = "api/assets", hasBody = true)
    suspend fun deleteAssets(@Body request: DeleteAssetsRequest)

    @PUT("api/assets")
    suspend fun updateAssets(@Body request: UpdateAssetsRequest)

    @PUT("api/assets/{id}/edits")
    suspend fun editAsset(@Path("id") assetId: String, @Body request: EditAssetRequest)

    @PUT("api/albums/{id}/assets")
    suspend fun addAssetsToAlbum(@Path("id") albumId: String, @Body request: AddAssetsToAlbumRequest)

    /** Lists the user's stacks. Needs the `stack.read` API key permission. */
    @GET("api/stacks")
    suspend fun getStacks(): List<StackResponse>

    /** Creates a stack; the first id becomes the primary. Needs `stack.create`. */
    @POST("api/stacks")
    suspend fun createStack(@Body request: CreateStackRequest): StackResponse

    // ---- Endpoints publics (aucune authentification requise) ----

    @GET("api/server/features")
    suspend fun getServerFeatures(): ServerFeatures

    @GET("api/server/config")
    suspend fun getServerConfig(): ServerConfig

    // ---- Endpoints OAuth / OIDC (ex: Authentik) ----

    @POST("api/oauth/authorize")
    suspend fun oauthAuthorize(@Body request: OAuthAuthorizeRequest): OAuthAuthorizeResponse

    @POST("api/oauth/callback")
    suspend fun oauthCallback(@Body request: OAuthCallbackRequest): LoginResponse
}

data class CreateStackRequest(
    val assetIds: List<String>
)

/** Only the ids are read; the server also sends full asset objects. */
data class StackResponse(
    val id: String,
    val primaryAssetId: String,
    val assets: List<StackMember> = emptyList()
)

data class StackMember(
    val id: String
)

/**
 * Corps de la requête POST /api/oauth/authorize.
 * L'app génère le state et le challenge PKCE (S256) et demande au serveur
 * de construire l'URL d'autorisation vers le fournisseur OIDC.
 */
data class OAuthAuthorizeRequest(
    val redirectUri: String,
    val state: String,
    val codeChallenge: String
)

/**
 * Réponse de POST /api/oauth/authorize : l'URL à ouvrir dans le navigateur.
 */
data class OAuthAuthorizeResponse(
    val url: String
)

/**
 * Corps de la requête POST /api/oauth/callback.
 * On renvoie l'URL de callback complète reçue par le deep link, avec le state
 * et le verifier PKCE d'origine. Le serveur échange le code auprès du fournisseur.
 */
data class OAuthCallbackRequest(
    val url: String,
    val state: String,
    val codeVerifier: String
)

/**
 * Réponse de POST /api/oauth/callback (identique à la réponse de login classique).
 * Le accessToken est un jeton de session Immich à envoyer en "Authorization: Bearer".
 */
data class LoginResponse(
    val accessToken: String,
    val userId: String,
    val userEmail: String? = null,
    val name: String? = null,
    val isAdmin: Boolean = false
)

/**
 * Extrait de GET /api/server/features (endpoint public).
 * Seul le flag OAuth nous intéresse ici.
 */
data class ServerFeatures(
    val oauth: Boolean = false
)

/**
 * Extrait de GET /api/server/config (endpoint public).
 * Permet de récupérer le libellé du bouton OAuth configuré côté serveur.
 */
data class ServerConfig(
    val oauthButtonText: String? = null
)

/**
 * Corps de la requête pour ajouter des assets à un album.
 */
data class AddAssetsToAlbumRequest(
    val ids: List<String>
)

/**
 * Corps de la requête pour éditer un asset (rotation, etc).
 */
data class EditAssetRequest(
    val edits: List<AssetEditActionItem>
)

data class AssetEditActionItem(
    val action: AssetEditAction,
    val parameters: Map<String, Any>
)

enum class AssetEditAction {
    crop, rotate, mirror
}

/**
 * Corps de la requête pour mettre à jour des assets.
 */
data class UpdateAssetsRequest(
    val ids: List<String>,
    val isFavorite: Boolean? = null,
    val description: String? = null,
    val visibility: String? = null // archive, timeline, hidden, locked
)

/**
 * Corps de la requête pour supprimer des assets.
 */
data class DeleteAssetsRequest(
    val ids: List<String>,
    val force: Boolean = false
)

/**
 * Corps de la requête pour récupérer des assets.
 * Basé sur l'endpoint /api/search/metadata (API v4).
 * Gson omet les champs null : un filtre non positionné n'est pas envoyé.
 */
data class MetadataSearchRequest(
    val filter: SearchFilter? = null,
    val size: Int = 1000,
    val withExif: Boolean = true,
    val withPeople: Boolean? = null,
    val withStacked: Boolean? = null,
    val cursor: String? = null,
    val orderBy: SearchOrderBy? = null
)

/**
 * Tri v4 ; le champ est fixé sur fileCreatedAt pour préserver l'ordre chronologique.
 */
data class SearchOrderBy(
    val field: String = "fileCreatedAt",
    val direction: String // asc ou desc
)

/**
 * Corps de la requête pour /api/search/statistics (API v4).
 */
data class StatisticsSearchRequest(
    val filter: SearchFilter? = null
)

/**
 * Filtre de recherche v4 (SearchFilter). Les champs laissés à null ne sont pas envoyés.
 * Une liste ne doit jamais être vide : ne construire un IdsFilter/EnumFilter qu'avec au moins un élément.
 */
data class SearchFilter(
    val albumIds: IdsFilter? = null,
    val hasAlbums: BoolFilter? = null,
    val visibility: EnumFilter? = null, // archive, timeline, hidden, locked
    val type: EnumFilter? = null, // IMAGE, VIDEO
    val isFavorite: BoolFilter? = null
)

data class IdsFilter(
    val any: List<String>? = null,
    val all: List<String>? = null,
    val none: List<String>? = null
)

data class BoolFilter(val eq: Boolean)

data class EnumFilter(
    val eq: String? = null,
    val ne: String? = null,
    @SerializedName("in") val inList: List<String>? = null,
    val notIn: List<String>? = null
)

data class SearchResponse(
    val assets: SearchAssetResult
)

data class SearchStatisticsResponse(
    val total: Int
)

/**
 * Détail des assets trouvés. La pagination v4 utilise nextCursor (null = dernière page).
 */
data class SearchAssetResult(
    val items: List<Asset>,
    val nextCursor: String? = null
)

/**
 * Objet intermédiaire car l'API Immich renvoie les détails de l'album
 * ET la liste des assets dans le même appel.
 */
data class AlbumWithAssets(
    val id: String,
    val albumName: String,
    val assets: List<Asset>
)

