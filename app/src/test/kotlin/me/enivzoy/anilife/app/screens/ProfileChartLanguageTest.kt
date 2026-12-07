package me.enivzoy.anilife.app.screens

import me.enivzoy.anilife.app.data.AccountService
import me.enivzoy.anilife.app.data.AniListListStatus
import me.enivzoy.anilife.app.data.TrackingEntry
import me.enivzoy.anilife.app.ui.UiLanguage
import me.enivzoy.anilife.core.model.AnimeCard
import kotlin.test.Test
import kotlin.test.assertEquals

class ProfileChartLanguageTest {
	@Test
	fun statusBucketsPreserveKeysAndCountsAcrossLanguages() {
		val counts = statusCounts(mapOf("CURRENT" to 2, "REPEATING" to 1, "PLAN_TO_WATCH" to 4, "ON_HOLD" to 2, "COMPLETED" to 3, "DROPPED" to 1, "OTHER" to 8), emptyList())
		assertEquals(mapOf("Watching" to 3, "Completed" to 3, "Planned" to 4, "Paused" to 2, "Dropped" to 1), counts)
		assertEquals(listOf("Watching", "Completed", "Planned", "Paused", "Dropped"), statusOrder.map { it.textKey.inLanguage(UiLanguage.ENGLISH) })
		assertEquals(listOf("正在观看", "已完成", "计划观看", "已暂停", "已弃看"), statusOrder.map { it.textKey.inLanguage(UiLanguage.SIMPLIFIED_CHINESE) })

		val entry = TrackingEntry(provider = AccountService.ANI_LIST, entryId = 1, anime = AnimeCard(1, "Example", cover = null), status = AniListListStatus.REPEATING, progress = 1, score = 0.0, updatedAt = 0)
		assertEquals(1, statusCounts(emptyMap(), listOf(entry))["Watching"])
	}

	@Test
	fun formatBucketsKeepExistingGroupingAndOnlyTranslateKnownValues() {
		val buckets = profileFormatBuckets(listOf("TV", "TV_SHORT", "MOVIE", "movie", "SPECIAL", "MUSIC", "OVA", "ONA", null, "FAN_EDIT"))
		assertEquals(listOf("TV", "Movie", "Special", "Music", "OVA", "ONA", "Unknown", "Fan edit"), buckets.map { it.label })
		assertEquals(listOf(2, 2, 1, 1, 1, 1, 1, 1), buckets.map { it.count })
		assertEquals(buckets.map { it.label }, buckets.map { profileMetricDisplay(it.label, it.textKey, UiLanguage.ENGLISH) })
		assertEquals(listOf("TV", "电影", "特别篇", "音乐", "OVA", "ONA", "未知", "Fan edit"), buckets.map { profileMetricDisplay(it.label, it.textKey, UiLanguage.SIMPLIFIED_CHINESE) })
	}

	@Test
	fun unfamiliarValueCollidingWithMissingFormatIsNotTranslated() {
		val bucket = profileFormatBuckets(listOf(null, "unknown")).single()
		assertEquals("Unknown", bucket.label)
		assertEquals(2, bucket.count)
		assertEquals("Unknown", profileMetricDisplay(bucket.label, bucket.textKey, UiLanguage.SIMPLIFIED_CHINESE))
	}
}
