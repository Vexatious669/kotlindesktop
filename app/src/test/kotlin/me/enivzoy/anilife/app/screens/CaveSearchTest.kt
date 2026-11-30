package me.enivzoy.anilife.app.screens

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CaveSearchTest {
	@Test
	fun searchEncodesTheEntireTitleAndSuffixAsOneQuery() {
		val uri = caveSearchUri("  Title & 日本語?  ")
		assertEquals("https", uri.scheme)
		assertEquals("www.google.com", uri.host)
		assertEquals("Title & 日本語? adult anime watch online", URLDecoder.decode(uri.rawQuery.removePrefix("q="), StandardCharsets.UTF_8))
	}

	@Test
	fun blankTitleIsRejected() {
		assertFailsWith<IllegalArgumentException> { caveSearchUri("  ") }
	}
}
