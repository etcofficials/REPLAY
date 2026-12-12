# ETC Labs tool for ETC Music (a fork of Mochy Music by realidkroo, GPL-3.0).
#
# Rebrands Android string resources from Mochy to ETC Music, one string at a time:
#   * strings that talk about the app itself say "ETC Music"
#   * strings that really are about upstream Mochy keep saying Mochy (Mochy's Bar, the Mochy
#     Module Store, packs signed with the Mochy maintainer's key, credits, the developer donation)
#   * a few mixed strings get hand-written English text (OVERRIDES)
#   * format and protocol names (.mochypck, mochyymodule, mochy.fun links) are never touched
#
# Safe to run again after merging upstream: it only changes what still needs changing.
# Usage: python -I tools/etc-rebrand/rebrand_strings.py [--check]

import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
RES_DIRS = [ROOT / "app/src/main/res", ROOT / "app/src/debug/res"]

# kept word for word: these describe upstream Mochy, not this app
KEEP = {
    "wrapped_special_thanks", "developer_name",
    "profile_join_bar_title", "profile_join_discord", "profile_section_mochy_stuff",
    "supplemental_support_title",
    "modules_rule_5", "modules_rules_footnote", "modules_blocked_dev_url",
    "module_store_fork_get", "module_store_fork_devs_title", "module_store_fork_devs",
    "modules_pack_native",
}
# etc_* strings are ETC Labs' own and already say exactly what they mean, Mochy credits included
KEEP_PREFIXES = ("module_browser_", "module_store_", "etc_")

# English text written by hand, used in values/ only (translations keep their own wording for these)
OVERRIDES = {
    "app_name": "ETC Music",
    "modules_pack_trust_body": "This .mochypck isn\\'t signed with Mochy\\'s key. Its code runs in a locked sandbox, away from your files, logins and keys, but it still sees what ETC Music asks it, like the songs you search for. Only add packs from people you trust.",
    "module_store_fork_title": "The Module Store is Mochy\\'s",
    "module_store_fork_body": "ETC Music is built on Mochy, and Mochy\\'s Module Store only answers official Mochy builds, so it isn\\'t available here.",
    "module_store_fork_users": "You can\\'t open the Module Store in ETC Music. Everything else works, including modules you add yourself from a link or a file.",
    "modules_pack_native": "This pack brings its own native code, and only packs signed by Mochy\\'s maintainer can do that.",
    "onb_never_store": "ETC Music keeps your data on this phone. Nothing goes online unless you turn on ETC Cloud.",
    "profile_data_privacy_hint": "ETC Music keeps your data on this phone. Nothing goes online unless you turn on ETC Cloud.",
    "discord_information": "ETC Music shows your status through Discord\\'s own sign-in (OAuth), the way Discord\\'s Social SDK does. It never asks for or keeps your Discord password or account token, and you can disconnect it any time.",
    "supplemental_support_enjoying": "Enjoying ETC Music?",
    "supplemental_support_title": "Support Mochy, the app ETC Music is built on!",
    "supplemental_support_body": "thanks for trying ETC Music! it will always be free, no paywalls &lt;3\\n\\nETC Music is built on Mochy Music by realidkroo. Supporting Mochy\\'s developer helps the whole project, no matter how small!! &lt;3\\ngiving a star to Mochy’s repo is already enough. and thanks again!",
    "tv_mochy_support": "Support Mochy",
    "tv_mochy_support_detail": "The project ETC Music is built on",
    "update_includes_features": "This update includes new features and the latest from ETC Music %1$s, making your app even more helpful. Learn more at %2$s.",
    "app_icon_family_anime": "Anime",
    "app_icon_anime_white": "Anime white",
    "app_icon_anime_dark": "Anime dark",
    "app_icon_anime_material": "Anime material u",
    "app_icon_anime_transparent": "Anime transparent",
    "customise_font_preview_artist_1": "ETC Mix",
    "mochy_equalizer": "ETC Equalizer",
    "eq_enable_title": "ETC Equalizer",
    "eq_preset_mochy_signature": "ETC Signature",
    "eq_label_mochy": "ETC Signature",
    "wrapped_logo_content_description": "ETC Music logo",
    "about_app_description": "ETC Music by ETC Labs.\\nBuilt on Mochy Music by realidkroo.",
    "about_github": "ETC Music source \\u2192",
    "terms_of_use_body": "ETC Music is a free, open-source app from ETC Labs, built on Mochy Music by realidkroo and the projects credited in About, so anyone can read its code, check how it works and suggest changes. It\\'s a third-party app, which means it isn\\'t made by, affiliated with or endorsed by any music service, record label or artist whose content you may see in it. ETC Music doesn\\'t host, store or own any music, videos, lyrics or artwork. Everything you play comes from outside services, and their owners keep all rights to it. You\\'re responsible for how you use ETC Music, so please follow the laws where you live and the rules of any service you connect to. Modules come from other people, not from us, so only add ones you trust, since they can change what the app does. ETC Music is given to you as it is, with no promises. Things can break, services can change, and we can\\'t be held responsible for any loss or trouble that comes from using it. Your library, settings and history stay on your phone unless you sign in to an ETC Account and turn on ETC Cloud, which keeps a private copy of your playlists, likes, saved albums and artists, history and settings so your other devices can use them. Songs themselves are never uploaded. We don\\'t sell your data or track what you listen to. These terms can change as ETC Music grows, and if they do, we\\'ll show them to you again. By using ETC Music, you agree to all of this.",
    "storage_export_note": "They\\'re copied into an etc-music-preserve folder wherever you pick. Your downloads stay where they are.",
    "storage_export_card_detail": "Saves into etc-music-preserve on your memory card",
    "storage_place_folder_note": "ETC Music saves into an ETC Music folder inside the one you pick, so nothing else in there is touched.",
    "computer_copied": "%1$s is on this phone now, in Music/ETC Music",
    "onb_welcome_title": "Welcome to\\nETC Music!",
    "discord_target_mochy": "ETC Music",
    "discord_image_app_logo": "ETC Music logo",
    # the backup import is also how Mochy users bring their library over, so these name both apps
    "import_mochy_backup_title": "Mochy or ETC Music backup",
    "onb_import_backup_desc": "if you have a Mochy or ETC Music backup",
    "onb_import_local_desc": "A Mochy or ETC Music export or backup (.zip), or a playlist .csv",
    "onb_not_a_backup": "That file isn\\'t a Mochy or ETC Music backup, or a playlist .csv.",
    "onb_import_csv_desc": "A playlist file from TuneMyMusic, Exportify, Mochy or ETC Music",
    # About: these rows are about Mochy's own developer, so they say so
    "about_support_me": "Support Mochy\\'s developer :3 \\u2192",
    "about_meet_lead_dev": "Meet Mochy\\'s lead dev",
    "onb_old_title": "I\\'ve used Mochy or ETC Music",
}

STRING_RE = re.compile(r'(<string\b[^>]*\bname="([^"]+)"[^>]*>)(.*?)(</string>)', re.S)
PLURALS_RE = re.compile(r'(<plurals\b[^>]*\bname="([^"]+)"[^>]*>)(.*?)(</plurals>)', re.S)
ARRAY_RE = re.compile(r'(<string-array\b[^>]*\bname="([^"]+)"[^>]*>)(.*?)(</string-array>)', re.S)

# a whole word Mochy that isn't part of a domain (mochy.fun), a file or format name (mochy-preserve, .mochypck) or a path
# ascii letters only, so Mochy right next to CJK text (使用Mochy) still counts as a word
WORD = r"(?<![A-Za-z0-9_./@-])"
END = r"(?![A-Za-z0-9_-])(?!\.[A-Za-z0-9_])"
RULES = [
    (re.compile(WORD + r"[Mm]ochy [Mm]usic" + END), "ETC Music"),
    (re.compile(WORD + r"mochy MUSIC" + END), "ETC MUSIC"),
    (re.compile(WORD + r"[Mm]ochy(?:\\'|’|')s" + END), "ETC Music\\'s"),
    (re.compile(WORD + r"[Mm]ochy" + END), "ETC Music"),
]
ARTICLE = re.compile(r"\b([Aa]) ETC Music")


def is_kept(name: str) -> bool:
    return name in KEEP or name.startswith(KEEP_PREFIXES)


def rebrand_text(text: str, english: bool) -> str:
    for rule, replacement in RULES:
        text = rule.sub(replacement, text)
    if english:
        text = ARTICLE.sub(lambda m: m.group(1) + "n ETC Music", text)
    return text


def process(path: pathlib.Path, english: bool) -> int:
    original = path.read_text(encoding="utf-8")
    # hand-written text is for the main app's English strings; the debug build keeps its own "... Debug" name
    overrides = OVERRIDES if english and RES_DIRS[0] in path.parents else {}
    changes = 0

    def on_string(match):
        nonlocal changes
        open_tag, name, body, close = match.groups()
        if name in overrides:
            new = overrides[name]
        elif is_kept(name):
            return match.group(0)
        else:
            new = rebrand_text(body, english)
        if new != body:
            changes += 1
        return open_tag + new + close

    def on_group(match):
        nonlocal changes
        open_tag, name, body, close = match.groups()
        if is_kept(name):
            return match.group(0)
        new = rebrand_text(body, english)
        if new != body:
            changes += 1
        return open_tag + new + close

    text = PLURALS_RE.sub(on_group, original)
    text = ARRAY_RE.sub(on_group, text)
    text = STRING_RE.sub(on_string, text)
    if text != original and "--check" not in sys.argv:
        path.write_text(text, encoding="utf-8", newline="\n")
    return changes


def main():
    total = 0
    for res in RES_DIRS:
        for folder in sorted(res.glob("values*")):
            english = folder.name == "values"
            for xml in sorted(folder.glob("*.xml")):
                n = process(xml, english)
                if n:
                    total += n
                    print(f"{xml.relative_to(ROOT)}: {n}")
    print(f"{'would change' if '--check' in sys.argv else 'changed'} {total} strings")


if __name__ == "__main__":
    main()
