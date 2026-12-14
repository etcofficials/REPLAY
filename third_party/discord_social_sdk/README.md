# Discord Social SDK (not included)

REPLAY can show Discord Rich Presence through the Discord app on the phone, with no sign-in, using Discord's
official Social SDK (1.10 or newer). The SDK is Discord's own closed binary, so it isn't in this repository.

## Enabling it
1. In the Discord Developer Portal, open the REPLAY application (ID 1581739037344014497), then
   **Discord Social SDK → Getting Started**. Fill in and submit the form, which enables the Social SDK.
2. Open **Discord Social SDK → Downloads** and download the Android package.
3. Put `discord_partner_sdk.aar` in this folder: `third_party/discord_social_sdk/discord_partner_sdk.aar`.
4. Build. Gradle sees the file and does three things:
   - adds the AAR, with Prefab for its native library;
   - turns on the `replay_discord` native bridge (`app/src/main/cpp/discord/replay_discord.cpp`);
   - sets `BuildConfig.DISCORD_SOCIAL_SDK = true`.

Without the file, the build is unchanged and REPLAY uses the signed-in route (OAuth) for presence.

## Licence
Read Discord's terms for the SDK before shipping it. REPLAY is GPL-3.0; bundling a closed library may need the
copyright holders' permission. The `.aar` is git-ignored, so it's never published with the source.
