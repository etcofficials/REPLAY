# make_update_metadata.py
# ETC Labs: writes replay-update.json for a REPLAY Android release from the APK itself, so the in-app updater's
# trusted metadata always matches the file that is published (size, SHA-256, version code, package, signer).
# Run: python -I tools/etc/make_update_metadata.py <apk> <tag> <channel stable|beta> <notes.md> <out.json>
import hashlib
import json
import os
import re
import subprocess
import sys
from datetime import datetime, timezone

BUILD_TOOLS = r"G:\studiofile\build-tools\36.0.0"
JAVA_HOME = r"G:\DevTools\jdk-21"


def badging(apk):
    out = subprocess.run([os.path.join(BUILD_TOOLS, "aapt2.exe"), "dump", "badging", apk], capture_output=True, text=True).stdout
    pkg = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", out)
    sdk = re.search(r"minSdkVersion:'(\d+)'", out)
    return pkg.group(1), int(pkg.group(2)), pkg.group(3), int(sdk.group(1))


def signer(apk):
    env = dict(os.environ, JAVA_HOME=JAVA_HOME)
    out = subprocess.run([os.path.join(BUILD_TOOLS, "apksigner.bat"), "verify", "--print-certs", apk], capture_output=True, text=True, env=env, shell=False).stdout
    return re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})", out).group(1)


def main():
    apk, tag, channel, notes_path, out_path = sys.argv[1:6]
    pkg, code, name, min_sdk = badging(apk)
    sha = hashlib.sha256(open(apk, "rb").read()).hexdigest()
    notes = open(notes_path, encoding="utf-8").read()
    meta = {
        "schema": 1,
        "packageName": pkg,
        "versionCode": code,
        "versionName": name,
        "channel": channel,
        "title": f"REPLAY {name}",
        "notes": notes,
        "minSdk": min_sdk,
        "publishedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "signingCertSha256": signer(apk),
        "apk": {
            "name": os.path.basename(apk),
            "url": f"https://github.com/etcofficials/REPLAY/releases/download/{tag}/{os.path.basename(apk)}",
            "size": os.path.getsize(apk),
            "sha256": sha,
        },
    }
    json.dump(meta, open(out_path, "w", encoding="utf-8"), indent=2)
    print(json.dumps({k: meta[k] for k in ("packageName", "versionCode", "versionName", "channel", "minSdk", "signingCertSha256")}), meta["apk"]["sha256"], meta["apk"]["size"])


if __name__ == "__main__":
    main()
