package me.enivzoy.anilife.app.screens

import me.enivzoy.anilife.app.data.HomeSection

internal fun moveHomeSection(order: List<HomeSection>, from: HomeSection, to: HomeSection): List<HomeSection> {
	val source = order.indexOf(from)
	val target = order.indexOf(to)
	if (source < 0 || target < 0 || source == target) return order
	return order.toMutableList().apply { add(target, removeAt(source)) }
}

internal fun homeInsertionOffset(sourceIndex: Int, targetIndex: Int, targetOffset: Int, targetSize: Int): Float =
	if (sourceIndex > targetIndex) targetOffset.toFloat() else (targetOffset + targetSize).toFloat()
