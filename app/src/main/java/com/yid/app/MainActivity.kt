package com.yid.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.activity.compose.LocalActivity
import com.yid.app.data.settings.Settings
import com.yid.app.ui.glass.rememberGlassLook
import com.yid.app.ui.glass.glassGround
import com.yid.app.ui.component.LocalLeftHanded
import com.yid.app.ui.glass.LocalGlass
import android.content.Intent
import android.graphics.Color
import android.widget.Toast
import com.yid.app.core.link.LinkRouter
import org.koin.android.ext.android.inject
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.yid.app.data.settings.SettingsStore
import com.yid.app.data.settings.ThemeMode
import org.koin.compose.koinInject
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.yid.app.navigation.YidApp
import com.yid.app.ui.theme.DisplayPrefs
import com.yid.app.ui.theme.YidTheme

class MainActivity : ComponentActivity() {

    private val links: LinkRouter by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Only on a real launch. A recreated activity already showed its link.
        if (savedInstanceState == null) receive(intent)
        setContent {
            val store: SettingsStore = koinInject()
            val settings by store.settings.collectAsState()
            YidSurface(settings) {
                YidApp()
            }
        }
    }

    /** singleTask: a link tapped elsewhere while Yiḍ runs arrives here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_VIEW && action != Intent.ACTION_SEND) return
        if (links.offer(intent)) return
        val url = intent.dataString
        if (action == Intent.ACTION_VIEW && url != null) {
            // A Bluesky page Yiḍ cannot show, a feed or a search. Hand it on
            // rather than leaving the reader stuck here.
            LinkRouter.openOutside(this, url)
        } else {
            Toast.makeText(this, "No Bluesky link Yiḍ can open in what was shared", Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * The frame the whole app draws in: the theme chosen in Settings, the bars' icons, glass over Material You, the page's
 * text colour and the page's ground with its ambient light. Its own function so the tests draw the app's frame from
 * stored settings and every picture through it, [dynamicColor] off there for a fixed palette. Ported from
 * https://raw.githubusercontent.com/213YaZ786/LinkedOut/main/app/src/main/java/com/linkedout/app/MainActivity.kt#LinkedOutSurface
 * Text and icons with no colour of their own take the page's text colour, as Material's Surface provides its content
 * colour to what it holds; without it Compose draws them in Material's default black, unreadable by night.
 * Yiḍ has no hidden check: nothing is drawn under or over the app.
 */
@Composable
internal fun YidSurface(
    settings: Settings,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    // Status and navigation bar icons follow the app's theme, not only
    // the system's, so a forced light theme keeps dark icons.
    val activity = LocalActivity.current as? ComponentActivity
    DisposableEffect(dark) {
        activity?.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        )
        onDispose { }
    }

    YidTheme(
        darkTheme = dark,
        dynamicColor = dynamicColor,
        pureBlack = settings.pureBlack,
        textScale = settings.textScale,
        display = DisplayPrefs(
            compact = settings.compactPosts,
            squareAvatars = settings.squareAvatars
        )
    ) {
        // Glass over Material You: the look for this theme, or none
        // when the reader turned it off, and the page's ground with
        // its ambient light under everything.
        val look = rememberGlassLook(MaterialTheme.colorScheme, settings.glass, quiet = true)
        CompositionLocalProvider(
            LocalGlass provides look,
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            LocalLeftHanded provides settings.leftHanded
        ) {
            Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) {
                content()
            }
        }
    }
}
