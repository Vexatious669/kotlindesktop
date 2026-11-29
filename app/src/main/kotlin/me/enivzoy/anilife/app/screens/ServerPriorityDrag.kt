package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import me.enivzoy.anilife.app.data.ServerPreference

internal data class ServerKey(val provider: String, val server: String)

internal fun moveServerPriority(rows: List<ServerPreference>, source: ServerKey, target: ServerKey): List<ServerPreference> {
	val from = rows.indexOfFirst { it.provider == source.provider && it.server == source.server }
	val to = rows.indexOfFirst { it.provider == target.provider && it.server == target.server }
	if (from < 0 || to < 0 || from == to) return rows
	return rows.toMutableList().apply { add(to, removeAt(from)) }
}

internal fun serverDragScrollDirection(pointerY: Float, bounds: Rect, edge: Float): Float {
	if (bounds.height <= 0f || edge <= 0f) return 0f
	val zone = minOf(edge, bounds.height / 2f)
	return when {
		pointerY < bounds.top + zone -> -1f
		pointerY > bounds.bottom - zone -> 1f
		else -> 0f
	}
}

internal class ServerPriorityDragState(private val move: (ServerKey, ServerKey) -> Unit = { _, _ -> }) {
	private val handles = mutableMapOf<ServerKey, Rect>()
	private val rows = mutableMapOf<ServerKey, Rect>()
	private var previousTarget: ServerKey? = null
	var viewport by mutableStateOf(Rect.Zero)
	var source by mutableStateOf<ServerKey?>(null)
	var pointerY by mutableFloatStateOf(0f)

	fun handle(key: ServerKey, bounds: Rect) { handles[key] = bounds }
	fun row(key: ServerKey, bounds: Rect) { rows[key] = bounds }
	fun remove(key: ServerKey) { handles.remove(key); rows.remove(key) }
	fun handleAt(point: Offset): ServerKey? =
		if (viewport.contains(point)) handles.entries.firstOrNull { it.value.contains(point) }?.key else null
	fun target(): ServerKey? = rows.minByOrNull { kotlin.math.abs(it.value.center.y - pointerY) }?.key
	fun updateTarget() {
		val currentSource = source ?: return
		val target = target() ?: return
		if (target == previousTarget) return
		previousTarget = target
		if (target != currentSource) move(currentSource, target)
	}
	fun reset() { source = null; previousTarget = null }
}

@Composable
internal fun rememberServerPriorityDragState(scroll: ScrollState, onMove: (ServerKey, ServerKey) -> Unit): ServerPriorityDragState {
	val move by rememberUpdatedState(onMove)
	val state = remember { ServerPriorityDragState { source, target -> move(source, target) } }
	val edge = with(LocalDensity.current) { 80.dp.toPx() }
	val speed = with(LocalDensity.current) { 520.dp.toPx() }
	LaunchedEffect(state.source, scroll, edge, speed) {
		if (state.source != null) {
			var previous = withFrameNanos { it }
			while (true) {
				val now = withFrameNanos { it }
				val elapsed = ((now - previous) / 1_000_000_000f).coerceAtMost(0.05f)
				previous = now
				val direction = serverDragScrollDirection(state.pointerY, state.viewport, edge)
				if (direction != 0f) scroll.scrollBy(direction * speed * elapsed)
				state.updateTarget()
			}
		}
	}
	return state
}

internal fun Modifier.serverPriorityDragInput(state: ServerPriorityDragState): Modifier =
	onGloballyPositioned { state.viewport = it.boundsInWindow() }.pointerInput(state) {
		awaitEachGesture {
			val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
			val source = state.handleAt(state.viewport.topLeft + down.position) ?: return@awaitEachGesture
			var dragging = false
			try {
				while (true) {
					val event = awaitPointerEvent(PointerEventPass.Initial)
					val change = event.changes.firstOrNull { it.id == down.id } ?: break
					if (!change.pressed) break
					if (!dragging && kotlin.math.abs(change.position.y - down.position.y) > viewConfiguration.touchSlop) {
						dragging = true
						state.pointerY = state.viewport.top + change.position.y
						state.source = source
					}
					if (dragging) {
						state.pointerY = state.viewport.top + change.position.y
						state.updateTarget()
						change.consume()
					}
				}
			} finally {
				state.reset()
			}
		}
	}

@Composable
internal fun serverPriorityRowModifier(state: ServerPriorityDragState, key: ServerKey): Modifier {
	DisposableEffect(state, key) { onDispose { state.remove(key) } }
	return Modifier.onGloballyPositioned { state.row(key, it.boundsInWindow()) }
}

internal fun Modifier.serverPriorityHandle(state: ServerPriorityDragState, key: ServerKey): Modifier =
	onGloballyPositioned { state.handle(key, it.boundsInWindow()) }
