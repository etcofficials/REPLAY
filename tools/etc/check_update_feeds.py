# check_update_feeds.py
# ETC Labs: asks GitHub, without signing in, whether the installed apps can see the newest release. For Android and for
# Windows it finds the newest public download, then the update information the app reads (a public android-v... or
# windows-v... release with its update file), and checks that it names that very file, size and SHA-256.
# Run: python -I tools/etc/check_update_feeds.py   (exit code 1 when people would not be offered the newest version)
import json
import os
import sys
import urllib.request

REPO = "etcofficials/REPLAY"
PLATFORMS = {
    "Android": ("android-v", "replay-update.json", "apk", ".apk"),
    "Windows": ("windows-v", "replay-windows-update.json", "installer", "-setup.exe"),
}


def get(url):
    headers = {"User-Agent": "REPLAY-update-check", "Accept": "application/vnd.github+json"}
    # only against GitHub's hourly limit; drafts are left out below whoever asks
    if os.environ.get("GH_TOKEN") and url.startswith("https://api.github.com/"):
        headers["Authorization"] = "Bearer " + os.environ["GH_TOKEN"]
    with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=30) as r:
        return r.read()


def problem(releases, platform, read=get):
    """what keeps [platform]'s app from offering the newest public download, or None when it does"""
    prefix, name, key, ending = PLATFORMS[platform]
    public = [r for r in releases if not r["draft"] and not r["prerelease"]]
    files = [(r, a) for r in public for a in r["assets"] if a["name"].endswith(ending)]
    if not files:
        return "no public download at all"
    release, newest = max(files, key=lambda f: f[0]["published_at"])
    feeds = []
    # the apps read the first 20 (Android) or 30 (Windows) releases
    for r in releases[: 20 if platform == "Android" else 30]:
        meta = next((a for a in r["assets"] if a["name"] == name), None)
        if r["draft"] or r["prerelease"] or not r["tag_name"].startswith(prefix) or not meta:
            continue
        feeds.append(json.loads(read(meta["browser_download_url"])))
    if not feeds:
        return "no public update information"
    best = max(feeds, key=lambda f: f["versionCode"])
    if best[key]["url"] != newest["browser_download_url"]:
        return f"the apps are offered {best['versionName']} ({best[key]['name']}), but {release['tag_name']} is the newest release: publish its {prefix}... release"
    if best[key]["size"] != newest["size"] or "sha256:" + best[key]["sha256"] != newest["digest"]:
        return f"the size or SHA-256 in {name} isn't that of {newest['name']}"
    return None


def main():
    releases = json.loads(get(f"https://api.github.com/repos/{REPO}/releases?per_page=30"))
    found = {p: problem(releases, p) for p in PLATFORMS}
    for p, why in found.items():
        print(f"{p}: " + (f"PROBLEM: {why}" if why else "the newest version is offered, and its file matches"))
    return 1 if any(found.values()) else 0


if __name__ == "__main__":
    sys.exit(main())
