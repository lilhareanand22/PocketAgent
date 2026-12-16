package com.example.pocketagent.presentation.chat

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState

/**
 * Shows the bottom of item [index], even when it is taller than the list. A huge `scrollOffset`
 * in `scrollToItem` did not do this on a device (the item's top stayed at the top), so the
 * hidden part is measured and scrolled exactly.
 */
internal suspend fun LazyListState.scrollToBottomOf(index: Int) {
    scrollToItem(index) // Measures the list again, so layoutInfo below is current.
    val info = layoutInfo
    val item = info.visibleItemsInfo.lastOrNull { it.index == index } ?: return
    val visibleEnd = info.viewportEndOffset - info.afterContentPadding
    val hidden = item.offset + item.size - visibleEnd
    // The bottom content padding is scrolled into view too, as at the end of the list.
    if (hidden > 0) scrollBy((hidden + info.afterContentPadding).toFloat())
}
