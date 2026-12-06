package me.enivzoy.anilife.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import me.enivzoy.anilife.core.model.AnimeCard

data class ReleaseCheckStatus(val checking: Boolean = false, val lastSuccess: Long = 0L, val added: Int = 0, val failed: Boolean = false)

class ReleaseNotifier(
    private val repository: AniListRepository,
    private val store: NoticeStore = NoticeStoreInstance,
) {
    private val lock = Mutex()
    private val mutableLastCheck = MutableStateFlow(0L)
    val lastCheck: StateFlow<Long> = mutableLastCheck.asStateFlow()
    private val mutableStatus = MutableStateFlow(ReleaseCheckStatus())
    val status: StateFlow<ReleaseCheckStatus> = mutableStatus.asStateFlow()

    suspend fun check(): Int = lock.withLock {
        mutableStatus.value = mutableStatus.value.copy(checking = true, failed = false)
        try {
            val added = withContext(Dispatchers.IO) {
                val library = repository.library.entries.value.associateBy { it.id }
                if (library.isEmpty()) return@withContext 0
                val nowSeconds = System.currentTimeMillis() / 1000
                val airing = repository.recentlyAired(AIRING_LOOKBACK_HOURS)
                var count = 0
                airing.filter { it.airingAt <= nowSeconds && it.anime.id in library }
                    .sortedBy { it.airingAt }
                    .forEach { entry ->
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val anime = library.getValue(entry.anime.id)
                        if (store.addAiringIfNew(anime.id, entry.episode, anime.title, anime.cover)) count++
                    }
                count
            }
            val now = System.currentTimeMillis()
            mutableLastCheck.value = now
            mutableStatus.value = ReleaseCheckStatus(lastSuccess = now, added = added)
            added
        } catch (cancelled: CancellationException) {
            mutableStatus.value = mutableStatus.value.copy(checking = false)
            throw cancelled
        } catch (failure: Exception) {
            mutableStatus.value = mutableStatus.value.copy(checking = false, failed = true)
            throw failure
        }
    }

    fun announceDownload(anime: AnimeCard, episodes: Int) {
        store.add(
            kind = "download",
            title = anime.title,
            body = if (episodes == 1) {
                "Downloaded 1 episode"
            } else {
                "Downloaded $episodes episodes"
            },
            animeId = anime.id,
            image = anime.cover,
        )
    }

    companion object {
        const val AIRING_LOOKBACK_HOURS = 48
    }
}
