package `in`.saath.voice.domain.command

import java.text.Normalizer

/** Shared terms used by spoken requests, teaching and confirmation. */
object VoiceVocabulary {
    private val families = listOf(
        listOf("son", "बेटे", "बेटा", "beta", "bete", "ছেলে", "ছেলের"),
        listOf("daughter", "बेटी", "beti", "কন্যা", "মেয়ে"),
        listOf("mother", "माँ", "मां", "माता", "মা"),
        listOf("father", "पिता", "पिताजी", "বাবা", "পিতা"),
        listOf("brother", "भाई", "ভাই"), listOf("sister", "बहन", "বোন"),
        listOf("wife", "पत्नी", "স্ত্রী"), listOf("husband", "पति", "স্বামী"),
        listOf("friend", "मित्र", "दोस्त", "বন্ধু"), listOf("student", "শিক্ষার্থী"),
        listOf("दादा"), listOf("दादी"), listOf("नाना", "নানা"), listOf("नानी", "নানী"),
        listOf("দাদা"), listOf("দিদা"),
        listOf("mama", "মামা", "মামা", "মামা", "মামার"),
        listOf("mami", "মামী", "মামীর"),
        listOf("chacha", "চাچا", "চাচা", "চাচা"),
        listOf("kaka", "কাকা", "কাকা"),
        listOf("kaki", "কাকি", "কাকি"),
        listOf("jeth", "জেঠ", "জেঠ"),
        listOf("jethani", "জেঠানী", "জেঠানী"),
        listOf("devar", "দেওর", "দেওর"),
        listOf("devr", "দেবর", "দেবর"),
        listOf("nanad", "ননদ", "ননদ"),
        listOf("bhabhi", "ভাবী", "ভাবী"),
        listOf("bhaiya", "ভাইয়া", "ভাইয়া"),
        listOf("didi", "দিদি", "দিদি"),
        listOf("bua", "বুয়া", "বুয়া"),
        listOf("buaa", "বুয়া", "বুয়া"),
        listOf("nana", "নানা", "নানা"),
        listOf("nani", "নানী", "নানী"),
        listOf("baap", "বাবা", "বাবা"),
        listOf("maa", "মা", "মা")
    )
    @JvmField val DEFAULT_RELATIONSHIPS = families.flatten().joinToString(",")
    private val canonical = families.flatMap { family -> family.map { normalize(it) to family.first() } }.toMap()
    internal fun relation(term: String) = canonical[term] ?: canonical[term.removeSuffix("কে")] ?: term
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
