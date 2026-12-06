package com.bigong.oguri.profile

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.*

@OptIn(ExperimentalForeignApi::class)
private val nicknameCharacters = NSRegularExpression(
    pattern = "\\A[\\p{L}0-9 _]+\\z",
    options = 0u,
    error = null,
)

@OptIn(BetaInteropApi::class)
internal actual fun normalizeNicknameNfc(input: String): String =
    NSString.create(string = input).precomposedStringWithCanonicalMapping

@OptIn(ExperimentalForeignApi::class)
internal actual fun hasOnlyNicknameCharacters(input: String): Boolean =
    nicknameCharacters.numberOfMatchesInString(input, 0u, NSMakeRange(0u, input.length.toULong())) == 1uL
