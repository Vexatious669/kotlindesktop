package me.enivzoy.anilife.app.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MediaIndexContractTest {
    @Test
    fun `search normalisation strips latin diacritics and preserves kana`() {
        assertEquals("cafe okami", MediaIndexContract.normalizeSearch("Café Ōkami"))
        assertEquals("cowboy bebop", MediaIndexContract.normalizeSearch("ＣＯＷＢＯＹ   Bebop"))
        assertEquals("かなテスト", MediaIndexContract.normalizeSearch("かなテスト"))
        assertEquals("space dandy", MediaIndexContract.normalizeSearch("Space\u00A0Dandy"))
    }

    @Test
    fun `search buckets use latin initials digits and all non latin buckets`() {
        assertEquals(listOf("c"), MediaIndexContract.searchBucketsFor("Cowboy"))
        assertEquals(listOf("num"), MediaIndexContract.searchBucketsFor("86"))
        assertEquals((0..7).map { "other-$it" }, MediaIndexContract.searchBucketsFor("かな"))
        assertTrue(MediaIndexContract.searchBucketsFor("").isEmpty())
    }

    @Test
    fun `ranking prefers exact then prefix then substring`() {
        assertEquals(0, MediaIndexContract.rankName("cowboy bebop", "cowboy bebop"))
        assertEquals(1, MediaIndexContract.rankName("cowboy bebop", "cow"))
        assertEquals(2, MediaIndexContract.rankName("the cowboy bebop", "cowboy"))
        assertEquals(null, MediaIndexContract.rankName("trigun", "cow"))
    }

    @Test
    fun `identity and paths are deterministic`() {
        assertEquals("al-1", MediaIndexContract.mediaKey(1))
        assertEquals(1L, MediaIndexContract.anilistId("al-1"))
        assertEquals(null, MediaIndexContract.anilistId("mal-1"))
        assertEquals(MediaIndexContract.mediaRecordPath("al-6"), "media/${MediaIndexContract.bucketFor("al-6")}/al-6.json")
        assertEquals(0, MediaIndexContract.idShard(999))
        assertEquals(1, MediaIndexContract.idShard(1000))
        assertEquals("000", MediaIndexContract.idShardName(0))
        assertEquals("012", MediaIndexContract.idShardName(12))
        assertTrue(MediaIndexContract.catalogueShardFor("al-1").matches(Regex("\\d{2}")))
    }

    @Test
    fun `visibility treats unknown as potentially adult`() {
        assertFalse(MediaIndexVisibility.GENERAL.potentiallyAdult)
        assertTrue(MediaIndexVisibility.ADULT.potentiallyAdult)
        assertTrue(MediaIndexVisibility.UNKNOWN_CONSERVATIVE.potentiallyAdult)
        assertTrue(MediaIndexVisibility.GENERAL.allowedFor(showAdult = false))
        assertFalse(MediaIndexVisibility.ADULT.allowedFor(showAdult = false))
        assertFalse(MediaIndexVisibility.UNKNOWN_CONSERVATIVE.allowedFor(showAdult = false))
        assertTrue(MediaIndexVisibility.ADULT.allowedFor(showAdult = true))
    }

    @Test
    fun `unsafe paths are rejected`() {
        assertFailsWith<IllegalArgumentException> {
            MediaIndexContract.requireSafeRelativePath("../manifest.json", "test")
        }
        assertFailsWith<IllegalArgumentException> {
            MediaIndexContract.requireSafeRelativePath("/absolute", "test")
        }
        assertFailsWith<IllegalArgumentException> {
            MediaIndexContract.requireSafeRelativePath("media//x.json", "test")
        }
        assertEquals("media/aa/al-1.json", MediaIndexContract.requireSafeRelativePath("media/aa/al-1.json", "test"))
    }

    @Test
    fun `pointer validation rejects namespace and release mismatches`() {
        val pointer = MediaIndexPointer(
            schemaVersion = MediaIndexContract.SCHEMA_VERSION,
            contract = MediaIndexContract.CONTRACT,
            releaseId = MediaIndexFixture.RELEASE_ID,
            releaseManifest = "releases/${MediaIndexFixture.RELEASE_ID}/manifest.json",
            contentHash = MediaIndexFixture.CONTENT_HASH,
            manifestSha256 = "0".repeat(64),
            generatedAt = MediaIndexFixture.GENERATED_AT,
            publishedAt = MediaIndexFixture.GENERATED_AT,
            counts = MediaIndexCounts(media = 1),
        )
        assertEquals(pointer, MediaIndexContract.validatePointer(pointer))
        assertFailsWith<IllegalArgumentException> {
            MediaIndexContract.validatePointer(pointer.copy(contract = "other"))
        }
        assertFailsWith<IllegalArgumentException> {
            MediaIndexContract.validatePointer(pointer.copy(releaseManifest = "releases/rel-ffffffffffffffff/manifest.json"))
        }
        assertFailsWith<IllegalArgumentException> {
            MediaIndexContract.validatePointer(pointer.copy(releaseId = "rel-NOT-HEX"))
        }
    }

    @Test
    fun `partial dates are formatted without inventing missing fields`() {
        assertEquals("2020", MediaIndexContract.formatPartialDate(MediaIndexDate(2020)))
        assertEquals("2020-04", MediaIndexContract.formatPartialDate(MediaIndexDate(2020, 4)))
        assertEquals("2020-04-03", MediaIndexContract.formatPartialDate(MediaIndexDate(2020, 4, 3)))
        assertEquals(null, MediaIndexContract.formatPartialDate(null))
    }
}