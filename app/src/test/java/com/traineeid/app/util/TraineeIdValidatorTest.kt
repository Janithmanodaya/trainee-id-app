package com.traineeid.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TraineeIdValidatorTest {

    @Test
    fun acceptsValidTraineeIdFormats() {
        val validIds = listOf("TV2023", "TN2005", "TU2015", "TA0001", "TZ9999", "tv2023", "  tn2005 ")
        validIds.forEach { input ->
            val result = TraineeIdValidator.validate(input)
            assertTrue("Expected '$input' to be valid", result is TraineeIdValidator.Result.Valid)
        }
        assertEquals(
            TraineeIdValidator.Result.Valid("TV2023"),
            TraineeIdValidator.validate(" tv2023 ")
        )
    }

    @Test
    fun rejectsInvalidTraineeIdFormats() {
        val invalidIds = listOf(
            "",
            "   ",
            "2023",
            "T2023",
            "TV202",
            "TV20234",
            "AB2023",
            "TV20A3",
            "TV-2023",
            "TV 2023"
        )
        invalidIds.forEach { input ->
            assertFalse("Expected '$input' to be invalid", TraineeIdValidator.isValid(input))
            val result = TraineeIdValidator.validate(input)
            assertTrue(result is TraineeIdValidator.Result.Invalid)
        }
    }
}
