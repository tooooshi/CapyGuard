package com.sentinel.edge.decision

import android.content.Context
import android.content.ContextWrapper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DevotionalRepositoryUnitTest {

    private fun createRepoWithTempFilesDir(): Pair<DevotionalRepository, File> {
        val tempDir = Files.createTempDirectory("capyguard_devo_test").toFile()
        tempDir.deleteOnExit()
        val fakeContext = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = tempDir
        }
        return DevotionalRepository(fakeContext) to tempDir
    }

    @Test
    fun curatedCatalogContainsFourPublicDomainPacksAndExcludesUtmost() {
        val ids = DevotionalRepository.CURATED_CATALOG.map { it.id }
        assertEquals(
            listOf(
                "spurgeon_morning_evening",
                "spurgeon_faiths_checkbook",
                "daily_light_1875",
                "streams_in_the_desert_1925"
            ),
            ids
        )
        assertFalse(ids.any { it.contains("utmost") })
        val streams = DevotionalRepository.CURATED_CATALOG.first { it.id == "streams_in_the_desert_1925" }
        assertTrue(streams.editionNote.contains("1925"))
    }

    @Test
    fun importFromJsonParsesCachesAndLooksUpEntries() {
        val (repo, tempDir) = createRepoWithTempFilesDir()
        try {
            val validJson = """
                {
                  "id": "Grace Morning!",
                  "title": "Grace for Today",
                  "author": "Community",
                  "editionNote": "Custom Pack",
                  "entries": [
                    {
                      "day": 1,
                      "title": "Walk in Wisdom",
                      "scriptureRef": "Proverbs 3:5",
                      "body": "Trust in the Lord with all your heart and lean not on your own understanding."
                    },
                    {
                      "day": 2,
                      "title": "Peaceful Guard",
                      "scriptureRef": "Psalm 23:1",
                      "body": "The Lord is my shepherd; there is nothing I shall lack in quiet pastures."
                    }
                  ]
                }
            """.trimIndent()

            val result = repo.importFromJson(validJson)
            assertTrue(result.isSuccess)
            val pack = result.getOrThrow()
            assertEquals("grace_morning", pack.id)
            assertTrue(pack.isCustom)
            assertEquals(2, pack.entries.size)
            assertTrue(repo.isPackDownloaded("grace_morning"))

            val entry1 = repo.getEntry("grace_morning", 0)
            val entry2Wrapped = repo.getEntry("grace_morning", 3)
            assertNotNull(entry1)
            assertNotNull(entry2Wrapped)
            assertEquals("Walk in Wisdom", entry1!!.title)
            assertEquals("Peaceful Guard", entry2Wrapped!!.title)

            val challenge = DevotionalRepository.buildComprehensionChallenge(entry1)
            assertNotNull(challenge)
            assertTrue(challenge!!.options.contains(challenge.correctWord))

            assertTrue(repo.removePack("grace_morning"))
            assertFalse(repo.isPackDownloaded("grace_morning"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun importFromJsonRejectsMalformedOrEmptyPacks() {
        val (repo, tempDir) = createRepoWithTempFilesDir()
        try {
            assertTrue(repo.importFromJson("").isFailure)
            assertTrue(repo.importFromJson("not json").isFailure)
            assertTrue(repo.importFromJson("""{"id":"x","title":"T","entries":[]}""").isFailure)
            assertTrue(
                repo.importFromJson("""{"id":"","title":"T","entries":[{"day":1,"title":"A","body":"B"}]}""").isFailure
            )
            assertTrue(
                repo.importFromJson("""{"id":"x","title":"T","entries":[{"day":1,"title":"","body":"B"}]}""").isFailure
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun importFromUrlAndDownloadCuratedPackRejectInvalidInputsWithoutNetwork() = runBlocking {
        val (repo, tempDir) = createRepoWithTempFilesDir()
        try {
            val httpRes = repo.importFromUrl("http://example.com/devotional.json")
            assertTrue(httpRes.isFailure)
            assertTrue(httpRes.exceptionOrNull() is IllegalArgumentException)

            val blankRes = repo.importFromUrl("   ")
            assertTrue(blankRes.isFailure)

            val unknownPackRes = repo.downloadCuratedPack("non_existent_pack")
            assertTrue(unknownPackRes.isFailure)
            assertTrue(unknownPackRes.exceptionOrNull() is IllegalArgumentException)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun downloadCuratedPackLoadsAndCachesAllCuratedPacks() = runBlocking {
        val (repo, tempDir) = createRepoWithTempFilesDir()
        try {
            val catalogIds = DevotionalRepository.CURATED_CATALOG.map { it.id }
            for (packId in catalogIds) {
                assertFalse(repo.isPackDownloaded(packId))
                val res = repo.downloadCuratedPack(packId)
                assertTrue("Expected download success for $packId", res.isSuccess)
                val pack = res.getOrThrow()
                assertEquals(packId, pack.id)
                assertFalse(pack.isCustom)
                assertEquals(366, pack.entries.size)
                assertTrue(repo.isPackDownloaded(packId))

                val entry = repo.getEntry(packId, 0)
                assertNotNull("Entry should not be null for $packId", entry)
                val challenge = DevotionalRepository.buildComprehensionChallenge(entry!!)
                assertNotNull("Comprehension challenge should not be null for $packId", challenge)
                assertTrue(challenge!!.options.contains(challenge.correctWord))
            }

            val installed = repo.getInstalledPacks()
            assertEquals(4, installed.size)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
