package com.ej.rovadiahyosefcalendar.classes

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/*
 * A siddur paragraph opens with its first word or two in big letters, with the first two lines of text beside them.
 *
 * Compose can only select within one Text in reading order (it orders separate Texts left to right, which is backwards for Hebrew), so
 * the paragraph is one Text: its first lines are indented to leave room for the big words, which are drawn there. The big words stay in
 * the text too, too small to see, so selecting, copying and TalkBack get the whole paragraph in order. When the selection takes in
 * any of them, it is painted on the drawn big words as well.
 */

/** A paragraph's big first words: where they are in the text, and how they are drawn. */
private class BigWords(val start: Int, val layout: TextLayoutResult)

private class BigWordsParagraphs(val text: AnnotatedString, val bigWords: List<BigWords>)

/** The big words in the text itself: in the paragraph's order for selection and copying, but not seen (they are drawn apart). */
private val HIDDEN = SpanStyle(color = Color.Transparent, fontSize = 0.01.em)

/** Marks the hidden big words in the text; the item is the index of their [BigWords]. */
internal const val BIG_WORDS_TAG = "bigWords"

/** Space between the big words and the text beside them. */
private val BIG_WORDS_GAP = 8.sp

/**
 * @param selectionState the state of the SelectionContainer this is in, to paint the selection on the drawn big words too
 */
@Composable
fun BigFirstWordsText(
	text: AnnotatedString,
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
		val paragraphs = remember(text, bigWordCount, style, width, density) {
			layOutBigWords(text, bigWordCount, style, width, measurer, density)
		}
		var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
		val selectionColor = LocalTextSelectionColors.current.backgroundColor
		Text(
			text = paragraphs.text,
			style = style,
			onTextLayout = { layout = it },
			modifier = Modifier
				.fillMaxWidth()
				.drawWithContent {
					drawContent()
					val textLayout = layout?.takeIf { it.layoutInput.text == paragraphs.text } ?: return@drawWithContent
					// read here, in drawing, so a change of selection only draws again
					val selected = selectionState.selectedTexts.firstOrNull()
					paragraphs.bigWords.forEachIndexed { index, big ->
						// at the top of the paragraph's first line, on the side the text starts from
						val top = textLayout.getLineTop(textLayout.getLineForOffset(big.start))
						val x = if (isRtl) size.width - big.layout.size.width else 0f
						translate(x, top) {
							selected?.let { selectedBigWords(it, index, big.layout.layoutInput.text.text) }?.let { range ->
								drawPath(big.layout.getPathForRange(range.first, range.last + 1), selectionColor)
							}
							drawText(big.layout, topLeft = Offset.Zero)
						}
					}
				}
		)
	}
}

/**
 * Which characters of the big words number [index], [words], are in [selected], the selected part of the text, or null if none are.
 *
 * The selected text keeps the text's annotations, cut to the selection, which tells how many of the big words are in it. If the
 * selection goes on before them, it takes in their start; if it goes on after them, their end; if it is all inside them, it is found.
 */
internal fun selectedBigWords(selected: AnnotatedString, index: Int, words: String): IntRange? {
	val annotation = selected.getStringAnnotations(BIG_WORDS_TAG, 0, selected.length).firstOrNull { it.item == index.toString() }
		?: return null
	val part = selected.text.substring(annotation.start, annotation.end)
	if (part.isEmpty()) {
		return null
	}
	val start = when {
		annotation.start > 0 -> 0
		annotation.end < selected.length -> words.length - part.length
		else -> words.indexOf(part).takeIf { it >= 0 } ?: return null
	}
	return start until start + part.length
}

/**
 * Lays out the big first words of every paragraph of [text] (paragraphs are split by a blank line) for a Text [width] pixels wide.
 *
 * Each paragraph's first lines, as many as the big words are tall (two), are indented by the big words' width and are their own
 * paragraph, so the next line goes back to the full width. Where that doesn't work, the big words are just bigger in the text, on the
 * first line: big words wider than half the line (very big text, where the column beside them would be too narrow to read).
 */
private fun layOutBigWords(text: AnnotatedString, count: Int, style: TextStyle, width: Int, measurer: TextMeasurer, density: Density): BigWordsParagraphs {
	if (count <= 0 || width <= 0) {
		return BigWordsParagraphs(text, emptyList())
	}
	val bigWords = mutableListOf<BigWords>()
	// The blank line between paragraphs. Their own paragraph styles already start each paragraph on a new line, so the "\n\n" between
	// them would make three lines (the two line breaks and the empty line after them): it is its own paragraph of three lines a third
	// as tall, so the gap stays one empty line.
	val emptyLineHeight = measurer.measure(AnnotatedString(" "), style).size.height
	val separatorStyle = ParagraphStyle(
		lineHeight = with(density) { (emptyLineHeight / 3f).toSp() },
		lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None, LineHeightStyle.Mode.Fixed),
	)
	val result = buildAnnotatedString {
		append(text)
		var paragraphStart = 0
		while (paragraphStart < text.length) {
			val paragraphEnd = text.text.indexOf("\n\n", paragraphStart).let { if (it == -1) text.length else it }
			val start = paragraphStart
			paragraphStart = paragraphEnd + 2
			if (paragraphEnd < text.length) {
				addStyle(separatorStyle, paragraphEnd, paragraphEnd + 2)
				addStyle(HIDDEN, paragraphEnd, paragraphEnd + 2)
			}
			val big = bigWordsRange(text.text, start, paragraphEnd, count) ?: continue
			val bigEnd = big.last + 1

			val bigLayout = measurer.measure(text.subSequence(big.first, bigEnd), style.copy(fontSize = style.fontSize * BIG_WORDS_SCALE), softWrap = false)
			val indentPx = bigLayout.size.width + with(density) { BIG_WORDS_GAP.toPx() }
			val inline = {
				// The line with the big words is its own paragraph: Android carries a tall line's measurements on to the lines after it
				// while the style stays the same, which would space the whole paragraph as if every line had big words.
				val bigStyle = SpanStyle(fontSize = BIG_WORDS_SCALE.em)
				val firstLineStyle = ParagraphStyle(lineBreak = LineBreak.Simple)
				val candidate = buildAnnotatedString {
					append(text.subSequence(start, paragraphEnd))
					addStyle(bigStyle, big.first - start, bigEnd - start)
					addStyle(firstLineStyle, 0, paragraphEnd - start)
				}
				val firstLineEnd = measurer.measure(candidate, style, constraints = Constraints(maxWidth = width)).getLineEnd(0)
				addStyle(bigStyle, big.first, bigEnd)
				addStyle(firstLineStyle, start, start + firstLineEnd)
			}
			if (indentPx > width / 2f) {
				inline()
				continue
			}

			// the space after the big words would show at the start of the first line, so it is hidden with them
			var hiddenEnd = bigEnd
			while (hiddenEnd < paragraphEnd && text.text[hiddenEnd].isWhitespace() && text.text[hiddenEnd] != '\n') hiddenEnd++

			// Simple line breaking: each line is decided by the text before it, so cutting the paragraph after the indented lines
			// doesn't move their breaks.
			val indent = with(density) { indentPx.toSp() }
			val besideStyle = ParagraphStyle(textIndent = TextIndent(firstLine = indent, restLine = indent), lineBreak = LineBreak.Simple)
			val candidate = buildAnnotatedString {
				append(text.subSequence(start, paragraphEnd))
				addStyle(HIDDEN, big.first - start, hiddenEnd - start)
				addStyle(besideStyle, 0, paragraphEnd - start)
			}
			val measured = measurer.measure(candidate, style, constraints = Constraints(maxWidth = width))
			val besideLines = (0 until measured.lineCount).count { measured.getLineTop(it) < bigLayout.size.height }
			// A paragraph of one line (such as Hodu): its line is made as tall as the big words, with the text at the top, so it starts
			// level with their top like the lines beside the other big words, and what comes after starts below them.
			val oneLine = measured.lineCount == 1
			if (besideLines < 2 && !oneLine) {
				inline()
				continue
			}
			addStyle(HIDDEN, big.first, hiddenEnd)
			addStringAnnotation(BIG_WORDS_TAG, bigWords.size.toString(), big.first, bigEnd)
			val paragraphStyle = if (oneLine) {
				besideStyle.copy(
					lineHeight = with(density) { bigLayout.size.height.toSp() },
					lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Top, LineHeightStyle.Trim.None, LineHeightStyle.Mode.Fixed),
				)
			} else besideStyle
			addStyle(paragraphStyle, start, start + measured.getLineEnd(besideLines - 1))
			bigWords += BigWords(big.first, bigLayout)
		}
	}
	return BigWordsParagraphs(result, bigWords)
}

/** How much bigger a paragraph's first words are than the rest of it. */
internal const val BIG_WORDS_SCALE = 1.4f

/**
 * Makes the first [count] words of every paragraph (paragraphs are split by a blank line) bigger, the way a printed siddur opens a
 * paragraph. They stay part of the same text, so they share the first line's baseline and the rest flows on at full width. The big
 * words stop at a line break, and a paragraph with nothing after them is left as it is.
 */
internal fun AnnotatedString.withBigFirstWords(count: Int): AnnotatedString {
	if (count <= 0) {
		return this
	}
	val source = this
	return buildAnnotatedString {
		append(source)
		var paragraphStart = 0
		while (paragraphStart < source.length) {
			val paragraphEnd = source.text.indexOf("\n\n", paragraphStart).let { if (it == -1) source.length else it }
			bigWordsRange(source.text, paragraphStart, paragraphEnd, count)?.let {
				addStyle(SpanStyle(fontSize = BIG_WORDS_SCALE.em), it.first, it.last + 1)
			}
			paragraphStart = paragraphEnd + 2
		}
	}
}

/** Where the first [count] words of text[from, to) are, or null if there is no text after them. */
private fun bigWordsRange(text: String, from: Int, to: Int, count: Int): IntRange? {
	var i = from
	while (i < to && text[i].isWhitespace()) i++
	val start = i
	var words = 0
	while (i < to) {
		while (i < to && !text[i].isWhitespace()) i++
		words++
		if (words == count) break
		var next = i
		while (next < to && text[next].isWhitespace() && text[next] != '\n') next++
		if (next >= to || text[next] == '\n') break
		i = next
	}
	if (i == start || text.substring(i, to).isBlank()) {
		return null
	}
	return start until i
}
