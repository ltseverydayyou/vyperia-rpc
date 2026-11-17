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
