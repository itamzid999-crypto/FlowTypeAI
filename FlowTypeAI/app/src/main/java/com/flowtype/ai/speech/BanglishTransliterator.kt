
package com.flowtype.ai.speech

/**
 * Bengali to Banglish phonetic transliterator.
 * Preserves English words and does not translate meaning.
 */
object BanglishTransliterator {

    private val vowels = mapOf(
        'অ' to "o", 'আ' to "a", 'ই' to "i", 'ঈ' to "ee",
        'উ' to "u", 'ঊ' to "oo", 'ঋ' to "ri", 'এ' to "e",
        'ঐ' to "oi", 'ও' to "o", 'ঔ' to "ou"
    )

    private val vowelSigns = mapOf(
        'া' to "a", 'ি' to "i", 'ী' to "ee", 'ু' to "u",
        'ূ' to "oo", 'ৃ' to "ri", 'ে' to "e", 'ৈ' to "oi",
        'ো' to "o", 'ৌ' to "ou"
    )

    private val consonants = mapOf(
        'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng",
        'চ' to "ch", 'ছ' to "chh", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "n",
        'ট' to "t", 'ঠ' to "th", 'ড' to "d", 'ঢ' to "dh", 'ণ' to "n",
        'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n",
        'প' to "p", 'ফ' to "f", 'ব' to "b", 'ভ' to "bh", 'ম' to "m",
        'য' to "j", 'র' to "r", 'ল' to "l", 'শ' to "sh", 'ষ' to "sh",
        'স' to "s", 'হ' to "h",
        'ড়' to "r", 'ঢ়' to "rh", 'য়' to "y",
        'ৎ' to "t", 'ং' to "ng", 'ঃ' to "h", 'ঁ' to "n"
    )

    private val digits = mapOf(
        '০' to '0', '১' to '1', '২' to '2', '৩' to '3',
        '৪' to '4', '৫' to '5', '৬' to '6', '৭' to '7',
        '৮' to '8', '৯' to '9'
    )

    private val wordOverrides = mapOf(
        "আমি" to "ami",
        "তুমি" to "tumi",
        "আপনি" to "apni",
        "কেমন" to "kemon",
        "আছেন" to "achen",
        "আছো" to "acho",
        "আছি" to "achi",
        "ভালো" to "bhalo",
        "খুব" to "khub",
        "এখন" to "ekhon",
        "আজকে" to "ajke",
        "আজ" to "aj",
        "কালকে" to "kalke",
        "হবে" to "hobe",
        "করবো" to "korbo",
        "করতে" to "korte",
        "পারি" to "pari",
        "পারবো" to "parbo",
        "হ্যাঁ" to "hya",
        "না" to "na",
        "আর" to "ar",
        "কিন্তু" to "kintu",
        "একটু" to "ektu",
        "অনেক" to "onek",
        "ধন্যবাদ" to "dhonnobad",
        "বাড়ি" to "bari",
        "বাসা" to "basha",
        "মিটিং" to "meeting",
        "অফিস" to "office"
    )

    fun transliterate(input: String): String {
        if (input.isBlank()) return input

        val tokenRegex = Regex("([\\u0980-\\u09FF]+)")

        return tokenRegex.replace(input) { match ->
            val word = match.value
            wordOverrides[word] ?: transliterateWord(word)
        }
    }

    private fun transliterateWord(word: String): String {
        val result = StringBuilder(word.length * 2)
        var i = 0

        while (i < word.length) {
            val ch = word[i]
            val next = word.getOrNull(i + 1)

            when {
                vowels.containsKey(ch) -> {
                    result.append(vowels[ch])
                }

                digits.containsKey(ch) -> {
                    result.append(digits[ch])
                }

                ch == '।' -> {
                    result.append('.')
                }

                ch == '্' -> {
                    // Virama suppresses inherent vowel.
                }

                consonants.containsKey(ch) -> {
                    result.append(consonants[ch])

                    when {
                        next != null && vowelSigns.containsKey(next) -> {
                            result.append(vowelSigns[next])
                            i++
                        }

                        next == '্' -> {
                            i++
                        }

                        next != null && consonants.containsKey(next) -> {
                            result.append('o')
                        }
                    }
                }

                vowelSigns.containsKey(ch) -> {
                    result.append(vowelSigns[ch])
                }

                else -> {
                    result.append(ch)
                }
            }

            i++
        }

        return result.toString()
    }
}
