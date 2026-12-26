package com.yid.app.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import com.yid.app.ui.theme.innerZone
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import com.yid.app.ui.theme.LocalDisplayPrefs
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import com.yid.app.feature.post.facetText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import coil3.compose.AsyncImage
import com.yid.app.core.media.rememberMediaSource
import com.yid.app.core.model.LinkCard
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostKind
import androidx.compose.ui.graphics.vector.ImageVector
import com.yid.app.ui.icon.YidIcons
import java.util.concurrent.TimeUnit

/**
 * A post, laid out the way a reader expects one: who, when, what, then the
 * media, then the numbers. Media carries its own download control, since
 * saving a picture is the single most common thing people want from a client
 * like this and burying it in a long press is hostile.
 */
@Composable
fun PostCard(
    post: Post,
    onClick: () -> Unit,
    onOpenLink: (String) -> Unit,
    onDownload: (MediaItem) -> Unit,
    onOpenMedia: (index: Int) -> Unit = {},
    showStats: Boolean = true,
    /** Arrived since the last visit and not yet scrolled past. */
    unread: Boolean = false,
    /** Already read (ReadMarks): in a feed the text is dimmed; the post's own page leaves it false. */
    read: Boolean = false,
    /** Opens the author's profile (its handle) when the name row or the avatar is tapped; null leaves them opening the post. */
    onOpenProfile: ((String) -> Unit)? = null,
    /** The words typed in Search, marked in the text; empty marks nothing. */
    marks: String = "",
    modifier: Modifier = Modifier
) {
    val compact = LocalDisplayPrefs.current.compact
    // A post is an object, so it gets a container of its own with air around
    // it, the same rounded zone the settings sections use. The hairline that
    // used to separate two posts is gone with it: two zones with a gap read as
    // two things without needing a line drawn between them.
    val shape = ShapeDefaults.ExtraLarge
    val tap = rememberHaptics()
    // A !warn post's media and link card wait under ContentHider's pane until Show, per post for as long as the
    // screen lives (Frontr's PostCard keeps its spoiler's override the same way).
    var override by rememberSaveable(post.id) { mutableStateOf(false) }
    // A tap opens the post, a long press the suite's long press menu, see PostActions. Until Show, the menu has no
    // Save media: nothing of a covered post's media is asked for.
    val actions = rememberPostActions(if (post.warned && !override) post.copy(media = emptyList()) else post, onDownload)
    // The zone is drawn twice, as SMS's ThreadScreen.kt draws its bubble (https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/feature/thread/ThreadScreen.kt#Bubble):
    // in place, and again as the held copy without click handlers. [outer] places it, [clicks] is what the column answers to.
    // The copy flies no avatar to the opened post (one shared key, one element) and plays no film of its own.
    val zone: @Composable (Modifier, Modifier, Boolean) -> Unit = { outer, clicks, copy ->
    ZoneSurface(
        modifier = outer,
        shape = shape
    ) {
        Column(
            clicks.padding(horizontal = 16.dp, vertical = if (compact) 10.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)
        ) {
            post.contextLine()?.let { ContextLine(it, icon = if (post.isPinned) YidIcons.Pin else null) }

            // Header as PostDetailScreen.kt's PostBody (https://github.com/213YaZ786/Yid/blob/main/app/src/main/java/com/yid/app/feature/post/PostDetailScreen.kt#PostBody):
            // the avatar, then the name with @handle under it. The time joins the handle line, and the dot the name.
            // PostBody's profile-tap Surface, here a clickable on the header row: the avatar and the name row open the
            // author's profile (a repost shows its original author, so authorHandle is the one), a long press still opens
            // the hold menu, the rest of the card opens the post (Bluesky's own app).
            // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/ui/component/PostCard.kt#PostCard
            Row(
                modifier = if (!copy && onOpenProfile != null) {
                    Modifier
                        .clip(ShapeDefaults.Large)
                        .semantics { contentDescription = "Open ${post.authorName.ifBlank { "@${post.authorHandle}" }}" }
                        .combinedClickable(
                            role = Role.Button,
                            onClick = { tap.tick(); onOpenProfile(post.authorHandle) },
                            onLongClick = actions::open
                        )
                } else Modifier,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(
                    post.avatarUrl,
                    post.authorName,
                    size = if (compact) 36.dp else 44.dp,
                    sharedKey = if (copy) null else post.id
                )

                NameRow(post, unread, Modifier.weight(1f))
            }

            // The content takes the whole width of the card, under the header.
            if (post.text.isNotBlank()) {
                // The facets drawn in the primary (a link, a mention, a tag, each tappable); a post read before
                // facets were kept stays plain text.
                val linkColor = MaterialTheme.colorScheme.primary
                // The words typed in Search marked over the facets, as LinkedOut's and Frontr's PostCard draw their
                // body (MarkedText.kt): primaryContainer behind, onPrimaryContainer text.
                val mark = SpanStyle(
                    background = MaterialTheme.colorScheme.primaryContainer,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                val body = remember(post.id, post.text, post.facets, linkColor, marks, mark) {
                    val plain = if (post.facets.isEmpty()) AnnotatedString(post.text) else facetText(post.text, post.facets, linkColor)
                    annotatedStringWithStyle(plain, marks, mark)
                }
                // A read post's text, as Infinity's onBindViewHolder (AGPL-3.0, this part stays under it):
                // https://github.com/Docile-Alligator/Infinity-For-Reddit/blob/master/app/src/main/java/ml/docilealligator/infinityforreddit/adapters/PostRecyclerViewAdapter.java#L678-L690
                // `if (mHandleReadPost && post.isRead()) titleTextView.setTextColor(mReadPostTitleColor)`: a Bluesky post
                // has no title, so its text takes the theme's onSurfaceVariant; the name line, the media and the counts
                // keep their colours, as https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/PostCard.kt#PostCard
                // not ported: setItemViewBackgroundColor (the card's ground stays the zone's), mDisplaySubredditName's
                // icon load through Glide (the card's Avatar draws the author's face already), getItem and
                // currentPosition (a list row)
                val readPostTitleColor = if (read) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified
                // The text's first strong letter sets its direction (point 55, MTGA's 80, Frontr's 85), as a TextView's
                // firstStrong does: https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/style/TextDirection.kt#Content
                // Unspecified resolves to the layout's direction (TextStyle.kt resolveTextDirection), so an Arabic post
                // read as a Latin line. The whole width lets the paragraph's Start put a short Arabic line on the right.
                // A reply on the post page is this card, so its text does the same.
                // not ported: Ltr, Rtl, ContentOrLtr, ContentOrRtl, Unspecified, valueOf, isSpecified, takeOrElse (the
                // app needs Content only; Compose resolves the rest itself)
                Text(
                    body,
                    color = readPostTitleColor,
                    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // A !warn post keeps its text; its media and link card wait under one pane until Show. Not composed
            // before the tap, so nothing of them is requested.
            ContentHider(
                modui = if (post.warned && (post.media.isNotEmpty() || post.card != null)) ModerationUI(listOf("Sensitive")) else null,
                override = override,
                setOverride = { override = it },
                testID = if (copy) null else "sensitive-${post.id}"
            ) {
                if (post.media.isNotEmpty()) {
                    MediaBlock(post = post, onDownload = onDownload, onOpen = onOpenMedia)
                }

                post.card?.let { card ->
                    LinkCardBlock(card = card, onClick = { card.url?.let(onOpenLink) })
                }
            }

            post.quoted?.let { quote ->
                QuoteBlock(
                    handle = quote.handle,
                    name = quote.name,
                    text = quote.text,
                    onClick = { onOpenLink(quote.permalink) },
                    hidden = quote.sensitive
                )
            }

            if (showStats) post.stats?.let { StatsRow(it) }
        }
    }
    }
    Box(modifier) {
        // The tracker sits on the zone itself, after the padding, so its bounds are the zone HoldMenu lifts.
        zone(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = if (compact) 3.dp else 5.dp)
                .then(actions.tracker),
            // TalkBack says "Read" in the card's state, as the text's colour shows it.
            Modifier
                .combinedClickable(onClick = { tap.tick(); onClick() }, onLongClick = actions::open)
                .then(if (read) Modifier.semantics { stateDescription = "Read" } else Modifier),
            false
        )
        PostActionsOverlay(actions) {
            CompositionLocalProvider(LocalInlinePlaying provides null) { zone(Modifier.fillMaxWidth(), Modifier, true) }
        }
    }
}

// Ported from https://github.com/bluesky-social/social-app/blob/main/src/components/moderation/ContentHider.tsx#ContentHider
// ContentHider draws its children as they are when modui has no blur, else ContentHiderActive: a Button naming the
// blur with Show, the children only once overridden, faded in (Animated.View entering FadeIn). Yiḍ's one blur is
// Bluesky's !warn label, named "Sensitive". The override is the caller's (PostCard and PostBody keep it per post id with
// rememberSaveable, so the long press's copy of a card shows what the card shows and the pane stays open for the
// screen's life), and the children of an active hider are composed only once overridden, so nothing of them is
// requested before.
// The pane is drawn as https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/EmptyZone.kt#EmptyZone
// draws its centred column (a title in the theme's colour over the kit's BoldButton), on the held media's ground of
// MediaBlock (surfaceContainerHigh, clipped, the whole pane a tap), as Frontr's PostCard ContentHider.
// not ported: EmptyZone's icon, its message and its widthIn (the pane is the card's width), PostCard.kt#MediaBlock
// itself (only its held pane's ground and tap are taken)
// not ported: ignoreMute and isJustAMute (muted words fold a post in FoldedPost), useLabelInfo, useGlobalLabelStrings,
// ADULT_CONTENT_LABELS and the label definitions behind labelName (one blur, named by modui), ModerationDetailsDialog,
// its control and the "Learn more" Button (no labeler to explain), gtMobile's wider padding (the card sets the width),
// the Hide toggle once shown (the pane gives way to the content). noOverride is kept and never set: what Bluesky hides
// never reaches a card (FeedRepository.leaveOutSensitive).
/** What a hider is told, as Bluesky's ModerationUI: the names of its blurs ("Sensitive"), and noOverride. */
internal class ModerationUI(val blurs: List<String>, val noOverride: Boolean = false)

@Composable
internal fun ContentHider(
    modui: ModerationUI?,
    override: Boolean,
    setOverride: (Boolean) -> Unit,
    testID: String? = null,
    style: Modifier = Modifier,
    childContainerStyle: Arrangement.Vertical = Arrangement.spacedBy(8.dp),
    children: @Composable () -> Unit
) {
    val blur = modui?.blurs?.firstOrNull()
    if (blur == null) {
        children()
        return
    }
    ContentHiderActive(testID, modui, style, childContainerStyle, override, setOverride, children)
}

@Composable
private fun ContentHiderActive(
    testID: String?,
    modui: ModerationUI,
    style: Modifier,
    childContainerStyle: Arrangement.Vertical,
    override: Boolean,
    setOverride: (Boolean) -> Unit,
    children: @Composable () -> Unit
) {
    val t = MaterialTheme.colorScheme
    val labelName = modui.blurs.first()
    val onPress = { if (!modui.noOverride) setOverride(!override) }
    if (override) {
        // Animated.View entering FadeIn, on the theme's expressive effects spring as FeedScreen's footer.
        val entering = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            visibleState = entering,
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = ExitTransition.None,
            modifier = style
        ) {
            Column(verticalArrangement = childContainerStyle) { children() }
        }
        return
    }
    // The whole pane is the Button, as Bluesky's, centred; its Show is the kit's BoldButton. Nothing under it is drawn.
    Column(
        modifier = style
            .then(if (testID != null) Modifier.testTag(testID) else Modifier)
            .fillMaxWidth()
            .clip(ShapeDefaults.Large)
            .background(t.surfaceContainerHigh)
            .clickable(onClickLabel = "Show", role = Role.Button, onClick = onPress)
            .padding(horizontal = 16.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            labelName,
            style = MaterialTheme.typography.titleMedium,
            color = t.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.clearAndSetSemantics { contentDescription = "$labelName, hidden" }
        )
        if (!modui.noOverride) {
            BoldButton(onClick = onPress) { Text("Show") }
        }
    }
}

@Composable
internal fun Avatar(
    url: String?,
    name: String,
    size: Dp = 44.dp,
    /** Post id when this avatar should fly to the opened post, null otherwise. */
    sharedKey: String? = null
) {
    val shape = if (LocalDisplayPrefs.current.squareAvatars) RoundedCornerShape(size * 0.22f) else CircleShape
    // Ported from https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/main/java/com/frontr/app/ui/component/PostCard.kt#Avatar
    // A letter disc takes Material's avatar roles (ItemLeadingAvatarColor primaryContainer, ItemLeadingAvatarLabelColor
    // onPrimaryContainer), so it stands out on a card where a neutral disc was lost. Under a picture the disc stays
    // neutral, so a transparent picture is not tinted by the accent.
    val itemLeadingAvatarColor = if (url != null) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primaryContainer
    val itemLeadingAvatarLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
    Box(
        modifier = Modifier
            .size(size)
            .let { if (sharedKey != null) it.sharedPostElement("avatar-$sharedKey") else it }
            .clip(shape)
            .background(itemLeadingAvatarColor),
        contentAlignment = Alignment.Center
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size)
            )
        } else {
            // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/PostCard.kt#Avatar
            // The letter's size comes from the tile, never from the font scale: LetterTileDrawable's
            // textSize = letter_to_tile_ratio (67 %, Contacts' res/values/dimens.xml) * the tile's smaller side,
            // https://android.googlesource.com/platform/packages/apps/Contacts/+/refs/heads/main/src/com/android/contacts/lettertiles/LetterTileDrawable.java#draw
            // so at 200 % text the letter stays inside its circle. Here the dp are given back as sp by dividing by the
            // font scale. not ported: drawLetterTile's centring on the glyph's exact bounds (sRect.exactCenterY), the
            // line box centres the letter; avatarLetter (Reddit's "r/" and "u/" prefixes, Bluesky names have none).
            val letter = (size.value * 0.67f / LocalDensity.current.fontScale).sp
            val mLetter = name.take(1).uppercase()
            Text(
                mLetter,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = letter, lineHeight = letter),
                color = itemLeadingAvatarLabelColor
            )
        }
    }
}

@Composable
private fun NameRow(post: Post, unread: Boolean, modifier: Modifier = Modifier) {
    // From PostDetailScreen.kt's PostBody header (https://github.com/213YaZ786/Yid/blob/main/app/src/main/java/com/yid/app/feature/post/PostDetailScreen.kt#PostBody)
    // and this file's former NameRow: the name on the first line, @handle and time under it.
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Bluesky's PostMeta.tsx: author.displayName || author.handle.
            // A name from the network takes its own direction (point 55, TextDirection.kt#Content as the body), and
            // "@handle" in its place stays whole in a right-to-left layout.
            Text(
                post.authorName.ifBlank { "@${post.authorHandle}" },
                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            // Bluesky's PostMeta puts the verified badge right after the display name, outside its Text so a long name
            // ellipsizes without taking it along; the dot follows it.
            if (post.authorVerified) VerificationCheck(Modifier.padding(start = 4.dp), size = 16.dp)
            // Arrived since the last visit and not yet scrolled past. The dot sits on
            // the line it marks, centred on it, as Fossify Messages' item_conversation.xml (https://github.com/FossifyOrg/Messages/blob/main/app/src/main/res/layout/item_conversation.xml).
            NewDot(unread, Modifier.padding(start = 8.dp))
        }
        // Handle and time joined with a comma, as AOSP Dialer's CallLogEntryText.java (https://android.googlesource.com/platform/packages/apps/Dialer/+/refs/heads/main/java/com/android/dialer/calllogutils/CallLogEntryText.java).
        // Without a name the first line already shows the handle, so only the time stays.
        val time = relativeTime(post.publishedAtMillis)
        // Bluesky's PostMeta (https://raw.githubusercontent.com/bluesky-social/social-app/main/src/view/com/util/PostMeta.tsx#PostMeta):
        // the handle shrinks to one line, the time beside it never does.
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (post.authorName.isBlank()) {
                Text(
                    time,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            } else {
                // The handle takes its own direction (point 55, TextDirection.kt#Content): its first strong letter is
                // the handle's, so it reads "@name" in a right-to-left layout too, never "name@".
                Text(
                    "@${post.authorHandle}",
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                // The comma starts the time, outside the handle's ellipsized Text, which cut it with the handle's tail,
                // as https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/PostCard.kt#NameRow
                Text(
                    ", $time",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
internal fun ContextLine(text: String, icon: ImageVector? = null) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon?.let {
            Icon(
                it,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/** Stands in for a picture or video that waits for a tap on mobile data. */
@Composable
private fun HeldMedia(type: MediaType, modifier: Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            if (type == MediaType.PHOTO) YidIcons.Download else YidIcons.Play,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            mediaName(type),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // What holds it back, one fact; the tap's own label tells TalkBack what a tap does (MediaBlock).
        Text(
            "On mobile data",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// HeldMedia's words for a kind, taken out of it so TalkBack says them for a picture without a description.
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/ui/component/PostCard.kt#HeldMedia
private fun mediaName(type: MediaType): String = when (type) {
    MediaType.PHOTO -> "Photo"
    MediaType.GIF -> "GIF"
    MediaType.VIDEO -> "Video"
}

/** Bluesky's own count: a post's pictures past it are a gallery, laid another way. */
private const val MAX_GRID_IMAGES = 4

/** Three across, as the kit's mediaGrid on a phone. */
private const val GRID_COLUMNS = 3

/**
 * A gallery's pictures in the kit's squares, laid in the card as mediaGrid lays them in a page (ui/component/MediaGrid.kt):
 * three across, 2 dp apart, the last line's empty places left empty. A tap opens the viewer at its picture; saving one is
 * the viewer's, saving them all the long press's.
 *
 * https://raw.githubusercontent.com/bluesky-social/social-app/main/src/components/Post/Embed/ImageEmbed.tsx#MAX_GRID_IMAGES
 * https://raw.githubusercontent.com/Teskann/QuaX/master/lib/profile/media_grid/media_grid.dart#MediaGrid
 * Changed: squares in lines where Bluesky lays a gallery as a carousel (point 74).
 * not ported: ImageEmbed (in app/src/main/java/com/yid/app/ui/component/PostCard.kt#MediaBlock)
 * not ported: openFromSingle (in app/src/main/java/com/yid/app/ui/component/PostCard.kt#MediaBlock)
 * not ported: onPressIn (platform: its prefetch is off on Android)
 */
@Composable
private fun ImageLayoutGrid(post: Post, held: Boolean, onPress: (Int) -> Unit) {
    val images = post.media
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
        images.withIndex().chunked(GRID_COLUMNS).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                line.forEach { (index, image) ->
                    Box(Modifier.weight(1f)) {
                        MediaGridTile(
                            thumbnailUrl = rememberMediaSource(post.id, index, image).preview,
                            semanticLabel = image.altText ?: "${mediaName(image.type)} ${index + 1} of ${images.size}",
                            typeLabel = mediaName(image.type).takeIf { image.type != MediaType.PHOTO },
                            held = held,
                            onTap = { onPress(index) }
                        )
                    }
                }
                repeat(GRID_COLUMNS - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun MediaBlock(post: Post, onDownload: (MediaItem) -> Unit, onOpen: (Int) -> Unit) {
    // Compact trades some picture for a list that moves faster.
    val ratio = if (LocalDisplayPrefs.current.compact) 2f else 16f / 9f
    val hold = rememberMediaPolicy().hold
    if (post.media.size > MAX_GRID_IMAGES) {
        ImageLayoutGrid(post, held = hold, onPress = onOpen)
        return
    }
    // Only the first video or GIF of the post chosen by the list plays inline.
    val inlineIndex = if (LocalInlinePlaying.current == post.id) {
        post.media.indexOfFirst { it.type != MediaType.PHOTO }
    } else {
        -1
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        post.media.forEachIndexed { index, item ->
            // Wi-Fi only on a metered network: nothing is fetched until the
            // reader taps. One tap loads the preview, the next opens it.
            var revealed by remember(item.previewUrl) { mutableStateOf(false) }
            val waiting = hold && !revealed
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    // The placeholder says what waits ("Photo"), TalkBack says what the tap does (LinkedOut's MediaBlock).
                    .clickable(onClickLabel = if (waiting) "Load" else "Open") { if (waiting) revealed = true else onOpen(index) }
            ) {
                if (waiting) {
                    HeldMedia(item.type, Modifier.fillMaxWidth().aspectRatio(ratio))
                } else {
                    // A saved copy wins over the network, which is the whole
                    // point of saving it.
                    val source = rememberMediaSource(post.id, index, item)
                    AsyncImage(
                        model = source.preview,
                        // Without a description from its author, the kind: the tap target always has a name.
                        contentDescription = item.altText?.takeIf { it.isNotBlank() } ?: mediaName(item.type),
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().aspectRatio(ratio)
                    )
                    if (index == inlineIndex) {
                        InlineVideo(
                            url = source.playback,
                            onClick = { onOpen(index) },
                            modifier = Modifier.matchParentSize()
                        )
                    }
                }

                if (item.type != MediaType.PHOTO) {
                    Text(
                        if (item.type == MediaType.GIF) "GIF" else "Video",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .background(
                                MaterialTheme.colorScheme.surface,
                                RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                val tap = rememberHaptics()
                IconButton(
                    onClick = {
                        // The file will land somewhere the reader cannot see,
                        // so the phone says it has been asked for.
                        tap.done()
                        onDownload(item)
                    },
                    modifier = Modifier
                        // Left-handed, on the picture's other corner (OneHanded.kt).
                        .align(if (LocalLeftHanded.current) Alignment.TopStart else Alignment.TopEnd)
                        .padding(6.dp)
                        .background(MaterialTheme.colorScheme.surface, CircleShape)
                        .size(32.dp)
                ) {
                    Icon(
                        YidIcons.Download,
                        contentDescription = "Save to Downloads",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun QuoteBlock(
    handle: String,
    name: String,
    text: String,
    onClick: () -> Unit,
    /** The quoted post is labelled ([com.yid.app.core.model.QuotedPost.sensitive]): its place says so, nothing else. */
    hidden: Boolean = false
) {
    if (hidden) {
        // No zone: nothing here is tapped. One line where the quote would be, in the card's quiet colour.
        Text(
            "Hidden post",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        )
        return
    }
    val tap = rememberHaptics()
    Surface(
        onClick = { tap.tick(); onClick() },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.innerZone,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PostMeta(handle = handle, displayName = name)
            if (text.isNotBlank()) {
                // The quoted text takes its own direction on the quote's width (point 55, TextDirection.kt#Content).
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// The quote's header as Bluesky's PostMeta lays out a quoted post's author (point 56, Frontr's point 86, LinkedOut's 72,
// MTGA's 81; Bluesky's quote embed, src/components/Post/Embed/index.tsx, calls it with showAvatar and linkDisabled): the
// name and the handle are two Texts in a row (a.flex_row, a.align_end), so each takes the direction of its own first
// strong letter: an Arabic name reads from the right and "@handle" stays whole beside it, where one Text "name  @handle"
// turned the whole line right to left. The name is measured first and never shrinks (a.flex_shrink_0) up to 70 % of the
// row (maxWidth: '70%'), the handle takes the rest and shrinks first (flexShrink: 10), each on one line
// (numberOfLines={1}) with an ellipsis. PostMeta writes the handle as the display name when there is none
// (author.displayName || author.handle), then the handle again; here a blank name shows the handle alone, as the card's
// own NameRow. NON_BREAKING_SPACE before the handle becomes a start padding, which turns with the layout's direction (a
// space inside a left-to-right handle would sit on its far side in a right-to-left layout).
// https://github.com/bluesky-social/social-app/blob/main/src/view/com/util/PostMeta.tsx#PostMeta
// https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/style/TextDirection.kt#Content
// In Compose, the row is the card's NameRow (a Text then the one that shrinks, weight(1f, fill = false), each
// maxLines = 1 with TextOverflow.Ellipsis, the style copied with its textDirection), and the 70 % is read from the
// incoming constraints as androidx's sample reads maxHeight inside BoxWithConstraints.
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/PostCard.kt#NameRow
// https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation-layout/samples/src/main/java/androidx/compose/foundation/layout/samples/BoxWithConstraintsSample.kt#BoxWithConstraintsSample
// The style stays the quote's own (labelLarge in onSurfaceVariant, smaller than the card's): PostMeta's text_md,
// font_semi_bold and t.atoms.text are what the card's own NameRow draws for its author.
// Ported from Frontr's PostMeta (its local commit 99381ae), itself LinkedOut's (b8d21a0) and MTGA's (f56fa62).
// not ported: onBeforePressAuthor (the whole quote is one tap that opens it, no profile cache to warm), onBeforePressPost
// (same), PreviewableUserAvatar (showAvatar: QuotedPost keeps no avatar, Yiḍ's quote draws no face), ProfileBadges
// (QuotedPost keeps no verification), TimeElapsed (QuotedPost keeps no date), forceLTR (bidi.ts wraps the name in U+202A
// and U+202C, each Text takes TextDirection.Content instead), sanitizeDisplayName (a labelled quote is never drawn:
// QuotedPost.sensitive shows "Hidden post"), sanitizeHandle (the parser gives the handle plain), ProfileHoverCard (no
// hover on a phone), MaybeLinkText (linkDisabled: not a link of its own), memo (Compose skips an unchanged call itself)
// not ported: Ltr, Rtl, ContentOrLtr, ContentOrRtl, Unspecified, valueOf, isSpecified, takeOrElse (the app needs Content
// only; Compose resolves the rest itself)
// not ported: NameRow (this file keeps its own, only its row of two Texts is taken), BoxWithConstraintsSample (its boxes;
// only maxHeight read inside BoxWithConstraints is taken, as maxWidth)
@Composable
private fun PostMeta(handle: String, displayName: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    if (displayName.isBlank()) {
        Text("@$handle", style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    BoxWithConstraints(modifier) {
        val maxNameWidth = maxWidth * 0.7f
        // a.align_end meets the two on their baseline: an Arabic name's font is taller than the Latin handle's, so their
        // bottoms would leave the handle lower than the name.
        Row {
            Text(
                displayName,
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alignByBaseline().widthIn(max = maxNameWidth)
            )
            Text(
                "@$handle",
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alignByBaseline().weight(1f, fill = false).padding(start = 4.dp)
            )
        }
    }
}

/**
 * A link preview, its picture on top, as Bluesky lays it out. The picture follows the media policy: on a
 * metered network with Wi-Fi only on, nothing is fetched until the reader
 * taps the placeholder, and a tap on the text still opens the link.
 */
@Composable
internal fun LinkCardBlock(card: LinkCard, onClick: () -> Unit) {
    val hold = rememberMediaPolicy().hold
    var revealed by remember(card.imageUrl) { mutableStateOf(false) }
    val image = card.imageUrl
    val waiting = hold && !revealed

    val tap = rememberHaptics()
    Surface(
        onClick = { tap.tick(); onClick() },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.innerZone,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            if (image != null) {
                val ratio = if (LocalDisplayPrefs.current.compact) 2.4f else 1.91f
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(ratio)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    if (waiting) {
                        HeldCardImage(Modifier.matchParentSize().clickable(onClickLabel = "Load") { revealed = true })
                    } else {
                        AsyncImage(
                            model = image,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                }
            }
            LinkCardText(card, Modifier.padding(12.dp))
        }
    }
}

@Composable
private fun LinkCardText(card: LinkCard, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        card.destination?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        // The page's title and text take their own direction on the card's width (point 55, TextDirection.kt#Content).
        Text(
            card.title,
            style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        card.description?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun HeldCardImage(modifier: Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            YidIcons.Download,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Text(
            "Preview",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun StatsRow(stats: com.yid.app.core.model.PostStats) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.padding(top = 2.dp)
    ) {
        stats.replies?.let { Stat(YidIcons.Comment, it) }
        stats.reposts?.let { Stat(YidIcons.Repost, it) }
        stats.likes?.let { Stat(YidIcons.Heart, it) }
    }
}

@Composable
private fun Stat(icon: androidx.compose.ui.graphics.vector.ImageVector, value: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            compactCount(value),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun Post.contextLine(): String? = when {
    isPinned -> "Pinned"
    kind == PostKind.REPOST -> relatedHandle?.let { "Reposted by $it" } ?: "Repost"
    kind == PostKind.REPLY -> relatedHandle?.let { "Replying to @$it" } ?: "Reply"
    else -> null
}

internal fun compactCount(value: Int): String = when {
    value >= 1_000_000 -> "${value / 100_000 / 10.0}M"
    value >= 1_000 -> "${value / 100 / 10.0}K"
    else -> value.toString()
}

/** Compact relative time. Absolute weeks take over past a week. */
internal fun relativeTime(millis: Long): String {
    if (millis <= 0L) return ""
    val delta = System.currentTimeMillis() - millis
    if (delta < 0) return "now"

    val minutes = TimeUnit.MILLISECONDS.toMinutes(delta)
    val hours = TimeUnit.MILLISECONDS.toHours(delta)
    val days = TimeUnit.MILLISECONDS.toDays(delta)

    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "${minutes}m"
        hours < 24 -> "${hours}h"
        days < 7 -> "${days}d"
        else -> "${days / 7}w"
    }
}
