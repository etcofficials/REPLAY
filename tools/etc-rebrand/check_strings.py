# ETC Labs tool for ETC Music: finds string resources aapt would reject after a rebrand
# (a bare, unescaped apostrophe inside a <string>). Usage: python -I tools/etc-rebrand/check_strings.py
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
STRING = re.compile(r'<string\b[^>]*name="([^"]+)"[^>]*>(.*?)</string>', re.S)
bad = 0
for xml in sorted((ROOT / "app/src").glob("*/res/values*/*.xml")):
    for name, body in STRING.findall(xml.read_text(encoding="utf-8")):
        if body.startswith('"') and body.endswith('"'):
            continue
        raw = re.sub(r"\\.", "", body)
        if "'" in raw:
            bad += 1
            print(f"{xml.relative_to(ROOT)}: {name}")
print(f"{bad} problem strings")
sys.exit(1 if bad else 0)
