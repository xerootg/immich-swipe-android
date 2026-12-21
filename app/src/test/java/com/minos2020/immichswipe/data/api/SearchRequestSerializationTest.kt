package com.minos2020.immichswipe.data.api

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Vérifie la sérialisation JSON exacte des requêtes de recherche v4, avec le Gson
 * de l'application (GsonConverterFactory.create() == Gson par défaut, champs null omis).
 * Les anciens champs dépréciés (page, albumIds, visibility, ...) ne doivent jamais apparaître.
 */
class SearchRequestSerializationTest {

    private val gson = Gson()

    @Test
    fun `album + timeline query with desc order serializes to exact v4 JSON`() {
        val request = MetadataSearchRequest(
            filter = SearchFilter(
                albumIds = IdsFilter(any = listOf("album-1")),
                visibility = EnumFilter(eq = "timeline")
            ),
            size = 1000,
            withExif = true,
            orderBy = SearchOrderBy(direction = "desc")
        )

        assertEquals(
            "{\"filter\":{\"albumIds\":{\"any\":[\"album-1\"]},\"visibility\":{\"eq\":\"timeline\"}}," +
                "\"size\":1000,\"withExif\":true," +
                "\"orderBy\":{\"field\":\"fileCreatedAt\",\"direction\":\"desc\"}}",
            gson.toJson(request)
        )
    }

    @Test
    fun `orphans + archive query serializes without deprecated fields or nulls`() {
        val request = MetadataSearchRequest(
            filter = SearchFilter(
                hasAlbums = BoolFilter(eq = false),
                visibility = EnumFilter(eq = "archive")
            ),
            size = 1000,
            withExif = true,
            orderBy = SearchOrderBy(direction = "desc")
        )

        assertEquals(
            "{\"filter\":{\"hasAlbums\":{\"eq\":false},\"visibility\":{\"eq\":\"archive\"}}," +
                "\"size\":1000,\"withExif\":true," +
                "\"orderBy\":{\"field\":\"fileCreatedAt\",\"direction\":\"desc\"}}",
            gson.toJson(request)
        )
    }

    @Test
    fun `statistics request serializes to filter only`() {
        val request = StatisticsSearchRequest(
            filter = SearchFilter(visibility = EnumFilter(eq = "timeline"))
        )

        assertEquals(
            "{\"filter\":{\"visibility\":{\"eq\":\"timeline\"}}}",
            gson.toJson(request)
        )
    }
}
