package me.enivzoy.anilife.app.data

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopNotificationsTest {
	private val sent = mutableListOf<Pair<String, String>>()

	@AfterTest
	fun reset() {
		DesktopNotifications.setEnabled(false)
		DesktopNotifications.attach(null)
	}

	private fun ready() {
		DesktopNotifications.attach { t, m -> sent += t to m }
		DesktopNotifications.setEnabled(true)
	}

	@Test
	fun defaultsOff() {
		DesktopNotifications.attach { t, m -> sent += t to m }
		assertEquals(DesktopNotificationResult.Disabled, DesktopNotifications.notify(DesktopNotificationRequest()))
		assertTrue(sent.isEmpty())
	}

	@Test
	fun unsupportedTrayReportsUnsupported() {
		DesktopNotifications.setEnabled(true)
		assertEquals(DesktopNotificationResult.Unsupported, DesktopNotifications.notify(DesktopNotificationRequest()))
	}

	@Test
	fun genericHidesTitle() {
		ready()
		DesktopNotifications.notify(DesktopNotificationRequest(DesktopNotificationContent.Generic, "Secret Show"))
		assertEquals(1, sent.size)
		assertTrue(!sent[0].second.contains("Secret"))
	}

	@Test
	fun groupedNotificationsShowOnlyTheCount() {
		ready()
		DesktopNotifications.notify(DesktopNotificationRequest(title = "Private title", count = 3))
		assertEquals("You have 3 new notifications.", sent.single().second)
	}

	@Test
	fun titleIsSanitizedAndTruncated() {
		ready()
		DesktopNotifications.notify(DesktopNotificationRequest(DesktopNotificationContent.Title, "A\nB " + "x".repeat(200)))
		assertTrue(sent[0].second.startsWith("A B x"))
		assertEquals(80, sent[0].second.length)
	}

	@Test
	fun blankTitleFallsBackToGeneric() {
		ready()
		DesktopNotifications.notify(DesktopNotificationRequest(DesktopNotificationContent.Title, "  "))
		assertEquals("You have a new notification.", sent[0].second)
	}

	@Test
	fun privateItemsNeverNotify() {
		ready()
		val result = DesktopNotifications.notify(DesktopNotificationRequest(DesktopNotificationContent.Title, "Cave", isPrivate = true))
		assertEquals(DesktopNotificationResult.PrivateSuppressed, result)
		assertTrue(sent.isEmpty())
	}

	@Test
	fun sinkFailureIsReported() {
		DesktopNotifications.attach { _, _ -> error("boom") }
		DesktopNotifications.setEnabled(true)
		assertEquals(DesktopNotificationResult.Failed, DesktopNotifications.notify(DesktopNotificationRequest()))
	}
}