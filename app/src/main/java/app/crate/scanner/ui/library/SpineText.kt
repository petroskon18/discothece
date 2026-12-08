package app.crate.scanner.ui.library

import java.text.Normalizer

private val greekTonos = Regex("(?<=[\\u0370-\\u03FF\\u1F00-\\u1FFF])[\\u0301\\u0342\\u0313\\u0314\\u0345]")

/** Upper-cases for a spine. Greek capitals drop their accents (Φοίβος → ΦΟΙΒΟΣ); other scripts keep theirs. */
fun spineUppercase(s: String): String {
    val nfd = Normalizer.normalize(s.uppercase(), Normalizer.Form.NFD)
    return Normalizer.normalize(nfd.replace(greekTonos, ""), Normalizer.Form.NFC)
}

private fun isCjk(c: Char): Boolean = when (Character.UnicodeBlock.of(c)) {
    Character.UnicodeBlock.HIRAGANA, Character.UnicodeBlock.KATAKANA,
    Character.UnicodeBlock.KATAKANA_PHONETIC_EXTENSIONS, Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS,
    Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS, Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A,
    Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION, Character.UnicodeBlock.HANGUL_SYLLABLES,
    Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS,
    -> true
    else -> false
}

/** True when most letters are Chinese/Japanese/Korean: such spines are set upright, top to bottom. */
fun isMostlyCjk(s: String): Boolean {
    val letters = s.filter { it.isLetter() || isCjk(it) }
    if (letters.isEmpty()) return false
    return letters.count(::isCjk) * 2 > letters.length
}

private val verticalForms = mapOf(
    'ー' to '︱', '—' to '︱', '－' to '︱', '-' to '︱', '〜' to '︴', '～' to '︴',
    '（' to '︵', '）' to '︶', '(' to '︵', ')' to '︶', '「' to '﹁', '」' to '﹂', '『' to '﹃', '』' to '﹄',
    '【' to '︻', '】' to '︼', '、' to '︑', '。' to '︒', '，' to '︐', ' ' to '　',
)

/** One glyph per line, with punctuation swapped for its vertical form (tategaki). */
fun toVerticalLines(s: String): String = s.map { verticalForms[it] ?: it }.joinToString("\n")
