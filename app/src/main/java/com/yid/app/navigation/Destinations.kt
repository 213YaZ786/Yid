package com.yid.app.navigation

import android.net.Uri

import androidx.compose.ui.graphics.vector.ImageVector
import com.yid.app.ui.icon.YidIcons

/** The tabs, in dock order. */
enum class TopDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    TIMELINE("timeline", "Home", YidIcons.Home),
    ACCOUNTS("accounts", "Accounts", YidIcons.Person),
    SETTINGS("settings", "Settings", YidIcons.Settings)
}

/** Destinations pushed on top, not part of the bar. */
object Routes {
    /** The three tabs, hosted together in one pager. */
    const val MAIN = "main"
    const val FEED_PATTERN = "feed/{handle}"
    const val DEBUG_LOG = "debuglog"
    const val SEARCH = "search"

    /**
     * Search with its field already filled (query, a tag tapped in a post) or limited to an account's posts (author),
     * both optional arguments of Navigation's Kotlin DSL, as POST_PATTERN's `from`.
     * https://developer.android.com/guide/navigation/design/kotlin-dsl
     */
    const val SEARCH_PATTERN = "search?query={query}&author={author}"

    /**
     * Search with [q] typed in, or limited to [name]'s posts (requests.md point 72), Bluesky's ProfileSearch route.
     * https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/Profile/ProfileSearch.tsx#ProfileSearchScreen
     * not ported: ProfileSearchScreen (in app/src/main/java/com/yid/app/feature/search/SearchScreen.kt#SearchScreen)
     */
    fun search(q: String): String = "search?query=${Uri.encode(q)}"
    fun profileSearch(name: String): String = "search?author=${Uri.encode(name)}"

    const val SAVED_MEDIA = "savedmedia"
    const val FOLDERS = "folders"

    const val POST_PATTERN = "post/{id}?from={from}"

    fun feed(handle: String): String = "feed/$handle"

    /**
     * [id] is the post's AT URI, which holds slashes and a colon, so it is
     * encoded to stay one path segment. [from] is the account whose cache
     * holds the post, a lookup hint.
     */
    fun post(id: String, from: String?): String {
        val encoded = Uri.encode(id)
        return if (from.isNullOrBlank()) "post/$encoded" else "post/$encoded?from=${Uri.encode(from)}"
    }

    const val QUOTES_PATTERN = "quotes/{id}"

    /** The posts that quote the post [id], its AT URI encoded as [post] encodes it. */
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/navigation/Destinations.kt#post
    // not ported: post (in app/src/main/java/com/yid/app/navigation/Destinations.kt#post)
    fun quotes(id: String): String {
        val encoded = Uri.encode(id)
        return "quotes/$encoded"
    }

    const val PACK_PATTERN = "pack/{id}"

    /** A starter pack or a list, [id] its AT URI. */
    fun pack(id: String): String {
        val encoded = Uri.encode(id)
        return "pack/$encoded"
    }
}
