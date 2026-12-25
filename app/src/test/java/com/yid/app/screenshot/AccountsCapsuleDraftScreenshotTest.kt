package com.yid.app.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.Actor
import com.yid.app.di.appModule
import com.yid.app.feature.accounts.AccountCard
import com.yid.app.feature.accounts.AccountRow
import com.yid.app.feature.accounts.CandidateCard
import com.yid.app.feature.accounts.PersonCard
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.PageGutter
import com.yid.app.ui.glass.LocalGlass
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The rows of Accounts, AccountsScreen's own cards on the kit's ListCapsule, with fixed data. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class AccountsCapsuleDraftScreenshotTest : ScreenshotBase() {

    // Avatar and the haptics read the settings through Koin.
    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private val hour = 60 * 60 * 1000L

    // Beside each row, whether its folder chip shows: without it the time stands alone.
    private val rows = listOf(
        AccountRow("ridge.bsky.social", "Ridge Weather", null, FIXED_NOW - 2 * hour, "News") to true,
        AccountRow("valley.bsky.social", null, null, null) to false,
        AccountRow(
            "international-desk.example.org",
            "The International Mountain and Valley Weather Reporting Desk",
            null,
            FIXED_NOW - 26 * hour,
            "Mountain weather"
        ) to true,
        AccountRow("maktaba.bsky.social", "مكتبة المدينة", null, FIXED_NOW - 72 * hour, "News") to true
    )

    private val person = Actor("library.bsky.social", "City Library", null, null)

    @Test
    fun accountsCapsule() = capture("accounts_capsule_draft", phoneOnly = true) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = PageGutter + LocalReadableInset.current),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEach { (row, filed) ->
                AccountCard(
                    row, onClick = {}, onFile = if (filed) ({}) else null,
                    onUnfollow = {}, onHideReposts = {}, onHideQuotes = {}
                )
            }
            CandidateCard("lighthouse.bsky.social", onOpen = {}, onFollow = {})
            Text(
                "People on Bluesky",
                style = MaterialTheme.typography.titleMedium,
                color = LocalGlass.current?.headingTint ?: MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
            PersonCard(person, onOpen = {}, onFollow = {})
        }
    }
}
