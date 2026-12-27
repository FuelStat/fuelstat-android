package org.fuelstat.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import org.fuelstat.core.ImageCacheKey

/**
 * Photo from the API. [url] is absolute ([org.fuelstat.core.api.FuelstatApi.resolveUrl]). Decorative by default:
 * the name of the vehicle or account always stands next to it.
 */
@Composable
fun ApiPhoto(
    url: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
) {
    // The signature in the address changes daily, the file name does not.
    val cacheKey = ImageCacheKey.key(url)
    val request = ImageRequest.Builder(LocalContext.current)
        .data(url)
        .memoryCacheKey(cacheKey)
        .diskCacheKey(cacheKey)
        .build()
    AsyncImage(model = request, contentDescription = contentDescription, contentScale = contentScale, modifier = modifier)
}
