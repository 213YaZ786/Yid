package com.yid.app.feature.feed

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.em
import com.yid.app.R
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.yid.app.core.model.Feed
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.Avatar
import com.yid.app.ui.component.BoldIconButton
import com.yid.app.ui.component.GlassTarget
import com.yid.app.ui.component.LocalLeftHanded
import com.yid.app.ui.component.OneHandedMode
import com.yid.app.ui.component.VerificationCheck
import com.yid.app.ui.component.rememberMediaPolicy
import com.yid.app.ui.glass.LocalGlass
import com.yid.app.ui.glass.glassZone
import com.yid.app.ui.icon.YidIcons
import java.util.Locale

/**
 * A profile's header, compact as Bluesky's and LinkedOut's: the banner edge to edge from the window's top (the status
 * bar's shadow kept, a gradient of the phone's colours when the account has none), the avatar at the start overlapping
 * it in a ring of the page's colour, Follow at the end below the banner, then at the start the name with its verified
 * check, the handle, the counts on one line, the bio and Joined. The banner obeys the media policy (held: its ground
 * only). [LocalReadableInset] narrows the text part only. A tap on the banner or the avatar opens it at its original size.
 * Ports:
 * https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/feed/FeedScreen.kt#ProfileHeader
 * https://github.com/bluesky-social/social-app/blob/main/src/screens/Profile/Header/ProfileHeaderStandard.tsx#ProfileHeaderStandard
 * not ported: LinkedOut's company kind, headline, currentCompany, location, school and website rows and AccountKind (LinkedIn's
 * fields: Bluesky's profile has none of them, its fields are the name, handle, counts, bio and Joined)
 * not ported: ProfileHeaderStandard's labeler, block, mute, subscribe and message buttons (a reader has no account)
 * not ported: onPressFollow (the follow runs through onToggleFollow)
 * not ported: onPressUnfollow (the existing Unfollow dialog in FeedScreen asks first)
 * not ported: onRequestHide (moderation: a reader reads no labels)
 * not ported: headerStandardButtons (FollowButton and Search alone, a reader has no account for the others)
 * not ported: unblockAccount (a reader has no account)
 * not ported: pin (a reader has no account)
 * not ported: pinInitialHash (web page hash)
 * not ported: measureScrollMarginTop, watchScrollMarginTop (web scroll offset)
 * not ported: shouldUseProfileLightStatusBar (the status bar's icons are the app's, set in MainActivity)
 * not ported: profileBannerSafeAreaCoverHeight (web safe area, the inset is read from WindowInsets.statusBars)
 * not ported: sourceLine, "Read via host, updated ago" (the validated picture has no such line)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileHeader(
    handle: String,
    name: String?,
    feed: Feed?,
    isFollowing: Boolean,
    /** Null while Follow cannot be offered (the profile not read yet): no button, as Frontr's SensitiveCommunity. */
    onToggleFollow: (() -> Unit)?,
    onOpenAvatar: (String) -> Unit,
    onOpenBanner: (String) -> Unit,
    /** Search limited to this account (requests.md point 72). Null while its handle is not known. */
    onOpenSearch: (() -> Unit)? = null
) {
    val hold = rememberMediaPolicy().hold
    val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val readable = LocalReadableInset.current
    val banner = feed?.bannerUrl
    val avatar = feed?.avatarUrl
    Box(Modifier.fillMaxWidth()) {
        // Shell.tsx onPressBanner: only a banner that exists opens the lightbox (here MediaViewer). Without one, a
        // gradient of the phone's primary and tertiary stands in.
        Box(
            Modifier.fillMaxWidth().height(ProfileBannerHeight)
                .semantics { contentDescription = "Banner" }
                .clickable(enabled = banner != null, role = Role.Image) { banner?.let(onOpenBanner) }
                .background(
                    Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))
                )
        ) {
            // The banner is a picture like any other, so Wi-Fi only holds it too.
            if (banner != null && !hold) {
                AsyncImage(
                    model = banner,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(ProfileBannerHeight)
                )
            }
        }
        // Bluesky's StatusBarShadow: rgba(0,0,0,0.5) to transparent, the height of the inset.
        Box(
            Modifier.fillMaxWidth().height(inset).background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent))
            )
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth()) {
                // GrowableAvatar: top 104, left 10, width 94, size 90: a ring of the page's colour around the avatar.
                Box(
                    Modifier.padding(top = AvatarTop, start = AvatarLeft + readable)
                        .size(AvatarSize + AvatarRing * 2)
                        .background(MaterialTheme.colorScheme.background, CircleShape)
                        .clip(CircleShape)
                        .semantics { contentDescription = "Profile picture" }
                        // Shell.tsx onPressAvi: only an avatar that exists opens the lightbox.
                        .clickable(enabled = avatar != null, role = Role.Image) { avatar?.let(onOpenAvatar) },
                    contentAlignment = Alignment.Center
                ) {
                    Avatar(url = avatar, name = name ?: handle, size = AvatarSize)
                }
                // The buttons row: justify_end, px_lg 16, pt_md 12 below the banner.
                // Left-handed, the row starts beside the avatar, which stays where it is (ui/component/OneHanded.kt).
                // Past the avatar's ring only, and Search on its own line when a big text leaves it no room.
                val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
                val leftHanded = oneHandedMode == OneHandedMode.START
                FlowRow(
                    Modifier.align(if (leftHanded) Alignment.TopStart else Alignment.TopEnd)
                        .padding(
                            top = ProfileBannerHeight + 8.dp,
                            start = AvatarLeft + readable + AvatarSize + AvatarRing * 2 + 8.dp,
                            end = 16.dp + readable
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, if (leftHanded) Alignment.Start else Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    // As https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/feed/FeedScreen.kt#SensitiveCommunity
                    // gives its action only when it can act: no dead button.
                    val follow = @Composable { onToggleFollow?.let { FollowButton(following = isFollowing, onClick = it) } }
                    if (leftHanded) follow()
                    onOpenSearch?.let { BoldIconButton(onClick = it) { Icon(YidIcons.Search, contentDescription = "Search") } }
                    if (!leftHanded) follow()
                }
            }
            Spacer(Modifier.height(4.dp))
            Column(
                Modifier.padding(start = 16.dp + readable, end = 16.dp + readable),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // DisplayName.tsx#ProfileHeaderDisplayName: the name wraps whole, a long word breaking at a
                    // hyphenation point, and the badge is inline, following the last word (ProfileBadges `inline`,
                    // pl_xs before it): a space, then a 1 em placeholder centred on the text.
                    // https://github.com/bluesky-social/social-app/blob/main/src/screens/Profile/Header/DisplayName.tsx#ProfileHeaderDisplayName
                    // https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/style/LineBreak.kt#Heading
                    val verified = feed?.verified == true
                    // The name, the handle and the bio come from the network: their first strong letter sets their
                    // direction (point 55, MTGA's 80), "@name" stays whole in a right-to-left layout, and the bio takes
                    // the page's width so a short Arabic one sits on the right.
                    // https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/style/TextDirection.kt#Content
                    // not ported: Ltr, Rtl, ContentOrLtr, ContentOrRtl, Unspecified, valueOf, isSpecified, takeOrElse (the
                    // app needs Content only; Compose resolves the rest itself)
                    Text(
                        buildAnnotatedString {
                            append(name ?: "@$handle")
                            if (verified) {
                                append(" ")
                                appendInlineContent("verified", "Verified")
                            }
                        },
                        style = MaterialTheme.typography.titleLarge.copy(
                            lineBreak = LineBreak.Heading,
                            hyphens = Hyphens.Auto,
                            textDirection = TextDirection.Content
                        ),
                        fontWeight = FontWeight.Bold,
                        inlineContent = mapOf(
                            "verified" to InlineTextContent(
                                Placeholder(1.em, 1.em, PlaceholderVerticalAlign.TextCenter)
                            ) { VerificationCheck(size = 22.dp) }
                        )
                    )
                    // Handle.tsx: the handle in the contrast medium colour; without a name the first line is the handle.
                    if (name != null) {
                        Text(
                            "@$handle",
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                feed?.stats?.let { stats ->
                    ProfileHeaderMetrics(
                        followers = stats.followers,
                        following = stats.following,
                        posts = stats.posts
                    )
                }
                // RichText: the bio whole as plain text (at most 256 graphemes), never cut.
                feed?.bio?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                feed?.joined?.let { ProfileItem(YidIcons.CalendarMonth, "Joined", it) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

// An icon (16 dp here) then the text; one wrapping line.
// https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/feed/FeedScreen.kt#ProfileItem
// https://github.com/TwidereProject/TwidereX-Android/blob/develop/common/src/commonMain/kotlin/com/twidere/twiderex/component/UserComponent.kt#ProfileItem
@Composable
private fun ProfileItem(
    icon: ImageVector,
    description: String,
    text: String,
    textColor: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(4.dp))
        Text(
            text, style = MaterialTheme.typography.bodyMedium, color = textColor,
            maxLines = if (singleLine) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

// Metrics.tsx: followers, following and posts on one line, a flow so 200 % wraps. A count the profile did not give is left out.
// https://github.com/bluesky-social/social-app/blob/main/src/screens/Profile/Header/Metrics.tsx#ProfileHeaderMetrics
// https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/feed/FeedScreen.kt#ProfileHeaderMetrics
// not ported: Metrics' links to the followers and the follows lists (the public profile gives their counts only), formatCount (compactCount is its own)
// The word follows the raw count, as Metrics' plural(): follower, followers, post, posts; following stays.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileHeaderMetrics(followers: Long?, following: Long?, posts: Long?) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        followers?.let { MetricsItem(compactCount(it), pluralStringResource(R.plurals.profile_followers, it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())) }
        following?.let { MetricsItem(compactCount(it), pluralStringResource(R.plurals.profile_following, it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())) }
        posts?.let { MetricsItem(compactCount(it), pluralStringResource(R.plurals.profile_posts, it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())) }
    }
}

// The count bold, its word in the contrast medium colour.
// https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/feed/FeedScreen.kt#MetricsItem
@Composable
private fun MetricsItem(primaryText: String, secondaryText: String) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("$primaryText ") }
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append(secondaryText) }
        },
        style = MaterialTheme.typography.bodyMedium
    )
}

// layout.ts PROFILE_BANNER_HEIGHT, Shell.tsx GrowableAvatar (top 104, left 10, width 94, size 90)
private val ProfileBannerHeight: Dp = 150.dp
private val AvatarSize: Dp = 90.dp
private val AvatarRing: Dp = 2.dp
private val AvatarTop: Dp = 104.dp
private val AvatarLeft: Dp = 10.dp

// Follow as Material 3 Expressive's medium button with a leading icon, a clickable Row, no Material control: 56 dp high,
// its container a glass pane (BoldButton's own zone: GlassTarget, glassZone), the primary filling it for Follow and
// going out by alpha only for Following (a fade to Color.Transparent would pass through grey).
// https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/feed/FeedScreen.kt#FollowButton
// https://github.com/androidx/androidx/blob/androidx-main/compose/animation/animation/samples/src/main/java/androidx/compose/animation/samples/AnimatedContentSamples.kt#SimpleAnimatedContentSample
// not ported: ContainerShapeSquare and the Selected shapes (no toggle here), disabled and elevation tokens.
// not ported: textStyleFor (its one case here, titleMedium from the medium height up, is the Text's style below)
// not ported: simpleAnimatedContentSample (the sample's function; its AnimatedContent is used here, inline)
// not ported: foo, bar, baz (the sample's own demo functions)
// Once followed, its only border is OutlinedButton's own (Suite U19, 2026-12-03: the glass draws no rim any more):
// outlinedButtonBorder's width and colour, as Frontr's FollowButton.
// https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Button.kt#outlinedButtonBorder
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/feed/ProfileHeader.kt#FollowButton
// The press morph and the fades read the theme's motion scheme; Button's own morph takes DefaultEffects "to prevent any
// bounce in this component", so the corner does too.
// https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Button.kt#L252-L260
// https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#MotionScheme
@Composable
private fun FollowButton(following: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme
    val glass = LocalGlass.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val density = LocalDensity.current
    val height = ButtonMediumContainerHeight
    // ContainerShapeRound (CornerFull) morphs to PressedContainerShape (CornerMedium = ShapeDefaults.Medium).
    val full = with(density) { height.toPx() / 2 }
    val medium = ShapeDefaults.Medium.topStart.toPx(Size(full * 2, full * 2), density)
    val corner by animateFloatAsState(
        targetValue = if (pressed) medium else full,
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "followCorner"
    )
    val border = ButtonDefaults.outlinedButtonBorder(enabled = true)
    // The fill is read in the draw block: no recomposition per frame. Same hue, alpha only.
    val container = animateFloatAsState(if (following) 0f else 1f, motionScheme.defaultEffectsSpec(), label = "followContainer")
    val borderAlpha = animateFloatAsState(if (following) 1f else 0f, motionScheme.defaultEffectsSpec(), label = "followLine")
    val contentColor by animateColorAsState(
        if (following) colors.primary else colors.onPrimary,
        motionScheme.defaultEffectsSpec(),
        label = "followContent"
    )
    GlassTarget(Modifier) {
        Row(
            Modifier
                .heightIn(min = height)
                .then(if (glass != null) Modifier.glassZone(CircleShape, glass, lens = 1f) else Modifier)
                .graphicsLayer {
                    this.shape = RoundedCornerShape(corner)
                    clip = true
                }
                .drawBehind {
                    val outline = RoundedCornerShape(corner).createOutline(size, layoutDirection, this)
                    drawOutline(outline, colors.primary, alpha = container.value)
                    // Doubled because the layer clips the outer half of the stroke.
                    drawOutline(outline, border.brush, alpha = borderAlpha.value, style = Stroke(border.width.toPx() * 2f))
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = contentColor),
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(horizontal = ButtonMediumLeadingSpace),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Icon and label fade through, the width follows without clipping (SizeTransform(clip = false)).
            AnimatedContent(
                targetState = following,
                transitionSpec = {
                    (fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec()))
                        .using(SizeTransform(clip = false, sizeAnimationSpec = { _, _ -> motionScheme.defaultSpatialSpec() }))
                },
                label = "followLabel"
            ) { isFollowing ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (isFollowing) YidIcons.Check else YidIcons.PersonAdd,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonMediumIconSize),
                        tint = contentColor
                    )
                    Spacer(Modifier.width(ButtonMediumIconLabelSpace))
                    // textStyleFor: titleMedium from the medium height up.
                    Text(if (isFollowing) "Following" else "Follow", style = MaterialTheme.typography.titleMedium, color = contentColor)
                }
            }
        }
    }
}

// ButtonMediumTokens
private val ButtonMediumContainerHeight: Dp = 56.dp
private val ButtonMediumIconLabelSpace: Dp = 8.dp
private val ButtonMediumIconSize: Dp = 24.dp
private val ButtonMediumLeadingSpace: Dp = 24.dp

/** 870, 12,345, 566K, 53.2M: exact while short, rounded once it would not fit. */
private fun compactCount(value: Long): String = when {
    value < 10_000 -> String.format(Locale.getDefault(), "%,d", value)
    value < 1_000_000 -> "${value / 1_000}K"
    else -> {
        val millions = value / 100_000 / 10.0
        String.format(Locale.getDefault(), "%.1fM", millions).replace(".0M", "M").replace(",0M", "M")
    }
}
