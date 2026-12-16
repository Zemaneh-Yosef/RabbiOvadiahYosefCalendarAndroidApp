package com.ej.rovadiahyosefcalendar.classes

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.text.SpannableString
import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.delay
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.preference.PreferenceManager
import com.aghajari.compose.text.asAnnotatedString
import com.ej.rovadiahyosefcalendar.activities.SiddurViewActivity
import kotlinx.coroutines.launch
import java.util.LinkedList
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import com.ej.rovadiahyosefcalendar.R as AppR

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.Dp
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.platform.LocalConfiguration

// 1. Define a type for our scroll event lambda
typealias ScrollToPosition = (Int) -> Unit

@Composable
fun SiddurScreenEntry(
	siddurContent: List<HighlightString>,
	reloadContent: () -> List<HighlightString>,
	jewishDateInfo: JewishDateInfo,
	siddurTitle: String,
	onNavigateBack: () -> Unit,
	onScrollRequested: (ScrollToPosition) -> Unit,
) {
	SiddurScreen(
		siddurContent = siddurContent,
		reloadContent = reloadContent,
		jewishDateInfo = jewishDateInfo,
		siddurTitle = siddurTitle,
		onNavigateBack = onNavigateBack,
		onScrollRequested = onScrollRequested,
	)
}

/**
 * The Material 3 focus ring that the rest of the app gets from DpadSupport (which can't see inside Compose): a 3dp ring in colorSecondary
 * with a thin colorSurface ring inside it. It shows when this element or something inside it has the focus, and only while the user is
 * using a D-pad or a keyboard (on TV), never on touch.
 *
 * @param cornerRadius the ring's corners, or null for a round ring (icon buttons)
 */
@Composable
internal fun Modifier.dpadFocusRing(cornerRadius: Dp? = 12.dp, onFocusChange: (Boolean) -> Unit = {}): Modifier {
	val inputModeManager = LocalInputModeManager.current
	var hasFocus by remember { mutableStateOf(false) }
	val ringColor = MaterialTheme.colorScheme.secondary
	val innerColor = MaterialTheme.colorScheme.surface
	return this
		.onFocusChanged {
			if (hasFocus != it.hasFocus) {
				hasFocus = it.hasFocus
				onFocusChange(it.hasFocus)
			}
		}
		.drawWithContent {
			drawContent()
			if (hasFocus && inputModeManager.inputMode == InputMode.Keyboard) {
				val outer = 3.dp.toPx()
				val inner = 1.5.dp.toPx()
				val radius = cornerRadius?.toPx() ?: (size.minDimension / 2)
				for ((inset, width, color) in listOf(Triple(outer / 2, outer, ringColor), Triple(outer + inner / 2, inner, innerColor))) {
					drawRoundRect(
						color = color,
						topLeft = Offset(inset, inset),
						size = Size(size.width - 2 * inset, size.height - 2 * inset),
						cornerRadius = CornerRadius((radius - inset).coerceAtLeast(0f)),
						style = Stroke(width)
					)
				}
			}
		}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SiddurScreen(
	siddurContent: List<HighlightString>,
	reloadContent: () -> List<HighlightString>,
	jewishDateInfo: JewishDateInfo,
	siddurTitle: String,
	onNavigateBack: () -> Unit,
	onScrollRequested: (ScrollToPosition) -> Unit,
) {
	val context = LocalContext.current
	val sharedPreferences = remember { PreferenceManager.getDefaultSharedPreferences(context) }

	var textSize by remember { mutableFloatStateOf(getMigratedTextSize(sharedPreferences).coerceIn(TEXT_SIZES)) }
	val fontPreference = remember { sharedPreferences.getString("font", "Guttman Keren") ?: "Guttman Keren" }

	// The prayer, built again when the man / woman or the minyan switch changes; the section menu follows it.
	var content by remember { mutableStateOf(siddurContent) }
	var isWoman by remember { mutableStateOf(sharedPreferences.getBoolean(SiddurMaker.PREF_IS_WOMAN, false)) }
	var withMinyan by remember { mutableStateOf(sharedPreferences.getBoolean(SiddurMaker.PREF_WITH_MINYAN, true)) }
	val categories = remember(content) {
		content.withIndex().filter { it.value.type == HighlightString.StringType.CATEGORY }.map { it.value.toString() to it.index }
	}
	val categoryNames = categories.map { it.first }
	val categoryPositions = categories.map { it.second }

	val listState = rememberLazyListState()
	val coroutineScope = rememberCoroutineScope()
	val snackbarHostState = remember { SnackbarHostState() }
	// tells which way the siddur's man / woman or minyan switch now is (a new one replaces the last)
	fun showSwitchSnackbar(message: Int) {
		snackbarHostState.currentSnackbarData?.dismiss()
		coroutineScope.launch { snackbarHostState.showSnackbar(context.getString(message)) }
	}

	val scrollToPosition: ScrollToPosition = { position ->
		coroutineScope.launch {
			listState.animateScrollToItem(position)
		}
	}

	LaunchedEffect(scrollToPosition) {
		onScrollRequested(scrollToPosition)
	}

	// Changing the text size keeps the text at focalY (pixels from the top of the list) where it is: the row there stays at the same
	// point under it, as a fraction of the row, while the text reflows around it.
	var zoomAnchor by remember { mutableStateOf<ZoomAnchor?>(null) }
	fun resize(newSize: Float, focalY: Float) {
		val size = newSize.coerceIn(TEXT_SIZES)
		if (size == textSize) return
		val info = listState.layoutInfo
		val row = info.visibleItemsInfo.firstOrNull { focalY < it.offset + it.size } ?: info.visibleItemsInfo.lastOrNull()
		if (row != null && row.size > 0) {
			val fraction = ((focalY - row.offset) / row.size).coerceIn(0f, 1f)
			zoomAnchor = ZoomAnchor(row.index, fraction, focalY, info)
			// Placed in the same frame as if the row grew with the square of the text size (lines as many and as tall), and exactly once
			// it is measured, below
			val ratio = size / textSize
			listState.requestScrollToItem(row.index, (fraction * row.size * ratio * ratio - focalY).roundToInt())
		}
		textSize = size
	}
	LaunchedEffect(listState) {
		snapshotFlow { listState.layoutInfo }.collect { info ->
			val anchor = zoomAnchor ?: return@collect
			if (info === anchor.before) return@collect
			zoomAnchor = null
			val row = info.visibleItemsInfo.firstOrNull { it.index == anchor.index } ?: return@collect
			val drift = row.offset + anchor.fraction * row.size - anchor.focalY
			if (abs(drift) >= 1f) listState.dispatchRawDelta(drift)
		}
	}
	fun saveTextSize() = sharedPreferences.edit { putFloat("TextSize", textSize) }
	val currentResize by rememberUpdatedState(::resize)
	val currentSave by rememberUpdatedState(::saveTextSize)

	// State for the category dropdown menu
	var showCategoryMenu by remember { mutableStateOf(false) }

	fun toggleWoman() {
		isWoman = !isWoman
		sharedPreferences.edit { putBoolean(SiddurMaker.PREF_IS_WOMAN, isWoman) }
		content = reloadContent()
		showSwitchSnackbar(if (isWoman) AppR.string.siddur_for_woman else AppR.string.siddur_for_man)
	}
	fun toggleMinyan() {
		withMinyan = !withMinyan
		sharedPreferences.edit { putBoolean(SiddurMaker.PREF_WITH_MINYAN, withMinyan) }
		content = reloadContent()
		showSwitchSnackbar(if (withMinyan) AppR.string.siddur_with_minyan else AppR.string.siddur_alone)
	}

	// The row with the D-pad's focus (-1: none), and a way to give the focus back to a row
	var focusedRow by remember { mutableIntStateOf(-1) }
	val rowFocus = remember { mutableMapOf<Int, FocusRequester>() }

	// A step of the text size from the keys (the TV panel, Ctrl + and -): the text at the top of the reading row, or at the top of the
	// screen, stays where it is
	fun stepTextSize(newSize: Float, readingRow: Int) {
		val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == readingRow }
		resize(newSize, row?.offset?.coerceAtLeast(0)?.toFloat() ?: 0f)
		saveTextSize()
	}

	// TV: the man / woman and minyan switches, the text size and the sections are in one panel, opened from the top bar or the
	// remote's menu key
	val isTv = LocalConfiguration.current.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION
	// The first time the siddur opens (not on TV, which has no touch): show that pinching changes the text size
	var showPinchHint by remember { mutableStateOf(!isTv && !sharedPreferences.getBoolean(PINCH_HINT_SHOWN, false)) }
	LaunchedEffect(Unit) {
		if (!showPinchHint) return@LaunchedEffect
		sharedPreferences.edit { putBoolean(PINCH_HINT_SHOWN, true) }
		delay(5000)
		showPinchHint = false
	}
	var panel by remember { mutableStateOf(TvPanelPage.CLOSED) }
	var readingRow by remember { mutableIntStateOf(-1) }// the row that had the focus when the panel opened
	var focusBack by remember { mutableStateOf<(() -> Unit)?>(null) }
	val panelButtonFocus = remember { FocusRequester() }
	fun openPanel() {
		readingRow = focusedRow
		panel = TvPanelPage.MAIN
	}
	// Gives the focus back to the reading place without scrolling: to the reading row if it is all on screen (or fills it), else
	// to the first row that is
	fun focusReadingPlace() {
		val info = listState.layoutInfo
		val viewport = info.viewportEndOffset
		fun fits(it: LazyListItemInfo) = (it.offset >= 0 && it.offset + it.size <= viewport) || (it.offset <= 0 && it.offset + it.size >= viewport)
		val target = info.visibleItemsInfo.firstOrNull { it.index == readingRow && fits(it) }
			?: info.visibleItemsInfo.firstOrNull { fits(it) && rowFocus.containsKey(it.index) }
		if (target == null || runCatching { rowFocus[target.index]?.requestFocus() }.getOrNull() == null) {
			runCatching { panelButtonFocus.requestFocus() }
		}
	}
	fun closePanel() {
		panel = TvPanelPage.CLOSED
		focusBack = if (readingRow >= 0) ::focusReadingPlace else ({ runCatching { panelButtonFocus.requestFocus() } })
	}
	fun jumpTo(position: Int) {
		if (panel == TvPanelPage.CLOSED) {
			coroutineScope.launch { listState.animateScrollToItem(position) }
			return
		}
		panel = TvPanelPage.CLOSED
		coroutineScope.launch {
			listState.scrollToItem(position)
			withFrameNanos { }
			readingRow = position
			focusReadingPlace()
		}
	}
	LaunchedEffect(panel, focusBack) {
		val back = focusBack ?: return@LaunchedEffect
		if (panel == TvPanelPage.CLOSED) {
			withFrameNanos { }
			focusBack = null
			back()
		}
	}
	BackHandler(enabled = panel != TvPanelPage.CLOSED) {
		if (panel == TvPanelPage.SECTIONS) panel = TvPanelPage.MAIN_FROM_SECTIONS else closePanel()
	}

	Scaffold(
		modifier = Modifier.onPreviewKeyEvent { event ->
			when {
				isTv && event.key == Key.Menu -> {
					if (event.type == KeyEventType.KeyUp) {
						if (panel == TvPanelPage.CLOSED) openPanel() else closePanel()
					}
					true
				}
				// Ctrl + / Ctrl - / Ctrl 0 change the text size, as zooming does elsewhere
				event.isCtrlPressed && event.type == KeyEventType.KeyDown -> when (event.key) {
					Key.Equals, Key.Plus, Key.NumPadAdd -> { stepTextSize(textSize * TEXT_STEP, focusedRow); true }
					Key.Minus, Key.NumPadSubtract -> { stepTextSize(textSize / TEXT_STEP, focusedRow); true }
					Key.Zero, Key.NumPad0 -> { stepTextSize(DEFAULT_TEXT_SIZE, focusedRow); true }
					else -> false
				}
				else -> false
			}
		},
		snackbarHost = { SnackbarHost(snackbarHostState) },
		topBar = {
			CenterAlignedTopAppBar(
				title = {
					Column(horizontalAlignment = Alignment.CenterHorizontally) {
						Text(siddurTitle)
						Text(
							text = stringResource(AppR.string.short_app_name),
							style = MaterialTheme.typography.bodySmall
						)
					}
				},
				navigationIcon = {
					IconButton(onClick = onNavigateBack, modifier = Modifier.dpadFocusRing(cornerRadius = null)) {
						Icon(
							painter = painterResource(id = AppR.drawable.baseline_arrow_back_24),
							contentDescription = null
						)
					}
				},
				actions = {
					if (isTv) {
						IconButton(
							onClick = ::openPanel,
							modifier = Modifier.focusRequester(panelButtonFocus).dpadFocusRing(cornerRadius = null)
						) {
							Icon(painter = painterResource(id = AppR.drawable.baseline_menu_24), contentDescription = stringResource(AppR.string.settings))
						}
						return@CenterAlignedTopAppBar
					}
					// man / woman: the woman's forms, and no tallit, tefillin or blessings women don't say
					IconButton(onClick = ::toggleWoman, modifier = Modifier.dpadFocusRing(cornerRadius = null)) {
						Icon(
							painter = painterResource(id = if (isWoman) AppR.drawable.baseline_woman_24 else AppR.drawable.baseline_man_24),
							contentDescription = stringResource(if (isWoman) AppR.string.siddur_for_woman else AppR.string.siddur_for_man)
						)
					}
					// with a minyan (10+) or alone: alone hides the parts said only with a minyan
					IconButton(onClick = ::toggleMinyan, modifier = Modifier.dpadFocusRing(cornerRadius = null)) {
						Icon(
							painter = painterResource(id = if (withMinyan) AppR.drawable.baseline_groups_24 else AppR.drawable.baseline_person_24),
							contentDescription = stringResource(if (withMinyan) AppR.string.siddur_with_minyan else AppR.string.siddur_alone)
						)
					}
					if (categoryNames.isNotEmpty()) {
						IconButton(onClick = { showCategoryMenu = true }, modifier = Modifier.dpadFocusRing(cornerRadius = null)) {
							Icon(
								painter = painterResource(id = AppR.drawable.baseline_menu_24),
								contentDescription = null
							)
						}
						DropdownMenu(
							expanded = showCategoryMenu,
							onDismissRequest = { showCategoryMenu = false },
						) {
							categoryNames.forEachIndexed { index, name ->
								DropdownMenuItem(
									text = { Text(name) },
									onClick = {
										showCategoryMenu = false
										if (index in categoryPositions.indices) jumpTo(categoryPositions[index])
									}
								)
							}
						}
					}
				},
			)
		},
	) { innerPadding ->
		// Padding, not contentPadding: a list that reaches up behind the top bar isn't "below" its buttons, so the D-pad's down
		// key would skip the whole prayer. The bar is opaque, so it looks the same.
		Box(Modifier.fillMaxSize().padding(innerPadding)) {
		LazyColumn(
			modifier = Modifier
				.fillMaxSize()
				// Pinch to change the text size, around the point between the fingers; one finger still scrolls
				.pointerInput(Unit) {
					awaitEachGesture {
						awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
						var pinched = false
						do {
							val event = awaitPointerEvent(PointerEventPass.Initial)
							if (event.changes.count { it.pressed } >= 2) {
								val zoom = event.calculateZoom()
								if (zoom != 1f) currentResize(textSize * zoom, event.calculateCentroid().y)
								event.changes.forEach { it.consume() }
								pinched = true
								showPinchHint = false
							}
						} while (event.changes.any { it.pressed })
						if (pinched) currentSave()
					}
				}
				// D-pad: a row can be taller than the screen (a long paragraph). Up/down first scroll through the rest of the focused
				// row, half a screen at a time, and only then move the focus to the next row, so no text is skipped.
				.onPreviewKeyEvent { event ->
					val down = event.key == Key.DirectionDown
					if (event.type != KeyEventType.KeyDown || (!down && event.key != Key.DirectionUp)) {
						return@onPreviewKeyEvent false
					}
					val info = listState.layoutInfo
					val row = info.visibleItemsInfo.firstOrNull { it.index == focusedRow } ?: return@onPreviewKeyEvent false
					val visibleEnd = info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding// below the top bar, above the bottom bar
					val step = visibleEnd * 0.5f
					val hidden = if (down) row.offset + row.size - visibleEnd else -row.offset
					if (hidden <= 0) {
						return@onPreviewKeyEvent false// the whole row is on screen, let the focus move on
					}
					coroutineScope.launch {
						listState.animateScrollBy(if (down) minOf(step, hidden.toFloat()) else -minOf(step, hidden.toFloat()))
					}
					true
				}
				.verticalScrollbar(state = listState),
			state = listState
		) {
			itemsIndexed(content) { index, currentText ->
				val focusRequester = remember { FocusRequester() }
				DisposableEffect(index, focusRequester) {
					rowFocus[index] = focusRequester
					onDispose { if (rowFocus[index] === focusRequester) rowFocus.remove(index) }
				}
				SiddurRow(
					focusRequester = focusRequester,
					onFocusChange = { focused ->
						if (focused) {
							focusedRow = index
						} else if (focusedRow == index) {
							focusedRow = -1
						}
					},
					currentText = currentText,
					textSize = textSize,
					fontPreference = fontPreference,
					jewishDateInfo = jewishDateInfo,
					context = context
				)
			}
		}
		AnimatedVisibility(showPinchHint, Modifier.align(Alignment.Center), enter = fadeIn(), exit = fadeOut()) {
			PinchHint(onDismiss = { showPinchHint = false })
		}
		if (panel != TvPanelPage.CLOSED) {
			val firstVisible = listState.firstVisibleItemIndex
			TvPanel(
				page = panel,
				isWoman = isWoman,
				withMinyan = withMinyan,
				textSize = textSize,
				sections = categoryNames,
				currentSection = categoryPositions.indexOfLast { it <= firstVisible }.coerceAtLeast(0),
				onToggleWoman = ::toggleWoman,
				onToggleMinyan = ::toggleMinyan,
				onTextSize = { bigger -> stepTextSize(if (bigger) textSize * TEXT_STEP else textSize / TEXT_STEP, readingRow) },
				onOpenSections = { panel = TvPanelPage.SECTIONS },
				onSection = { index -> if (index in categoryPositions.indices) jumpTo(categoryPositions[index]) },
				// on the left, where the prayer's (Hebrew) lines end, whatever the app's language
				modifier = Modifier.align(AbsoluteAlignment.TopLeft),
			)
		}
		}
	}
}

fun getMigratedTextSize(sharedPreferences: SharedPreferences): Float {
    return try {// Try reading it as a Float first (for new or already migrated users)
        sharedPreferences.getFloat("TextSize", 24.0f)
    } catch (e: ClassCastException) {// The old value is still an Int, which caused the crash. Read it as an Int.
        val oldIntValue = sharedPreferences.getInt("TextSize", 24)
        val floatValue = oldIntValue.toFloat()
        // Migrate the value to a Float so we don't hit this catch block again
        sharedPreferences.edit { putFloat("TextSize", floatValue) }

        floatValue
    }
}

private const val PINCH_HINT_SHOWN = "siddurPinchHintShown"

/** Two fingertips spreading apart and coming back together, over a line saying what pinching does; a tap closes it. */
@Composable
private fun PinchHint(onDismiss: () -> Unit) {
	val spread by rememberInfiniteTransition(label = "pinch").animateFloat(
		initialValue = 0f, targetValue = 1f,
		animationSpec = infiniteRepeatable(tween(900, delayMillis = 150, easing = FastOutSlowInEasing), RepeatMode.Reverse),
		label = "spread",
	)
	val finger = MaterialTheme.colorScheme.primary
	Column(
		Modifier
			.padding(32.dp)
			.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(28.dp))
			.clickable(onClick = onDismiss)
			.padding(horizontal = 28.dp, vertical = 24.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Canvas(Modifier.size(140.dp)) {
			val along = Offset(0.7071f, -0.7071f)// the diagonal a thumb and finger pinch along
			val r = 13.dp.toPx()
			val near = 18.dp.toPx()
			val far = 52.dp.toPx()
			drawLine(finger.copy(alpha = 0.2f), center - along * far, center + along * far, strokeWidth = 3.dp.toPx())
			val d = near + (far - near) * spread
			for (side in listOf(1f, -1f)) {
				val p = center + along * (d * side)
				drawCircle(finger.copy(alpha = 0.25f), r * 1.7f, p)
				drawCircle(finger, r, p)
			}
		}
		Text(
			stringResource(AppR.string.siddur_pinch_hint),
			style = MaterialTheme.typography.bodyLarge,
			color = MaterialTheme.colorScheme.onSurface,
			textAlign = TextAlign.Center,
			modifier = Modifier.padding(top = 12.dp),
		)
	}
}

/** The text sizes pinching goes between. */
private val TEXT_SIZES = 18f..45f

/** A key's step of the text size (the TV panel, Ctrl + and -): 10 steps from the smallest to the largest. */
private const val TEXT_STEP = 1.1f

/** The text size Ctrl 0 goes back to (as a new install has). */
private const val DEFAULT_TEXT_SIZE = 24f

/** Where a change of text size keeps the text: [fraction] of the way down row [index] stays at [focalY] (measured on [before]). */
private class ZoomAnchor(val index: Int, val fraction: Float, val focalY: Float, val before: LazyListLayoutInfo)

@Composable
private fun Compass(instructionalText: String) {
	val context = LocalContext.current
	val sensorManager = remember {
		context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
	}
	val accelerometer = remember {
		sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
	}
	val magnetometer = remember {
		sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
	}

	// Unwrapped heading: may go below 0 / above 360 so the animation always
	// takes the shortest path across the 359° -> 0° boundary.
	var unwrappedDegree by remember { mutableFloatStateOf(0f) }

	DisposableEffect(Unit) {
		val accelerometerReading = FloatArray(3)
		val magnetometerReading = FloatArray(3)
		val rotationMatrix = FloatArray(9)
		val orientationAngles = FloatArray(3)
		val window = LinkedList<Double>()
		var lastFilteredDegree = Float.NaN // previous raw (0..360) heading

		fun filtrate(value: Double): Float {
			window.add(value)
			if (window.size > 50) {
				window.remove()
			}
			var sumx = 0.0
			var sumy = 0.0
			for (d in window) {
				sumx += cos(d / 360 * (2 * Math.PI))
				sumy += sin(d / 360 * (2 * Math.PI))
			}
			val avgx = sumx / window.size
			val avgy = sumy / window.size
			val temp = atan2(avgy, avgx) / (2 * Math.PI) * 360
			return if (temp < 0) (temp + 360).toFloat() % 360 else temp.toFloat()
		}

		val sensorListener = object : SensorEventListener {
			override fun onSensorChanged(event: SensorEvent?) {
				if (event == null) return

				if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
					System.arraycopy(event.values, 0, accelerometerReading, 0, accelerometerReading.size)
				} else if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
					System.arraycopy(event.values, 0, magnetometerReading, 0, magnetometerReading.size)
				}

				if (SensorManager.getRotationMatrix(rotationMatrix, null, accelerometerReading, magnetometerReading)) {
					SensorManager.getOrientation(rotationMatrix, orientationAngles)
					val azimuthDegrees = Math.toDegrees(orientationAngles[0].toDouble())
					val filtered = filtrate(azimuthDegrees)

					if (lastFilteredDegree.isNaN()) {
						unwrappedDegree = filtered
					} else {
						// Shortest signed difference between the two headings
						var delta = filtered - lastFilteredDegree
						if (delta > 180f) delta -= 360f
						if (delta < -180f) delta += 360f
						unwrappedDegree += delta
					}
					lastFilteredDegree = filtered
				}
			}

			override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
				when (accuracy) {
					SensorManager.SENSOR_STATUS_UNRELIABLE, SensorManager.SENSOR_STATUS_ACCURACY_LOW -> {
						Toast.makeText(context, AppR.string.sensor_accuracy_is_low, Toast.LENGTH_SHORT).show()
					}
					SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM, SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> {
						Toast.makeText(context, AppR.string.sensor_accuracy_is_okay, Toast.LENGTH_SHORT).show()
					}
					SensorManager.SENSOR_STATUS_NO_CONTACT -> {
						Toast.makeText(context, AppR.string.no_sensor_found, Toast.LENGTH_SHORT).show()
					}
				}
			}
		}

		sensorManager.registerListener(sensorListener, accelerometer, SensorManager.SENSOR_DELAY_UI)
		sensorManager.registerListener(sensorListener, magnetometer, SensorManager.SENSOR_DELAY_UI)

		onDispose {
			sensorManager.unregisterListener(sensorListener)
		}
	}

	val animatedDegree by animateFloatAsState(
		targetValue = -unwrappedDegree,
		animationSpec = spring(
			dampingRatio = Spring.DampingRatioMediumBouncy,
			stiffness = Spring.StiffnessLow
		),
		label = "CompassRotation"
	)

	if (accelerometer != null && magnetometer != null) {// need both
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.background(Color.Black)
				.padding(16.dp),
			horizontalAlignment = Alignment.CenterHorizontally
		) {
			Text(
				text = instructionalText,
				color = Color.Yellow,
				textAlign = TextAlign.Center
			)
			Image(
				painter = painterResource(id = AppR.drawable.compass),
				contentDescription = "Compass",
				modifier = Modifier
					.fillMaxWidth(0.8f)
					.aspectRatio(1f)
					.rotate(animatedDegree)
			)
		}
	}
}

@Composable
private fun SiddurRow(
	focusRequester: FocusRequester,
	onFocusChange: (Boolean) -> Unit,
	currentText: HighlightString,
	textSize: Float,
	fontPreference: String,
	jewishDateInfo: JewishDateInfo,
	context: Context
) {
	if (currentText.imageAttachment == HighlightString.ImageAttachment.COMPASS) {
		Compass(instructionalText = currentText.toString())
		return
	}

	val colors = MaterialTheme.colorScheme
	val currentTextType = currentText.type

	val text = remember(currentText.content, textSize) {
		SpannableString(currentText.content).asAnnotatedString().annotatedString
	}

	if (text.text == "[break here]") {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.padding(vertical = 8.dp)
				.height(1.dp)
				.background(colors.onBackground)
		)
		return
	}

	val rowBackgroundColor = when {
		(currentTextType == HighlightString.StringType.INFO || currentTextType == HighlightString.StringType.INVERSE_INFO) ->
			colors.surfaceContainerHighest
		currentText.isHighlighted -> colors.primaryContainer
		else -> Color.Transparent
	}

	val isInfo = currentTextType == HighlightString.StringType.INFO
	val isInverseInfo = currentTextType == HighlightString.StringType.INVERSE_INFO
	var isInfoExpanded by remember { mutableStateOf(false) }
	val onRowClick: () -> Unit = {
		if (isInfo || isInverseInfo) {
			isInfoExpanded = !isInfoExpanded
		} else if (text.text == "Open Sefaria Siddur" || text.text == "פתח את סידור ספריה") {
			val browserIntent = Intent(
				Intent.ACTION_VIEW,
				"https://www.sefaria.org/Siddur_Edot_HaMizrach?tab=contents".toUri()
			)
			Utils.startActivitySafely(context, browserIntent)
		} else if (text.text == "Mussaf is said here, press here to go to Mussaf" || text.text == "מוסף אומרים כאן, לחץ כאן כדי להמשיך למוסף") {
			val intent = Intent(context, SiddurViewActivity::class.java).apply {
				putExtra("prayer", "מוסף")
				putExtra("JewishDay", jewishDateInfo.jewishCalendar.jewishDayOfMonth)
				putExtra("JewishMonth", jewishDateInfo.jewishCalendar.jewishMonth)
				putExtra("JewishYear", jewishDateInfo.jewishCalendar.jewishYear)
			}
			context.startActivity(intent)
		}
	}

	Column(modifier = Modifier
		.background(rowBackgroundColor)
		.dpadFocusRing(cornerRadius = 0.dp, onFocusChange = onFocusChange)
		// D-pad (TV): every row takes the focus, so up/down read through the prayer row by row (the list scrolls along, see
		// SiddurScreen), and OK does what tapping the row does
		.onKeyEvent { event ->
			val isOk = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
			if (isOk && event.type == KeyEventType.KeyUp) {
				onRowClick()
				true
			} else {
				false
			}
		}
		.focusRequester(focusRequester)
		.focusable()
	) {
		val isParagraph = currentText.bigWordsStart > 0
		val isCategory = currentTextType == HighlightString.StringType.CATEGORY
		val isInstruction = currentTextType == HighlightString.StringType.INSTRUCTION

		val textColor = if (currentText.isHighlighted) colors.onPrimaryContainer else colors.onBackground

		val fontFamily = when {
			isCategory -> FontFamily(Font(AppR.font.mantb_2))
			isInstruction -> FontFamily(Font(AppR.font.spectral_bold, FontWeight.Bold))
			fontPreference == "Taamey Frank" -> FontFamily(Font(AppR.font.taamey_d))
			fontPreference == "Guttman Keren" -> FontFamily(Font(AppR.font.guttman_keren))
			else -> FontFamily.Default
		}

		val finalSize = when {
			isCategory -> textSize + 8
			isInstruction -> textSize - 6
			else -> textSize
		}

		val textDirection = remember(currentText.content) {
			var isRtl = false
			for (char in text.text) {
				when (Character.getDirectionality(char)) {
					Character.DIRECTIONALITY_RIGHT_TO_LEFT,
					Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> {
						isRtl = true
						break
					}
					Character.DIRECTIONALITY_LEFT_TO_RIGHT -> {
						isRtl = false
						break
					}
					else -> continue
				}
			}
			if (isRtl) {
				TextDirection.Rtl
			} else {
				TextDirection.Ltr
			}
		}

		val textAlign = when {
			isCategory || isInstruction -> TextAlign.Center
			else -> TextAlign.Justify
		}

		val textStyle = TextStyle(
			color = textColor,
			fontSize = finalSize.sp,
			fontFamily = fontFamily,
			textAlign = textAlign,
			lineHeight = (finalSize * 1.2).sp,
			// PerLine: the line with a paragraph's big first words grows to fit them, and no line is squeezed below the font's own height
			lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None, LineHeightStyle.Mode.PerLine),
			textDirection = textDirection
		)
		// The space above and below a row grows with the text: 16dp at the default size (24), like before. Sideways it stays 16dp, as
		// the width is better spent on the text when it is big.
		val verticalPadding = with(LocalDensity.current) { (textSize * 2f / 3f).sp.toDp() }

		val textToDisplay = when {
			isInfo -> if (isInfoExpanded) AnnotatedString("▼ ${currentText.summary}${text}") else AnnotatedString("▲ ${currentText.summary}")
			isInverseInfo -> if (isInfoExpanded) AnnotatedString("▲ ${currentText.summary}") else AnnotatedString("▼ ${currentText.summary}${text}")
			else -> text
		}

		// One Text for the whole row, big first words included: what is selected and copied is exactly what is drawn, in reading order.
		val selectionState = rememberSelectionState()
		SelectionContainer(state = selectionState) {
			val rowModifier = Modifier
				.clickable(
					interactionSource = remember { MutableInteractionSource() },
					indication = null,
					onClick = onRowClick
				)
				.fillMaxWidth()
				.padding(horizontal = 16.dp, vertical = verticalPadding)
			if (isParagraph && currentText.torahSong != HighlightString.TorahSong.NONE) {
				TorahSongText(
					text = text,
					song = currentText.torahSong,
					bigWordCount = currentText.bigWordsStart,
					style = textStyle,
					isRtl = textDirection == TextDirection.Rtl,
					selectionState = selectionState,
					modifier = rowModifier
				)
			} else if (isParagraph) {
				BigFirstWordsText(
					text = text,
					bigWordCount = currentText.bigWordsStart,
					style = textStyle,
					isRtl = textDirection == TextDirection.Rtl,
					selectionState = selectionState,
					modifier = rowModifier
				)
			} else {
				Text(text = textToDisplay, style = textStyle, modifier = rowModifier)
			}
		}

		if (currentText.imageAttachment == HighlightString.ImageAttachment.MENORAH) {
			Image(
				painter = painterResource(id = AppR.drawable.menorah),
				contentDescription = "Menorah",
				modifier = Modifier
					.align(Alignment.CenterHorizontally)
					.padding(8.dp)
			)
		}
	}
}
