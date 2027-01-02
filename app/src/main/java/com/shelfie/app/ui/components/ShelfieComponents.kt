package com.shelfie.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import kotlin.math.abs

private val spinePalette =
    listOf(
        Color(0xFF7D3224) to Color(0xFFA84C38),
        Color(0xFF2E5443) to Color(0xFF477861),
        Color(0xFF5D4037) to Color(0xFF845F53),
        Color(0xFF334E68) to Color(0xFF4D6F8F),
        Color(0xFF785121) to Color(0xFFA37235),
        Color(0xFF5A3E5C) to Color(0xFF7F5C82)
    )

@Composable
fun BookCoverThumbnail(
    title: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    width: Dp = 56.dp,
    height: Dp = 84.dp,
    cornerRadius: Dp = 8.dp
) {
    BookCoverFill(
        title = title,
        coverUrl = coverUrl,
        modifier = modifier.size(width = width, height = height),
        cornerRadius = cornerRadius
    )
}

@Composable
private fun BookCoverFill(title: String, coverUrl: String?, modifier: Modifier = Modifier, cornerRadius: Dp = 8.dp) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier.clip(shape)
    ) {
        if (!coverUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = coverUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = { BookCoverPlaceholder(title = title) },
                error = { BookCoverPlaceholder(title = title) }
            )
        } else {
            BookCoverPlaceholder(title = title)
        }
    }
}

@Composable
private fun BookCoverPlaceholder(title: String) {
    val colorIndex = abs(title.hashCode()) % spinePalette.size
    val (startColor, endColor) = spinePalette[colorIndex]
    Box(
        modifier =
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(startColor, endColor)))
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = title.trim().take(24),
                style =
                MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Medium
                ),
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {}
) {
    Column(
        modifier =
        modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        actions()
    }
}
