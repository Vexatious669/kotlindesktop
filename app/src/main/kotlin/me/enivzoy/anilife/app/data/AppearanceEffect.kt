package me.enivzoy.anilife.app.data

enum class AppearanceEffect(val label: String) {
	AUTO("Follow preset"),
	NONE("None"),
	SNOW("Snow"),
	RAIN("Rain"),
	CLOUDS("Clouds"),
	LANTERNS("Lanterns"),
	BIRDS("Birds"),
	INSECTS("Insects"),
	LEAVES("Leaves"),
	PETALS("Petals"),
	STARS("Stars"),
	BUBBLES("Bubbles"),
	FIREFLIES("Fireflies");

	companion object {
		fun parse(value: String?): AppearanceEffect = entries.firstOrNull { it.name == value } ?: AUTO
	}
}
