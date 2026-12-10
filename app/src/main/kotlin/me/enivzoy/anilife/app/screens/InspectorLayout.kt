package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.enivzoy.anilife.app.ui.AniLifeColors
import me.enivzoy.anilife.app.ui.UiText
import me.enivzoy.anilife.app.ui.uiText

@Composable
internal fun InspectorDrawer(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
	Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
		val closeLabel = uiText(UiText.INSPECTOR_CLOSE)
		Box(Modifier.fillMaxSize()) {
			Box(Modifier.fillMaxSize().background(AniLifeColors.Scrim).clickable(onClickLabel = closeLabel, onClick = onClose))
			Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().widthIn(max = 400.dp).fillMaxWidth(0.9f)
				.background(AniLifeColors.Card).padding(horizontal = 16.dp)) {
				Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
					Text(title, color = AniLifeColors.Foreground, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
					SettingsButton(uiText(UiText.CLOSE), onClick = onClose)
				}
				Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
				Text(uiText(UiText.INSPECTOR_CLOSE_HINT), color = AniLifeColors.MutedForeground, fontSize = 11.sp, modifier = Modifier.padding(vertical = 12.dp))
			}
		}
	}
}

@Composable
internal fun InspectorSectionTitle(title: String) {
	Text(title.uppercase(), color = AniLifeColors.MutedForeground, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun InspectorCard(content: @Composable ColumnScope.() -> Unit) {
	Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AniLifeColors.SettingsControl)
		.border(1.dp, AniLifeColors.SettingsControlBorder, RoundedCornerShape(10.dp)).padding(12.dp),
		verticalArrangement = Arrangement.spacedBy(7.dp), content = content)
}

@Composable
internal fun InspectorDetail(label: String, value: String) {
	Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
		Text(label, color = AniLifeColors.MutedForeground, fontSize = 12.sp, modifier = Modifier.weight(1f))
		Text(value, color = AniLifeColors.Foreground, fontSize = 12.sp, modifier = Modifier.weight(1f))
	}
}
