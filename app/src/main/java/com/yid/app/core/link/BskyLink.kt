package com.yid.app.core.link

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * What a Bluesky link points at. Pure, no Android.
 *
 * Reads the web app's addresses, bsky.app/profile/<who> and
 * bsky.app/profile/<who>/post/<id>, and AT URIs,
 * at://<who>/app.bsky.feed.post/<id>. A pack of accounts too, a starter pack
 * at bsky.app/starter-pack/<who>/<id> or bsky.app/start/<who>/<id>, a list at
 * bsky.app/profile/<who>/lists/<id>. <who> is a handle or a DID, and neither
 * is resolved here. Anything else, a feed, a search, is left to the browser.
 */
sealed interface BskyLink {
    data class Profile(val actor: String) : BskyLink

    /** A link to accounts gathered by someone: its page offers to follow them. What parseStarterPackUri answers. */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/lib/strings/starter-pack.ts#parseStarterPackUri
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/lib/strings/starter-pack.ts#httpStarterPackUriToAtUri
    // not ported: parseStarterPackUri (in app/src/main/java/com/yid/app/core/link/BskyLink.kt#parseStarterPackUri)
    // not ported: httpStarterPackUriToAtUri (in app/src/main/java/com/yid/app/core/link/BskyLink.kt#atUri)
    sealed interface Pack : BskyLink {
        val name: String
        val rkey: String

        /** The pack's AT URI, which is also what its page is opened with. */
        val atUri: String
    }

    data class StarterPack(override val name: String, override val rkey: String) : Pack {
        override val atUri: String get() = "at://$name/$STARTER_PACK/$rkey"
    }

    data class AccountList(override val name: String, override val rkey: String) : Pack {
        override val atUri: String get() = "at://$name/$LIST/$rkey"
    }

    data class Post(val actor: String, val rkey: String) : BskyLink {
        /** The post's AT URI, which is also its id in Yiḍ. */
        val atUri: String get() = "at://$actor/app.bsky.feed.post/$rkey"
    }

    companion object {

        /**
         * Bluesky's own address of a search, where a tag leads: `/search?q=` and the query encoded, with the posts of
         * one account asked as ` from:<handle>`.
         * https://github.com/bluesky-social/social-app/blob/main/src/lib/routes/links.ts#makeSearchLink
         */
        fun makeSearchLink(query: String, from: String? = null): String =
            "https://bsky.app/search?q=" + encodeURIComponent(query + (from?.let { " from:$it" } ?: ""))

        private fun encodeURIComponent(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        fun parse(raw: String): BskyLink? {
            val trimmed = raw.trim()
            if (trimmed.startsWith("at://")) return fromAtUri(trimmed)
            val scheme = trimmed.substringBefore("://", "").lowercase()
            if (scheme != "https" && scheme != "http") return null
            val rest = trimmed.substringAfter("://")
            val host = rest.substringBefore('/').substringBefore('?').lowercase()
            if (host !in HOSTS) return null
            val segments = rest.substringAfter('/', "").substringBefore('?').substringBefore('#')
                .split('/').filter { it.isNotEmpty() }
            parseStarterPackUri(segments)?.let { return it }
            if (segments.size < 2 || segments[0] != "profile") return null
            val actor = segments[1].removePrefix("@").takeIf(::isActor) ?: return null
            return when {
                segments.size == 2 -> Profile(actor)
                segments.size == 4 && segments[2] == "post" && isRkey(segments[3]) -> Post(actor, segments[3])
                segments.size == 4 && segments[2] == "lists" && isRkey(segments[3]) -> AccountList(actor, segments[3])
                else -> null
            }
        }

        /** The starter pack a web address's [parts] name, or null when they name something else. */
        // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/lib/strings/starter-pack.ts#parseStarterPackUri
        // The source's at:// half is packFromAtUri below. The name and the key pass this file's own rules on top.
        private fun parseStarterPackUri(parts: List<String>): StarterPack? {
            if (parts.size != 3) return null
            val (path, name, rkey) = parts
            if (path != "starter-pack" && path != "start") return null
            val actor = name.removePrefix("@")
            if (!isActor(actor) || !isRkey(rkey)) return null
            return StarterPack(name = actor, rkey = rkey)
        }

        /** The pack an AT URI names, a starter pack or a list, or null when it names something else. */
        // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/lib/strings/starter-pack.ts#parseStarterPackUri
        fun packFromAtUri(uri: String): Pack? {
            if (!uri.startsWith("at://")) return null
            val atUri = uri.removePrefix("at://").split('/')
            if (atUri.size != 3) return null
            val (name, collection, rkey) = atUri
            if (!isActor(name) || !isRkey(rkey)) return null
            return when (collection) {
                STARTER_PACK -> StarterPack(name = name, rkey = rkey)
                LIST -> AccountList(name = name, rkey = rkey)
                else -> null
            }
        }

        /** The post an AT URI names, or null when it names something else. */
        fun fromAtUri(uri: String): Post? {
            val parts = uri.removePrefix("at://").split('/')
            if (parts.size != 3 || parts[1] != "app.bsky.feed.post") return null
            if (!isActor(parts[0]) || !isRkey(parts[2])) return null
            return Post(parts[0], parts[2])
        }

        /** The first http or https URL inside shared text, for the share sheet. */
        fun firstUrlIn(text: String): String? = URL.find(text)?.value?.trimEnd('.', ',', ')', '!', '?')

        /** The web address of a post, to open or share. */
        fun webUrl(atUri: String): String? = fromAtUri(atUri)?.let { "https://bsky.app/profile/${it.actor}/post/${it.rkey}" }

        fun profileUrl(actor: String): String = "https://bsky.app/profile/$actor"

        /** A handle is a domain name, a DID starts with did:. */
        fun isActor(value: String): Boolean = DID.matches(value) || HANDLE.matches(value)

        // The charset and the length of a post's or a pack's key, and never the two path names the specification refuses.
        private fun isRkey(value: String) = RKEY.matches(value) && value != "." && value != ".."

        private const val STARTER_PACK = "app.bsky.graph.starterpack"
        private const val LIST = "app.bsky.graph.list"
        private val HOSTS = setOf("bsky.app", "www.bsky.app", "staging.bsky.app")
        private val HANDLE = Regex("^(?=.{3,253}$)([a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?\\.)+[a-zA-Z][a-zA-Z0-9-]{0,61}$")
        private val DID = Regex("^did:(plc|web):[a-zA-Z0-9._:%-]{1,200}$")
        private val RKEY = Regex("^[a-zA-Z0-9._~:-]{1,512}$")
        private val URL = Regex("""https?://\S+""")
    }
}
