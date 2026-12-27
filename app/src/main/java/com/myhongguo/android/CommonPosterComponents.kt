// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest

internal const val DramaPosterRatio = 7f / 10f

@Composable
internal fun PosterImage(url: String, modifier: Modifier, contentScale: ContentScale = ContentScale.Fit) {
    if (url.isNotBlank()) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
            contentDescription = null,
            modifier = modifier,
            contentScale = contentScale,
        )
    }
}

@Composable
@Suppress("UnusedParameter") // title 仅用于调用点可读性，图片本身不带 contentDescription
internal fun Cover(url: String, title: String, modifier: Modifier, contentScale: ContentScale = ContentScale.Crop) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Cream), Alignment.Center) {
        Icon(AppIcons.Movie, null, tint = Muted.copy(alpha = .45f), modifier = Modifier.size(28.dp))
        PosterImage(url, Modifier.fillMaxSize(), contentScale)
    }
}

@Composable
internal fun FailurePanel(message: String, onRetry: () -> Unit, tag: String = "retry_request") {
    Surface(color = NoticeBackground, shape = RoundedCornerShape(16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(message, modifier = Modifier.weight(1f), color = NoticeText, fontSize = 14.sp, lineHeight = 22.sp)
            TextButton(onClick = onRetry, modifier = Modifier.testTag(tag)) { Text("重试", fontSize = 14.sp) }
        }
    }
}
