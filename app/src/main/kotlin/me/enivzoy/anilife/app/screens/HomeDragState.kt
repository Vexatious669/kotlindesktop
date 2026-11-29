package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import me.enivzoy.anilife.app.data.HomeSection

internal class HomeDragState(val list: LazyListState) {
	private val handles = mutableMapOf<HomeSection, Rect>()
	private val rows = mutableMapOf<HomeSection, Rect>()
	var listBounds by mutableStateOf(Rect.Zero)
	var source by mutableStateOf<HomeSection?>(null)
	var target by mutableStateOf<HomeSection?>(null)
	var pointerY by mutableFloatStateOf(0f)
	var grabOffset by mutableFloatStateOf(0f)
	var preview by mutableStateOf<ImageBitmap?>(null)

	fun row(section: HomeSection, bounds: Rect) { rows[section] = bounds }
	fun removeRow(section: HomeSection) { rows.remove(section) }
	fun begin(section: HomeSection, downY: Float) {
		grabOffset = downY - (rows[section]?.top ?: listBounds.top)
		preview = null
		source = section
	}
	fun setPreview(section: HomeSection, image: ImageBitmap) { if (source == section) preview = image }
	fun handle(section: HomeSection, bounds: Rect) { handles[section] = bounds }
	fun removeHandle(section: HomeSection) { handles.remove(section) }
	fun handleAt(point: Offset): HomeSection? = handles.entries.firstOrNull { it.value.contains(point) }?.key

	fun updateTarget() {
		val y = pointerY - listBounds.top
		target = list.layoutInfo.visibleItemsInfo.mapNotNull { item ->
			val section = HomeSection.entries.firstOrNull { it.name == item.key } ?: return@mapNotNull null
			val distance = when {
				y < item.offset -> item.offset - y
				y >= item.offset + item.size -> y - (item.offset + item.size)
				else -> 0f
			}
			section to distance
		}.minByOrNull { it.second }?.first ?: source
	}

	fun reset() { source = null; target = null; preview = null }
}

@Composable
internal fun rememberHomeDragState(list: LazyListState): HomeDragState {
	val state = remember(list) { HomeDragState(list) }
	val edge = with(LocalDensity.current) { 80.dp.toPx() }
	val speed = with(LocalDensity.current) { 520.dp.toPx() }
	LaunchedEffect(state.source) {
		if (state.source != null) {
			var previous = withFrameNanos { it }
			while (true) {
				val now = withFrameNanos { it }
				val elapsed = ((now - previous) / 1_000_000_000f).coerceAtMost(0.05f)
				previous = now
				val direction = when {
					state.pointerY < state.listBounds.top + edge -> -1f
					state.pointerY > state.listBounds.bottom - edge -> 1f
					else -> 0f
				}
				if (direction != 0f) {
					state.list.scrollBy(direction * speed * elapsed)
					state.updateTarget()
				}
			}
		}
	}
	return state
}

@Composable
internal fun Modifier.homeReorderInput(state: HomeDragState, onDrop: (HomeSection, HomeSection) -> Unit): Modifier {
	val drop by rememberUpdatedState(onDrop)
	return onGloballyPositioned { state.listBounds = it.boundsInWindow() }.pointerInput(state) {
		awaitEachGesture {
			val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
			val section = state.handleAt(state.listBounds.topLeft + down.position) ?: return@awaitEachGesture
			var dragging = false
			try {
				while (true) {
					val event = awaitPointerEvent(PointerEventPass.Initial)
					val change = event.changes.firstOrNull { it.id == down.id } ?: break
					if (!change.pressed) {
						val target = state.target
						if (dragging && target != null) drop(section, target)
						break
					}
					if (!dragging && kotlin.math.abs(change.position.y - down.position.y) > viewConfiguration.touchSlop) {
						dragging = true
						state.begin(section, state.listBounds.top + down.position.y)
					}
					if (dragging) {
						state.pointerY = state.listBounds.top + change.position.y
						state.updateTarget()
						change.consume()
					}
				}
			} finally {
				state.reset()
			}
		}
	}
}

@Composable
internal fun homeHandleModifier(state: HomeDragState, section: HomeSection): Modifier {
	DisposableEffect(state, section) { onDispose { state.removeHandle(section) } }
	return Modifier.onGloballyPositioned { state.handle(section, it.boundsInWindow()) }
}

@Composable
internal fun homeRowModifier(state: HomeDragState, section: HomeSection): Modifier {
	DisposableEffect(state, section) { onDispose { state.removeRow(section) } }
	return Modifier.onGloballyPositioned { state.row(section, it.boundsInWindow()) }
}
