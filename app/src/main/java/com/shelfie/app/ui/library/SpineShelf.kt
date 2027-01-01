package com.shelfie.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shelfie.app.R
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.SpineStyle
import com.shelfie.app.ui.components.BookCoverThumbnail

private val WoodBoardTop = Color(0xFF8B5E3C)
private val WoodBoardBottom = Color(0xFF5A3A22)
private val ShelfBackPanel = Color(0xFF3B2A1E)

/** Books standing on a wooden shelf board: a colored spine followed by an angled 3D front cover. */
@Composable
fun SpineShelfRow(books: List<Book>, onBookClick: (Long) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                .background(ShelfBackPanel)
                .padding(top = 10.dp, start = 8.dp, end = 8.dp)
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth()
            ) {
                items(books, key = { it.id }) { book ->
                    SpineWithCover(book = book, onClick = { onBookClick(book.id) })
                }
            }
        }
        Box(
            modifier =
            Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
                .background(Brush.verticalGradient(listOf(WoodBoardTop, WoodBoardBottom)))
        )
    }
}

@Composable
private fun SpineWithCover(book: Book, onClick: () -> Unit) {
    val seed = remember(book.id, book.title) { "${book.id}:${book.title}" }
    val widthDp = remember(seed) { SpineStyle.widthDp(seed).dp }
    val heightDp = remember(seed) { SpineStyle.heightDp(seed).dp }
    val isWishlist = book.status == BookStatus.WISHLIST

    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        BookSpine(book = book, seed = seed, width = widthDp, height = heightDp, isWishlist = isWishlist)
        AngledCover(book = book, height = heightDp, isWishlist = isWishlist)
    }
}

@Composable
private fun BookSpine(book: Book, seed: String, width: Dp, height: Dp, isWishlist: Boolean) {
    val spineRgb = remember(book.coverColorRgb, seed) { SpineStyle.spineColorRgb(book.coverColorRgb, seed) }
    val spineColor = Color(0xFF000000.toInt() or spineRgb)
    val textColor = Color(0xFF000000.toInt() or SpineStyle.contrastingTextRgb(spineRgb))
    val shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
    val dashColor = textColor.copy(alpha = 0.8f)
    val density = LocalDensity.current

    Box(
        modifier =
        Modifier
            .size(width = width, height = height)
            .alpha(if (isWishlist) 0.72f else 1f)
            .clip(shape)
            .background(spineColor)
            .drawBehind {
                // Cylindrical shading: darker edges, light center highlight.
                drawRect(
                    brush =
                    Brush.horizontalGradient(
                        listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent, Color.Black.copy(alpha = 0.22f))
                    )
                )
                // Top and bottom decorative bands.
                val band = with(density) { 2.dp.toPx() }
                val inset = with(density) { 8.dp.toPx() }
                drawRect(textColor.copy(alpha = 0.35f), Offset(0f, inset), Size(size.width, band))
                drawRect(textColor.copy(alpha = 0.35f), Offset(0f, size.height - inset - band), Size(size.width, band))
                if (isWishlist) {
                    drawRoundRect(
                        color = dashColor,
                        style =
                        Stroke(
                            width = with(density) { 1.5.dp.toPx() },
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                        )
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.rotatedVertical().rotate(-90f).padding(horizontal = 14.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = book.title,
                color = textColor,
                fontSize = 10.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (book.author.isNotBlank()) {
                Text(
                    text = book.author,
                    color = textColor.copy(alpha = 0.85f),
                    fontSize = 8.sp,
                    lineHeight = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (isWishlist) {
            Icon(
                imageVector = Icons.Outlined.Bookmark,
                contentDescription = stringResource(R.string.shelf_wishlist_badge_cd),
                tint = textColor,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 1.dp).size(12.dp)
            )
        }
    }
}

@Composable
private fun AngledCover(book: Book, height: Dp, isWishlist: Boolean) {
    val coverHeight = height - 6.dp
    val coverWidth = coverHeight * 0.64f
    Box(
        modifier =
        Modifier
            .width(coverWidth * 0.82f)
            .height(coverHeight)
            .alpha(if (isWishlist) 0.72f else 1f)
    ) {
        Box(
            modifier =
            Modifier
                .fillMaxHeight()
                .width(coverWidth)
                .graphicsLayer {
                    rotationY = -32f
                    cameraDistance = 14f * density
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }.shadow(3.dp, RoundedCornerShape(2.dp))
        ) {
            BookCoverThumbnail(
                title = book.title,
                coverUrl = book.coverUrl,
                width = coverWidth,
                height = coverHeight,
                cornerRadius = 2.dp
            )
            // Page edge strip on the free side of the cover.
            Box(
                modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(2.dp)
                    .background(Color(0xFFF2EBDD))
            )
        }
    }
}

private fun Modifier.rotatedVertical(): Modifier = layout { measurable, constraints ->
    val placeable =
        measurable.measure(
            androidx.compose.ui.unit.Constraints(
                minWidth = 0,
                maxWidth = constraints.maxHeight,
                minHeight = 0,
                maxHeight = constraints.maxWidth
            )
        )
    layout(placeable.height, placeable.width) {
        placeable.place(
            x = -(placeable.width / 2 - placeable.height / 2),
            y = -(placeable.height / 2 - placeable.width / 2)
        )
    }
}
