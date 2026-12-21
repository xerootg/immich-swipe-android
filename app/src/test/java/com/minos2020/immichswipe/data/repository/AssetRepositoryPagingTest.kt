package com.minos2020.immichswipe.data.repository

import com.minos2020.immichswipe.core.SessionManager
import com.minos2020.immichswipe.data.api.EnumFilter
import com.minos2020.immichswipe.data.api.IdsFilter
import com.minos2020.immichswipe.data.api.ImmichApi
import com.minos2020.immichswipe.data.api.MetadataSearchRequest
import com.minos2020.immichswipe.data.api.SearchFilter
import com.minos2020.immichswipe.data.api.SearchOrderBy
import com.minos2020.immichswipe.data.api.SearchResponse
import com.minos2020.immichswipe.data.api.SearchAssetResult
import com.minos2020.immichswipe.domain.model.Asset
import io.mockk.every
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Vérifie la pagination v4 par curseur dans getAssetsByAlbum : deux pages liées par
 * nextCursor sont chargées, la seconde requête porte le curseur de la première,
 * et l'émission reste incrémentale page par page.
 */
class AssetRepositoryPagingTest {

    @After
    fun tearDown() {
        unmockkObject(SessionManager)
    }

    private fun asset(id: String, fileCreatedAt: String) = Asset(
        id = id,
        ownerId = "owner",
        fileCreatedAt = fileCreatedAt,
        type = "IMAGE"
    )

    @Test
    fun `two pages linked by nextCursor load both pages and second request carries cursor`() = runTest {
        val api = mockk<ImmichApi>()
        val requests = mutableListOf<MetadataSearchRequest>()
        val page1 = SearchResponse(SearchAssetResult(listOf(asset("a1", "2024-01-01")), "cursor-2"))
        val page2 = SearchResponse(SearchAssetResult(listOf(asset("a2", "2024-01-02")), null))

        coEvery { api.searchAssets(any()) } answers {
            val request = firstArg<MetadataSearchRequest>()
            requests.add(request)
            if (requests.size == 1) page1 else page2
        }
        mockkObject(SessionManager)
        every { SessionManager.api } returns api

        val emissions = AssetRepository().getAssetsByAlbum("album-1").toList()

        // Deux requêtes : la première sans cursor, la seconde avec le nextCursor de la page 1
        assertEquals(2, requests.size)
        assertNull(requests[0].cursor)
        assertEquals("cursor-2", requests[1].cursor)

        // Le filtre et le tri sont identiques sur les deux pages
        val expectedFilter = SearchFilter(
            albumIds = IdsFilter(any = listOf("album-1")),
            visibility = EnumFilter(eq = "timeline")
        )
        assertEquals(expectedFilter, requests[0].filter)
        assertEquals(expectedFilter, requests[1].filter)
        assertEquals(SearchOrderBy(direction = "desc"), requests[0].orderBy)

        // Émission incrémentale : la première page seule, puis les deux pages
        assertEquals(2, emissions.size)
        assertEquals(listOf("a1"), emissions[0].map { it.id })
        // Triée chronologiquement décroissante
        assertEquals(listOf("a2", "a1"), emissions[1].map { it.id })
    }
}
