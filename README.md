# Vyperia RPC

Android game activity tracking and experimental local Discord Rich Presence. No account token, root or Shizuku required. Android 10+.

## Setup

1. Create a Discord application you own at https://discord.com/developers/applications.
2. Enable activity sharing in your signed-in Discord client. Enter your application ID in Vyperia RPC.
3. Grant Usage Access, select games or extra apps, then start monitoring.

The app tracks Android activity lifecycle events locally, including games visible beneath floating windows. It clears presence after the configured background grace period or when the device locks. The Discord client handles publication. The app does not access Discord credentials, send messages or use a self-bot. Game icons can be configured with an application asset key or external HTTPS URL.

## Build in Termux

Install Java 17+, aapt2, apksigner, curl, Python, unzip and git. Run:

    bash tools/build-termux.sh

The APK is signed locally, with signing material stored in Termux's private home, outside this repository. The build downloads Android API 36 and R8 if they are not cached.

## Compatibility

The local Android Binder transport is experimental and is based on the installed Discord client's RPC interface. It is not the official Discord Social SDK distribution and can break after Discord updates. Discord must be installed, signed in and support its Android RPC service. An application ID is required. A successful local acknowledgment does not independently verify that the presence is visible to other users.

Official RPC requirements: https://github.com/discord/discord-api-docs/blob/main/developers/discord-social-sdk/development-guides/setting-rich-presence.mdx#rich-presence-without-authentication

## Presence customization and background operation

- Automatic installed app icons are opt-in. The actual installed icon is rendered to a 256px PNG and uploaded to Litterbox (Catbox) for 72 hours after explicit consent. Only the icon image is uploaded, without package name or APK. The public URL is cached for up to 68 hours per installed version; hosting failures fall back to the default Discord icon. This works independently of Google Play. Custom image mode accepts an uploaded asset key or HTTPS URL. Disable uploads at any time; previously uploaded icons expire at the host. See https://litterbox.catbox.moe/ for hosting details.
- Custom details and state are off by default. Enable them to supply your own text, otherwise the app uses the foreground app name and Android state.
- Background settings include a battery optimization exemption, system app/battery settings and optional sticky service restart after system process death. Force-stop, device reboot and OEM task killers may still require a manual restart.
- v1.0.0 replacement build uses versionCode 4 to support updating the original installation.

- App selection and exclusion dialogs include installed icons, checkboxes and search.
- Clear Discord activity & stop opens an RPC session if needed, sends a clear request and waits for acknowledgement before disconnecting. Restart RPC clears first and then resumes monitoring. This only controls Vyperia RPC, not activities published by other Discord clients or integrations.

## Multi-window tracking

Paused activities remain tracked until Android reports ACTIVITY_STOPPED. The current eligible app stays selected while visible, even when a floating window or another selected app gains focus. A different eligible app takes over once the previous app stops. A configurable background grace period (off, 30 seconds, 2 minutes or 5 minutes) covers short full-screen app switches and vendor lifecycle quirks. Screen lock still clears immediately. Android does not expose a reliable unrestricted cross-app process list to ordinary apps, so this is lifecycle-based rather than claiming that cached processes are actively playing. See https://developer.android.com/develop/ui/views/layout/support-multi-window-mode.

## Standalone Social SDK preview (v1.0.1)

Version 1.0.1 includes an optional authenticated Discord connection alongside the existing local RPC. The Android ARM64 preview has been compiled and signed against official Discord Social SDK 1.10.19337. Live OAuth linking and presence publication have not yet been validated.

Prerequisites: obtain approval for the intended application/use from Discord, enable Social SDK for the registered application, enable Public Client for this test build, configure the mobile OAuth redirect as specified in the official guide, and download the official Android SDK AAR. Do not commit or redistribute the AAR separately.

With Android Studio/Gradle, Android SDK 36, NDK and CMake installed:

    gradle :app:assembleDebug -PdiscordSdkAar=/absolute/path/discord_partner_sdk.aar -PdiscordApplicationId=YOUR_APPLICATION_ID

On an ARM64 Android phone with Termux, after obtaining the official SDK and cached Android build tools, extract the release AAR to `~/.cache/vyperia-rpc/social-sdk/discord_partner_sdk.aar` and run:

    DISCORD_APPLICATION_ID=YOUR_APPLICATION_ID bash tools/build-social-termux.sh /storage/emulated/0/Download/Vyperia-RPC-v1.0.1.apk

The Termux preview packages the SDK, AndroidX OAuth browser dependencies and the native bridge. It is an ARM64 test build; use the standard Android NDK/Gradle build for distribution. The standalone edition uses the registered application's fixed ID for mobile deep-link authorization. The normal Termux build script continues to build local-only APKs. OAuth linking uses SDK-managed PKCE, and the SDK bearer and refresh tokens are held only in the process memory. No credentials are extracted from Discord or placed in source. Reauthorization is needed after process death. Explicit status selection is optional and defaults to not changing the status. The official SDK overwrites the activity name with the registered application name; the detected game is supplied as the details and selected as the status display field. Authentication, status, reconnect and foreground-service behavior still require live validation before shipping; standalone clear has no server-acknowledgement callback. Standalone mode is experimental and is not represented as Discord-approved for system-wide game detection. Use is subject to Discord���s terms, applicable eligibility and review requirements. The app requests explicit consent, and the default remains local RPC. See [privacy policy](PRIVACY.md).

Official setup:
- https://discord.com/developers/applications
- https://docs.discord.com/developers/discord-social-sdk/development-guides/account-linking-on-mobile
- https://discord.com/developers/docs/social-sdk/classdiscordpp_1_1Client.html

### v1.0.1 build 7

Fixes the OAuth activity startup crash caused by the old AndroidX Core dependency. The Termux dependency cache is versioned so obsolete classes cannot be accidentally bundled with the replacement.
