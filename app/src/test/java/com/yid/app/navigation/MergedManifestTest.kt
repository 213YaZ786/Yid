package com.yid.app.navigation

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.link.BskyLink
import com.yid.app.core.link.openUrl
import com.yid.app.core.model.Post
import com.yid.app.core.update.UpdatedReceiver
import com.yid.app.core.update.Updates
import com.yid.app.sync.NewPostNotifier
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.w3c.dom.Element

/**
 * Point 65 read from the merged manifest the build makes, not from the source file: the application carries
 * android:intentMatchingFlags="enforceIntentFilter", so Android refuses an intent that names MainActivity and matches
 * none of its filters. Every intent Yiḍ sends itself, and the one our other readers send, is held against those filters
 * with Android's own IntentFilter.match. LinkedOut's test for the flag as it is:
 * https://raw.githubusercontent.com/213YaZ786/LinkedOut/main/app/src/test/java/com/linkedout/app/navigation/MergedManifestTest.kt#MergedManifestTest
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class MergedManifestTest {

    private val namespace = "http://schemas.android.com/apk/res/android"

    private val document by lazy {
        val path = "build/intermediates/merged_manifest/debugUnitTest/mergeDebugUnitTestManifest/AndroidManifest.xml"
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(java.io.File(path))
    }

    private fun Element.all(name: String): List<Element> =
        getElementsByTagName(name).let { found -> (0 until found.length).map { found.item(it) as Element } }

    private fun Element.value(name: String): String? = getAttributeNS(namespace, name).ifEmpty { null }

    /** MainActivity's filters as the manifest writes them. */
    private val filters: List<IntentFilter> by lazy {
        val activity = document.documentElement.all("activity").first { it.value("name") == "com.yid.app.MainActivity" }
        activity.all("intent-filter").map { written ->
            IntentFilter().apply {
                written.all("action").forEach { addAction(it.value("name")) }
                written.all("category").forEach { addCategory(it.value("name")) }
                written.all("data").forEach { data ->
                    data.value("scheme")?.let(::addDataScheme)
                    data.value("host")?.let { addDataAuthority(it, null) }
                    data.value("mimeType")?.let(::addDataType)
                }
            }
        }
    }

    // IntentFilter.match lets an intent without an action through, the flag does not:
    // https://developer.android.com/guide/topics/manifest/application-element#intentMatchingFlags
    private fun matches(intent: Intent) = intent.action != null &&
        filters.any { it.match(intent.action, intent.type, intent.scheme, intent.data, intent.categories, "test") >= 0 }

    private fun notice(id: String): Intent {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        NewPostNotifier(context).show(
            listOf(Post(id, "example.com", "Example", text = "Hello", publishedAtMillis = 1, permalink = BskyLink.webUrl(id) ?: id))
        )
        val shown = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications
        return opened(shown.first { it.flags and Notification.FLAG_GROUP_SUMMARY == 0 })
    }

    private fun opened(shown: Notification) = shadowOf(shown.contentIntent).savedIntent

    @Test
    fun mergedApplication_enforcesIntentFilter() {
        val application = document.getElementsByTagName("application").item(0) as Element
        assertEquals("enforceIntentFilter", application.getAttributeNS(namespace, "intentMatchingFlags"))
    }

    @Test
    fun aNewPostsNoticeMatchesAFilter() {
        val intent = notice("at://did:plc:abc/app.bsky.feed.post/3kabc")
        assertEquals(Uri.parse("https://bsky.app/profile/did:plc:abc/post/3kabc"), intent.data)
        assertTrue(matches(intent))
    }

    // A post whose address cannot be built: its at:// id matches no filter, so its notice opens Home.
    @Test
    fun aNoticeWithoutAWebAddressOpensHome() {
        assertFalse(matches(Intent(Intent.ACTION_VIEW, Uri.parse("at://did:key:abc/app.bsky.feed.post/3kabc"))))
        val intent = notice("at://did:key:abc/app.bsky.feed.post/3kabc")
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertTrue(matches(intent))
    }

    @Test
    fun theSummaryMatchesAFilter() {
        notice("at://did:plc:abc/app.bsky.feed.post/3kabc")
        val context = RuntimeEnvironment.getApplication()
        val shown = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications
        assertTrue(matches(opened(shown.first { it.flags and Notification.FLAG_GROUP_SUMMARY != 0 })))
    }

    // The updated notice, sent by the receiver itself after an update.
    @Test
    fun theUpdatedNoticeMatchesAFilter() {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        context.getSharedPreferences(Updates.PREFS, Context.MODE_PRIVATE).edit().putBoolean(Updates.INSTALLING, true).commit()
        UpdatedReceiver().onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        val shown = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications
        assertTrue(matches(opened(shown.single())))
    }

    // What the links kit's sheet sends from MTGA, LinkedOut and Frontr: openUrl's own intent.
    @Test
    fun aLinkFromOurReadersMatchesAFilter() {
        val link = openUrl("https://bsky.app/profile/example.com/post/3kabc", "com.yid.app")
        assertTrue(matches(link))
        assertTrue(matches(Intent(link).addCategory(Intent.CATEGORY_BROWSABLE)))
    }

    @Test
    fun aSharedLinkMatchesAFilterAndAnythingElseDoesNot() {
        assertTrue(matches(Intent(Intent.ACTION_SEND).setType("text/plain")))
        assertFalse(matches(Intent("com.example.OTHER")))
        assertFalse(matches(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/profile/a"))))
        assertFalse(matches(Intent()))
    }
}
