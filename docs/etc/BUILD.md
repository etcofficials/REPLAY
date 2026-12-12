# Building ETC Music

ETC Music builds exactly like Mochy Music, which it is forked from. Nothing extra is needed for a working build;
every ETC Labs setting below is optional and only switches its own feature on.

## What you need

- Windows, macOS or Linux, about 10 GB free (the first build downloads a lot)
- JDK 21 (Android Studio's bundled JBR works too)
- Android SDK with platform `android-37`, build tools 36, NDK `27.0.12077973` and CMake `3.22.1`

On the ETC Labs workstation these live on G: (`G:\DevTools\jdk-21`, `G:\studiofile` for the SDK, `G:\Gradle\.gradle`
for Gradle's caches), and the project is `G:\ETC-Music`.

## local.properties

Create `local.properties` in the project root (it is never committed):

```properties
sdk.dir=G:/studiofile

# all optional, ETC Labs
ETC_WEBSITE_URL=https://...           # About and "Open ETC Music" links; blank hides them
ETC_SOURCE_URL=https://...            # where ETC Music's source is published (GPL-3.0 asks for it next to binaries)
ETC_UPDATE_REPO=owner/repo            # GitHub repo ETC Music releases come from; blank turns update checks off
ETC_DISCORD_ASSETS_BASE=https://...   # public folder with etc-music.png and the status pictures (assets/discord/v1)
ETC_SUPABASE_URL=https://xxxx.supabase.co
ETC_SUPABASE_ANON_KEY=...             # the public anon key, never the service-role key

# optional, inherited from Mochy
DISCORD_CLIENT_ID=...                 # ETC Music's Discord application (docs/etc/DISCORD.md)
LASTFM_API_KEY=...
LASTFM_SECRET=...
DROPBOX_APP_KEY=...                   # redirect URI: etc-music-backup://dropbox
ONEDRIVE_CLIENT_ID=...                # redirect URI: etc-music-backup://onedrive
```

## Build a debug APK

PowerShell:

```powershell
$env:JAVA_HOME = "G:\DevTools\jdk-21"
$env:GRADLE_USER_HOME = "G:\Gradle\.gradle"
cd G:\ETC-Music
.\gradlew.bat :app:assembleArm64FossDebug
```

Git Bash / macOS / Linux:

```bash
export JAVA_HOME=G:/DevTools/jdk-21 GRADLE_USER_HOME=G:/Gradle/.gradle
./gradlew :app:assembleArm64FossDebug
```

The APK lands in `app/build/outputs/apk/arm64Foss/debug/`. ETC Labs copies the ones it hands out to
`build-output/` (ignored by git).

Other variants work as in Mochy: `Universal` instead of `Arm64` for every CPU, `Gms` instead of `Foss` for Google
Cast, `Fdroid` without the self-update permission, `Release` instead of `Debug` for a fast, minified build.

| Build | Application id | Installs next to |
|---|---|---|
| debug | `com.etclabs.etcmusic.debug` | Mochy, Mochy debug, ETC Music release |
| release | `com.etclabs.etcmusic` | Mochy (`com.mochy.mochymusic`) |

## Install on a phone

```bash
G:/studiofile/platform-tools/adb.exe install -r build-output/ETC-Music-*-debug.apk
G:/studiofile/platform-tools/adb.exe shell am start -n com.etclabs.etcmusic.debug/com.mochyy.mochymusic.MainActivity
```

(The activity class keeps Mochy's Kotlin package name on purpose, see [CHANGES.md](CHANGES.md).)

## Signing

Debug builds use the standard Android debug key from the user's `.android` folder. A release build needs ETC Labs'
own key in `app/keystore/release.keystore` plus `STORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` in local.properties;
without it Gradle signs release with the debug key. ETC Labs' key is not, and can never be, Mochy's key, so ETC Music
can never install as an update over Mochy (see [MIGRATION.md](MIGRATION.md)).

## Re-applying the rebrand after merging upstream

```bash
git fetch upstream
git merge upstream/main
python -I tools/etc-rebrand/rebrand_strings.py   # new strings that mention Mochy
python -I tools/etc-rebrand/check_strings.py     # catches strings aapt would reject
python -I tools/etc-rebrand/make_icons.py        # only if upstream changed the icon files
```

Then review new Kotlin text with `git grep -n '"[^"]*Mochy' -- app/src/main/kotlin`.

## Checks

```bash
./gradlew :app:compileArm64FossDebugKotlin   # does it compile?
./gradlew testDebugUnitTest                  # unit tests
```
