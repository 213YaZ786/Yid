<img src="fastlane/metadata/android/en-US/images/icon.png" width="96" alt="">

# Yiḍ

Read public Bluesky posts on Android, with no account, no tracking and no ads.

<img src="fastlane/metadata/android/en-US/images/demo.webp" width="270" alt="Yiḍ filmed on a phone">

## What it does

- **Follow accounts** without a Bluesky account. Your list stays on your phone.
- **Find people by name** in the Accounts tab, or paste a handle or a bsky.app link, even one copied from a Google search. Your recent searches stay at hand.
- **Follow a starter pack or a list** at once: paste or open its link, keep the accounts you want and choose their folder.
- **Read everything in one place.** Home shows all the accounts you follow, newest first, and goes back as far as you scroll. Pull down to refresh.
- **Sort accounts into folders** and switch Home between them from the folder menu at the top.
- **Hide what you have read** in a feed, from that menu, and see your liked and archived posts there.
- **Mute words**, for a day, a week, a month or for good: posts that hold them fold away.
- **Nothing sensitive**: posts and accounts Bluesky labels adult or graphic are never shown; a post under a warning stays covered until you show it.
- **Open a link in the right app**: a link to X, LinkedIn or Reddit opens in our reader for it when it is installed.
- **Open a post** to read the thread around it and its replies, copy its text, share it or open it on Bluesky.
- **See who quoted a post** from its page.
- **Translate a post** with [Language](https://github.com/213YaZ786/Language), our translation app, from a long press.
- **Look at an account's media** in a grid, and search its saved posts from its page.
- **View photos and videos** full screen with the description their author wrote, zoom in, share them and save them to your phone.
- **Read offline.** Posts you have seen are saved on the phone and stay readable without a connection. Their pictures and videos can be saved automatically too.
- **Get notified** of new posts, with an optional check in the background.
- **Back up everything in one file**: accounts, folders, likes, archives, muted words and settings.
- **Choose your look**: light, dark, pure black, text size, colours that follow your wallpaper, and liquid glass zones you can turn off.

## Privacy

- No account, no sign in, no ads, no analytics, no crash reporting.
- A link copied from a search engine or another site is cleaned on your phone, so it leads straight to the page. Google's own result links hide the address: for those only, the app asks Google once where the link leads, without cookies, and opens nothing there.
- The accounts you follow and the posts you saved never leave your phone, unless you share them or back them up yourself.
- Posts come from Bluesky's public API, which answers anyone without an account. Bluesky sees which profiles and posts the app reads, as it would from its own website.
- Few permissions: internet access and network status, notifications only if you turn on new post alerts or automatic saving, one that lets a batch of saves show a single progress line instead of one per file, and one that asks Android, when you turn on background checks, to leave Yiḍ out of battery optimisation so the checks are not postponed.

## Install

Download the latest APK from [Releases](https://github.com/213YaZ786/Yid/releases) and install it. Android 12 or newer is required. [Store](https://github.com/213YaZ786/Store), our installer, then keeps it up to date.

## Check the file

Each release gives the file's SHA-256 and the SHA-256 of the certificate that signed it.

- The file: `sha256sum Yid-<version>.apk` must give the release's line.
- The certificate: `apksigner verify --print-certs Yid-<version>.apk` must give `5d936f4efa3e8db62b9f60aa007b60e31a56b3ff906e1f1c9122fd6800daf6b6`.
- Where it was built: `gh attestation verify Yid-<version>.apk -R 213YaZ786/Yid`.

## Having a problem?

Open **Settings > Activity log**, tap "Save to Downloads", and attach the file to an issue. It lists what the app asked Bluesky and what came back. It contains no personal data beyond the accounts you opened.

## Thanks

To Bluesky for an open protocol and a public API that a small reader can use without asking.

Links are checked before they open, after [URLCheck](https://github.com/TrianguloY/URLCheck) (CC BY 4.0). The tracking rules are [ClearURLs](https://github.com/ClearURLs/Rules) (LGPL-3.0), the site names come from the [Public Suffix List](https://publicsuffix.org) (MPL-2.0), the names written in look-alike letters are found by the rules of [Chromium](https://github.com/chromium/chromium) (BSD-3-Clause, Copyright 2017 The Chromium Authors), the shorteners that Expand opens come from the [URL shorteners list](https://github.com/PeterDaveHello/url-shorteners) by PeterDaveHello (CC BY-SA 4.0).

Code is ported from [Bluesky's app](https://github.com/bluesky-social/social-app) (MIT, the viewer's description and Share, an account's sections and its search), [QuaX](https://github.com/Teskann/QuaX) (MIT, the Media grid), [Fritter](https://github.com/jonjomckay/fritter) (MIT, the shape of the backup), [Glide](https://github.com/bumptech/glide) (BSD-2-Clause and Apache-2.0, a picture's type read from its bytes), the [Android Open Source Project](https://source.android.com) (Apache-2.0, sending a text to a translator), [DoubleTapPlayerView](https://github.com/vkay94/DoubleTapPlayerView) (MIT, the player's double tap) and [mpv-android](https://github.com/mpv-android/mpv-android) (MIT, the player's brightness and volume drags).

MIT licensed, except the tab that scrolls its list back to the top when tapped again, taken from [Jerboa](https://github.com/LemmyNet/jerboa), and a read post's tint, from [Infinity for Reddit](https://github.com/Docile-Alligator/Infinity-For-Reddit), which stay under AGPL-3.0. The terms of AGPL-3.0 apply to the app as built.
