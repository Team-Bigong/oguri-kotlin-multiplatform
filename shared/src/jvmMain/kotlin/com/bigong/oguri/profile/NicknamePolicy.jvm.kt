package com.bigong.oguri.profile

import java.text.Normalizer

private val nicknameCharacters: Regex = Regex("[\\p{L}0-9 _]+")

internal actual fun normalizeNicknameNfc(input: String): String = Normalizer.normalize(input, Normalizer.Form.NFC)

internal actual fun hasOnlyNicknameCharacters(input: String): Boolean = nicknameCharacters.matches(input)
