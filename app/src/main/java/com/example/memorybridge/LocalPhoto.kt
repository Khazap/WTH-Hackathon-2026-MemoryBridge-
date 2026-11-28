package com.example.memorybridge

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun persistLocalPhoto(context: Context, uri: Uri): String {
    try {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (_: SecurityException) {
        // The system Photo Picker may grant durable access without a persistable document flag.
    }
    return uri.toString()
}

@Composable
fun LocalPhoto(uriText: String?, description: String, modifier: Modifier = Modifier) {
    if (uriText.isNullOrBlank()) return
    val context = LocalContext.current
    val bitmap by produceState<android.graphics.Bitmap?>(null, uriText) {
        value = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(Uri.parse(uriText))?.use(BitmapFactory::decodeStream)
            } catch (_: Exception) {
                null
            }
        }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image.asImageBitmap(),
            contentDescription = description,
            contentScale = ContentScale.Crop,
            modifier = modifier.fillMaxWidth().height(190.dp)
        )
    } else {
        Text("Photo is unavailable on this device.")
    }
}
