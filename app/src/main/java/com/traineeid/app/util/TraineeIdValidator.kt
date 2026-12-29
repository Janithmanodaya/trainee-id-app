package com.traineeid.app.util

/**
 * Validates Trainee ID numbers following the format:
 * 'T' + 1 uppercase letter + 4 digits (e.g., TV2023, TN2005, TU2015).
 */
object TraineeIdValidator {

    val ID_REGEX = Regex("^T[A-Z]\\d{4}$")

    sealed class Result {
        data class Valid(val normalizedId: String) : Result()
        data class Invalid(val errorMessage: String) : Result()
    }

    fun normalize(rawInput: String): String =
        rawInput.trim().uppercase()

    fun validate(rawInput: String): Result {
        val normalized = normalize(rawInput)
        if (normalized.isEmpty()) {
            return Result.Invalid("Please enter a trainee ID number (e.g., TV2023, TN2005, TU2015).")
        }
        if (!ID_REGEX.matches(normalized)) {
            return Result.Invalid(
                "Invalid ID format. Expected T + letter + 4 digits (e.g., TV2023, TN2005, TU2015)."
            )
        }
        return Result.Valid(normalized)
    }

    fun isValid(rawInput: String): Boolean = validate(rawInput) is Result.Valid
}
