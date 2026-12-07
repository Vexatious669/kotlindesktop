package me.enivzoy.anilife.app.screens

internal suspend fun <T> searchServerBatches(
	automatic: Boolean,
	lookup: suspend () -> Pair<T, Int>,
	apply: (T, Int) -> Boolean,
): Pair<Int, Boolean> {
	var previousRemaining: Int? = null
	while (true) {
		val (sources, remaining) = lookup()
		val switched = apply(sources, remaining)
		if (switched || automatic || remaining <= 0) return remaining to switched
		check(previousRemaining == null || remaining < previousRemaining) {
			"Server search could not make progress. Try again."
		}
		previousRemaining = remaining
	}
}
