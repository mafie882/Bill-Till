package com.billtill.app.ui.common

import com.billtill.app.R
import com.billtill.app.i18n.str
import com.billtill.app.util.ProductPhotos
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize

/**
 * Shows a photo stored on disk by [ImageStore], or a placeholder icon when
 * there isn't one or it can't be read. The photo is loaded in the background
 * at the size of this box, so [modifier] must give the box a size.
 */
@Composable
fun LocalProductImage(path: String?, modifier: Modifier = Modifier) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var bitmap by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    var missing by remember(path) { mutableStateOf(path.isNullOrBlank()) }

    LaunchedEffect(path, size) {
        if (path.isNullOrBlank() || size.width == 0 || size.height == 0) return@LaunchedEffect
        val loaded = ProductPhotos.load(path, size.width, size.height)?.asImageBitmap()
        bitmap = loaded
        missing = loaded == null
    }

    Box(modifier.onSizeChanged { size = it }, contentAlignment = Alignment.Center) {
        val photo = bitmap
        if (photo != null) {
            Image(
                bitmap = photo,
                contentDescription = str(R.string.product_photo),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else if (missing) {
            Icon(
                Icons.Default.Inventory2,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
