package com.kkats.bharatroads.data

import java.util.Locale

data class IndianLanguage(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val osmKey: String,
    val ttsTag: String,
    val searchPlaceholder: String = "Search places in India...",
    val startNavigationLabel: String = "Start",
    val stopNavigationLabel: String = "Stop"
) {
    fun toLocale(): Locale = Locale.forLanguageTag(ttsTag)
}

object BharatLanguages {
    val all: List<IndianLanguage> = listOf(
        IndianLanguage("en", "English (India)", "English", "name:en", "en-IN", "Search places in India...", "Start", "Stop"),
        IndianLanguage("ta", "Tamil", "\u0BA4\u0BAE\u0BBF\u0BB4\u0BCD", "name:ta", "ta-IN", "\u0B87\u0BA8\u0BCD\u0BA4\u0BBF\u0BAF\u0BBE\u0BB5\u0BBF\u0BB2\u0BCD \u0B87\u0B9F\u0B99\u0BCD\u0B95\u0BB3\u0BC8\u0BA4\u0BCD \u0BA4\u0BC7\u0B9F\u0BC1\u0B95...", "\u0BA4\u0BCA\u0B9F\u0B99\u0BCD\u0B95\u0BC1", "\u0BA8\u0BBF\u0BB1\u0BC1\u0BA4\u0BCD\u0BA4\u0BC1"),
        IndianLanguage("hi", "Hindi", "\u0939\u093F\u0928\u094D\u0926\u0940", "name:hi", "hi-IN", "\u092D\u093E\u0930\u0924 \u092E\u0947\u0902 \u0938\u094D\u0925\u093E\u0928 \u0916\u094B\u091C\u0947\u0902...", "\u0936\u0941\u0930\u0942 \u0915\u0930\u0947\u0902", "\u0930\u094B\u0915\u0947\u0902"),
        IndianLanguage("te", "Telugu", "\u0C24\u0C46\u0C32\u0C41\u0C17\u0C41", "name:te", "te-IN", "\u0C2D\u0C3E\u0C30\u0C24\u0C4D\u200C\u0C32\u0C4B \u0C2A\u0C4D\u0C30\u0C26\u0C47\u0C36\u0C3E\u0C32\u0C41 \u0C35\u0C46\u0C24\u0C15\u0C02\u0C21\u0C3F...", "\u0C2A\u0C4D\u0C30\u0C3E\u0C30\u0C02\u0C2D\u0C3F\u0C02\u0C1A\u0C41", "\u0C06\u0C2A\u0C41"),
        IndianLanguage("ml", "Malayalam", "\u0D2E\u0D32\u0D2F\u0D3E\u0D33\u0D02", "name:ml", "ml-IN", "\u0D07\u0D28\u0D4D\u0D24\u0D4D\u0D2F\u0D2F\u0D3F\u0D7D \u0D38\u0D4D\u0D25\u0D32\u0D19\u0D4D\u0D19\u0D7E \u0D24\u0D3F\u0D30\u0D2F\u0D41\u0D15...", "\u0D06\u0D30\u0D02\u0D2D\u0D3F\u0D15\u0D4D\u0D15\u0D41\u0D15", "\u0D28\u0D3F\u0D7C\u0D24\u0D4D\u0D24\u0D41\u0D15"),
        IndianLanguage("kn", "Kannada", "\u0C95\u0CA8\u0CCD\u0CA8\u0CA1", "name:kn", "kn-IN", "\u0CAD\u0CBE\u0CB0\u0CA4\u0CA6\u0CB2\u0CCD\u0CB2\u0CBF \u0CB8\u0CCD\u0CA5\u0CB3\u0C97\u0CB3\u0CA8\u0CCD\u0CA8\u0CC1 \u0CB9\u0CC1\u0CA1\u0CC1\u0C95\u0CBF...", "\u0CAA\u0CCD\u0CB0\u0CBE\u0CB0\u0C82\u0CAD\u0CBF\u0CB8\u0CBF", "\u0CA8\u0CBF\u0CB2\u0CCD\u0CB2\u0CBF\u0CB8\u0CBF"),
        IndianLanguage("ur", "Urdu", "\u0627\u0631\u062F\u0648", "name:ur", "ur-IN"),
        IndianLanguage("raj", "Rajasthani", "\u0930\u093E\u091C\u0938\u094D\u0925\u093E\u0928\u0940", "name:raj", "hi-IN"),
        IndianLanguage("mr", "Marathi", "\u092E\u0930\u093E\u0920\u0940", "name:mr", "mr-IN"),
        IndianLanguage("gu", "Gujarati", "\u0A97\u0AC1\u0A9C\u0AB0\u0ABE\u0AA4\u0AC0", "name:gu", "gu-IN"),
        IndianLanguage("bn", "Bengali", "\u09AC\u09BE\u0982\u09B2\u09BE", "name:bn", "bn-IN"),
        IndianLanguage("pa", "Punjabi", "\u0A2A\u0A70\u0A1C\u0A3E\u0A2C\u0A40", "name:pa", "pa-IN"),
        IndianLanguage("or", "Odia", "\u0B13\u0B21\u0B3C\u0B3F\u0B06", "name:or", "or-IN"),
        IndianLanguage("as", "Assamese", "\u0985\u09B8\u09AE\u09C0\u09AF\u09BC\u09BE", "name:as", "as-IN"),
        IndianLanguage("ks", "Kashmiri", "\u06A9\u0672\u0634\u064F\u0631", "name:ks", "ur-IN"),
        IndianLanguage("kok", "Konkani", "\u0915\u094B\u0902\u0915\u0923\u0940", "name:kok", "mr-IN"),
        IndianLanguage("ne", "Nepali", "\u0928\u0947\u092A\u093E\u0932\u0940", "name:ne", "ne-NP"),
        IndianLanguage("sa", "Sanskrit", "\u0938\u0902\u0938\u094D\u0915\u0943\u0924\u092E\u094D", "name:sa", "hi-IN"),
        IndianLanguage("sd", "Sindhi", "\u0633\u0646\u068C\u064A", "name:sd", "hi-IN"),
        IndianLanguage("mai", "Maithili", "\u092E\u0948\u0925\u093F\u0932\u0940", "name:mai", "hi-IN"),
        IndianLanguage("doi", "Dogri", "\u0921\u094B\u0917\u0930\u0940", "name:doi", "hi-IN"),
        IndianLanguage("brx", "Bodo", "\u092C\u0930\u093C'", "name:brx", "hi-IN"),
        IndianLanguage("sat", "Santali", "Santali", "name:sat", "hi-IN"),
        IndianLanguage("mni", "Manipuri (Meitei)", "Meitei", "name:mni", "en-IN")
    )

    fun findByCode(code: String?): IndianLanguage {
        return all.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: all.first()
    }
}