package com.openpos.app.ui.common

import com.openpos.app.R
import com.openpos.app.i18n.str
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale

/**
 * Shows a photo stored on disk by [ImageStore], or a placeholder icon
 * when there isn't one. No network, no image-loading library needed for
 * a handful of small product photos read straight off local storage.
 */
@Composable
fun LocalProductImage(path: String?, modifier: Modifier = Modifier) {
    val bitmap = remember(path) {
        path?.let {
            try {
                BitmapFactory.decodeFile(it)?.asImageBitmap()
            } catch (e: Exception) {
                null
            }
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = str(R.string.product_photo),
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Default.Inventory2,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
