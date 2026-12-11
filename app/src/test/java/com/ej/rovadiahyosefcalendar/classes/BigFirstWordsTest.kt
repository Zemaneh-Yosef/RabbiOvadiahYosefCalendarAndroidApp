package com.ej.rovadiahyosefcalendar.classes

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class BigFirstWordsTest {

	/** The parts of [text] that come out big. */
	private fun bigParts(text: String, count: Int): List<String> {
		val result = AnnotatedString(text).withBigFirstWords(count)
		return result.spanStyles.map { result.text.substring(it.start, it.end) }
	}

	@Test fun firstWord() = assertEquals(listOf("הוֹדוּ"), bigParts("הוֹדוּ לַיהֹוָה כִּי טוֹב", 1))

	@Test fun firstTwoWords() = assertEquals(listOf("בְּצֵאת יִשְׂרָאֵל"), bigParts("בְּצֵאת יִשְׂרָאֵל מִמִּצְרָיִם", 2))

	@Test fun everyParagraph() = assertEquals(listOf("אֶחָד", "שְׁנַיִם"), bigParts("אֶחָד אָלֶף\n\nשְׁנַיִם בֵּית", 1))

	@Test fun stopsAtALineBreak() = assertEquals(listOf("אֶחָד"), bigParts("אֶחָד\nשְׁנַיִם שְׁלֹשָׁה", 2))

	@Test fun leadingSpaceIsNotBig() = assertEquals(listOf("אֶחָד"), bigParts("  אֶחָד שְׁנַיִם", 1))

	@Test fun nothingAfterTheWords() = assertEquals(emptyList<String>(), bigParts("אֶחָד שְׁנַיִם", 2))

	@Test fun zeroWords() = assertEquals(emptyList<String>(), bigParts("אֶחָד שְׁנַיִם", 0))

	// Paragraphs of every length: the big words are always the first words, and the text itself never changes.

	/** The first [count] words of [paragraph], as a reader would split them. */
	private fun firstWords(paragraph: String, count: Int) = paragraph.trim().split(Regex("\\s+")).take(count).joinToString(" ")

	private fun assertBigWordsOf(text: String, count: Int) {
		val result = AnnotatedString(text).withBigFirstWords(count)
		assertEquals("the text itself is unchanged", text, result.text)
		val paragraphs = text.split("\n\n").filter { it.trim().split(Regex("\\s+")).size > count }
		assertEquals(paragraphs.map { firstWords(it, count) }, bigParts(text, count))
	}

	@Test fun oneWordAfterTheBigWord() = assertEquals(listOf("אָמֵן"), bigParts("אָמֵן וְאָמֵן", 1))

	@Test fun oneWordAfterTheBigWords() = assertEquals(listOf("בָּרוּךְ שֵׁם"), bigParts("בָּרוּךְ שֵׁם כְּבוֹדוֹ", 2))

	@Test fun shortVerse() = assertBigWordsOf("הוֹד֣וּ לַיהֹוָ֣ה כִּי־ט֑וֹב כִּ֖י לְעוֹלָ֣ם חַסְדּֽוֹ׃", 1)

	@Test fun shortPsalm() = assertBigWordsOf(TehilimFactory.getTehilimChapterTextByIndex(117), 1)

	@Test fun mediumPsalms() {
		assertBigWordsOf(TehilimFactory.getTehilimChapterTextByIndex(113), 1)
		assertBigWordsOf(TehilimFactory.getTehilimChapterTextByIndex(114), 2)
		assertBigWordsOf(TehilimFactory.getTehilimChapterTextByIndex(67), 1)
	}

	@Test fun longPsalms() {
		assertBigWordsOf(TehilimFactory.getTehilimChapterTextByIndex(119), 1)
		assertBigWordsOf(TehilimFactory.getTehilimChapterTextByIndex(78), 2)
	}

	/** Every psalm, with the number of big words the Tehillim screen gives it. */
	@Test fun everyPsalm() {
		for (chapter in 1..150) {
			val psalm = TehilimFactory.getTehilimChapterByIndex(chapter)
			if (psalm.text.contains('\n')) continue// a line break ends the big words early, checked below
			assertBigWordsOf(psalm.text, psalm.bigWords)
		}
	}

	@Test fun paragraphsOfDifferentLengths() {
		val short = "יֹאמַר־נָ֥א יִשְׂרָאֵ֑ל כִּ֖י לְעוֹלָ֣ם חַסְדּֽוֹ׃"
		val oneWordLeft = "אָמֵן וְאָמֵן"
		val onlyBigWord = "אָמֵן"
		val long = TehilimFactory.getTehilimChapterTextByIndex(118)
		assertBigWordsOf(listOf(short, long, onlyBigWord, oneWordLeft, short).joinToString("\n\n"), 1)
		assertEquals(listOf("יֹאמַר־נָ֥א", firstWords(long, 1), "אָמֵן", "יֹאמַר־נָ֥א"), bigParts(listOf(short, long, onlyBigWord, oneWordLeft, short).joinToString("\n\n"), 1))
	}

	@Test fun lineBreaksInsideALongParagraph() {
		val text = "שׁוֹמֵר יִשְׂרָאֵל. שְׁמֹר שְׁאֵרִית יִשְׂרָאֵל.\nוְאַל יֹאבַד יִשְׂרָאֵל. הָאוֹמְרִים בְּכָל יוֹם.\nשְׁמַע יִשְׂרָאֵל:"
		assertEquals(listOf("שׁוֹמֵר יִשְׂרָאֵל."), bigParts(text, 2))
		assertEquals(text, AnnotatedString(text).withBigFirstWords(2).text)
	}

	@Test fun lineBreakRightAfterTheFirstOfTwoBigWords() = assertEquals(listOf("הָרַחֲמָן"), bigParts("הָרַחֲמָן\nהוּא יִשְׁתַּבַּח עַל כִּסֵּא כְבוֹדוֹ", 2))
}
