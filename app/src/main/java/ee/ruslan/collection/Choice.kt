package ee.ruslan.collection

/** What tells one sound or subtitle line from another, in this file or in the next episode. */
data class Mark(val index: Int, val language: String, val label: String, val kind: String) {
    fun write() = listOf(index.toString(), language, label, kind).joinToString("\n")

    companion object {
        fun read(s: String?): Mark? = s?.split("\n")?.takeIf { it.size == 4 }?.let { p -> p[0].toIntOrNull()?.let { Mark(it, p[1], p[2], p[3]) } }

        /**
         * The line to start with: the one chosen for this film before, or else the topmost.
         * Another file (a next episode, another version) may have other lines, so there the most alike of the same language is taken.
         */
        fun pick(all: List<Mark>, saved: Mark?): Mark? {
            if (saved == null) return all.firstOrNull()
            return all.filter { it.language == saved.language }.maxByOrNull {
                (if (it.label == saved.label) 4 else 0) + (if (it.kind == saved.kind) 2 else 0) + (if (it.index == saved.index) 1 else 0)
            } ?: all.firstOrNull()
        }
    }
}
