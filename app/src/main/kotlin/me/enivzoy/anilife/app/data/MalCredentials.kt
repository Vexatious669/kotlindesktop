package me.enivzoy.anilife.app.data

import com.sun.jna.platform.win32.Crypt32Util
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.util.Properties

internal data class MalSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val user: MyAnimeListUser? = null,
)

/**
 * MAL tokens are bearer credentials, so they get the same protection as the AniList session:
 * DPAPI on Windows, owner-only file permissions elsewhere.
 */
internal class MalCredentialStore(private val directory: File = appDataDirectory()) {
    private val file = File(directory, "mal-session.bin")
    private val legacy = File(directory, "mal-session.properties")
    private val json = Json { ignoreUnknownKeys = true }

    fun read(): MalSession? {
        if (!file.isFile) return null
        return runCatching {
            val bytes = Files.readAllBytes(file.toPath())
            val plaintext = if (isWindows()) Crypt32Util.cryptUnprotectData(bytes) else bytes
            parse(String(plaintext, StandardCharsets.UTF_8))
        }.getOrNull()
    }

    fun write(session: MalSession) {
        if (!directory.exists() && !directory.mkdirs()) {
            error("Couldn't create the AniLife data folder.")
        }
        val payload = buildJsonObject {
            put("accessToken", session.accessToken)
            put("refreshToken", session.refreshToken)
            put("expiresAt", session.expiresAt)
            session.user?.let { user ->
                put("user", buildJsonObject {
                    put("id", user.id)
                    put("name", user.name)
                    user.picture?.let { put("picture", it) }
                    user.joinedAt?.let { put("joinedAt", it) }
                })
            }
        }
        val serialized = Json.encodeToString(JsonObject.serializer(), payload)
            .toByteArray(StandardCharsets.UTF_8)
        val saved = if (isWindows()) Crypt32Util.cryptProtectData(serialized) else serialized
        Files.write(file.toPath(), saved)
        if (!isWindows()) setOwnerOnlyPermissions(file)
        legacy.delete()
    }

    fun delete() {
        if (file.exists() && !file.delete()) error("Couldn't remove the saved MyAnimeList session.")
        legacy.delete()
    }

    /** Earlier builds stored tokens as plain properties; read them once, then replace them. */
    fun readLegacy(): MalSession? {
        if (!legacy.isFile) return null
        return runCatching {
            val properties = Properties().apply { legacy.inputStream().use(::load) }
            val access = properties.getProperty("access") ?: return null
            val refresh = properties.getProperty("refresh") ?: return null
            val expiresAt = properties.getProperty("expiresAt")?.toLongOrNull() ?: return null
            MalSession(access, refresh, expiresAt)
        }.getOrNull()
    }

    fun deleteLegacy() {
        legacy.delete()
    }

    private fun parse(text: String): MalSession? {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        val access = root["accessToken"]?.jsonPrimitive?.content?.takeIf(String::isNotBlank) ?: return null
        val refresh = root["refreshToken"]?.jsonPrimitive?.content?.takeIf(String::isNotBlank) ?: return null
        val expiresAt = root["expiresAt"]?.jsonPrimitive?.content?.toLongOrNull() ?: return null
        val savedUser = (root["user"] as? JsonObject)?.let { user ->
            MyAnimeListUser(
                id = user["id"]?.jsonPrimitive?.content?.toLongOrNull() ?: return@let null,
                name = user["name"]?.jsonPrimitive?.content.orEmpty(),
                picture = user["picture"]?.jsonPrimitive?.content,
                joinedAt = user["joinedAt"]?.jsonPrimitive?.content,
            )
        }
        return MalSession(access, refresh, expiresAt, savedUser)
    }

    private fun setOwnerOnlyPermissions(file: File) {
        try {
            Files.setPosixFilePermissions(
                file.toPath(),
                setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
            )
        } catch (_: UnsupportedOperationException) {
            // Non-POSIX platforms rely on their per-user application data directory ACL.
        }
    }

    private fun isWindows(): Boolean = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)

    private companion object {
        fun appDataDirectory(): File {
            val base = System.getenv("LOCALAPPDATA")?.takeIf(String::isNotBlank)?.let(::File)
                ?: File(System.getProperty("user.home"), ".local/share")
            return File(base, "AniLife")
        }
    }
}