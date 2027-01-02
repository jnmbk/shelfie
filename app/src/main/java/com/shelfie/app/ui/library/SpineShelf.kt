package com.shelfie.app.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shelfie.app.R
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.SpineStyle

private val WoodBoardTop = Color(0xFF8B5E3C)
private val WoodBoardBottom = Color(0xFF5A3A22)
private val ShelfBackPanel = Color(0xFF3B2A1E)

/** Books standing tightly side-by-side on a 2D wooden shelf, showing only their spines. */
@Composable
fun SpineShelfRow(
    books: List<Book>,
    isSelectionMode: Boolean,
    selectedBookIds: Set<Long>,
    onBookClick: (Long) -> Unit,
    onBookLongClick: (Long) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                .background(ShelfBackPanel)
                .padding(top = 8.dp, start = 6.dp, end = 6.dp)
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth()
            ) {
                items(books, key = { it.id }) { book ->
                    SpineBookItem(
                        book = book,
                        isSelectionMode = isSelectionMode,
                        isSelected = book.id in selectedBookIds,
                        onClick = { onBookClick(book.id) },
                        onLongClick = { onBookLongClick(book.id) }
                    )
                }
            }
        }
        Box(
            modifier =
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
                .background(Brush.verticalGradient(listOf(WoodBoardTop, WoodBoardBottom)))
        )
    }
}

@Composable
private fun SpineBookItem(
    book: Book,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val seed = remember(book.id, book.title) { "${book.id}:${book.title}" }
    val widthDp = remember(seed) { SpineStyle.widthDp(seed).dp }
    val heightDp = remember(seed) { SpineStyle.heightDp(seed).dp }
    val isWishlist = book.status == BookStatus.WISHLIST

    BookSpine(
        book = book,
        seed = seed,
        width = widthDp,
        height = heightDp,
        isWishlist = isWishlist,
        isSelectionMode = isSelectionMode,
        isSelected = isSelected,
        onClick = onClick,
        onLongClick = onLongClick
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookSpine(
    book: Book,
    seed: String,
    width: Dp,
    height: Dp,
    isWishlist: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val spineRgb = remember(book.coverColorRgb, seed) { SpineStyle.spineColorRgb(book.coverColorRgb, seed) }
    val spineColor = Color(0xFF000000.toInt() or spineRgb)
    val textColor = Color(0xFF000000.toInt() or SpineStyle.contrastingTextRgb(spineRgb))
    val shape = RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)
    val dashColor = textColor.copy(alpha = 0.8f)
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val selectionBorderColor = MaterialTheme.colorScheme.primary

    Box(
        modifier =
        Modifier
            .size(width = width, height = height)
            .alpha(
                when {
                    isSelectionMode && !isSelected -> 0.55f
                    isWishlist -> 0.78f
                    else -> 1f
                }
            ).clip(shape)
            .background(spineColor)
            .then(
                if (isSelectionMode && isSelected) {
                    Modifier.border(BorderStroke(2.dp, selectionBorderColor), shape)
                } else {
                    Modifier
                }
            ).combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            ).drawBehind {
                // Crisp 2D edge lines so neighboring spines of similar color stay clearly separated.
                val edgePx = with(density) { 1.dp.toPx() }
                drawRect(Color.White.copy(alpha = 0.14f), Offset.Zero, Size(edgePx, size.height))
                drawRect(
                    Color.Black.copy(alpha = 0.22f),
                    Offset(size.width - edgePx, 0f),
                    Size(edgePx, size.height)
                )
                // Thin decorative bands near top and bottom.
                val band = with(density) { 1.5.dp.toPx() }
                val inset = with(density) { 6.dp.toPx() }
                drawRect(textColor.copy(alpha = 0.30f), Offset(0f, inset), Size(size.width, band))
                drawRect(
                    textColor.copy(alpha = 0.30f),
                    Offset(0f, size.height - inset - band),
                    Size(size.width, band)
                )
                if (isWishlist) {
                    drawRoundRect(
                        color = dashColor,
                        style =
                        Stroke(
                            width = with(density) { 1.2.dp.toPx() },
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                        )
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val topPadding = if (isSelectionMode && isSelected) {
            18.dp
        } else if (isWishlist) {
            16.dp
        } else {
            9.dp
        }
        Column(
            modifier =
            Modifier
                .rotatedVertical()
                .rotate(-90f)
                .padding(start = 9.dp, end = topPadding),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = book.title,
                color = textColor,
                fontSize = 9.5.sp,
                lineHeight = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (book.author.isNotBlank()) {
                Text(
                    text = book.author,
                    color = textColor.copy(alpha = 0.85f),
                    fontSize = 7.5.sp,
                    lineHeight = 8.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (isSelectionMode && isSelected) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 2.dp).size(15.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        } else if (isWishlist) {
            Icon(
                imageVector = Icons.Outlined.Bookmark,
                contentDescription = stringResource(R.string.shelf_wishlist_badge_cd),
                tint = textColor,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 1.dp).size(11.dp)
            )
        }
    }
}

private fun Modifier.rotatedVertical(): Modifier = layout { measurable, constraints ->
    val placeable =
        measurable.measure(
            Constraints(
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
