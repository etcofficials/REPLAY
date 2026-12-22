# make_windows_update_metadata.py
# ETC Labs: writes replay-windows-update.json for a REPLAY Windows release from the installer itself, so what the in-app
# updater trusts (size, SHA-256, address) always matches the published file. The Android one is make_update_metadata.py.
# Run: python -I tools/etc/make_windows_update_metadata.py <setup.exe> <version> <tag holding the file> <channel> <notes.md> <out.json>
import hashlib
import json
import os
import sys
from datetime import datetime, timezone


def version_code(version):
    """the same number Updates.codeOf gives in the app: 2.0 and 2.0.0 are 20000, 1.2.3 is 10203"""
    major, minor, patch = ([int(x) for x in version.split(".")] + [0, 0])[:3]
    return major * 10_000 + minor * 100 + patch


def main():
    exe, version, tag, channel, notes_path, out_path = sys.argv[1:7]
    name = os.path.basename(exe)
    if version not in name:
        sys.exit(f"{name} isn't named for version {version}")
    meta = {
        "schema": 1,
        "platform": "windows",
        "versionName": version,
        "versionCode": version_code(version),
        "channel": channel,
        "notes": open(notes_path, encoding="utf-8").read(),
        "publishedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "minVersionCode": 0,
        "critical": False,
        "installer": {
            "name": name,
            "url": f"https://github.com/etcofficials/REPLAY/releases/download/{tag}/{name}",
            "size": os.path.getsize(exe),
            "sha256": hashlib.sha256(open(exe, "rb").read()).hexdigest(),
        },
    }
    json.dump(meta, open(out_path, "w", encoding="utf-8", newline="\n"), indent=2)
    print(meta["versionName"], meta["versionCode"], meta["installer"]["sha256"], meta["installer"]["size"])


if __name__ == "__main__":
    main()
