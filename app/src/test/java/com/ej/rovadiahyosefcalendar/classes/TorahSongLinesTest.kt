package com.ej.rovadiahyosefcalendar.classes

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * The scroll layouts of Ha'azinu and Az Yashir count words in the siddur's text: each part of each line must start on the word the
 * scroll starts it with. Checked on the text in SiddurMaker, so a change to it that moves the lines fails here.
 */
class TorahSongLinesTest {

	private val siddurMaker = File("src/main/java/com/ej/rovadiahyosefcalendar/classes/SiddurMaker.java").readText()

	private fun siddurText(start: String): String {
		val from = siddurMaker.indexOf("\"$start")
		require(from >= 0) { "not in SiddurMaker: $start" }
		return siddurMaker.substring(from + 1, siddurMaker.indexOf('"', from + 1))
	}

	/** Letters only, without vowels, cantillation, maqaf or punctuation, and without ו and י (written full or not). */
	private fun letters(word: String) = word.replace("יי'", "יהוה").filter { it in 'א'..'ת' }.filter { it != 'ו' && it != 'י' }

	private fun check(text: String, lines: List<SongLine>, openings: List<String>) {
		val words = songWords(text)
		assertEquals(lines.sumOf { it.counts.sum() }, words.size)
		var next = 0
		val actual = mutableListOf<String>()
		for (line in lines) for (count in line.counts) {
			if (count > 0) {
				actual += letters(words[next])
				// A part starts after a maqaf only where the scroll does ("כְּמוֹ־ | אָבֶן", "עַד־ | יַעֲבֹר")
				if (next > 0 && words[next - 1].endsWith('\u05BE')) assertEquals(true, letters(words[next]) in listOf(letters("אבן"), letters("יעבר")))
			}
			next += count
		}
		assertEquals(openings.map(::letters), actual)
	}

	@Test
	fun haazinuLinesStartAsInTheRambam() {
		// Rambam, Hilchot Sefer Torah 8:4: the first word of each half of the 70 lines
		val right = ("האזינו יערף כשעירם כי הצור אל שחת הליי' הלוא זכר שאל בהנחל יצב כי ימצאהו יסבבנהו כנשר יפרש יי' ירכבהו וינקהו חמאת בני " +
			"ודם שמנת וינבל בתועבת אלהים לא ותשכח מכעס אראה בנים כעסוני בגוי ותיקד ותלהט חצי וקטב עם ומחדרים יונק אשביתה פן ולא ואין " +
			"יבינו ושנים ויי' ואיבינו ומשדמת אשכלת וראש חתום לעת וחש ועל ואפס צור ישתו יהי ואין מחצתי כי אם אשיב אשכיר מדם הרנינו ונקם").split(" ")
		val left = ("ותשמע תזל וכרביבים הבו כי צדיק דור עם הוא בינו זקניך בהפרידו למספר יעקב ובתהו יצרנהו על ישאהו ואין ויאכל ושמן עם עם " +
			"וישמן ויטש יקנאהו יזבחו חדשים צור וירא ויאמר כי הם ואני כי ותאכל אספה מזי ושן מחוץ גם אמרתי לולי פן כי לו איכה אם כי כי " +
			"ענבמו חמת הלא לי כי כי כי ואמר אשר יקומו ראו אני ואין ואמרתי ותאחז ולמשנאי וחרבי מראש כי וכפר").split(" ")
		assertEquals(70, right.size)
		assertEquals(70, left.size)
		assertEquals(70, HAAZINU_LINES.size)
		check(siddurText("הַאֲזִ֥ינוּ הַשָּׁמַ֖יִם"), HAAZINU_LINES, right.zip(left).flatMap { listOf(it.first, it.second) })
	}

	@Test
	fun azYashirLinesStartAsInTheScroll() {
		// The song's 28 lines start as Masechet Soferim 12 has them; "ה' ימלך" after "ידיך" is the siddur's addition, a line of
		// its own, and "כי בא סוס פרעה" after the song is a plain paragraph
		val openings = listOf(
			"אז",
			"לאמר", "אשירה", "סוס",
			"ורכבו", "עזי",
			"לישועה", "זה", "אלהי",
			"אבי", "יהוה",
			"שמו", "מרכבת", "ומבחר",
			"שלשיו", "תהמת",
			"אבן", "ימינך", "ימינך",
			"יהוה", "וברב",
			"קמיך", "תשלח", "וברוח",
			"אפיך", "נצבו",
			"נזלים", "קפאו", "אמר",
			"אויב", "תמלאמו",
			"נפשי", "אריק", "נשפת",
			"ברוחך", "צללו",
			"אדירים", "מי", "מי",
			"כמכה", "נורא",
			"פלא", "נטית", "נחית",
			"בחסדך", "נהלת",
			"קדשך", "שמעו", "חיל",
			"אחז", "אז",
			"אדום", "אילי", "נמגו",
			"כל", "תפל",
			"ופחד", "בגדל", "עד",
			"יעבר", "עד",
			"קנית", "תבאמו", "מכון",
			"לשבתך", "מקדש",
			"ידיך", "יהוה",
			"יהוה",
			"כי",
		)
		assertEquals(30, AZ_YASHIR_LINES.size)
		check(siddurText("אָ֣ז יָשִֽׁיר"), AZ_YASHIR_LINES, openings)
	}

	@Test
	fun wordsSplitAfterMaqaf() {
		assertEquals(listOf("כְּמוֹ־", "אָֽבֶן", "יָם"), songWords("כְּמוֹ־אָֽבֶן  יָם"))
	}
}
