package com.bigong.oguri.profile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NicknamePolicyTest {
    @Test
    fun normalizesBeforeValidation() {
        val nickname = NicknamePolicy.normalize("\u0085\u3000오구리  _12\u00A0")
        assertEquals("오구리  _12", nickname)
        assertNull(NicknamePolicy.validate(nickname))
    }

    @Test
    fun countsSupplementaryLettersAsOneCharacter() {
        assertEquals(NicknamePolicy.Violation.LENGTH, NicknamePolicy.validate("𠮷"))
        assertNull(NicknamePolicy.validate("𠮷".repeat(20)))
        assertEquals(NicknamePolicy.Violation.LENGTH, NicknamePolicy.validate("𠮷".repeat(21)))
    }

    @Test
    fun reportsWhyNicknameIsRejected() {
        assertEquals(NicknamePolicy.Violation.LENGTH, NicknamePolicy.validate(NicknamePolicy.normalize("  ")))
        assertEquals(NicknamePolicy.Violation.CHARACTERS, NicknamePolicy.validate("오구리✈️"))
        assertEquals(NicknamePolicy.Violation.CHARACTERS, NicknamePolicy.validate("오\t구리"))
        assertEquals(NicknamePolicy.Violation.MISSING_LETTER_OR_DIGIT, NicknamePolicy.validate("_ _"))
        assertNull(NicknamePolicy.validate("東京 たび_2"))
    }
}
