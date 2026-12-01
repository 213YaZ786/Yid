package com.yid.app.ui.component

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File

/**
 * requests.md point 30: the dialogs that destroy something refuse taps under another app's window. The kit's
 * ZoneAlertDialog sets `filterTouchesWhenObscured` on its window's decor view when `refuseObscuredTaps` is on, the way
 * Android documents it for a view that must not take a touch drawn through another window
 * (https://developer.android.com/reference/android/view/View#setFilterTouchesWhenObscured(boolean)); the window is read
 * from Robolectric's latest dialog (https://raw.githubusercontent.com/robolectric/robolectric/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowDialog.java#getLatestDialog).
 * The three dangerous dialogs, Unfollow (FeedScreen), Delete folder (FoldersScreen) and Clear saved posts
 * (SettingsScreen), are checked at their call: each ZoneAlertDialog( block of those files sets the flag.
 * not ported: ShadowDialog's other helpers (shown dialogs list, clearing), the screens' view models (a call is read, not run).
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class ObscuredTapsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun obscuredFiltered(refuse: Boolean): Boolean {
        compose.setContent {
            ZoneAlertDialog(
                onDismissRequest = {},
                refuseObscuredTaps = refuse,
                title = { Text("Delete?") },
                confirmButton = { Text("Delete") }
            )
        }
        compose.waitForIdle()
        return ShadowDialog.getLatestDialog().window!!.decorView.filterTouchesWhenObscured
    }

    @Test
    fun dangerousDialogFilters() = assertTrue(obscuredFiltered(refuse = true))

    @Test
    fun plainDialogDoesNot() = assertFalse(obscuredFiltered(refuse = false))

    private fun block(path: String, after: String): String {
        val text = File("src/main/java/com/yid/app/$path").readText()
        val start = text.indexOf(after)
        assertTrue("$after not found in $path", start >= 0)
        val call = text.indexOf("ZoneAlertDialog(", start)
        return text.substring(call, call + 200)
    }

    @Test
    fun theThreeDestructiveCallsRefuse() {
        assertTrue(block("feature/feed/FeedScreen.kt", "confirmUnfollow) {").contains("refuseObscuredTaps = true"))
        assertTrue(block("feature/accounts/FoldersScreen.kt", "deleting?.let").contains("refuseObscuredTaps = true"))
        assertTrue(block("feature/settings/SettingsScreen.kt", "OpenDialog.CLEAR ->").contains("refuseObscuredTaps = true"))
    }
}
