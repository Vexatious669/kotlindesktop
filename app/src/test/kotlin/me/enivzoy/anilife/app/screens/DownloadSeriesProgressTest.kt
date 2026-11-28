package me.enivzoy.anilife.app.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DownloadSeriesProgressTest {
	@Test
	fun averagesPerEpisodeProgressForSeries() {
		assertEquals(0.5f, aggregateDownloadProgress(listOf(1f, 0.5f, 0f)))
	}

	@Test
	fun keepsSeriesProgressIndeterminateWhileAnyEpisodeProgressIsUnknown() {
		assertNull(aggregateDownloadProgress(listOf(1f, null)))
	}

	@Test
	fun returnsNoProgressForEmptySeries() {
		assertNull(aggregateDownloadProgress(emptyList()))
	}
}
