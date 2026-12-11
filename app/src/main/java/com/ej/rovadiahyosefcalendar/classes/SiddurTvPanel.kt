package com.ej.rovadiahyosefcalendar.classes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.ej.rovadiahyosefcalendar.R as AppR

/** What the Siddur's TV panel shows: nothing, its settings (with the focus on the first, or on "sections" coming back), or the sections. */
internal enum class TvPanelPage { CLOSED, MAIN, MAIN_FROM_SECTIONS, SECTIONS }

/**
 * The Siddur's settings on a TV, in one panel at the side (the text stays in sight beside it): man / woman, with a minyan or alone,
 * the text size (left and right change it) and a jump to a section. The D-pad's focus stays inside it until Back or the menu key
 * closes it.
 */
@Composable
internal fun TvPanel(
	page: TvPanelPage,
	isWoman: Boolean,
	withMinyan: Boolean,
	textSize: Float,
	sections: List<String>,
	currentSection: Int,
	onToggleWoman: () -> Unit,
	onToggleMinyan: () -> Unit,
	onTextSize: (bigger: Boolean) -> Unit,
	onOpenSections: () -> Unit,
	onSection: (Int) -> Unit,
	modifier: Modifier = Modifier,
) {
	val first = remember { FocusRequester() }
	val sectionsRow = remember { FocusRequester() }
	val sectionFocus = remember(sections) { List(sections.size) { FocusRequester() } }
	LaunchedEffect(page) {
		runCatching {
			when (page) {
				TvPanelPage.MAIN_FROM_SECTIONS -> sectionsRow.requestFocus()
				TvPanelPage.SECTIONS -> sectionFocus.getOrNull(currentSection)?.requestFocus() ?: first.requestFocus()
				else -> first.requestFocus()
			}
		}
	}
	Surface(
		modifier = modifier
			.widthIn(min = 300.dp)
			.fillMaxWidth(0.36f)
			.fillMaxHeight()
			// the focus can't leave the panel while it is open
			.focusProperties { onExit = { cancelFocusChange() } }
			.focusGroup(),
		color = MaterialTheme.colorScheme.surfaceContainer,
		shadowElevation = 8.dp,
	) {
		Column(
			Modifier
				.verticalScroll(rememberScrollState())
				.padding(12.dp),
			verticalArrangement = Arrangement.spacedBy(4.dp)
		) {
			if (page == TvPanelPage.SECTIONS) {
				sections.forEachIndexed { index, name ->
					PanelRow(name, Modifier.focusRequester(sectionFocus[index]), selected = index == currentSection) { onSection(index) }
				}
				return@Column
			}
			Text(
				stringResource(AppR.string.settings),
				style = MaterialTheme.typography.titleMedium,
				modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
			)
			PanelRow(
				stringResource(if (isWoman) AppR.string.siddur_for_woman else AppR.string.siddur_for_man),
				Modifier.focusRequester(first),
				icon = if (isWoman) AppR.drawable.baseline_woman_24 else AppR.drawable.baseline_man_24,
				onClick = onToggleWoman
			)
			PanelRow(
				stringResource(if (withMinyan) AppR.string.siddur_with_minyan else AppR.string.siddur_alone),
				icon = if (withMinyan) AppR.drawable.baseline_groups_24 else AppR.drawable.baseline_person_24,
				onClick = onToggleMinyan
			)
			TextSizeRow(textSize, onTextSize)
			if (sections.isNotEmpty()) {
				PanelRow(
					stringResource(AppR.string.siddur_go_to_section),
					Modifier.focusRequester(sectionsRow),
					icon = AppR.drawable.baseline_menu_book_24,
					trailing = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "‹" else "›",
					onClick = onOpenSections
				)
			}
		}
	}
}

/** A row of the panel: it lights up while it has the focus, and OK (or a tap) does [onClick]. */
@Composable
private fun PanelRow(
	text: String,
	modifier: Modifier = Modifier,
	icon: Int? = null,
	selected: Boolean = false,
	trailing: String? = null,
	onClick: () -> Unit,
) {
	var focused by remember { mutableStateOf(false) }
	val colors = MaterialTheme.colorScheme
	Row(
		modifier
			.fillMaxWidth()
			.dpadFocusRing(cornerRadius = 12.dp) { focused = it }
			.clip(RoundedCornerShape(12.dp))
			.background(if (focused) colors.secondaryContainer else Color.Transparent)
			.clickable(onClick = onClick)
			.padding(horizontal = 12.dp, vertical = 10.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(12.dp)
	) {
		val color = if (focused) colors.onSecondaryContainer else colors.onSurface
		if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = color)
		Text(
			text, color = color, modifier = Modifier.weight(1f),
			style = if (selected) MaterialTheme.typography.bodyLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
			else MaterialTheme.typography.bodyLarge
		)
		if (trailing != null) Text(trailing, color = color, style = MaterialTheme.typography.titleLarge)
	}
}

/** The text size, as "−  28  +": left and right change it (the way the + and − point, in either direction of the language). */
@Composable
private fun TextSizeRow(textSize: Float, onTextSize: (bigger: Boolean) -> Unit) {
	var focused by remember { mutableStateOf(false) }
	val colors = MaterialTheme.colorScheme
	val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
	Row(
		Modifier
			.fillMaxWidth()
			.dpadFocusRing(cornerRadius = 12.dp) { focused = it }
			.clip(RoundedCornerShape(12.dp))
			.background(if (focused) colors.secondaryContainer else Color.Transparent)
			.onKeyEvent { event ->
				if (event.key != Key.DirectionLeft && event.key != Key.DirectionRight) return@onKeyEvent false
				if (event.type == KeyEventType.KeyDown) onTextSize((event.key == Key.DirectionRight) != rtl)
				true
			}
			.focusable()
			.padding(horizontal = 12.dp, vertical = 10.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(12.dp)
	) {
		val color = if (focused) colors.onSecondaryContainer else colors.onSurface
		Icon(painterResource(AppR.drawable.baseline_format_size_24), contentDescription = null, tint = color)
		Text(stringResource(AppR.string.siddur_text_size), color = color, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
		val step = Modifier.focusProperties { canFocus = false }.clip(RoundedCornerShape(50)).padding(horizontal = 4.dp)
		Text("−", color = color, style = MaterialTheme.typography.titleLarge, modifier = step.clickable { onTextSize(false) })
		Text(
			textSize.roundToInt().toString(), color = color, style = MaterialTheme.typography.titleMedium,
			modifier = Modifier.widthIn(min = 32.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center
		)
		Text("+", color = color, style = MaterialTheme.typography.titleLarge, modifier = step.clickable { onTextSize(true) })
	}
}
