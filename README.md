# Vyperia RPC

Vyperia RPC shares a chosen Android activity with Discord on Android 10 and newer.

## Set up

1. Open **Connection** and link your Discord account. Enable activity sharing in Discord.
2. Open **Activity**. Choose **Manual activity** or **Follow tracked apps**. The second option needs Android Usage Access.
3. Select games or apps under **Apps**. Return to **Activity** and tap **Start activity**.

The Activity screen distinguishes a connected session, an activity waiting for a reply, and an activity acknowledged by Discord. The activity display name follows the selected app (or manual activity name), while the registered Discord application identity stays unchanged. Your Discord settings govern who can see an activity.

## Customize

- Pick Playing, Listening, Watching, or Competing. Set the details and state separately or leave a line empty. Use **Insert field** for the app name, phone name, model, Android version, API level, or battery. The preview shows the result.
- Choose the Discord application icon, a Discord asset key, an HTTPS image, or the actual Android icon. Every tracked app can override the default. Use **Export installed icon** to save a PNG for your own image host or Discord application assets.
- Installed icon hosting is optional. With permission, the app sends a 256 px PNG to TempFile (48 hours) or Litterbox (72 hours). Existing users can enable TempFile in Connection > Sharing and privacy. Returned image URLs are validated before publication. The status shows when the icon is ready or when the Discord application icon is used instead. An asset key and an HTTPS URL work without uploads.
- Enable or hide the elapsed timer, reset it, or pause activity while the phone is locked. The app preserves the current game during floating-window focus changes and respects your background grace period.
- **Remember this Discord link** encrypts the refresh token with Android Keystore. Disconnect account removes the local link. Reconnect activity opens a new presence session. The optional online-status setting applies while the account session is connected.

## Build

For the official ARM64 Social SDK build, download the Android release AAR from the [Discord Developer Portal](https://discord.com/developers/applications/select/social-sdk/downloads). Use an application registered for the intended integration with a configured Public Client and mobile callback. See [Discord account linking on mobile](https://docs.discord.com/developers/discord-social-sdk/development-guides/account-linking-on-mobile).

```bash
gradle :app:assembleDebug -PdiscordSdkAar=/path/to/discord_partner_sdk.aar -PdiscordApplicationId=YOUR_APPLICATION_ID
```

For Termux on an ARM64 device, install Java 17 or later, clang, aapt2, apksigner, curl, Python, and unzip. Build the local edition once to prepare the Android tools and signing key. Place the release AAR at `~/.cache/vyperia-rpc/social-sdk/discord_partner_sdk.aar`.

```bash
bash tools/build-termux.sh /sdcard/Download/Vyperia-RPC-Local.apk
DISCORD_APPLICATION_ID=YOUR_APPLICATION_ID bash tools/build-social-termux.sh /sdcard/Download/Vyperia-RPC.apk
```

The local edition is an optional compatibility path and requires an Android Discord client exposing its RPC service. The full edition uses the official Social SDK for standalone account presence. The SDK can acknowledge an activity update. Clearing an activity returns no receipt. Vyperia requests a clear before shutting the session down.

[Privacy policy](PRIVACY.md)

## Detailed activity (optional)

Enable Roblox, TikTok or media metadata independently on the Activity page. Roblox uses the locally filtered native join/leave logs and public metadata (requires root; never asks for a cookie). Enable BloxstrapRPC separately for compatible games to provide activity text, timestamps and Roblox images. Its dedicated artwork switch uses game and map images instead of the installed app icon. TikTok works only on supported visible feed controls and needs optional Accessibility permission. Captions are not always exposed, so it falls back to creator or sound. Other apps use active media sessions with optional notification access. Local preview never starts Discord presence. Detailed public artwork is separately opt-in and uses public allowlisted HTTPS URLs only.
