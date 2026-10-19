package com.example.physiodesk

// Medical short-form <-> full-form suggestions (generated from medical_terms.json, 61 terms).
// Typing "OA" suggests "Osteoarthritis (OA)"; typing "osteo" suggests the same.
// Shorthand entries (like B/L) swap: "B/L" -> "Bilateral" and "bilat" -> "B/L".

data class MedTerm(val short: String, val full: String, val swap: Boolean, val capsOnly: Boolean)

data class MedSuggestion(val term: MedTerm, val replaceFrom: Int, val insert: String)

object MedicalTerms {

    val all: List<MedTerm> = listOf(
        MedTerm("AAROM", "Active assisted range of motion", swap = false, capsOnly = false),
        MedTerm("ACL", "Anterior cruciate ligament", swap = false, capsOnly = false),
        MedTerm("ACLR", "Anterior cruciate ligament reconstruction", swap = false, capsOnly = false),
        MedTerm("ADL", "Activities of daily living", swap = false, capsOnly = false),
        MedTerm("AROM", "Active range of motion", swap = false, capsOnly = false),
        MedTerm("AS", "Ankylosing spondylitis", swap = false, capsOnly = true),
        MedTerm("B/L", "Bilateral", swap = true, capsOnly = false),
        MedTerm("c/o", "Complains of", swap = true, capsOnly = false),
        MedTerm("COPD", "Chronic obstructive pulmonary disease", swap = false, capsOnly = false),
        MedTerm("CP", "Cerebral palsy", swap = false, capsOnly = false),
        MedTerm("CP", "Cold pack", swap = false, capsOnly = false),
        MedTerm("CPM", "Continuous passive motion", swap = false, capsOnly = false),
        MedTerm("CTS", "Carpal tunnel syndrome", swap = false, capsOnly = false),
        MedTerm("CVA", "Cerebrovascular accident (stroke)", swap = false, capsOnly = false),
        MedTerm("DM", "Diabetes mellitus", swap = false, capsOnly = false),
        MedTerm("DTF", "Deep transverse friction", swap = false, capsOnly = false),
        MedTerm("DVT", "Deep vein thrombosis", swap = false, capsOnly = false),
        MedTerm("Dx", "Diagnosis", swap = true, capsOnly = false),
        MedTerm("FWB", "Full weight bearing", swap = true, capsOnly = false),
        MedTerm("Fx", "Fracture", swap = true, capsOnly = false),
        MedTerm("GBS", "Guillain–Barré syndrome", swap = false, capsOnly = false),
        MedTerm("h/o", "History of", swap = true, capsOnly = false),
        MedTerm("HEP", "Home exercise programme", swap = false, capsOnly = false),
        MedTerm("HTN", "Hypertension", swap = false, capsOnly = false),
        MedTerm("IASTM", "Instrument-assisted soft tissue mobilisation", swap = false, capsOnly = false),
        MedTerm("IFT", "Interferential therapy", swap = false, capsOnly = false),
        MedTerm("IRR", "Infrared radiation", swap = false, capsOnly = false),
        MedTerm("K/C/O", "Known case of", swap = true, capsOnly = false),
        MedTerm("LBP", "Low back pain", swap = false, capsOnly = false),
        MedTerm("Lt", "Left", swap = true, capsOnly = false),
        MedTerm("MET", "Muscle energy technique", swap = false, capsOnly = false),
        MedTerm("MFR", "Myofascial release", swap = false, capsOnly = false),
        MedTerm("MHP", "Moist heat pack", swap = false, capsOnly = false),
        MedTerm("MMT", "Manual muscle testing", swap = false, capsOnly = false),
        MedTerm("MS", "Multiple sclerosis", swap = false, capsOnly = false),
        MedTerm("NMES", "Neuromuscular electrical stimulation", swap = false, capsOnly = false),
        MedTerm("NPRS", "Numeric pain rating scale", swap = false, capsOnly = false),
        MedTerm("NWB", "Non-weight bearing", swap = true, capsOnly = false),
        MedTerm("OA", "Osteoarthritis", swap = false, capsOnly = false),
        MedTerm("PD", "Parkinson’s disease", swap = false, capsOnly = false),
        MedTerm("PFPS", "Patellofemoral pain syndrome", swap = false, capsOnly = false),
        MedTerm("PIVD", "Prolapsed intervertebral disc", swap = false, capsOnly = false),
        MedTerm("PNF", "Proprioceptive neuromuscular facilitation", swap = false, capsOnly = false),
        MedTerm("PROM", "Passive range of motion", swap = false, capsOnly = false),
        MedTerm("PWB", "Partial weight bearing", swap = true, capsOnly = false),
        MedTerm("RA", "Rheumatoid arthritis", swap = false, capsOnly = false),
        MedTerm("ROM", "Range of motion", swap = false, capsOnly = false),
        MedTerm("Rt", "Right", swap = true, capsOnly = false),
        MedTerm("Rx", "Treatment", swap = true, capsOnly = false),
        MedTerm("SCI", "Spinal cord injury", swap = false, capsOnly = false),
        MedTerm("SLR", "Straight leg raise", swap = false, capsOnly = false),
        MedTerm("STM", "Soft tissue mobilisation", swap = false, capsOnly = false),
        MedTerm("SWD", "Short wave diathermy", swap = false, capsOnly = false),
        MedTerm("TBI", "Traumatic brain injury", swap = false, capsOnly = false),
        MedTerm("TENS", "Transcutaneous electrical nerve stimulation", swap = false, capsOnly = false),
        MedTerm("THR", "Total hip replacement", swap = false, capsOnly = false),
        MedTerm("TKR", "Total knee replacement", swap = false, capsOnly = false),
        MedTerm("US", "Ultrasound therapy", swap = false, capsOnly = true),
        MedTerm("VAS", "Visual analogue scale", swap = false, capsOnly = false),
        MedTerm("VMO", "Vastus medialis oblique", swap = false, capsOnly = false),
        MedTerm("WNL", "Within normal limits", swap = true, capsOnly = false),
    )

    private const val SEPARATORS = " ,;:\n\t()"
    private const val MAX_ROWS = 5

    /** Suggestions for the word being typed at the end of [text]. */
    fun suggest(text: String): List<MedSuggestion> {
        if (text.isEmpty() || text.last() in SEPARATORS) return emptyList()
        val tokenStart = text.indexOfLast { it in SEPARATORS } + 1
        val token = text.substring(tokenStart)
        if (token.length < 2) return emptyList()
        val out = LinkedHashMap<MedTerm, MedSuggestion>()

        // 1. Short forms: "oa" -> OA. Caps-only terms (AS, US) need capitals, since "as" and "us" are words.
        for (term in all) {
            val matches = if (term.capsOnly) {
                token == token.uppercase() && term.short.startsWith(token)
            } else {
                term.short.startsWith(token, ignoreCase = true)
            }
            if (matches) out[term] = MedSuggestion(term, tokenStart, insertFor(term, typedShort = true))
        }

        // 2. Full forms: "osteo" or "anterior cruciate lig" -> the full term.
        if (token.length >= 3) {
            val phraseStart = text.indexOfLast { it in ",;:\n()" } + 1
            val wordStarts = mutableListOf<Int>()
            var i = phraseStart
            while (i < text.length) {
                if (text[i] != ' ' && (i == phraseStart || text[i - 1] == ' ')) wordStarts.add(i)
                i++
            }
            for (term in all) {
                if (term in out) continue
                var from = -1
                for (start in wordStarts) {
                    val typed = text.substring(start).replace(Regex("\\s+"), " ")
                    if (term.full.startsWith(typed, ignoreCase = true)) { from = start; break }
                }
                if (from < 0 && term.full.split(' ').any { it.startsWith(token, ignoreCase = true) }) from = tokenStart
                if (from >= 0) out[term] = MedSuggestion(term, from, insertFor(term, typedShort = false))
            }
        }
        return out.values
            .sortedWith(compareBy<MedSuggestion>({ !it.term.short.equals(token, ignoreCase = true) }, { it.term.short.length }))
            .take(MAX_ROWS)
    }

    /** The text after choosing [s]: the typed form is replaced and a space added. */
    fun apply(text: String, s: MedSuggestion): String = text.substring(0, s.replaceFrom) + s.insert + " "

    private fun insertFor(term: MedTerm, typedShort: Boolean): String = when {
        term.swap && typedShort -> term.full
        term.swap -> term.short
        else -> "${term.full} (${term.short})"
    }

    /** Extra search words: "LBP" also finds "Low back pain", and the other way round. */
    fun expandQuery(query: String): List<String> {
        val q = query.trim()
        if (q.length < 2) return listOf(q)
        val extra = all.filter { it.short.equals(q, ignoreCase = true) }.map { it.full } +
            all.filter { it.full.equals(q, ignoreCase = true) }.map { it.short }
        return listOf(q) + extra
    }
}
