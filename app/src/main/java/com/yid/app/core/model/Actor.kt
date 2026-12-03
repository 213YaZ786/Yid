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
