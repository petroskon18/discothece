package app.crate.scanner.data.sync

import app.crate.scanner.data.remote.DiscogsApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class CollectionFetcherTest {
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

    private fun item(i: Int) = """{"id": ${1000 + i}, "instance_id": $i, "folder_id": 1, "rating": 0,
        "date_added": "2016-07-27T08:11:35-07:00",
        "basic_information": {"id": ${1000 + i}, "title": "T$i", "year": 2006, "thumb": "", "cover_image": "",
          "formats": [{"qty": "1", "descriptions": ["Mini", "EP"], "name": "CDr"}],
          "labels": [{"resource_url": "x", "entity_type": "", "catno": "8BP059", "id": 11647, "name": "8bitpeoples"}],
          "artists": [{"id": 103906, "name": "Bit Shifter", "join": "", "resource_url": "x", "anv": "", "tracks": "", "role": ""}],
          "genres": ["Electronic"], "styles": ["Chiptune"]},
        "notes": [{"field_id": 3, "value": "bleep"}]}"""

    private fun page(n: Int, pages: Int, total: Int, ids: IntRange) =
        """{"pagination": {"page": $n, "pages": $pages, "items": $total, "per_page": 100, "urls": {}},
            "releases": [${ids.joinToString { item(it) }}]}"""

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!
                val body = when {
                    path.startsWith("/users/u/collection/folders/0/releases") -> when (request.requestUrl!!.queryParameter("page")) {
                        "1" -> page(1, 3, 250, 1..100)
                        "2" -> page(2, 3, 250, 101..200)
                        else -> page(3, 3, 250, 201..250)
                    }
                    path.startsWith("/users/u/collection/folders") -> """{"folders": [{"id": 0, "name": "All", "count": 250}, {"id": 1, "name": "Uncategorized", "count": 250}]}"""
                    path.startsWith("/users/u/collection/fields") -> """{"fields": [{"id": 1, "name": "Media Condition", "type": "dropdown", "options": ["Mint (M)", "Near Mint (NM or M-)"], "position": 1, "public": true}]}"""
                    path.startsWith("/users/u/wants") -> """{"pagination": {"page": 1, "pages": 1, "items": 1, "per_page": 100, "urls": {}},
                        "wants": [{"id": 5, "rating": 4, "notes": "n", "basic_information": {"id": 5, "title": "W"}}]}"""
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse().setBody(body)
            }
        }
        server.start()
    }

    @After fun tearDown() = server.shutdown()

    @Test fun `reads every page in order and parses the docs sample shape`() = runTest {
        val api = Retrofit.Builder().baseUrl(server.url("/"))
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(DiscogsApi::class.java)
        val progress = mutableListOf<PullProgress>()

        val snap = CollectionFetcher(api).fetchAll("u") { progress += it }

        assertEquals(250, snap.items.size)
        assertEquals((1L..250L).toList(), snap.items.map { it.instanceId })
        assertEquals(2, snap.folders.size)
        assertEquals(listOf("Mint (M)", "Near Mint (NM or M-)"), snap.fields.single().options)
        assertEquals(1, snap.wants.size)
        assertEquals(listOf(100, 200, 250), progress.filter { it.stage == PullProgress.Stage.Collection }.map { it.done })

        val collectionRequests = (1..server.requestCount).map { server.takeRequest() }
            .filter { it.path!!.contains("/folders/0/releases") }
        assertEquals(3, collectionRequests.size)
        collectionRequests.forEach {
            assertEquals("100", it.requestUrl!!.queryParameter("per_page"))
            assertEquals("added", it.requestUrl!!.queryParameter("sort"))
        }

        val plan = Merger.plan(emptyList(), emptySet(), snap)
        assertEquals("Bit Shifter", plan.releases.first { it.id == 1001L }.artist)
        assertEquals("CDr, Mini, EP", plan.releases.first { it.id == 1001L }.formatSummary)
        assertEquals(251, plan.releases.size) // 250 owned + 1 wanted
    }
}
