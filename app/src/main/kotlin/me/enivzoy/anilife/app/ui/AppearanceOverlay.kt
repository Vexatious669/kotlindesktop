package me.enivzoy.anilife.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.AppearanceEffect

internal fun effectiveAppearanceEffect(settings: AppSettings, playing: Boolean): AppearanceEffect {
	if (!visualEffectsActive(settings, playing)) return AppearanceEffect.NONE
	return when (settings.appearanceEffect) {
		AppearanceEffect.AUTO -> if (ThemeCss.hasSnowfall(settings.themeCss)) AppearanceEffect.SNOW else AppearanceEffect.NONE
		else -> settings.appearanceEffect
	}
}

@Composable
internal fun Modifier.appearanceOverlay(effect: AppearanceEffect): Modifier {
	if (effect == AppearanceEffect.SNOW) return snowfall(true)
	if (effect == AppearanceEffect.NONE || effect == AppearanceEffect.AUTO) return this
	val transition = rememberInfiniteTransition(label = "appearanceEffect")
	val phase = transition.animateFloat(
		initialValue = 0f,
		targetValue = 1f,
		animationSpec = infiniteRepeatable(tween(24_000, easing = LinearEasing)),
		label = "appearanceEffectPhase",
	)
	val foreground = AniLifeColors.Foreground
	val primary = AniLifeColors.Primary
	val muted = AniLifeColors.MutedForeground
	val red = AniLifeColors.Destructive
	return drawWithContent {
		drawContent()
		val count = when (effect) {
			AppearanceEffect.RAIN -> 48
			AppearanceEffect.CLOUDS -> 6
			AppearanceEffect.LANTERNS -> 9
			AppearanceEffect.BIRDS -> 9
			AppearanceEffect.INSECTS -> 12
			AppearanceEffect.LEAVES, AppearanceEffect.PETALS -> 20
			AppearanceEffect.STARS, AppearanceEffect.BUBBLES, AppearanceEffect.FIREFLIES -> 24
			else -> 0
		}
		repeat(count) { index ->
			val p = snowPosition(index, phase.value)
			val horizontal = effect == AppearanceEffect.CLOUDS || effect == AppearanceEffect.BIRDS || effect == AppearanceEffect.INSECTS
			val rising = effect == AppearanceEffect.LANTERNS || effect == AppearanceEffect.BUBBLES || effect == AppearanceEffect.FIREFLIES
			val x = if (horizontal) p.y * size.width else p.x * size.width
			val y = (if (horizontal) p.x else if (rising) 1f - p.y else p.y) * size.height
			val d = density
			val center = Offset(x, y)
			when (effect) {
				AppearanceEffect.RAIN -> drawLine(foreground.copy(alpha = 0.28f), Offset(x + 2 * d, y - 10 * d), center, 1 * d, StrokeCap.Round)
				AppearanceEffect.CLOUDS -> {
					val color = muted.copy(alpha = 0.17f)
					drawOval(color, Offset(x - 24 * d, y), Size(48 * d, 12 * d))
					drawCircle(color, 10 * d, Offset(x - 9 * d, y))
					drawCircle(color, 13 * d, Offset(x + 7 * d, y - 3 * d))
				}
				AppearanceEffect.LANTERNS -> {
					drawOval(red.copy(alpha = 0.5f), Offset(x - 6 * d, y - 8 * d), Size(12 * d, 16 * d))
					drawLine(primary.copy(alpha = 0.7f), Offset(x - 4 * d, y - 7 * d), Offset(x + 4 * d, y - 7 * d), 1.5f * d)
					drawLine(primary.copy(alpha = 0.7f), Offset(x, y + 8 * d), Offset(x, y + 12 * d), 1 * d)
				}
				AppearanceEffect.BIRDS -> {
					val color = foreground.copy(alpha = 0.4f)
					drawLine(color, Offset(x - 7 * d, y - 3 * d), center, 1.5f * d, StrokeCap.Round)
					drawLine(color, center, Offset(x + 7 * d, y - 3 * d), 1.5f * d, StrokeCap.Round)
				}
				AppearanceEffect.INSECTS -> {
					val color = foreground.copy(alpha = 0.38f)
					drawOval(color, Offset(x - 5 * d, y - 3 * d), Size(4 * d, 5 * d))
					drawOval(color, Offset(x + 1 * d, y - 3 * d), Size(4 * d, 5 * d))
					drawCircle(primary.copy(alpha = 0.55f), 1.5f * d, center)
				}
				AppearanceEffect.LEAVES -> drawOval(primary.copy(alpha = 0.4f), Offset(x - 5 * d, y - 2 * d), Size(10 * d, 4 * d))
				AppearanceEffect.PETALS -> drawOval(foreground.copy(alpha = 0.45f), Offset(x - 3 * d, y - 2 * d), Size(6 * d, 4 * d))
				AppearanceEffect.STARS -> {
					val color = primary.copy(alpha = 0.45f)
					drawLine(color, Offset(x - 4 * d, y), Offset(x + 4 * d, y), d, StrokeCap.Round)
					drawLine(color, Offset(x, y - 4 * d), Offset(x, y + 4 * d), d, StrokeCap.Round)
				}
				AppearanceEffect.BUBBLES -> drawCircle(foreground.copy(alpha = 0.3f), (3 + index % 4) * d, center, style = Stroke(width = d))
				AppearanceEffect.FIREFLIES -> {
					drawCircle(primary.copy(alpha = 0.1f), 6 * d, center)
					drawCircle(primary.copy(alpha = 0.6f), 2 * d, center)
				}
				else -> Unit
			}
		}
	}
}
