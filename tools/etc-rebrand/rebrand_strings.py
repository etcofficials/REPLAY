# ETC Labs tool for REPLAY (formerly ETC Music), a fork of Mochy Music by realidkroo, GPL-3.0.
#
# Rebrands Android string resources to REPLAY, one string at a time:
#   * strings that talk about the app itself say "REPLAY" (they said "Mochy", then "ETC Music")
#   * credits stay word for word: Mochy, ViviMusic and Metrolist keep their attribution (AGENTS.md, GPL-3.0)
#   * Mochy is named only where it has to be: credits, and the screens that bring a Mochy library over
#   * a few mixed strings get hand-written English text (OVERRIDES)
#   * format and protocol names (.mochypck, mochyymodule, mochy.fun links) are never touched
#   * etc_* strings are ETC Labs' own: only the old "ETC Music" name is changed in them, never a Mochy credit
#
# Safe to run again after merging upstream: it only changes what still needs changing.
# Usage: python -I tools/etc-rebrand/rebrand_strings.py [--check]

import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
RES_DIRS = [ROOT / "app/src/main/res", ROOT / "app/src/debug/res"]

BRAND = "REPLAY"

# kept word for word: credits and attribution to upstream, and the store/feed text that only Mochy's own
# Module Store shows (REPLAY switches the store off, ModuleFeed.FeedUrl is blank)
KEEP = {
    "wrapped_special_thanks", "developer_name",
    "supplemental_support_title",
    "modules_rule_5", "modules_rules_footnote", "modules_blocked_dev_url",
    "module_store_fork_get", "module_store_fork_devs_title", "module_store_fork_devs",
}
KEEP_PREFIXES = ("module_browser_", "module_store_")
OWN_PREFIX = "etc_"

# English text written by hand, used in values/ only; {B} is the brand
_OVERRIDES = {
    "app_name": "{B}",
    "modules_pack_trust_body": "This .mochypck isn\\'t signed by a trusted publisher. Its code runs in a locked sandbox, away from your files, logins and keys, but it still sees what {B} asks it, like the songs you search for. Only add packs from people you trust.",
    "module_store_fork_title": "The Module Store isn\\'t part of {B}",
    "module_store_fork_body": "The Module Store only answers the official builds of the app {B} is built on, so it isn\\'t available here.",
    "module_store_fork_users": "You can\\'t open the Module Store in {B}. Everything else works, including modules you add yourself from a link or a file.",
    "modules_pack_native": "This pack brings its own native code, and only officially signed packs can do that.",
    "onb_never_store": "{B} keeps your data on this phone. Nothing goes online unless you turn on {B} Cloud.",
    "profile_data_privacy_hint": "{B} keeps your data on this phone. Nothing goes online unless you turn on {B} Cloud.",
    "discord_information": "{B} shows your status through Discord\\'s own sign-in (OAuth), the way Discord\\'s Social SDK does. It never asks for or keeps your Discord password or account token, and you can disconnect it any time.",
    "supplemental_support_enjoying": "Enjoying {B}?",
    "supplemental_support_title": "Support Mochy, the app {B} is built on!",
    "supplemental_support_body": "thanks for trying {B}! it will always be free, no paywalls &lt;3\\n\\n{B} is built on Mochy Music by realidkroo. Supporting Mochy\\'s developer helps the whole project, no matter how small!! &lt;3\\ngiving a star to Mochy’s repo is already enough. and thanks again!",
    "tv_mochy_support": "Support Mochy",
    "tv_mochy_support_detail": "The project {B} is built on",
    "update_includes_features": "This update includes new features and the latest from {B} %1$s, making your app even more helpful. Learn more at %2$s.",
    "app_icon_family_mark": "{B}",
    "app_icon_family_outline": "{B} outline",
    "app_icon_family_anime": "Anime",
    "app_icon_anime_white": "Anime white",
    "app_icon_anime_dark": "Anime dark",
    "app_icon_anime_material": "Anime material u",
    "app_icon_anime_transparent": "Anime transparent",
    "customise_font_preview_artist_1": "{B} Mix",
    "mochy_equalizer": "{B} Equalizer",
    "eq_enable_title": "{B} Equalizer",
    "eq_preset_mochy_signature": "{B} Signature",
    "eq_label_mochy": "{B} Signature",
    "wrapped_logo_content_description": "{B} logo",
    "about_app_description": "{B} by ETC Labs. Your music. Your moment.\\nBuilt on Mochy Music by realidkroo.",
    "about_mochy_music_version": "{B} | %1$s",
    "about_github": "{B} source \\u2192",
    "terms_of_use_body": "{B} is a free, open-source music player from ETC Labs, built on Mochy Music by realidkroo and the projects credited in About, so anyone can read its code, check how it works and suggest changes. It\\'s a third-party app, which means it isn\\'t made by, affiliated with or endorsed by any music service, record label or artist whose content you may see in it. {B} doesn\\'t host, store or own any music, videos, lyrics or artwork. Everything you play comes from outside services, and their owners keep all rights to it. You\\'re responsible for how you use {B}, so please follow the laws where you live and the rules of any service you connect to. Modules come from other people, not from us, so only add ones you trust, since they can change what the app does. {B} is given to you as it is, with no promises. Things can break, services can change, and we can\\'t be held responsible for any loss or trouble that comes from using it. Your library, settings and history stay on your phone unless you sign in to a {B} Account and turn on {B} Cloud, which keeps a private copy of your playlists, likes, saved albums and artists, history and settings so your other devices can use them. Songs themselves are never uploaded. We don\\'t sell your data or track what you listen to. These terms can change as {B} grows, and if they do, we\\'ll show them to you again. By using {B}, you agree to all of this.",
    "storage_export_note": "They\\'re copied into a replay-preserve folder wherever you pick. Your downloads stay where they are.",
    "storage_export_card_detail": "Saves into replay-preserve on your memory card",
    "storage_place_folder_note": "{B} saves into a {B} folder inside the one you pick, so nothing else in there is touched.",
    "computer_copied": "%1$s is on this phone now, in Music/{B}",
    "onb_welcome_title": "Welcome to\\n{B}",
    "onb_welcome_to_mochy": "welcome to {B}!",
    "discord_target_mochy": "{B}",
    "discord_image_app_logo": "{B} logo",
    "discord_ph_app": "{B}",
    "tutorial_artist": "{B}",
    "mochy_1": "{B} (Fluid)",
    "wrapped_intro_title": "{B}",
    "wrapped_end_thanks": "Thanks for listening with {B}!",
    "tv_welcome": "welcome\\nto {B}",
    # the backup import is also how Mochy users bring their library over, so these name both apps
    "import_mochy_backup_title": "Mochy or {B} backup",
    "onb_import_backup_desc": "if you have a Mochy or {B} backup",
    "onb_import_local_desc": "A Mochy or {B} export or backup (.zip), or a playlist .csv",
    "onb_not_a_backup": "That file isn\\'t a Mochy or {B} backup, or a playlist .csv.",
    "onb_import_csv_desc": "A playlist file from TuneMyMusic, Exportify, Mochy or {B}",
    "onb_old_title": "I\\'ve used Mochy or {B}",
    "onb_new_title": "I\\'m new to {B}",
    # the profile's app section; its community banner only shows when ETC_COMMUNITY_URL is set
    "profile_section_mochy_stuff": "about {B}",
    "profile_join_bar_title": "Join the {B} community!",
    "profile_join_discord": "Join the {B} community!",
    # About: these rows are about Mochy's own developer, so they say so
    "about_support_me": "Support Mochy\\'s developer :3 \\u2192",
    "about_meet_lead_dev": "Meet Mochy\\'s lead dev",
}
OVERRIDES = {k: v.replace("{B}", BRAND) for k, v in _OVERRIDES.items()}

STRING_RE = re.compile(r'(<string\b[^>]*\bname="([^"]+)"[^>]*>)(.*?)(</string>)', re.S)
PLURALS_RE = re.compile(r'(<plurals\b[^>]*\bname="([^"]+)"[^>]*>)(.*?)(</plurals>)', re.S)
ARRAY_RE = re.compile(r'(<string-array\b[^>]*\bname="([^"]+)"[^>]*>)(.*?)(</string-array>)', re.S)

# a whole word that isn't part of a domain (mochy.fun), a file or format name (.mochypck) or a path;
# ascii letters only, so a name right next to CJK text (使用Mochy) still counts as a word
WORD = r"(?<![A-Za-z0-9_./@-])"
END = r"(?![A-Za-z0-9_-])(?!\.[A-Za-z0-9_])"

# the old ETC Music names, also used on etc_* strings
ETC_RULES = [
    (re.compile(r"ETC Music|ETC MUSIC"), BRAND),
    (re.compile(r"\bETC (Account|Cloud|Equalizer|Signature|Mix)\b"), BRAND + r" \1"),
    (re.compile(r"etc-music-preserve"), "replay-preserve"),
]
# Mochy as the app's own name
MOCHY_RULES = [
    (re.compile(WORD + r"[Mm]ochy [Mm]usic" + END), BRAND),
    (re.compile(WORD + r"mochy MUSIC" + END), BRAND),
    (re.compile(WORD + r"[Mm]ochy(?:\\'|’|')s" + END), BRAND + "\\'s"),
    (re.compile(WORD + r"[Mm]ochy" + END), BRAND),
]
# "an ETC Music" became "an REPLAY"
ARTICLE = re.compile(r"\b([Aa])n " + BRAND)


def is_kept(name: str) -> bool:
    return name in KEEP or name.startswith(KEEP_PREFIXES)


def rebrand_text(text: str, english: bool, own: bool) -> str:
    for rule, replacement in ETC_RULES + ([] if own else MOCHY_RULES):
        text = rule.sub(replacement, text)
    if english:
        text = ARTICLE.sub(lambda m: m.group(1) + " " + BRAND, text)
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
            new = rebrand_text(body, english, own=name.startswith(OWN_PREFIX))
        if new != body:
            changes += 1
        return open_tag + new + close

    def on_group(match):
        nonlocal changes
        open_tag, name, body, close = match.groups()
        if is_kept(name):
            return match.group(0)
        new = rebrand_text(body, english, own=name.startswith(OWN_PREFIX))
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
