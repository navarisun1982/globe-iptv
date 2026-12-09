package com.globeiptv.core.metadata

import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.DiscoveryCategory
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeDiscoveryClientTest {

    private val client = FreeDiscoveryClient(OkHttpClient())

    @Test
    fun parsesItunesMoviesAndUpgradesArtworkResolution() {
        val sampleJson = """
            {
              "feed": {
                "entry": [
                  {
                    "im:name": { "label": "Dune: Part Two" },
                    "im:image": [
                      { "label": "https://is1-ssl.mzstatic.com/image/thumb/poster/60x60bb.jpg" },
                      { "label": "https://is1-ssl.mzstatic.com/image/thumb/poster/170x170bb.jpg" }
                    ],
                    "summary": { "label": "Paul Atreides unites with the Fremen." },
                    "category": { "attributes": { "label": "Sci-Fi & Fantasy" } },
                    "im:releaseDate": { "label": "2024-03-01T00:00:00-07:00" },
                    "id": { "attributes": { "im:id": "1730001" } }
                  }
                ]
              }
            }
        """.trimIndent()

        val items = client.parseItunesRssMovies(sampleJson, DiscoveryCategory.MOVIES)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("itunes_1730001", item.id)
        assertEquals("Dune: Part Two", item.title)
        assertEquals(2024, item.year)
        assertEquals(ContentType.MOVIE, item.contentType)
        assertEquals(DiscoveryCategory.MOVIES, item.category)
        assertTrue(item.posterUrl!!.contains("600x600bb"))
        assertEquals(listOf("Sci-Fi & Fantasy"), item.genres)
    }

    @Test
    fun parsesTvMazeKoreanDramaScheduleAndStripsHtml() {
        val sampleJson = """
            [
              {
                "id": 999,
                "show": {
                  "id": 43687,
                  "name": "Squid Game",
                  "type": "Scripted",
                  "language": "Korean",
                  "genres": ["Drama", "Thriller"],
                  "premiered": "2021-09-17",
                  "rating": { "average": 7.9 },
                  "weight": 99,
                  "externals": { "imdb": "tt10919420" },
                  "image": {
                    "medium": "https://static.tvmaze.com/medium.jpg",
                    "original": "https://static.tvmaze.com/orig.jpg"
                  },
                  "summary": "<p>Hundreds of <b>players</b> compete.</p>"
                }
              }
            ]
        """.trimIndent()

        val items = client.parseTvMazeScheduleShows(sampleJson, DiscoveryCategory.KOREAN_DRAMA)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("tvmaze_43687", item.id)
        assertEquals("Squid Game", item.title)
        assertEquals(2021, item.year)
        assertEquals(7.9, item.rating!!, 0.01)
        assertEquals("tt10919420", item.imdbId)
        assertEquals("Hundreds of players compete.", item.synopsis)
        assertEquals(DiscoveryCategory.KOREAN_DRAMA, item.category)
    }

    @Test
    fun parsesImdbSuggestionAndCinemetaMetadata() {
        val imdbClient = ImdbCinemetaClient(OkHttpClient())
        val suggestJson = """
            {
              "d": [
                { "id": "tt15239678", "l": "Dune: Part Two", "qid": "movie", "y": 2024 }
              ]
            }
        """.trimIndent()
        val id = imdbClient.parseImdbSuggestionId(suggestJson, 2024, ContentType.MOVIE)
        assertEquals("tt15239678", id)

        val cinemetaJson = """
            {
              "meta": {
                "imdb_id": "tt15239678",
                "name": "Dune: Part Two",
                "imdbRating": "8.4",
                "runtime": "167 min",
                "director": ["Denis Villeneuve"],
                "writer": ["Jon Spaihts"],
                "cast": ["Timothée Chalamet", "Zendaya"],
                "trailers": [{ "source": "U2Qp5pL3ovA", "type": "Trailer" }],
                "genres": ["Action", "Sci-Fi"],
                "awards": "Won 2 Oscars",
                "year": "2024",
                "description": "Paul Atreides unites with the Fremen."
              }
            }
        """.trimIndent()
        val meta = imdbClient.parseCinemetaMeta(
            rawJson = cinemetaJson,
            cacheKey = "dune|2024|MOVIE",
            normalizedTitle = "dune",
            contentType = ContentType.MOVIE,
            fallbackTitle = "Dune: Part Two",
            fallbackYear = 2024,
        )!!
        assertEquals("tt15239678", meta.imdbId)
        assertEquals(8.4, meta.imdbRating!!, 0.01)
        assertEquals("167 min", meta.runtime)
        assertEquals("Denis Villeneuve", meta.director)
        assertEquals("U2Qp5pL3ovA", meta.trailerYoutubeId)
        assertEquals(listOf("Timothée Chalamet", "Zendaya"), meta.cast)
        assertTrue(meta.castMembers.any { it.name == "Denis Villeneuve" && it.role == "Director" })
        assertTrue(meta.castMembers.any { it.name == "Jon Spaihts" && it.role == "Writer" })
        assertEquals("Dune", imdbClient.extractFranchiseRoot("Dune: Part Two"))
        assertEquals("John Wick", imdbClient.extractFranchiseRoot("John Wick: Chapter 4"))
        assertEquals("Won 2 Oscars", meta.awards)
    }
}
