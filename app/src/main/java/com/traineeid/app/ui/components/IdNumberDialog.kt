package com.traineeid.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.traineeid.app.ui.PendingPhotoCapture
import com.traineeid.app.util.ImageHelper
import com.traineeid.app.util.TraineeIdValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Popup dialog shown immediately after taking or selecting a photo.
 * Validates the Trainee ID format (e.g., TV2023, TN2005, TU2015) and shows
 * a clear error if the entered text does not match the required pattern.
 */
@Composable
fun IdNumberDialog(
    capture: PendingPhotoCapture,
    existingIds: Set<String>,
    onDismiss: () -> Unit,
    onRetake: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val context = LocalContext.current
    var idText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }

    val previewBitmap by produceState<Bitmap?>(initialValue = null, key1 = capture) {
        value = withContext(Dispatchers.IO) {
            when {
                capture.sourceFile != null -> ImageHelper.decodeOrientedBitmap(capture.sourceFile, 500)
                capture.sourceUri != null -> ImageHelper.decodeOrientedBitmap(context, capture.sourceUri, 500)
                else -> null
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    fun trySubmit() {
        when (val result = TraineeIdValidator.validate(idText)) {
            is TraineeIdValidator.Result.Valid -> {
                errorMessage = null
                onConfirm(result.normalizedId)
            }
            is TraineeIdValidator.Result.Invalid -> {
                errorMessage = result.errorMessage
            }
        }
    }

    val normalized = TraineeIdValidator.normalize(idText)
    val willOverwrite = normalized.isNotEmpty() &&
        TraineeIdValidator.isValid(normalized) &&
        existingIds.contains(normalized)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Enter Trainee ID Number",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 120.dp, height = 148.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Captured trainee photo preview",
                            modifier = Modifier.size(width = 120.dp, height = 148.dp),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Text(
                            text = "Loading...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = idText,
                    onValueChange = { newValue ->
                        val cleaned = newValue.uppercase().filter { it.isLetterOrDigit() }.take(10)
                        idText = cleaned
                        if (errorMessage != null && TraineeIdValidator.isValid(cleaned)) {
                            errorMessage = null
                        }
                    },
                    label = { Text("Trainee ID Number") },
                    placeholder = { Text("e.g., TV2023, TN2005, TU2015") },
                    singleLine = true,
                    isError = errorMessage != null,
                    trailingIcon = {
                        if (errorMessage != null) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = "Invalid format",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    supportingText = {
                        when {
                            errorMessage != null -> {
                                Text(
                                    text = errorMessage!!,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            willOverwrite -> {
                                Text(
                                    text = "$normalized already exists — saving will update its photo & ID card.",
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            else -> {
                                Text("Format: T + letter + 4 digits (TV2023, TN2005, TU2015)")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { trySubmit() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )

                Spacer(modifier = Modifier.height(2.dp))
            }
        },
        confirmButton = {
            Button(onClick = { trySubmit() }) {
                Text("Save & Generate ID")
            }
        },
        dismissButton = {
            if (capture.fromInAppCamera) {
                TextButton(onClick = onRetake) {
                    Text("Retake")
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}
