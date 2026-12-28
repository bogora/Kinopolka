package ee.ruslan.collection

import java.util.Locale

/** What a file or folder name says about the video. */
data class Parsed(
    val title: String, val year: Int, val quality: String,
    /** Second title from brackets, as in "Семь (Se7en)". */
    val other: String = "",
    /** Number of the part when one film lies in several files. */
    val part: Int = 0
)

object Names {
    private val yearInBrackets = Regex("[(\\[]((?:19|20)\\d\\d)(?:\\s*[-–]\\s*(?:\\d{4})?)?[)\\]]")
    private val yearAlone = Regex("(?<![\\p{L}\\d])((?:19|20)\\d\\d)(?![\\p{L}\\d])")
    private val junk = Regex(
        "(?i)(?<![\\p{L}\\d])(2160p|1080[pi]|720p|480p|4k|uhd|blu-?ray|bd-?rip|bd-?remux|remux|web-?dl|web-?rip|hdtv|hdrip|dvd-?rip|" +
            "hdr10\\+?|hdr|dolby|dv|x26[45]|h\\.?26[45]|hevc|avc|dts|truehd|atmos|proper|extended|repack)(?![\\p{L}\\d])"
    )
    private val sxe = Regex("(?i)(?<![\\p{L}\\d])s(\\d{1,2})[\\s._-]*e(\\d{1,3})")
    private val cross = Regex("(?<![\\p{L}\\d])(\\d{1,2})x(\\d{1,3})(?![\\p{L}\\d])")
    private val seasonWord = Regex("(?:season|сезон|(?<![\\p{L}])s)[\\s._-]*(\\d{1,2})(?!\\d)|(\\d{1,2})[\\s._-]*(?:-?й\\s*)?(?:season|сезон)", RegexOption.IGNORE_CASE)
    private val episodeWord = Regex("(?:episode|серия|ep|(?<![\\p{L}])e)[\\s._-]*(\\d{1,3})|(\\d{1,3})[\\s._-]*(?:-?я\\s*)?(?:серия|episode)", RegexOption.IGNORE_CASE)
    private val firstNumber = Regex("^\\D{0,3}(\\d{1,3})(?!\\d)")

    private val brackets = Regex("[(\\[]([^()\\[\\]]*\\p{L}[^()\\[\\]]*)[)\\]]")
    private val partNumber = Regex("(\\d{1,2})[\\s._-]*(?:-?я\\s*)?(?:серия|часть)|(?:серия|часть|part|cd|disc|диск)[\\s._-]*(\\d{1,2})", RegexOption.IGNORE_CASE)

    fun parse(raw: String): Parsed {
        val name = raw.trim()
        val bracket = yearInBrackets.findAll(name).lastOrNull { it.range.first > 0 }
        // Without brackets the last year wins, so "Blade.Runner.2049.2017" is the film "Blade Runner 2049".
        val year = bracket ?: yearAlone.findAll(name).lastOrNull { it.range.first > 0 && it.groupValues[1].toInt() in 1900..2035 }
        val cut = year?.range?.first ?: junk.find(name)?.range?.first?.takeIf { it > 0 } ?: name.length
        var title = name.substring(0, cut)
        val other = brackets.find(title)?.takeIf { it.range.first > 0 && junk.find(it.value) == null }
        if (other != null) title = title.substring(0, other.range.first)
        val part = year?.let { partNumber.find(name, it.range.last + 1) }?.groupValues?.drop(1)?.first { it.isNotEmpty() }?.toInt() ?: 0
        if (!title.trim().contains(' ')) title = title.replace('.', ' ').replace('_', ' ')
        title = title.replace(Regex("\\s+"), " ").trim(' ', '-', '.', '(', '[', '_', ',')
        return Parsed(title.ifEmpty { name }, year?.groupValues?.get(1)?.toInt() ?: 0, quality(name), other?.groupValues?.get(1)?.trim() ?: "", part)
    }

    fun quality(name: String): String = when {
        has(name, "2160p|4k|uhd|ultra\\s?hd") -> "4K"
        has(name, "1080[pi]|blu-?ray|bd-?remux|bd-?rip") -> "1080p"
        has(name, "720p") -> "720p"
        else -> ""
    }

    /** What the file was made from, as its name says. */
    fun source(name: String): String = when {
        has(name, "bd-?rip|br-?rip") -> "BDRip"
        has(name, "web-?dl|web-?rip") -> "WEB"
        has(name, "uhd|ultra\\s?hd") -> "UHD Blu-ray"
        has(name, "blu-?ray|bd-?remux") -> "Blu-ray"
        else -> ""
    }

    private fun has(s: String, what: String) = Regex("(?i)(?<![\\p{L}\\d])($what)(?![\\p{L}\\d])").containsMatchIn(s)

    fun season(folder: String): Int? = seasonWord.find(folder)?.let { m -> m.groupValues.drop(1).first { it.isNotEmpty() }.toInt() }

    /** Season and episode of a series file, or null when the name has no number at all. */
    fun episode(file: String, seasonFromFolder: Int?): Pair<Int, Int>? {
        (sxe.find(file) ?: cross.find(file))?.let { return it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        val m = episodeWord.find(file) ?: firstNumber.find(file) ?: return null
        return (seasonFromFolder ?: season(file) ?: 1) to m.groupValues.drop(1).first { it.isNotEmpty() }.toInt()
    }

    /** Series title when the file lies right in the series folder: everything before the episode number. */
    fun beforeEpisode(file: String): String {
        val m = sxe.find(file) ?: cross.find(file) ?: return file
        return if (m.range.first > 0) file.substring(0, m.range.first) else file
    }

    /** Form for comparing titles: no case, no punctuation, "ё" equals "е". */
    fun norm(s: String): String = s.lowercase(Locale.ROOT).replace('ё', 'е')
        .replace(Regex("[^\\p{L}\\d]+"), " ").trim()
}
