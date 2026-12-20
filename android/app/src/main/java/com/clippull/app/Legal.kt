package com.clippull.app

import android.content.Context

object Legal {
    private const val UPDATED = "Last updated: December 19, 2026"

    val privacyPolicy: String = """
VIDZORA Privacy Policy
$UPDATED

VIDZORA is an on-device video downloader. We designed it so your links, titles and files stay on your phone.

1. What stays on your device
• Video links you paste or share, fetched titles, download history, library entries, settings and saved files are stored locally on your device.
• The Android app does not send your links to a VIDZORA server. Video information and downloads are processed on your device by yt-dlp and FFmpeg.

2. Information we do not collect
• We do not require an account and do not collect your name, email address, contacts or precise location.
• We do not sell personal data.

3. Advertising (Google AdMob)
• Free users may see banner, app-open, interstitial and rewarded ads delivered by Google AdMob.
• Google and its partners may process device identifiers, ad interaction data and approximate location to serve and measure ads, subject to their own privacy policies.
• In the EEA, UK and Switzerland, VIDZORA uses Google's User Messaging Platform to ask for consent before ads load. You can change your choices in the consent form when prompted.
• VIDZORA Pro removes ads. Rewarded ads are always optional and only play when you choose to unlock an HD download.

4. Purchases (Google Play Billing)
• VIDZORA Pro is a one-time in-app purchase processed by Google Play. We receive entitlement status, not your card or bank details.
• Google Play's privacy policy applies to payment processing.

5. Diagnostics and support
• If you choose "Report a broken link", "Request a platform" or "Contact support", the app prepares a message that you can review and send through GitHub. Nothing is sent unless you submit it.
• Diagnostics include app version, device model, Android version, theme, save-folder label and Pro status. They do not include your downloaded files.

6. Permissions
• Internet and network state: to fetch and download videos and load ads.
• Notifications: to show download progress and completion alerts (Android 13+ asks for permission).
• Storage / folder access: to save downloads to the folder you choose. On Android 8–9, storage permission is requested for the public Downloads folder.
• Install unknown apps: only used by the built-in updater to install a verified VIDZORA update that you approve.

7. Data retention and deletion
• Download history and cache can be cleared in Settings → Storage & files. Removing a library item deletes its saved file from your chosen folder.
• Uninstalling VIDZORA removes its local history, settings and app cache. Files saved in Downloads or a folder you chose remain until you delete them.

8. Children
• VIDZORA is not directed to children under 13. Do not use it to download content you are not allowed to keep.

9. Changes
• We may update this policy as the app evolves. The updated date above will change and the current version is always available in Settings → Privacy policy.

10. Contact
• Questions or requests: open an issue at ${Brand.REPO_URL}/issues.
""".trimIndent()

    val terms: String = """
VIDZORA Terms of Use
$UPDATED

By using VIDZORA you agree to these terms.

1. Lawful use only
• VIDZORA is a tool for downloading videos that you own, that are licensed for download, or that you are otherwise legally allowed to save.
• You are responsible for respecting copyright, platform terms of service and the rights of creators.
• VIDZORA does not bypass DRM, paywalls, private-account restrictions or platform protections, and must not be used for those purposes.

2. Third-party platforms
• Video platforms change frequently. Downloads may fail, change quality or become unavailable when a platform changes its systems or blocks your network.
• VIDZORA is not affiliated with YouTube, TikTok, Instagram, Facebook, X, Reddit, Pinterest, Vimeo, SoundCloud or any other platform.

3. In-app purchases
• VIDZORA Pro is a one-time purchase processed by Google Play Billing. It removes ads, unlocks HD/4K formats without rewarded ads, and enables batch downloads on the Google account that purchased it.
• Purchases can be restored from the Pro page. Refunds, payment methods and billing disputes are handled by Google Play under its policies.
• Pro entitlement is verified with Google Play and cached locally for offline use.

4. Advertising
• The free version is supported by ads from Google AdMob. Rewarded ads are optional and only shown when you choose to unlock an HD download or claim a completion reward.

5. Updates
• VIDZORA can download and verify signed updates from its official release channel and open Android's system installer. You choose whether to install each update.

6. Disclaimer
• VIDZORA is provided "as is" without warranties of any kind. Downloading and using the app is at your own risk.
• To the maximum extent permitted by law, the developers are not liable for lost data, lost profits or any indirect or consequential damages arising from use of the app.

7. Changes to the app or terms
• Features may be added, changed or removed. Continued use after an update means you accept the current terms and privacy policy.

8. Contact
• Questions: open an issue at ${Brand.REPO_URL}/issues.
""".trimIndent()

    fun aboutText(context: Context): String = buildString {
        append("VIDZORA ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
        append("Your videos. Your world.\n\n")
        append("A native Android video downloader built with Kotlin. No WebView, no server dependency: ")
        append("yt-dlp and FFmpeg run on your device.\n\n")
        append("• On-device downloads with pause, resume, retry and background service\n")
        append("• Built-in player, library, trimmer and subtitles\n")
        append("• Light, Dark and System themes\n")
        append("• Google Play Billing for VIDZORA Pro\n")
        append("• Verified automatic updates\n\n")
        append("Open-source components: yt-dlp, FFmpeg, youtubedl-android, AndroidX, Google Mobile Ads and Google Play Billing.\n\n")
        append("Only download content you have the right to keep. VIDZORA is not affiliated with any video platform.\n\n")
        append("Package: ${context.packageName}\n")
        append("Support: ${Brand.REPO_URL}/issues")
    }
}
