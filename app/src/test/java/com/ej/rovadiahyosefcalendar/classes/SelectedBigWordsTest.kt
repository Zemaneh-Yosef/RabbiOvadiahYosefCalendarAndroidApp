package com.ej.rovadiahyosefcalendar.classes

import androidx.compose.ui.text.buildAnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which part of the drawn big words gets the selection color, for selections that start and end in different places. */
class SelectedBigWordsTest {
	private val big = "הַֽלְל֣וּ אֶת־יְ֭הֹוָה"
	private val rest = " כׇּל־גּוֹיִ֑ם שַׁ֝בְּח֗וּהוּ כׇּל־הָאֻמִּֽים׃"
	private val second = "\n\nכִּ֤י גָ֘בַ֤ר עָלֵ֨ינוּ ׀ חַסְדּ֗וֹ"

	/** The row's text, with both paragraphs' big words marked the way the layout marks them. */
	private val text = buildAnnotatedString {
		append(big + rest + second)
		addStringAnnotation(BIG_WORDS_TAG, "0", 0, big.length)
		val secondStart = big.length + rest.length + 2
		addStringAnnotation(BIG_WORDS_TAG, "1", secondStart, secondStart + "כִּ֤י".length)
	}

	private fun selected(start: Int, end: Int, index: Int = 0) = selectedBigWords(text.subSequence(start, end), index, big)

	@Test fun allOfThem() = assertEquals(big.indices, selected(0, text.length))

	@Test fun exactlyThem() = assertEquals(big.indices, selected(0, big.length))

	@Test fun fromInsideThemOnwards() = assertEquals(4 until big.length, selected(4, big.length + 10))

	@Test fun fromBeforeTheSecondParagraphIntoItsBigWord() {
		val secondStart = big.length + rest.length + 2
		assertEquals(0 until 2, selectedBigWords(text.subSequence(10, secondStart + 2), 1, "כִּ֤י"))
	}

	@Test fun justTheSecondWord() {
		val secondWord = big.indexOf("אֶת")
		assertEquals(secondWord until big.length, selected(secondWord, big.length))
	}

	@Test fun notThem() = assertNull(selected(big.length + 1, big.length + 5))

	@Test fun anotherParagraphsBigWords() = assertNull(selected(0, big.length, index = 1))
}
