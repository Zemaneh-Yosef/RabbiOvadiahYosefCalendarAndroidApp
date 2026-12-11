package com.ej.rovadiahyosefcalendar.classes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.max

/*
 * Ha'azinu and Az Yashir laid out as they are written in a Sefer Torah, when the screen is wide enough for it:
 *
 * - Ha'azinu (Rambam, Hilchot Sefer Torah 8:4): 70 lines, each in two halves with a space between them, so the song stands in two
 *   columns.
 * - Az Yashir (Rambam there; Masechet Soferim 12): "a half brick over a whole brick". After the first line, lines with
 *   text at the sides and in the middle take turns with lines of two halves, so text always faces a space. The siddur's extra "ה'
 *   ימלך" and "ה' מלכותה קאים" stand as a line of their own after it, and "כי בא סוס פרעה", which is not part of the song, follows
 *   as a plain paragraph.
 *
 * It stays one Text, so selecting and copying work as in any paragraph: each scroll line is a paragraph of its own, the space
 * between its parts is one space character widened with letter spacing (the first line, which fills the width, widens the spaces
 * between its words the same way). When a line does not fit, the song is shown as a normal paragraph.
 * (No ParagraphStyle per line: next to one, the line break between lines would add an empty line.)
 */

/** How a line of a song is laid out. */
internal enum class LineKind {
	/** One part across the whole line (Az Yashir's first line). */
	FULL,

	/** Ha'azinu: two halves, each filling its column. */
	COLUMNS,

	/** Az Yashir: two halves with a space in the middle, under the text of the lines around it. */
	ODD,

	/** Az Yashir: a word at each side and text in the middle (a count of 0 leaves that place empty). */
	EVEN,

	/** Text that is not part of the scroll's layout (the siddur's additions): a centered paragraph. */
	PLAIN,

	/** Text after the song ("כי בא סוס פרעה"): a normal paragraph, wrapping as it needs. */
	PARAGRAPH,
}

/** A line of a song, and how many words are in each of its parts (from right to left). */
internal class SongLine(val kind: LineKind, vararg val counts: Int)

/** The song's words: split at spaces, and after a maqaf, as a scroll can start a line after one ("כְּמוֹ־ | אָבֶן"). */
internal fun songWords(text: String): List<String> = Regex("[^\\s־]+־?").findAll(text).map { it.value }.toList()

private fun columns(vararg counts: Int) = counts.toList().chunked(2) { SongLine(LineKind.COLUMNS, it[0], it[1]) }

/** Ha'azinu, as the siddur has it: the words in each half of the 70 lines. */
internal val HAAZINU_LINES: List<SongLine> = columns(
	3, 4, 3, 3, 3, 3, 4, 3, 3, 4, 4, 3, 5, 3, 3, 4, 4, 3, 3, 4,
	3, 3, 3, 3, 3, 3, 4, 3, 3, 3, 2, 3, 3, 3, 3, 3, 3, 4, 4, 3,
	3, 3, 4, 4, 3, 4, 4, 3, 3, 3, 3, 2, 2, 4, 3, 3, 3, 3, 3, 3,
	3, 4, 3, 4, 4, 4, 2, 4, 3, 4, 4, 3, 3, 3, 3, 4, 2, 4, 4, 3,
	2, 4, 4, 2, 3, 4, 3, 4, 5, 5, 3, 4, 2, 4, 3, 5, 2, 4, 2, 4,
	2, 3, 3, 3, 3, 4, 2, 3, 3, 4, 3, 4, 3, 5, 3, 3, 3, 4, 3, 2,
	3, 6, 3, 3, 3, 3, 5, 4, 4, 3, 3, 2, 3, 3, 3, 3, 3, 4, 3, 3,
)

/** Az Yashir, as the siddur has it (with its "(הפסק)", and its additions after "ה' ימלך לעלם ועד"). */
internal val AZ_YASHIR_LINES: List<SongLine> = listOf(
	SongLine(LineKind.FULL, 10),
	SongLine(LineKind.EVEN, 1, 5, 1),
	SongLine(LineKind.ODD, 3, 5),
	SongLine(LineKind.EVEN, 1, 3, 1),
	SongLine(LineKind.ODD, 2, 4),
	SongLine(LineKind.EVEN, 1, 5, 1),
	SongLine(LineKind.ODD, 4, 5),
	SongLine(LineKind.EVEN, 1, 4, 1),
	SongLine(LineKind.ODD, 3, 3),
	SongLine(LineKind.EVEN, 1, 4, 1),
	SongLine(LineKind.ODD, 3, 3),
	SongLine(LineKind.EVEN, 1, 4, 1),
	SongLine(LineKind.ODD, 5, 1),
	SongLine(LineKind.EVEN, 1, 4, 1),
	SongLine(LineKind.ODD, 3, 4),
	SongLine(LineKind.EVEN, 1, 4, 1),
	SongLine(LineKind.ODD, 3, 3),
	SongLine(LineKind.EVEN, 1, 4, 1),
	SongLine(LineKind.ODD, 4, 4),
	SongLine(LineKind.EVEN, 1, 3, 1),
	SongLine(LineKind.ODD, 3, 3),
	SongLine(LineKind.EVEN, 1, 4, 1),
	SongLine(LineKind.ODD, 3, 3),
	SongLine(LineKind.EVEN, 1, 4, 1),
	SongLine(LineKind.ODD, 3, 4),
	SongLine(LineKind.EVEN, 1, 4, 1),
	SongLine(LineKind.ODD, 3, 3),
	SongLine(LineKind.EVEN, 1, 5, 0),
	SongLine(LineKind.PLAIN, 11),
	SongLine(LineKind.PARAGRAPH, 19),
)

internal fun HighlightString.TorahSong.lines(): List<SongLine>? = when (this) {
	HighlightString.TorahSong.HAAZINU -> HAAZINU_LINES
	HighlightString.TorahSong.AZ_YASHIR -> AZ_YASHIR_LINES
	else -> null
}

/** The song in its scroll layout when it fits the width, otherwise as a paragraph with big first words. */
@Composable
fun TorahSongText(
	text: AnnotatedString,
	song: HighlightString.TorahSong,
	bigWordCount: Int,
	style: TextStyle,
	isRtl: Boolean,
	selectionState: SelectionState,
	modifier: Modifier = Modifier,
) {
	BoxWithConstraints(modifier) {
		val measurer = rememberTextMeasurer()
		val density = LocalDensity.current
		val width = constraints.maxWidth
		// Measured once per font: the widths at any text size follow from them, so resizing and zooming only do arithmetic
		val referenceStyle = style.toReference()
		val metrics = remember(text, song, bigWordCount, referenceStyle, density) {
			song.lines()?.let { measureSong(text.text, it, bigWordCount, referenceStyle, measurer, density) }
		}
		val layout = remember(metrics, style, width) {
			metrics?.let { layOutSong(it, style, width, measurer, density) }
		}
		if (layout == null) {
			BigFirstWordsText(text, bigWordCount, style, isRtl, selectionState, Modifier.fillMaxWidth())
		} else {
			Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
				Text(layout.text, style = style.copy(textAlign = TextAlign.Start), modifier = Modifier.width(with(density) { layout.width.toDp() }))
			}
		}
	}
}

internal class SongLayout(val text: AnnotatedString, val width: Int)

/** A part of a line: its words, its natural width, and where it goes. */
private class Part(val words: List<String>, val natural: Float, val start: Float, val width: Float, val justify: Boolean, val atEnd: Boolean = false)

/** The text size the song is measured at; widths at other sizes are in proportion. */
private const val REFERENCE_SIZE = 100f

/** The style the song is measured in: the font, at [REFERENCE_SIZE], without what does not change widths. */
internal fun TextStyle.toReference() =
	copy(fontSize = REFERENCE_SIZE.sp, lineHeight = TextUnit.Unspecified, color = Color.Unspecified, textAlign = TextAlign.Start)

/** The song's words and the natural width of each part of each line, measured at [REFERENCE_SIZE]. */
internal class SongMetrics(
	val lines: List<SongLine>,
	val bigWordCount: Int,
	val referencePx: Float,
	/** Each line's parts: their words, and their widths */
	val parts: List<List<Pair<List<String>, Float>>>,
	val firstWord: IntArray,
	val spaceWidth: Float,
)

/** Measures the song, or returns null when the text is not the one the lines were counted on. */
internal fun measureSong(
	text: String,
	lines: List<SongLine>,
	bigWordCount: Int,
	referenceStyle: TextStyle,
	measurer: TextMeasurer,
	density: Density,
): SongMetrics? {
	val words = songWords(text)
	if (words.size != lines.sumOf { line -> line.counts.sum() }) return null
	fun widthOf(s: AnnotatedString): Float =
		if (s.isEmpty()) 0f else measurer.measure(s, referenceStyle, softWrap = false, density = density).multiParagraph.getLineWidth(0)
	var next = 0
	val parts = lines.map { line ->
		line.counts.map { count ->
			val first = next
			next += count
			words.subList(first, next).let { it to widthOf(buildAnnotatedString { appendWords(it, first, bigWordCount, null) }) }
		}
	}
	val firstWord = IntArray(lines.size).also { var n = 0; lines.forEachIndexed { i, l -> it[i] = n; n += l.counts.sum() } }
	return SongMetrics(lines, bigWordCount, with(density) { REFERENCE_SIZE.sp.toPx() }, parts, firstWord, widthOf(AnnotatedString(" ")))
}

/** Appends [words] (the first of them the song's word [firstIndex]), the big first words big, with [stretch] more between them. */
private fun AnnotatedString.Builder.appendWords(words: List<String>, firstIndex: Int, bigWordCount: Int, stretch: (() -> Unit)?) {
	words.forEachIndexed { i, word ->
		if (i > 0 && !words[i - 1].endsWith('\u05BE')) stretch?.invoke() ?: append(' ')
		val big = firstIndex + i < bigWordCount
		if (big) pushStyle(SpanStyle(fontSize = BIG_WORDS_SCALE.em))
		append(word)
		if (big) pop()
	}
}

/**
 * Lays the song out in [maxWidth] pixels at the size of [style], or returns null when it does not fit. The layout is no wider than
 * it needs to be, so on a wide screen the song stays together in the middle.
 */
internal fun layOutSong(metrics: SongMetrics, style: TextStyle, maxWidth: Int, measurer: TextMeasurer, density: Density): SongLayout? {
	if (!style.fontSize.isSp) return null
	val fontPx = with(density) { style.fontSize.toPx() }
	val scale = fontPx / metrics.referencePx
	val lines = metrics.lines
	val parts = metrics.parts.map { line -> line.map { it.first to it.second * scale } }
	val spaceWidth = metrics.spaceWidth * scale

	val gap = 1.5f * fontPx
	// The width the layout needs, from its widest parts
	fun widest(kind: LineKind, part: Int) =
		lines.indices.filter { lines[it].kind == kind }.maxOfOrNull { parts[it][part].second } ?: 0f
	val column = max(widest(LineKind.COLUMNS, 0), widest(LineKind.COLUMNS, 1))
	val columnsNeed = if (column > 0f) 2 * column + 2 * gap else 0f
	// Az Yashir: the middle text of the lines with three parts stands over the space in the middle of the lines with two
	val middle = widest(LineKind.EVEN, 1)
	val half = max(max(widest(LineKind.ODD, 0), widest(LineKind.ODD, 1)), max(widest(LineKind.EVEN, 0), widest(LineKind.EVEN, 2)) + gap)
	val bricksNeed = if (middle > 0f) middle + 2 * half else 0f
	val fullNeed = lines.indices.filter { lines[it].kind == LineKind.FULL }.maxOfOrNull { parts[it][0].second } ?: 0f
	// The lines are built this wide; the Text gets 1% more, as widths scaled from another size can be a little off, and so rounding
	// never pushes a word onto a line of its own
	val inner = ceil(max(max(columnsNeed, bricksNeed), fullNeed))
	val width = ceil(inner * 1.01f) + 2f
	if (width > maxWidth) return null
	val m = if (middle > 0f) inner - 2 * half else 0f
	val h = half
	val lineStyle = style.copy(textAlign = TextAlign.Start)
	// Letter spacing of 1em widens a space by the font size
	fun AnnotatedString.Builder.wider(px: Float) = space(px / fontPx)

	var fits = true
	val styled = buildAnnotatedString {
		lines.forEachIndexed { li, line ->
			if (li > 0) append('\n')
			val p = parts[li]
			fun part(i: Int, start: Float, width: Float, justify: Boolean = false, atEnd: Boolean = false) =
				Part(p[i].first, p[i].second, start, width, justify, atEnd)
			val lineParts: List<Part> = when (line.kind) {
				LineKind.FULL -> listOf(part(0, 0f, inner, justify = true))
				LineKind.PLAIN -> listOf(part(0, max(0f, (inner - p[0].second) / 2), p[0].second))
				LineKind.COLUMNS -> listOf(part(0, 0f, column), part(1, inner - column, column))
				LineKind.ODD -> listOf(part(0, 0f, h), part(1, h + m, h, atEnd = true))
				LineKind.EVEN -> listOf(part(0, 0f, h), part(1, h + (m - p[1].second) / 2, p[1].second), part(2, h + m, h, atEnd = true))
				LineKind.PARAGRAPH -> listOf(part(0, 0f, inner))
			}
			var x = 0f
			var wordIndex = metrics.firstWord[li]
			for (part in lineParts) {
				val first = wordIndex
				wordIndex += part.words.size
				if (part.words.isEmpty()) continue
				val spaces = part.words.dropLast(1).count { !it.endsWith('\u05BE') }
				val stretch = if (part.justify && spaces > 0) max(0f, (part.width - part.natural) / spaces) else 0f
				val partWidth = part.natural + stretch * spaces
				val at = if (part.atEnd) part.start + part.width - partWidth else part.start
				if (x > 0f && at - x < spaceWidth) fits = false
				// The space before the part, widened to reach it
				if (x > 0f || at >= spaceWidth) wider(at - x - spaceWidth)
				appendWords(part.words, first, metrics.bigWordCount) { wider(stretch) }
				x = at + partWidth
			}
		}
	}

	if (!fits) return null
	// Every scroll line must have stayed on one line
	val check = measurer.measure(styled, lineStyle, constraints = Constraints(maxWidth = width.toInt()), density = density)
	var offset = 0
	lines.forEachIndexed { li, line ->
		val end = styled.text.indexOf('\n', offset).let { if (it < 0) styled.length else it }
		if (line.kind != LineKind.PLAIN && line.kind != LineKind.PARAGRAPH && end > offset && check.getLineForOffset(offset) != check.getLineForOffset(end - 1)) return null
		offset = end + 1
	}
	return SongLayout(styled, width.toInt())
}

/** A space with [em] of letter spacing. */
private fun AnnotatedString.Builder.space(em: Float) {
	if (em < 0.001f) {
		append(' ')
	} else {
		pushStyle(SpanStyle(letterSpacing = em.em))
		append(' ')
		pop()
	}
}
