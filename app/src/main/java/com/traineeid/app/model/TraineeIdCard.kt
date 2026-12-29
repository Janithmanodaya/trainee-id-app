package com.traineeid.app.model

import java.io.File

data class TraineeIdCard(
    val idNumber: String,
    val photoFile: File,
    val cardFile: File,
    val createdAtMillis: Long
)
