# How REPLAY is released

One version is three GitHub releases, because the apps people already have only look at tags that start with their own
platform's name:

| Release | Holds | Read by |
|---|---|---|
| `v2.0` (marked Latest) | the APK, the Windows installer, their `.sha256` files and the release notes | people, and the ETC Labs website |
| `android-v2.0` | only `replay-update.json` | REPLAY for Android, when it checks for updates |
| `windows-v2.0` | only `replay-windows-update.json` | REPLAY for Windows, when it checks for updates |

The two small ones point at the files in the first. Publish `v2.0` first and check its files, then the other two: an app
must never be offered an update that isn't there yet.

## Files here

Each version has a folder: `NOTES.md` (the release notes), `android.md` and `windows.md` (the short notes the update
pop-up shows: its first six points, one line each), and the two update files exactly as published.

## Making the update files

```
python -I tools/etc/make_update_metadata.py <the APK> v2.0 stable releases/2.0/android.md releases/2.0/replay-update.json
python -I tools/etc/make_windows_update_metadata.py <the installer> 2.0 v2.0 stable releases/2.0/windows.md releases/2.0/replay-windows-update.json
```

They read the size, checksum, version and signer from the files themselves. Afterwards run the tests: `Release20UpdateTest`
(Android) and `DesktopLogicTest` (Windows) read these files with the apps' own update rules, so a mistake shows before
anyone is offered the update. The version code has to rise every time, and the APK has to keep the same signing key, or
phones refuse it.
