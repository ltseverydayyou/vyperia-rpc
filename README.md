# Vyperia RPC

Android game activity tracking and experimental local Discord Rich Presence. No account token, root or Shizuku required. Android 10+.

## Setup

1. Create a Discord application you own at https://discord.com/developers/applications.
2. Enable activity sharing in your signed-in Discord client. Enter your application ID in Vyperia RPC.
3. Grant Usage Access, select games or extra apps, then start monitoring.

The app monitors Android foreground activity locally. It clears presence when the game is exited or the device locks. The Discord client handles publication. The app does not access Discord credentials, send messages or use a self-bot. Game icons can be configured with an application asset key or external HTTPS URL.

## Build in Termux

Install Java 17+, aapt2, apksigner, curl, Python, unzip and git. Run:

    bash tools/build-termux.sh

The APK is signed locally, with signing material stored in Termux's private home, outside this repository. The build downloads Android API 36 and R8 if they are not cached.

## Compatibility

The local Android Binder transport is experimental and is based on the installed Discord client's RPC interface. It is not the official Discord Social SDK distribution and can break after Discord updates. Discord must be installed, signed in and support its Android RPC service. An application ID is required. A successful local acknowledgment does not independently verify that the presence is visible to other users.

Official RPC requirements: https://github.com/discord/discord-api-docs/blob/main/developers/discord-social-sdk/development-guides/setting-rich-presence.mdx#rich-presence-without-authentication

## Presence customization and background operation

- Automatic store icons are opt-in. The app queries Google Play using the active package name and uses its publicly hosted icon URL for Discord's large activity image. No installed icon is uploaded. Missing listings fall back to the application's default Discord icon. Custom image mode accepts an uploaded asset key or HTTPS URL. The local activity preview uses the actual installed icon.
- Custom details and state are off by default. Enable them to supply your own text, otherwise the app uses the foreground app name and Android state.
- Background settings include a battery optimization exemption, system app/battery settings and optional sticky service restart after system process death. Force-stop, device reboot and OEM task killers may still require a manual restart.
- v1.0.0 replacement build uses versionCode 2 to support updating the original installation.
