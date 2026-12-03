package me.enivzoy.anilife.app

import me.enivzoy.anilife.core.model.AnimeDetail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NavigationBackStackTest {
    private val detail = AnimeDetail(id = 1, title = "Example")

    @Test
    fun theWatchRouteIsNotPushedWhenThePlayerOpens() {
        assertFalse(shouldPushBackStack(Screen.Watch(detail), Screen.Player(title = "Episode")))
        assertTrue(shouldPushBackStack(Screen.Detail(1), Screen.Player(title = "Episode")))
    }

    @Test
    fun watchRoutesAreSkippedWhenPoppingBack() {
        val stack = mutableListOf<Screen>(Screen.Detail(1), Screen.Watch(detail))
        assertEquals(Screen.Detail(1), popBackStackScreen(stack))
        assertTrue(stack.isEmpty())
    }

    @Test
    fun anEmptyStackGoesHome() {
        assertNull(popBackStackScreen(mutableListOf()))
    }
}