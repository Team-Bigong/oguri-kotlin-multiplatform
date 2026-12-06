package com.bigong.oguri.profile

object NicknamePolicy {
    const val MIN_LENGTH: Int = 2
    const val MAX_LENGTH: Int = 20

    enum class Violation {
        LENGTH,
        CHARACTERS,
        MISSING_LETTER_OR_DIGIT,
    }

    fun normalize(input: String): String = normalizeNicknameNfc(input.trim(Char::isNicknameWhitespace))

    fun validate(normalizedNickname: String): Violation? {
        val length = normalizedNickname.indices.count { index ->
            index == 0 || !normalizedNickname[index].isLowSurrogate() || !normalizedNickname[index - 1].isHighSurrogate()
        }
        return when {
            length !in MIN_LENGTH..MAX_LENGTH -> Violation.LENGTH
            !hasOnlyNicknameCharacters(normalizedNickname) -> Violation.CHARACTERS
            normalizedNickname.all { it == ' ' || it == '_' } -> Violation.MISSING_LETTER_OR_DIGIT
            else -> null
        }
    }
}

// Unicode White_Space, also used by the database's nickname key.
private fun Char.isNicknameWhitespace(): Boolean =
    this in '\u0009'..'\u000D' || this == ' ' || this == '\u0085' || this == '\u00A0' ||
        this == '\u1680' || this in '\u2000'..'\u200A' || this in '\u2028'..'\u2029' ||
        this == '\u202F' || this == '\u205F' || this == '\u3000'

internal expect fun normalizeNicknameNfc(input: String): String

internal expect fun hasOnlyNicknameCharacters(input: String): Boolean
