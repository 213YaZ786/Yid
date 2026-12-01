package com.yid.app.feature.search

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBarState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * requests.md point 32: Search's top row folds only when its page scrolls. SearchScreen builds
 * `enterAlwaysScrollBehavior(canScroll = { listState.canScrollForward || listState.canScrollBackward })` on the result
 * list's own state; a short list leaves heightOffset at 0 after a swipe up, a long one moves it below 0. The behaviour is
 * built in a composition as the screen builds it and handed to the list through nestedScroll, then driven by a real swipe.
 * Material's EnterAlwaysScrollBehavior (its onPreScroll and canScroll):
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AppBar.kt#enterAlwaysScrollBehavior
 * and the local-test recipe https://developer.android.com/training/testing/local-tests
 * not ported: onPostScroll and onPostFling (the content offset and the settle animation do not decide who gets the
 * scroll), isPinned, snapAnimationSpec and flingAnimationSpec (the defaults).
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class SearchCanScrollTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    // A bar of 100 px measured: the limit a measured bar gives, so a drag that the bar takes moves heightOffset.
    private fun heightOffsetAfterSwipe(rows: Int): Float {
        val state = TopAppBarState(initialHeightOffsetLimit = -100f, initialHeightOffset = 0f, initialContentOffset = 0f)
        lateinit var behavior: TopAppBarScrollBehavior
        compose.setContent {
            val listState = rememberLazyListState()
            behavior = TopAppBarDefaults.enterAlwaysScrollBehavior(
                state,
                canScroll = { listState.canScrollForward || listState.canScrollBackward }
            )
            Box(Modifier.fillMaxSize().nestedScroll(behavior.nestedScrollConnection)) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize().testTag("results")) {
                    items((0 until rows).toList()) { Box(Modifier.fillMaxWidth().height(48.dp)) }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("results").performTouchInput { swipeUp() }
        compose.waitForIdle()
        return state.heightOffset
    }

    @Test
    fun shortListDoesNotFold() = assertEquals(0f, heightOffsetAfterSwipe(rows = 2), 0f)

    @Test
    fun longListFolds() = assertTrue(heightOffsetAfterSwipe(rows = 200) < 0f)
}
