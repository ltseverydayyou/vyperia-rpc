# Vyperia RPC privacy policy

Updated December 22, 2026

Vyperia RPC is an independently developed Android app maintained by the Vyperia project (ltseverydayyou). It shares activity chosen by the user through Discord. It is not operated by Discord.

## Information and purpose

- Android Usage Access lets the app read activity lifecycle events (including package and activity names and timestamps) to detect games and apps. Installed app information is used for the selection list, labels and icon preview. These are processed on-device. The app does not upload the installed-app list or usage history to the maintainer.
- App preferences, selected/excluded packages, current activity, icon URL cache and consent choices are stored locally. The app sends the selected activity name or details, status, timestamps and configured images to Discord when monitoring is enabled. Visibility is governed by Discord's settings.
- Standalone mode uses Discord OAuth2 and the official Social SDK. Access tokens are held in memory. When Remember this Discord link is enabled, the refresh token is encrypted on the phone using Android Keystore. Disconnecting the account deletes the app's local credential. Vyperia RPC uses the SDK session for presence and optional online status. It does not read messages or friends lists, ask for a password, or use a bot token.
- Phone name, model, Android version, and battery values are displayed to Discord viewers only when included in the configured activity. Manual activity can run without Usage Access.
- Automatic installed-icon sharing is optional and disabled by default. With explicit consent, only the rendered PNG of the selected app is uploaded to TempFile (with separate permission) or Litterbox (Catbox); the image is publicly reachable by URL for up to 48 or 72 hours respectively. The host receives ordinary connection information such as IP address. The app does not send the package name, APK or OAuth credentials to the image host. Disable future uploads in Connection. Only share icons you have permission to share. Custom image URLs are sent to Discord if selected.
- Vyperia RPC has no maintainer-operated account backend, advertising or analytics service. Discord and the optional image host process network requests independently.

## Choice, retention and deletion

Stop monitoring or use Clear Discord activity & stop to stop activity updates. In standalone mode, Disconnect account discards the app's saved authorization; you can revoke Vyperia's authorization under Discord's Authorized Apps settings. Android's app storage settings let you delete preferences and cached URLs by clearing app data. Previously uploaded images expire at the image host; disabling uploads does not immediately delete already published files. Discord may retain information according to its own policy.

Do not use Discord integrations if you are below Discord's minimum age for your jurisdiction (at least 13). Only enable status changes or app sharing that you intend other Discord users to see.

## Contact and rights

For privacy requests or questions, contact the maintainer through a confidential issue in the [Vyperia RPC project](https://github.com/ltseverydayyou/vyperia-rpc/issues/new). Do not include passwords, tokens or other secrets in an issue. The maintainer does not have access to users' locally stored settings or OAuth sessions. You may exercise applicable privacy rights by contacting the maintainer, or Discord or the image host for their own processing.

Third-party policies: [Discord Privacy Policy](https://discord.com/privacy), [Discord Terms of Service](https://discord.com/terms), [Litterbox](https://litterbox.catbox.moe/) [Catbox](https://catbox.moe/) and [TempFile](https://tempfile.org/privacy).

Optional detailed activity: Roblox game detection uses root only after this option is enabled and root is granted by the device owner. The root command filters Roblox process logs to numeric game/universe IDs and join/leave timestamps. With the separate BloxstrapRPC opt-in, it also reads bounded game-emitted SetRichPresence messages; only text, timers and approved Roblox artwork are used. Account cookies, general log contents, and login credentials are not collected or transferred. Public game metadata is fetched from official Roblox services. TikTok details use an optional Accessibility service scoped to supported TikTok packages and known visible video-feed fields; messages, search history, passwords, and input are not collected. Android media details use optional notification access solely for active MediaSession title, creator and public artwork URI; notification text is not read. Detailed activity and artwork sharing have separate controls. Enabling BloxstrapRPC includes game and map artwork by default; the dedicated Roblox artwork switch can disable this without changing other app artwork. Detection runs while relevant app activity is tracked or the user explicitly enables local preview; the current preview and presence are used on-device, with no viewing history retained or sent to Vyperia. Only the enabled activity details and opted-in public artwork URLs are shared with Discord while activity sharing is running. Stop activity or disable the integrations to stop further sharing.
