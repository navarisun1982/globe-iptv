package com.globeiptv.core.scraper

import com.globeiptv.core.database.ScraperProviderDao
import com.globeiptv.core.database.ScraperProviderEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

class ScraperRepositoryAutoSyncTest {

    private lateinit var server: MockWebServer
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var engine: JsonScraperEngine
    private lateinit var fakeDao: InMemoryScraperProviderDao
    private lateinit var fakeSyncStore: InMemoryProvidersSyncStore
    private var nowMs: Long = 1_700_000_000_000L

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        okHttpClient = OkHttpClient()
        engine = JsonScraperEngine(okHttpClient)
        fakeDao = InMemoryScraperProviderDao()
        fakeSyncStore = InMemoryProvidersSyncStore()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun createRepo(): ScraperRepository = ScraperRepository(
        dao = fakeDao,
        engine = engine,
        okHttpClient = okHttpClient,
        syncStore = fakeSyncStore,
        clock = { nowMs },
    )

    private fun sampleProvidersPayload(tag: String = "v1"): String = """
        {
          "schemaVersion": 1,
          "providers": [
            {
              "id": "p1_$tag",
              "name": "Provider 1 $tag",
              "enabled": true,
              "priority": 1,
              "supports": ["movie"],
              "baseUrl": "https://example1.test",
              "search": { "urlTemplate": "{baseUrl}/?s={titleEncoded}" },
              "extract": { "mode": "html_regex" }
            },
            {
              "id": "p2_$tag",
              "name": "Provider 2 $tag",
              "enabled": true,
              "priority": 2,
              "supports": ["series"],
              "baseUrl": "https://example2.test",
              "search": { "urlTemplate": "{baseUrl}/?s={titleEncoded}" },
              "extract": { "mode": "html_regex" }
            },
            {
              "id": "p3_$tag",
              "name": "Provider 3 $tag",
              "enabled": true,
              "priority": 3,
              "supports": ["movie", "series"],
              "baseUrl": "https://example3.test",
              "search": { "urlTemplate": "{baseUrl}/?s={titleEncoded}" },
              "extract": { "mode": "html_regex" }
            }
          ]
        }
    """.trimIndent()

    @Test
    fun firstRunSyncsProvidersAndSavesTimestamp() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(sampleProvidersPayload("v1")))
        val repo = createRepo()

        val result = repo.autoSyncProvidersIfNeeded(url = server.url("/providers.json").toString())

        assertEquals(AutoSyncOutcome.SYNCED, result.outcome)
        assertEquals(3, result.importedCount)
        assertEquals(3, fakeDao.countAll())
        assertEquals(nowMs, fakeSyncStore.getLastSyncEpochMs())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun skipsSyncWhenWithin12HoursAndDbNotEmpty() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(sampleProvidersPayload("v1")))
        val repo = createRepo()
        val url = server.url("/providers.json").toString()

        // First launch syncs
        assertEquals(AutoSyncOutcome.SYNCED, repo.autoSyncProvidersIfNeeded(url).outcome)
        assertEquals(1, server.requestCount)

        // Advance 11 hours -> should skip
        nowMs += 11L * 60L * 60L * 1000L
        val second = repo.autoSyncProvidersIfNeeded(url)

        assertEquals(AutoSyncOutcome.SKIPPED_FRESH, second.outcome)
        assertEquals(3, second.importedCount)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun syncsAgainAfter12HoursAndReplacesStaleProviders() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(sampleProvidersPayload("v1")))
        server.enqueue(MockResponse().setResponseCode(200).setBody(sampleProvidersPayload("v2")))
        val repo = createRepo()
        val url = server.url("/providers.json").toString()

        assertEquals(AutoSyncOutcome.SYNCED, repo.autoSyncProvidersIfNeeded(url).outcome)

        // Advance 12 hours -> must re-sync and replace v1 with v2
        nowMs += ScraperRepository.AUTO_SYNC_INTERVAL_MS
        val second = repo.autoSyncProvidersIfNeeded(url)

        assertEquals(AutoSyncOutcome.SYNCED, second.outcome)
        assertEquals(3, second.importedCount)
        assertEquals(2, server.requestCount)
        assertEquals(nowMs, fakeSyncStore.getLastSyncEpochMs())
        assertEquals(setOf("p1_v2", "p2_v2", "p3_v2"), fakeDao.currentIds())
    }

    @Test
    fun syncsWhenDbIsEmptyEvenIfRecentlySynced() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(sampleProvidersPayload("v1")))
        fakeSyncStore.setLastSyncEpochMs(nowMs - 60_000L) // 1 min ago, but DB is empty
        val repo = createRepo()

        val result = repo.autoSyncProvidersIfNeeded(url = server.url("/providers.json").toString())

        assertEquals(AutoSyncOutcome.SYNCED, result.outcome)
        assertEquals(3, fakeDao.countAll())
    }

    @Test
    fun failureReturnsFailedWithoutAdvancingSyncTimestamp() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("Internal Server Error"))
        val repo = createRepo()

        val result = repo.autoSyncProvidersIfNeeded(url = server.url("/providers.json").toString())

        assertEquals(AutoSyncOutcome.FAILED, result.outcome)
        assertNotNull(result.errorMessage)
        assertEquals(0L, fakeSyncStore.getLastSyncEpochMs())
    }

    @Test
    fun forceTrueSyncsEvenWhenFresh() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(sampleProvidersPayload("v1")))
        server.enqueue(MockResponse().setResponseCode(200).setBody(sampleProvidersPayload("v2")))
        val repo = createRepo()
        val url = server.url("/providers.json").toString()

        assertEquals(AutoSyncOutcome.SYNCED, repo.autoSyncProvidersIfNeeded(url).outcome)
        nowMs += 5_000L

        val forced = repo.autoSyncProvidersIfNeeded(url, force = true)
        assertEquals(AutoSyncOutcome.SYNCED, forced.outcome)
        assertEquals(2, server.requestCount)
        assertEquals(setOf("p1_v2", "p2_v2", "p3_v2"), fakeDao.currentIds())
    }

    private class InMemoryProvidersSyncStore : ProvidersSyncStore {
        private var lastSync: Long = 0L
        override fun getLastSyncEpochMs(): Long = lastSync
        override fun setLastSyncEpochMs(epochMs: Long) {
            lastSync = epochMs
        }
    }

    private class InMemoryScraperProviderDao : ScraperProviderDao {
        private val items = LinkedHashMap<String, ScraperProviderEntity>()
        private val flow = MutableStateFlow<List<ScraperProviderEntity>>(emptyList())

        fun currentIds(): Set<String> = items.keys.toSet()

        private fun emit() {
            flow.value = items.values.sortedWith(compareBy<ScraperProviderEntity> { it.priority }.thenBy { it.name })
        }

        override fun observeAll(): Flow<List<ScraperProviderEntity>> = flow

        override suspend fun countAll(): Int = items.size

        override suspend fun getEnabled(): List<ScraperProviderEntity> =
            items.values.filter { it.enabled }.sortedBy { it.priority }

        override suspend fun upsertAll(providers: List<ScraperProviderEntity>) {
            providers.forEach { items[it.id] = it }
            emit()
        }

        override suspend fun setEnabled(id: String, enabled: Boolean) {
            items[id]?.let { items[id] = it.copy(enabled = enabled) }
            emit()
        }

        override suspend fun deleteById(id: String) {
            items.remove(id)
            emit()
        }

        override suspend fun deleteAll() {
            items.clear()
            emit()
        }
    }
}
