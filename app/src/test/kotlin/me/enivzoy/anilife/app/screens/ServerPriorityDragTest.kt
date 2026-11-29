package me.enivzoy.anilife.app.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import me.enivzoy.anilife.app.data.ServerPreference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class ServerPriorityDragTest {
	@Test
	fun scrollDirectionUsesViewportEdgesAndHandlesShortViewports() {
		val viewport = Rect(10f, 100f, 300f, 500f)
		assertEquals(-1f, serverDragScrollDirection(110f, viewport, 80f))
		assertEquals(-1f, serverDragScrollDirection(90f, viewport, 80f))
		assertEquals(0f, serverDragScrollDirection(300f, viewport, 80f))
		assertEquals(1f, serverDragScrollDirection(490f, viewport, 80f))
		assertEquals(1f, serverDragScrollDirection(510f, viewport, 80f))
		assertEquals(0f, serverDragScrollDirection(0f, Rect.Zero, 80f))
		val short = Rect(0f, 0f, 100f, 100f)
		assertEquals(-1f, serverDragScrollDirection(25f, short, 80f))
		assertEquals(0f, serverDragScrollDirection(50f, short, 80f))
		assertEquals(1f, serverDragScrollDirection(75f, short, 80f))
	}

	@Test
	fun targetFollowsPointerAsRowsScrollAndHandlesMustBeInsideViewport() {
		val state = ServerPriorityDragState()
		val first = ServerKey("one", "server")
		val second = ServerKey("two", "server")
		state.viewport = Rect(0f, 100f, 200f, 300f)
		state.handle(first, Rect(0f, 110f, 30f, 150f))
		state.row(first, Rect(0f, 100f, 200f, 154f))
		state.row(second, Rect(0f, 154f, 200f, 208f))
		assertEquals(first, state.handleAt(Offset(10f, 120f)))
		assertNull(state.handleAt(Offset(10f, 95f)))
		state.pointerY = 180f
		assertEquals(second, state.target())
		state.row(first, Rect(0f, 154f, 200f, 208f))
		state.row(second, Rect(0f, 208f, 200f, 262f))
		assertEquals(first, state.target())
		state.remove(first)
		assertNull(state.handleAt(Offset(10f, 120f)))
		assertEquals(second, state.target())
		state.source = second
		state.reset()
		assertNull(state.source)
	}

	@Test
	fun staleLayoutDoesNotRepeatMovesAndTargetsRearm() {
		val moves = mutableListOf<Pair<ServerKey, ServerKey>>()
		val state = ServerPriorityDragState { source, target -> moves.add(source to target) }
		val first = ServerKey("one", "s")
		val second = ServerKey("two", "s")
		state.row(first, Rect(0f, 0f, 100f, 50f))
		state.row(second, Rect(0f, 50f, 100f, 100f))
		state.source = first
		state.pointerY = 75f
		repeat(5) { state.updateTarget() }
		assertEquals(listOf(first to second), moves)
		state.pointerY = 25f
		state.updateTarget()
		state.pointerY = 75f
		state.updateTarget()
		assertEquals(listOf(first to second, first to second), moves)
		state.reset()
		state.source = first
		state.updateTarget()
		assertEquals(3, moves.size)
	}

	@Test
	fun reorderPreservesServerStateAndSupportsEitherDirection() {
		val rows = listOf(ServerPreference("one", "s", true), ServerPreference("two", "s", false), ServerPreference("three", "s", true))
		val first = ServerKey("one", "s")
		val third = ServerKey("three", "s")
		val movedDown = moveServerPriority(rows, first, third)
		assertEquals(listOf(rows[1], rows[2], rows[0]), movedDown)
		assertEquals(rows, moveServerPriority(movedDown, first, ServerKey("two", "s")))
		assertSame(rows, moveServerPriority(rows, first, first))
		assertSame(rows, moveServerPriority(rows, ServerKey("missing", "s"), third))
	}
}
