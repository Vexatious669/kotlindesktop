package me.enivzoy.anilife.app.media

import java.net.URI
import java.nio.file.Path
import java.security.MessageDigest
import java.text.Normalizer
import java.time.OffsetDateTime
import java.util.Locale

/**
 * The Media Index v1 contract, path derivation and small integrity helpers.
 *
 * The aggregate `contentHash` cannot be recomputed by a consumer; it is checked for shape and for
 * pointer/manifest agreement. Per-file `sha256`/`bytes` are the values a client can verify.
 */
object MediaIndexContract {
    const val CONTRACT = "anilife.media"
    const val SCHEMA_VERSION = "1.1.0"
    const val CDN_BASE = "https://cdn.jsdelivr.net/gh/anilifecommunity/media-index@main"
    const val POINTER_PATH = "manifest.json"

    private val releaseIdPattern = Regex("^rel-[0-9a-f]{16}$")
    private val contentHashPattern = Regex("^sha256:[0-9a-f]{64}$")
    private val sha256Pattern = Regex("^[0-9a-f]{64}$")
    private val mediaKeyPattern = Regex("^al-[1-9][0-9]*$")
    private val bucketPattern = Regex("^[0-9a-f]{2}$")
    private val safePathPattern = Regex("^[A-Za-z0-9][A-Za-z0-9._/-]*$")
    private val searchBuckets = (('a'..'z').map(Char::toString) + "num" + (0..7).map { "other-$it" }).toSet()
    private val whitespacePattern = Regex("\\s+")
    private val mediaManifestPath = Regex("^manifests/media/[0-9a-f]{2}\\.json$")
    private val episodeManifestPath = Regex("^manifests/episodes/[0-9a-f]{2}\\.json$")
    private val cataloguePath = Regex("^catalog/[0-9]{2}\\.json$")
    private val idPath = Regex("^ids/(anilist|mal)/anime/[0-9]{3,}\\.json$")
    private val searchPath = Regex("^search/universal/([a-z]|num|other-[0-7])\\.json$")

    fun isReleaseId(value: String): Boolean = releaseIdPattern.matches(value)

    fun isContentHash(value: String): Boolean = contentHashPattern.matches(value)

    fun isSha256(value: String): Boolean = sha256Pattern.matches(value)

    fun isMediaKey(value: String): Boolean = mediaKeyPattern.matches(value)

    fun mediaKey(anilistId: Long): String {
        require(anilistId > 0) { "AniList ids start at 1." }
        return "al-$anilistId"
    }

    fun anilistId(mediaKey: String): Long? =
        mediaKey.removePrefix("al-").takeIf { mediaKeyPattern.matches(mediaKey) }?.toLongOrNull()

    fun bucketFor(mediaKey: String): String = sha256Hex(mediaKey).substring(0, 2)

    /** `sha256(mediaKey)[2:10] % 64`, rendered as the two-digit catalogue file name. */
    fun catalogueShardFor(mediaKey: String): String {
        val slice = sha256Hex(mediaKey).substring(2, 10)
        val value = slice.toLong(16) % 64L
        return value.toString().padStart(2, '0')
    }

    /** Legacy id sharding: `floor(providerId / 1000)`, zero-padded to at least three digits. */
    fun idShard(providerId: Long): Int {
        require(providerId > 0) { "Provider ids start at 1." }
        return (providerId / 1000L).toInt()
    }

    fun idShardName(shard: Int): String {
        require(shard >= 0) { "A shard cannot be negative." }
        return shard.toString().padStart(3, '0')
    }

    fun mediaRecordPath(mediaKey: String): String =
        "media/${bucketFor(mediaKey)}/$mediaKey.json"

    fun episodeRecordPath(mediaKey: String): String =
        "episodes/${bucketFor(mediaKey)}/$mediaKey.json"

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

    fun requireSafeRelativePath(path: String, context: String): String {
        require(path.isNotBlank()) { "$context has an empty path." }
        require(!path.startsWith('/') && !path.contains('\\')) { "$context has an absolute path: $path" }
        require(safePathPattern.matches(path)) { "$context has an unsupported path: $path" }
        require(path.split('/').none { it.isEmpty() || it == "." || it == ".." }) {
            "$context has an unsafe path: $path"
        }
        return path
    }

    fun resolveWithin(root: Path, relativePath: String): Path {
        requireSafeRelativePath(relativePath, "cache path")
        val normalizedRoot = root.toAbsolutePath().normalize()
        val resolved = normalizedRoot.resolve(relativePath).normalize()
        require(resolved.startsWith(normalizedRoot)) { "Path escapes its root: $relativePath" }
        return resolved
    }

    fun requireHttpUrl(value: String, context: String): String {
        val uri = runCatching { URI.create(value) }.getOrNull()
        require(uri != null && uri.scheme == "https" && !uri.host.isNullOrBlank()) {
            "$context is not an absolute https URL."
        }
        return value
    }

    fun validatePointer(pointer: MediaIndexPointer): MediaIndexPointer {
        require(pointer.schemaVersion == SCHEMA_VERSION) {
            "Unsupported Media Index schema ${pointer.schemaVersion}; expected $SCHEMA_VERSION."
        }
        require(pointer.contract == CONTRACT) { "Unexpected Media Index contract ${pointer.contract}." }
        require(isReleaseId(pointer.releaseId)) { "Invalid Media Index release id ${pointer.releaseId}." }
        require(pointer.releaseManifest == "releases/${pointer.releaseId}/manifest.json") {
            "The pointer's release manifest path does not match its release id."
        }
        require(isContentHash(pointer.contentHash)) { "Invalid Media Index content hash." }
        require(isSha256(pointer.manifestSha256)) { "Invalid Media Index manifest hash." }
        require(pointer.generatedAt.isNotBlank() && pointer.publishedAt.isNotBlank()) {
            "The Media Index pointer is missing its timestamps."
        }
        requireDateTime(pointer.generatedAt, "pointer generatedAt")
        requireDateTime(pointer.publishedAt, "pointer publishedAt")
        requireNonNegativeCounts(pointer.counts, "pointer")
        return pointer
    }

    fun validateRelease(pointer: MediaIndexPointer, manifest: MediaIndexReleaseManifest): MediaIndexReleaseManifest {
        require(manifest.schemaVersion == SCHEMA_VERSION) {
            "The release manifest schema ${manifest.schemaVersion} is not supported."
        }
        require(manifest.contract == CONTRACT) { "The release manifest contract is not $CONTRACT." }
        require(manifest.releaseId == pointer.releaseId) {
            "The release manifest names ${manifest.releaseId}, not ${pointer.releaseId}."
        }
        require(manifest.contentHash == pointer.contentHash) {
            "The release manifest content hash does not match the pointer."
        }
        require(manifest.generatedAt == pointer.generatedAt) {
            "The release manifest generation time does not match the pointer."
        }
        requireCountsEqual(pointer.counts, manifest.counts)

        require(manifest.home.path == "catalog/home.json") { "manifest.home is not catalog/home.json." }
        require(manifest.browse.path == "catalog/browse.json") { "manifest.browse is not catalog/browse.json." }
        require(manifest.identityLedger.path == "identity/ledger.json") {
            "manifest.identity.ledger is not identity/ledger.json."
        }

        validateFiles(manifest.catalog, "catalog", cataloguePath)
        validateFiles(manifest.search, "search", searchPath)
        validateFiles(manifest.ids, "ids", idPath)
        validateFiles(manifest.mediaManifests, "media manifest", mediaManifestPath)
        validateFiles(manifest.episodeManifests, "episode manifest", episodeManifestPath)
        validateFiles(manifest.aux, "auxiliary", null)
        validateFile(manifest.home, "home")
        validateFile(manifest.browse, "browse")
        validateFile(manifest.identityLedger, "identity ledger")

        require(manifest.search.map { it.path }.toSet().size == manifest.search.size) {
            "The release manifest lists a search bucket twice."
        }
        require(manifest.mediaManifests.map { it.path }.toSet().size == manifest.mediaManifests.size) {
            "The release manifest lists a media bucket manifest twice."
        }
        require(manifest.episodeManifests.map { it.path }.toSet().size == manifest.episodeManifests.size) {
            "The release manifest lists an episode bucket manifest twice."
        }
        require(manifest.aux.map { it.path }.toSet().size == manifest.aux.size) {
            "The release manifest lists an auxiliary file twice."
        }

        // The publisher only writes a bucket manifest for buckets that contain records. A
        // catalogue record whose bucket has no manifest is therefore absent, not a failure.
        val mediaBuckets = manifest.mediaManifests.mapNotNull { bucketFromManifestPath(it.path) }.toSet()
        val episodeBuckets = manifest.episodeManifests.mapNotNull { bucketFromManifestPath(it.path) }.toSet()
        require(mediaBuckets.size == manifest.mediaManifests.size) { "Invalid media bucket manifest name." }
        require(episodeBuckets.size == manifest.episodeManifests.size) { "Invalid episode bucket manifest name." }
        require(manifest.search.all { searchBucketFromPath(it.path) != null }) { "Invalid search bucket name." }
        require(manifest.ids.all { idPath.matches(it.path) }) { "Invalid id shard path." }
        return manifest
    }

    fun validateBucketManifest(
        manifest: MediaIndexBucketManifest,
        expectedBucket: String,
        recordKind: RecordKind,
    ): MediaIndexBucketManifest {
        require(manifest.schemaVersion == SCHEMA_VERSION) { "Unsupported bucket manifest schema." }
        require(manifest.bucket == expectedBucket) {
            "The bucket manifest names ${manifest.bucket}, not $expectedBucket."
        }
        require(bucketPattern.matches(expectedBucket)) { "Invalid bucket name $expectedBucket." }
        require(manifest.files.map { it.key }.toSet().size == manifest.files.size) {
            "The bucket manifest lists a key twice."
        }
        manifest.files.forEach { file ->
            require(isMediaKey(file.key)) { "Invalid media key ${file.key} in bucket $expectedBucket." }
            require(isSha256(file.sha256)) { "Invalid record hash for ${file.key}." }
            require(file.bytes >= 0) { "Negative record size for ${file.key}." }
            val expectedPath = when (recordKind) {
                RecordKind.MEDIA -> mediaRecordPath(file.key)
                RecordKind.EPISODES -> episodeRecordPath(file.key)
            }
            require(file.path == expectedPath) {
                "Bucket $expectedBucket maps ${file.key} to ${file.path}, not $expectedPath."
            }
            requireSafeRelativePath(file.path, "bucket record")
        }
        return manifest
    }

    fun validateSearchShard(shard: MediaIndexSearchShard, expectedBucket: String): MediaIndexSearchShard {
        require(shard.schemaVersion == SCHEMA_VERSION) { "Unsupported search shard schema." }
        require(shard.bucket == expectedBucket) { "Search shard ${shard.bucket} is not $expectedBucket." }
        require(searchBuckets.contains(expectedBucket)) { "Unknown search bucket $expectedBucket." }
        shard.rows.forEach { row ->
            require(isMediaKey(row.mediaKey)) { "Invalid search media key ${row.mediaKey}." }
            require(row.names.isNotEmpty()) { "Search row ${row.mediaKey} has no names." }
        }
        return shard
    }

    fun validateIdShard(shard: MediaIndexIdShard, expectedProvider: String, expectedShard: Int): MediaIndexIdShard {
        require(shard.schemaVersion == SCHEMA_VERSION) { "Unsupported id shard schema." }
        require(shard.provider == expectedProvider) { "Id shard provider ${shard.provider} is not $expectedProvider." }
        require(shard.shard == expectedShard) { "Id shard ${shard.shard} is not $expectedShard." }
        shard.ids.forEach { (id, key) ->
            require(id > 0) { "Invalid provider id $id." }
            require(isMediaKey(key)) { "Invalid media key $key for provider id $id." }
            require(id / 1000L == expectedShard.toLong()) { "Provider id $id is in the wrong shard." }
        }
        return shard
    }

    /**
     * Compatibility-normalise a title for search: NFKC, Latin diacritics removed, case-folded,
     * whitespace collapsed. Japanese kana are preserved because they carry meaning.
     */
    fun normalizeSearch(input: String): String {
        val compatibility = Normalizer.normalize(input, Normalizer.Form.NFKC)
        val stripped = StringBuilder(compatibility.length)
        var index = 0
        while (index < compatibility.length) {
            val codePoint = compatibility.codePointAt(index)
            val mapped = latinBase(codePoint)
            if (mapped != null) stripped.append(mapped)
            else stripped.appendCodePoint(codePoint)
            index += Character.charCount(codePoint)
        }
        return stripped.toString()
            .lowercase(Locale.ROOT)
            .replace(whitespacePattern, " ")
            .trim()
    }

    /** The buckets that can contain a query. Non-Latin queries have no derivable balanced bucket. */
    fun searchBucketsFor(query: String): List<String> {
        val normalized = normalizeSearch(query)
        if (normalized.isEmpty()) return emptyList()
        val first = normalized.codePointAt(0)
        return when {
            first in 'a'.code..'z'.code -> listOf(first.toChar().toString())
            Character.isDigit(first) -> listOf("num")
            else -> (0..7).map { "other-$it" }
        }
    }

    /** Rank a normalised name against a normalised query. Lower is better; null means no match. */
    fun rankName(name: String, normalizedQuery: String): Int? {
        if (normalizedQuery.isEmpty()) return null
        return when {
            name == normalizedQuery -> 0
            name.startsWith(normalizedQuery) -> 1
            name.contains(normalizedQuery) -> 2
            else -> null
        }
    }

    fun formatPartialDate(date: MediaIndexDate?): String? {
        if (date == null) return null
        return buildString {
            append(date.year)
            date.month?.let {
                append('-')
                append(it.toString().padStart(2, '0'))
                date.day?.let { day ->
                    append('-')
                    append(day.toString().padStart(2, '0'))
                }
            }
        }
    }

    private fun latinBase(codePoint: Int): String? {
        // Fast path: plain ASCII is already stable.
        if (codePoint < 0x00C0) return null
        if (codePoint in 0x00C0..0x024F || codePoint in 0x1E00..0x1EFF) {
            val decomposed = Normalizer.normalize(String(Character.toChars(codePoint)), Normalizer.Form.NFD)
            val first = decomposed.firstOrNull { !isCombiningMark(it) } ?: return null
            return when (first) {
                'ø', 'Ø' -> "o"
                'ł', 'Ł' -> "l"
                'đ', 'Đ', 'ð', 'Ð' -> "d"
                'þ', 'Þ' -> "th"
                'ß' -> "ss"
                'æ', 'Æ' -> "ae"
                'œ', 'Œ' -> "oe"
                else -> first.toString()
            }
        }
        return null
    }

    private fun isCombiningMark(char: Char): Boolean =
        Character.getType(char) == Character.NON_SPACING_MARK.toInt() ||
            Character.getType(char) == Character.COMBINING_SPACING_MARK.toInt() ||
            Character.getType(char) == Character.ENCLOSING_MARK.toInt()

    private fun validateFiles(
        files: List<MediaIndexFileRef>,
        label: String,
        pathPattern: Regex?,
    ) {
        require(files.map { it.path }.toSet().size == files.size) { "The release lists a $label path twice." }
        files.forEach { file ->
            requireSafeRelativePath(file.path, "$label file")
            if (pathPattern != null) require(pathPattern.matches(file.path)) { "Invalid $label path ${file.path}." }
            validateFile(file, label)
        }
    }

    private fun validateFile(file: MediaIndexFileRef, label: String) {
        requireSafeRelativePath(file.path, label)
        require(isSha256(file.sha256)) { "Invalid $label hash for ${file.path}." }
        require(file.bytes >= 0) { "Negative $label size for ${file.path}." }
    }

    private fun requireNonNegativeCounts(counts: MediaIndexCounts, label: String) {
        require(counts.media >= 0 && counts.episodeLists >= 0 && counts.episodes >= 0 &&
            counts.relations >= 0 && counts.adult >= 0 && counts.auxFiles >= 0) {
            "The $label has a negative count."
        }
    }

    private fun requireDateTime(value: String, label: String) {
        try {
            OffsetDateTime.parse(value)
        } catch (_: Exception) {
            throw IllegalArgumentException("The $label is not an ISO date-time.")
        }
    }

    private fun requireCountsEqual(pointer: MediaIndexCounts, manifest: MediaIndexCounts) {
        require(pointer.media == manifest.media &&
            pointer.episodeLists == manifest.episodeLists &&
            pointer.episodes == manifest.episodes &&
            pointer.relations == manifest.relations &&
            pointer.adult == manifest.adult &&
            pointer.auxFiles == manifest.auxFiles) {
            "The release counts do not match the pointer."
        }
    }

    private fun bucketFromManifestPath(path: String): String? {
        val prefix = when {
            path.startsWith("manifests/media/") -> "manifests/media/"
            path.startsWith("manifests/episodes/") -> "manifests/episodes/"
            else -> return null
        }
        val bucket = path.removePrefix(prefix).removeSuffix(".json")
        return bucket.takeIf { bucketPattern.matches(it) }
    }

    private fun searchBucketFromPath(path: String): String? =
        searchPath.matchEntire(path)?.groupValues?.getOrNull(1)

    enum class RecordKind { MEDIA, EPISODES }
}