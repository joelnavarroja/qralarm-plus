package com.sweak.qralarm.plus.focus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Ways around a blocked app: its "Lite" or modded versions and its website in a browser.
 * Blocking one app of a family blocks the whole family, apps and websites.
 */
object BlockTargets {

    private class Family(val packages: Set<String>, val domains: Set<String>)

    private val FAMILIES = listOf(
        Family(
            setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go", "com.ss.android.ugc.aweme"),
            setOf("tiktok.com")
        ),
        Family(setOf("com.instagram.android", "com.instagram.lite"), setOf("instagram.com")),
        Family(setOf("com.instagram.barcelona"), setOf("threads.net", "threads.com")),
        Family(
            setOf(
                "com.google.android.youtube", "com.google.android.apps.youtube.mango", "app.revanced.android.youtube",
                "app.rvx.android.youtube", "com.vanced.android.youtube", "org.schabi.newpipe", "com.github.libretube"
            ),
            setOf("youtube.com", "youtu.be")
        ),
        Family(setOf("com.facebook.katana", "com.facebook.lite"), setOf("facebook.com", "fb.com", "fb.watch")),
        Family(setOf("com.twitter.android", "com.twitter.android.lite"), setOf("x.com", "twitter.com")),
        Family(setOf("com.reddit.frontpage"), setOf("reddit.com", "redd.it")),
        Family(setOf("com.snapchat.android"), setOf("snapchat.com")),
        Family(setOf("tv.twitch.android.app"), setOf("twitch.tv")),
        Family(setOf("com.pinterest"), setOf("pinterest.com", "pin.it")),
        Family(setOf("com.netflix.mediaclient"), setOf("netflix.com")),
        Family(setOf("com.amazon.avod.thirdpartyclient"), setOf("primevideo.com")),
        Family(setOf("com.disney.disneyplus"), setOf("disneyplus.com")),
        Family(setOf("com.linkedin.android"), setOf("linkedin.com")),
        Family(setOf("com.tinder"), setOf("tinder.com")),
        Family(setOf("com.bumble.app"), setOf("bumble.com"))
    )

    /** Address bars of the common browsers, by package. */
    private val URL_BAR_IDS = mapOf(
        "com.android.chrome" to "url_bar",
        "com.chrome.beta" to "url_bar",
        "com.chrome.dev" to "url_bar",
        "com.chrome.canary" to "url_bar",
        "com.brave.browser" to "url_bar",
        "com.microsoft.emmx" to "url_bar",
        "com.vivaldi.browser" to "url_bar",
        "com.kiwibrowser.browser" to "url_bar",
        "com.sec.android.app.sbrowser" to "location_bar_edit_text",
        "org.mozilla.firefox" to "mozac_browser_toolbar_url_view",
        "org.mozilla.firefox_beta" to "mozac_browser_toolbar_url_view",
        "org.mozilla.focus" to "mozac_browser_toolbar_url_view",
        "com.opera.browser" to "url_field",
        "com.opera.mini.native" to "url_field",
        "com.duckduckgo.mobile.android" to "omnibarTextInput"
    )
    private val URL_ID_HINTS = listOf("url", "omnibox", "address", "location_bar", "search_box")

    @Volatile
    private var browserCache: Set<String>? = null

    /** Apps of the same family as a chosen app count as chosen too. */
    fun isFamilyBlocked(pkg: String, blocked: Set<String>): Boolean =
        FAMILIES.any { family -> pkg in family.packages && family.packages.any { it in blocked } }

    /** Domains of every family with a blocked app, mapped to that app (for the block screen). */
    fun blockedDomains(blocked: Set<String>): Map<String, String> = buildMap {
        for (family in FAMILIES) {
            val app = family.packages.firstOrNull { it in blocked } ?: continue
            family.domains.forEach { put(it, app) }
        }
    }

    fun isBrowser(context: Context, pkg: String): Boolean = pkg in URL_BAR_IDS || pkg in browsers(context)

    private fun browsers(context: Context): Set<String> = browserCache ?: context.packageManager
        .queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")), PackageManager.MATCH_ALL)
        .map { it.activityInfo.packageName }
        .toSet()
        .also { browserCache = it }

    /** The address shown by a browser, or null if it cannot be found. */
    fun currentAddress(root: AccessibilityNodeInfo, pkg: String): String? {
        URL_BAR_IDS[pkg]?.let { id ->
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").firstNotNullOfOrNull { it.text?.toString() }
                ?.let { return it }
        }
        return findUrlNode(root, budget = intArrayOf(400))
    }

    /** Unknown browsers: the first text field whose id looks like an address bar. */
    private fun findUrlNode(node: AccessibilityNodeInfo, budget: IntArray): String? {
        if (budget[0]-- <= 0) return null
        val id = node.viewIdResourceName?.lowercase().orEmpty()
        val text = node.text?.toString()
        if (text != null && URL_ID_HINTS.any { id.contains(it) } && hostOf(text) != null) return text
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findUrlNode(child, budget)?.let { return it }
        }
        return null
    }

    /** The app whose website is open, or null. */
    fun matchBlockedSite(address: String, domains: Map<String, String>): String? {
        val host = hostOf(address) ?: return null
        return domains.entries.firstOrNull { (domain, _) -> host == domain || host.endsWith(".$domain") }?.value
    }

    private fun hostOf(address: String): String? {
        val trimmed = address.trim().lowercase()
        if (trimmed.contains(' ')) return null // a search, not an address
        val host = trimmed.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
        return host.takeIf { it.contains('.') }
    }
}
