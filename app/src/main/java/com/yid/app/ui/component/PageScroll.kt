package com.yid.app.ui.component

import androidx.compose.foundation.gestures.ScrollableState

/**
 * The canScroll of Material 3's top bar scroll behaviours (its connection ignores a scroll when this
 * answers false): a page that fits stays still under a drag, so the top row is not folded away over
 * nothing. [state] is the scroll state the page really scrolls with, read at each drag, never captured.
 * Ported from https://raw.githubusercontent.com/213YaZ786/LinkedOut/main/app/src/main/java/com/linkedout/app/ui/component/PageScroll.kt#pageCanScroll
 */
internal fun pageCanScroll(state: ScrollableState): Boolean = state.canScrollForward || state.canScrollBackward
