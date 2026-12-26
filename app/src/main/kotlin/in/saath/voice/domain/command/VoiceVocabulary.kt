package `in`.saath.voice.domain.command

import java.text.Normalizer

/** Shared terms used by spoken requests, teaching and confirmation. */
object VoiceVocabulary {
    // The first spelling is the stable key. Each normalized spelling belongs to one family.
    // Keep distinct roles across scripts, e.g. Hindi दादा and Bengali দাদা.
    private val canonical = buildMap {
        fun family(key: String, vararg equivalents: String) {
            for (word in listOf(key) + equivalents) {
                val term = normalize(word)
                check(put(term, key) == null) { "Duplicate relationship spelling: $term" }
            }
        }

        family("son", "बेटे", "बेटा", "beta", "bete", "ছেলে", "ছেলের")
        family("daughter", "बेटी", "beti", "কন্যা", "মেয়ে")
        family("mother", "mom", "mum", "mummy", "ma", "maa", "माँ", "मां", "माता", "मम्मी", "মা", "আম্মা")
        family("father", "dad", "daddy", "papa", "papa ji", "pita", "pitaji", "baap", "baba", "babake", "babar",
            "पिता", "पिताजी", "पिता जी", "पापा", "पापा जी", "बाप", "बाबा", "বাবা", "পিতা", "বাপ", "আব্বা", "আব্বু")
        family("brother", "भाई", "bhai", "ভাই")
        family("sister", "बहन", "behen", "বোন")
        family("wife", "पत्नी", "patni", "স্ত্রী")
        family("husband", "पति", "pati", "স্বামী")
        family("friend", "मित्र", "दोस्त", "dost", "বন্ধু")
        family("student", "विद्यार्थी", "শিক্ষার্থী")

        family("दादा", "दादाजी", "ঠাকুরদা")
        family("दादी", "दादीजी", "ঠাকুমা")
        family("nana", "नाना", "नानाजी", "নানা")
        family("nani", "नानी", "नानीजी", "নানী", "নানি", "দিদা")
        family("mama", "मामा", "मामाजी", "মামা", "মামার")
        family("mami", "मामी", "মামী", "মামীর", "মামি")
        family("chacha", "kaka", "चाचा", "काका", "চাচা", "কাকা")
        family("kaki", "chachi", "काकी", "चाची", "কাকি", "কাকী", "চাচি")
        family("jeth", "जेठ", "জেঠ")
        family("jethani", "जेठानी", "জেঠানী", "জেঠানি")
        family("devar", "devr", "देवर", "দেওর", "দেবর")
        family("nanad", "ननद", "ননদ")
        family("bhabhi", "भाभी", "ভাবী", "ভাবি", "বৌদি")
        family("bhaiya", "भैया", "ভাইয়া", "দাদা")
        family("didi", "दीदी", "দিদি")
        family("bua", "buaa", "बुआ", "বুয়া", "পিসি")
    }

    @JvmField val DEFAULT_RELATIONSHIPS = canonical.keys.joinToString(",")

    // An inflection is meaningful only on a complete known term. Never stem arbitrary names.
    internal val caseMarkers = setOf("কে", "এর", "র")
    private val suffixes = listOf("কে", "য়ের", "ের", "র", "'s").map(::normalize)
    internal fun relationshipBase(term: String, keywords: Set<String>): String? {
        if (term in keywords) return term
        for (suffix in suffixes) {
            if (term.endsWith(suffix)) {
                val stem = term.dropLast(suffix.length)
                if (stem in keywords) return stem
            }
        }
        return null
    }

    internal fun relation(term: String): String {
        val normalized = normalize(term)
        val base = relationshipBase(normalized, canonical.keys) ?: return normalized
        return canonical.getValue(base)
    }
    internal fun normalize(text: String): String = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFC)

    internal val connectors = setOf("and", "or", "aur", "ar", "ya", "और", "या", "ও", "আর", "এবং", "বা")
    internal val affirmative = setOf(
        "हाँ", "हां", "जी", "ठीक है", "हाँ ठीक है", "हाँ जी", "हां जी", "haan",
        "হ্যাঁ", "ঠিক", "হ্যাঁ ঠিক", "হ্যাঁ হ্যাঁ", "yes", "yeah", "yep", "sure", "okay", "ok"
    ).mapTo(mutableSetOf(), ::normalize)
    internal val negative = setOf(
        "रुक", "रुकिए", "रुको", "रद्द", "बंद", "नहीं", "नही", "मत", "ना", "nahi", "nahin", "na", "mat",
        "থামুন", "থাম", "থামো", "বন্ধ", "বাতিল", "না", "নয়",
        "stop", "cancel", "quit", "no", "nope", "not", "don't", "dont", "never", "nah"
    ).mapTo(mutableSetOf(), ::normalize)
}
