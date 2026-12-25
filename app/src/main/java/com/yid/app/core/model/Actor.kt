package com.yid.app.core.model

/** Someone found by the people search: handle, name, avatar, bio. */
data class Actor(
    val handle: String,
    val displayName: String?,
    val avatarUrl: String?,
    val description: String?,
    /** A verified account or a trusted verifier (app.bsky.actor.defs#verificationState). */
    val verified: Boolean = false,
    /** Labelled porn, sexual, nudity, graphic-media (gore) or !hide: the search does not offer it. */
    val sensitive: Boolean = false,
    /** Asks to be read only by signed-in readers (!no-unauthenticated): the search does not offer it. */
    val signedInOnly: Boolean = false
)

/**
 * A pack of accounts as its page shows it, a starter pack or a list. Feed's fields, for what many accounts share:
 * its name, who made it, its words and its accounts, none of them labelled or asking for signed-in readers.
 */
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/core/model/Post.kt#Feed
data class AccountPack(
    val displayName: String,
    /** Who made it. Null when its handle leads nowhere. */
    val creator: Actor?,
    val bio: String?,
    /** The AT URI of the list its accounts are in: a starter pack names one, a list is its own. */
    val list: String,
    val accounts: List<Actor> = emptyList(),
    /** How many accounts are left out, for the one line that says so. */
    val leftOut: Int = 0,
    /** The pack or its creator is labelled as [Actor.sensitive] says: Yiḍ shows none of it. */
    val sensitive: Boolean = false,
    /** Its creator asks to be read only by signed-in readers: shown as [sensitive]. */
    val signedInOnly: Boolean = false
) {
    /** Nothing of the pack is shown, see [sensitive] and [signedInOnly]. */
    val neverShown: Boolean get() = sensitive || signedInOnly
}
