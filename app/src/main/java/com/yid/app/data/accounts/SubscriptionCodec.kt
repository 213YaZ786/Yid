package com.yid.app.data.accounts

import com.yid.app.core.link.BskyLink
import com.yid.app.core.model.FollowedAccount
import com.yid.app.core.model.Post
import com.yid.app.data.marks.Marks
import com.yid.app.data.mute.MutedWord
import com.yid.app.data.mute.MutedWordStore
import com.yid.app.data.settings.Settings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Reads and writes the backup: the followed accounts and their folders, the
 * likes and archives, the muted words and the settings. Pure, no Android.
 *
 * The accounts keep the shape the other apps of this base write:
 *
 * { "subscriptions": [ { "id": "<handle>", "screen_name": "<handle>",
 *   "name": "...", "created_at": "2026-09-11 10:12:00" } ],
 *   "subscriptionGroups": [ { "id": "...", "name": "...", "icon": "",
 *   "color": null, "created_at": "2026-09-11T10:12:00Z" } ],
 *   "subscriptionGroupMembers": [ { "group_id": "...", "profile_id": "<handle>" } ],
 *   "yid": { "version": 1, "accounts": {}, "liked": [], "archived": [],
 *   "mutedWords": [], "settings": {} } }
 *
 * Folders are the groups. Main is not written as one: an account in no group
 * is in Main. What those apps have no key for is under "yid", which they skip.
 * Their own tweets and settings are not read: X's posts and accounts are not
 * Bluesky's.
 *
 * Import is forgiving: that JSON, an older one without "yid", or plain text
 * with handles, @handles or bsky.app links, one per line or separated by commas.
 *
 * https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/data/accounts/SubscriptionCodec.kt
 * https://raw.githubusercontent.com/jonjomckay/fritter/master/lib/settings/settings_export_screen.dart#L118-L145
 * https://raw.githubusercontent.com/jonjomckay/fritter/master/lib/settings/_data.dart#L20-L62
 */
object SubscriptionCodec {

    /** One account read from a file, the folder it was in, when the file says, and what it hides. */
    data class Entry(
        val handle: String,
        val folder: String? = null,
        val hideReposts: Boolean = false,
        val hideQuotes: Boolean = false
    )

    /** All a file holds, checked. [subscriptionGroups] are the folders, empty ones too. */
    data class SettingsData(
        val settings: JsonObject = JsonObject(emptyMap()),
        val userSubscriptions: List<Entry> = emptyList(),
        val subscriptionGroups: List<String> = emptyList(),
        val tweets: Marks = Marks(),
        val mutedWords: List<MutedWord> = emptyList()
    )

    /** The most a file may weigh, in bytes. */
    const val MAX_BYTES = 32L * 1024 * 1024
    private const val EXPORTED_BY = "Yiḍ"
    private const val VERSION = 1
    private const val MAX_ACCOUNTS = 5_000
    private const val MAX_FOLDERS = 200
    private const val MAX_FOLDER_LENGTH = 100
    private const val MAX_TWEETS = 10_000

    /**
     * The settings a backup carries, by their name in [Settings]. Everything else is left out: what this phone
     * granted or measured (notifications, background checks, updates, places on the screen, what was read or
     * searched) and the days posts are kept, which would delete some.
     */
    private val OPTIONS = setOf(
        "launchRefresh", "themeMode", "pureBlack", "glass", "showCounts", "textScale", "compactPosts", "leftHanded",
        "squareAvatars", "startMuted", "autoplayVideos", "mediaOnWifiOnly", "autoDownloadMedia", "startTab", "keepPlace"
    )

    /** From the "Small" an older version stored to the largest of ui.theme.TEXT_SCALES. */
    private val TEXT_SCALE = 0.9f..1.3f

    private val json = Json { ignoreUnknownKeys = true }
    private val prefs = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC)

    fun export(
        accounts: List<FollowedAccount>,
        folders: List<String>,
        nowMillis: Long = System.currentTimeMillis(),
        marks: Marks = Marks(),
        mutedWords: List<MutedWord> = emptyList(),
        settings: Settings = Settings()
    ): String {
        val groups = folders.filter { it != FollowedAccount.MAIN }
        val root = buildJsonObject {
            put("exported_by", EXPORTED_BY)
            put(
                "subscriptions",
                buildJsonArray {
                    accounts.forEach { account ->
                        add(
                            buildJsonObject {
                                put("id", account.handle)
                                put("screen_name", account.handle)
                                put("name", account.displayName ?: account.handle)
                                put("profile_image_url_https", null as String?)
                                put("verified", 0)
                                put("in_feed", 1)
                                put("created_at", DATE.format(Instant.ofEpochMilli(account.addedAtMillis.coerceAtLeast(0))))
                            }
                        )
                    }
                }
            )
            put(
                "subscriptionGroups",
                buildJsonArray {
                    groups.forEach { name ->
                        add(
                            buildJsonObject {
                                put("id", groupId(name))
                                put("name", name)
                                // Blank asks both apps for their default icon.
                                put("icon", "")
                                put("color", null as Int?)
                                put("created_at", Instant.ofEpochMilli(nowMillis).toString())
                            }
                        )
                    }
                }
            )
            put(
                "subscriptionGroupMembers",
                buildJsonArray {
                    accounts.filter { it.folder != FollowedAccount.MAIN && it.folder in groups }.forEach { account ->
                        add(
                            buildJsonObject {
                                put("group_id", groupId(account.folder))
                                put("profile_id", account.handle)
                            }
                        )
                    }
                }
            )
            put(
                "yid",
                buildJsonObject {
                    put("version", VERSION)
                    put(
                        "accounts",
                        buildJsonObject {
                            accounts.filter { it.hideReposts || it.hideQuotes }.forEach { account ->
                                put(
                                    account.handle,
                                    buildJsonObject {
                                        put("hideReposts", account.hideReposts)
                                        put("hideQuotes", account.hideQuotes)
                                    }
                                )
                            }
                        }
                    )
                    put("liked", JsonArray(marks.liked.map { json.encodeToJsonElement(Post.serializer(), it) }))
                    put("archived", JsonArray(marks.archived.map { json.encodeToJsonElement(Post.serializer(), it) }))
                    put("mutedWords", JsonArray(mutedWords.map { json.encodeToJsonElement(MutedWord.serializer(), it) }))
                    put("settings", toMap(settings))
                }
            )
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    /**
     * Accounts found in [text], valid, deduplicated ignoring case, in file
     * order, each with its folder when the file has one.
     */
    fun import(text: String): List<Entry> = importFromFile(text).userSubscriptions

    /**
     * All of [text] this app knows, each field checked: a wrong type, an unknown key or a value out of bounds is left
     * out, the rest of the file is kept. A file of another app, or a broken one, gives an empty [SettingsData], its
     * folders too when none of its accounts is one of Bluesky's.
     * Fritter's SettingsData.fromJson, which a wrong type stops whole. Its searchSubscriptions have no place here.
     * https://raw.githubusercontent.com/jonjomckay/fritter/master/lib/settings/_data.dart#L36-L53
     */
    fun importFromFile(text: String): SettingsData {
        val content = text.removePrefix("\uFEFF").trim()
        if (!content.startsWith("{") && !content.startsWith("[")) return SettingsData(userSubscriptions = checked(fromText(content)))
        val data = runCatching { json.parseToJsonElement(content) }.getOrNull() ?: return SettingsData()
        val subscriptions = checked(fromJson(data))
        val root = data as? JsonObject ?: return SettingsData(userSubscriptions = subscriptions)
        val yid = root["yid"] as? JsonObject
        if (yid == null && subscriptions.isEmpty() && root.text("exported_by") != EXPORTED_BY) return SettingsData()
        val hidden = (yid?.get("accounts") as? JsonObject).orEmpty().entries
            .associate { (handle, choices) -> handle.lowercase() to choices as? JsonObject }
        return SettingsData(
            settings = JsonObject((yid?.get("settings") as? JsonObject).orEmpty().filterKeys { it in OPTIONS }),
            userSubscriptions = subscriptions.map { entry ->
                val choices = hidden[entry.handle.lowercase()] ?: return@map entry
                entry.copy(hideReposts = choices.flag("hideReposts"), hideQuotes = choices.flag("hideQuotes"))
            },
            subscriptionGroups = root.objects("subscriptionGroups").mapNotNull { folderName(it.text("name")) }
                .distinctBy { it.lowercase() }.take(MAX_FOLDERS),
            tweets = Marks(liked = yid?.tweets("liked").orEmpty(), archived = yid?.tweets("archived").orEmpty()),
            mutedWords = yid?.objects("mutedWords").orEmpty().take(MutedWordStore.MAX_WORDS).mapNotNull(::mutedWord)
        )
    }

    /** The choices of a file put over [current]; a value of the wrong type or unknown to this version is left out. */
    fun fromMap(current: Settings, settings: JsonObject): Settings {
        val restored = settings.entries.filter { it.key in OPTIONS }.fold(current) { kept, (key, value) ->
            val map = prefs.encodeToJsonElement(Settings.serializer(), kept) as JsonObject
            if ((map[key] as? JsonPrimitive)?.isString != (value as? JsonPrimitive)?.isString) return@fold kept
            runCatching { prefs.decodeFromJsonElement(Settings.serializer(), JsonObject(map + (key to value))) }
                .getOrNull()?.takeIf { it.textScale in TEXT_SCALE } ?: kept
        }
        // Chosen by a file as by hand (SettingsViewModel.setAutoDownloadMedia).
        return if (restored.autoDownloadMedia == current.autoDownloadMedia) restored else restored.copy(autoDownloadedUntilMillis = 0)
    }

    /** The settings a file carries. */
    private fun toMap(settings: Settings): JsonObject {
        val map = prefs.encodeToJsonElement(Settings.serializer(), settings) as JsonObject
        return JsonObject(map.filterKeys { it in OPTIONS })
    }

    private fun checked(found: List<Entry>): List<Entry> =
        found.asSequence().mapNotNull { entry -> FollowedAccount.normalise(entry.handle)?.let { entry.copy(handle = it) } }
            .distinctBy { it.handle.lowercase() }.take(MAX_ACCOUNTS).toList()

    /** A folder's name on one line, null when there is none. */
    private fun folderName(name: String?): String? =
        name?.filterNot(Char::isISOControl)?.trim()?.take(MAX_FOLDER_LENGTH)?.ifEmpty { null }

    private fun mutedWord(item: JsonObject): MutedWord? =
        runCatching { json.decodeFromJsonElement(MutedWord.serializer(), item) }.getOrNull()
            ?.let { word -> word.copy(targets = word.targets.filter { it == "tag" || it == "content" }.distinct()) }
            ?.takeIf { word -> word.targets.isNotEmpty() && word.value.isNotBlank() && word.value.length <= MutedWordStore.MAX_LENGTH }

    private fun JsonObject.tweets(key: String): List<Post> = objects(key).asSequence().take(MAX_TWEETS)
        .mapNotNull { runCatching { json.decodeFromJsonElement(Post.serializer(), it) }.getOrNull()?.let(SavedTweet::checked) }
        .distinctBy { it.id }.toList()

    /**
     * Stable for a given name, so two exports of the same folders agree and
     * a file read back matches its members to its groups.
     */
    private fun groupId(name: String): String = UUID.nameUUIDFromBytes("yid-folder:$name".toByteArray()).toString()

    private fun fromJson(root: JsonElement): List<Entry> {
        val list = when (root) {
            is JsonObject -> root["subscriptions"] as? JsonArray
            is JsonArray -> root
            else -> null
        } ?: return emptyList()

        // Group names by id, then each account's first group, by the account's
        // id in the file. Fritter's ids are numeric user ids, Yiḍ's are
        // handles, and the member list refers to whichever the file used.
        val groupNames = (root as? JsonObject)?.objects("subscriptionGroups").orEmpty().take(MAX_FOLDERS)
            .mapNotNull { group -> group.text("id")?.let { id -> folderName(group.text("name"))?.let { id to it } } }
            .toMap()
        val folderOfProfile = LinkedHashMap<String, String>()
        (root as? JsonObject)?.objects("subscriptionGroupMembers").orEmpty()
            .forEach { member ->
                val profile = member.text("profile_id") ?: return@forEach
                val name = member.text("group_id")?.let(groupNames::get) ?: return@forEach
                folderOfProfile.putIfAbsent(profile, name)
            }

        return list.mapNotNull { element ->
            when (element) {
                is JsonObject -> {
                    val handle = element.text("screen_name") ?: element.text("screenName") ?: element.text("handle")
                    handle?.let { Entry(it, folderOfProfile[element.text("id") ?: it]) }
                }
                is JsonPrimitive -> element.contentOrNull?.let { Entry(it) }
                else -> null
            }
        }
    }

    private fun JsonObject.objects(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true

    private fun fromText(text: String): List<Entry> =
        text.split('\n', ',', ';', ' ', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { token ->
                when (val link = BskyLink.parse(token)) {
                    is BskyLink.Profile -> Entry(link.actor)
                    is BskyLink.Post -> Entry(link.actor)
                    // Accounts to look up and tick on their page, never followed by an import.
                    is BskyLink.Pack -> null
                    null -> if (token.contains("://")) null else Entry(token)
                }
            }
}
