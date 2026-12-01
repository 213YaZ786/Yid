package com.yid.app.feature.timeline

import com.yid.app.core.model.Post

/**
 * Home's "Hide read": whether a feed leaves out the posts already read, kept per feed.
 * https://raw.githubusercontent.com/Ranchero-Software/NetNewsWire/main/Modules/Account/Sources/Account/SidebarItem.swift#readFiltered
 * not ported: SidebarItem (the protocol: account, ArticleFetcher, DisplayNameProvider, UnreadCountProvider), its
 * sidebarItemID (a feed here is its folder name, "" for All) and the MainActor isolation
 */
enum class ReadFilterType {
    Read,
    None,
    AlwaysRead
}

/** Every feed starts unfiltered: a post read is still shown until the reader asks to hide it. */
val defaultReadFilterType = ReadFilterType.None

/**
 * Whether [feed] hides what is read. The table holds the reader's choices per feed; a feed without one takes the default.
 * https://raw.githubusercontent.com/Ranchero-Software/NetNewsWire/main/Modules/Account/Sources/Account/SidebarItem.swift#readFiltered
 */
fun readFiltered(readFilterEnabledTable: Map<String, Boolean>, feed: String): Boolean {
    if (defaultReadFilterType == ReadFilterType.AlwaysRead) {
        return true
    }
    val readFilterEnabled = readFilterEnabledTable[feed]
    return if (readFilterEnabled != null) {
        readFilterEnabled
    } else {
        defaultReadFilterType == ReadFilterType.Read
    }
}

/**
 * The posts of [posts] that [readSnapshot] does not hold. The snapshot is the read ids at the moment the filter was
 * applied: a post marked read afterwards stays on screen until the snapshot is taken again.
 * https://raw.githubusercontent.com/Ranchero-Software/NetNewsWire/main/Modules/Account/Sources/Account/SidebarItem.swift#readFiltered
 */
fun withoutRead(posts: List<Post>, readSnapshot: Set<String>): List<Post> =
    if (readSnapshot.isEmpty()) posts else posts.filterNot { it.id in readSnapshot }
