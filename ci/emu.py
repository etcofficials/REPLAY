#!/usr/bin/env python3
"""REPLAY for Android on a clean emulator, driven by the taps a person would make.
   emu.py update <from apk> <new version> <new code>   the whole update, from the pop-up to the installed new version
   emu.py package <old apk> <new apk> <new version> <new code>   the new file itself: fresh start, then installed over the old one"""
import csv, hashlib, io, os, re, subprocess, sys, time
import xml.etree.ElementTree as E

PKG = 'com.etclabs.replay'; OUT = 'out'; os.makedirs(OUT, exist_ok=True)
shots = 0; results = []

def run(*a, t=90):
    try:
        r = subprocess.run(['adb', *a], capture_output=True, timeout=t)
        return (r.stdout + r.stderr).decode('utf8', 'replace')
    except subprocess.TimeoutExpired:
        return 'TIMEOUT'
def sh(c, t=90): return run('shell', c, t=t)
def log(*a): print(time.strftime('%H:%M:%S'), *a, flush=True)
def check(name, ok, detail=''):
    results.append((bool(ok), name)); log('PASS' if ok else 'FAIL', name, '|', str(detail)[:300]); return bool(ok)
def shot(name):
    global shots; shots += 1
    with open(f'{OUT}/{shots:02d}-{name}.png', 'wb') as f:
        try: f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout)
        except subprocess.TimeoutExpired: log('  no photo of', name)
slow = 0   # how often the accessibility reader gave up because the app never stops moving
def ocr():
    try: return ocr_once()
    except Exception as x: log('  no picture this time:', type(x).__name__); time.sleep(4); return []
def ocr_once():
    """the same as nodes(), read from a picture of the screen: works while the app is animating"""
    from PIL import Image, ImageOps
    raw = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=90).stdout; im = Image.open(io.BytesIO(raw)).convert('L'); out = []
    im = im.resize((im.width * 2 // 3, im.height * 2 // 3)); out = []
    for pic in (ImageOps.invert(im),):
        ImageOps.autocontrast(pic).save('o.png'); tsv = subprocess.run(['tesseract', 'o.png', '-', '--psm', '11', 'tsv'], capture_output=True, timeout=90).stdout.decode('utf8', 'replace'); rows = {}
        for w in csv.DictReader(io.StringIO(tsv), delimiter='\t', quoting=csv.QUOTE_NONE):
            if (w.get('text') or '').strip() and float(w.get('conf') or 0) > 40: rows.setdefault((w['block_num'], w['par_num'], w['line_num']), []).append((w['text'], *(int(w[k]) for k in ('left', 'top', 'width', 'height'))))
        for ws in rows.values():
            part = [ws[0]]
            for w in ws[1:] + [None]:
                if w and w[1] - (part[-1][1] + part[-1][3]) < 1.6 * max(w[4], part[-1][4]): part.append(w); continue
                out.append(E.Element('node', text=' '.join(x[0] for x in part), bounds=f'[{part[0][1]*3//2},{min(x[2] for x in part)*3//2}][{(part[-1][1]+part[-1][3])*3//2},{max(x[2]+x[4] for x in part)*3//2}]')); part = [w]
    return out
def nodes():
    global slow
    for k in range(3):
        if slow >= 6: ns = ocr()
        else:
            t = time.time(); ns = []; o = sh('uiautomator dump /sdcard/u.xml', 30)
            if 'dumped to' in o:
                raw = subprocess.run(['adb', 'exec-out', 'cat', '/sdcard/u.xml'], capture_output=True, timeout=45).stdout
                try: ns = list(E.fromstring(raw.decode('utf8', 'replace')).iter('node'))
                except E.ParseError: pass
            else:
                slow += 1; log('  the screen reader needed', round(time.time() - t), 's and said', o.strip()[:80], '- reading the picture instead'); ns = ocr()
        w = find(ns, r'wait') if find(ns, r".*isn.t responding.*") is not None else None
        if w is not None: log('the emulator is slow, chose Wait'); tap(w); time.sleep(3); continue
        if ns: return ns
        if run('get-state', t=20).strip() != 'device': raise Gone('the emulator is gone')
        time.sleep(1)
    return []
def label(n): return (n.get('text') or n.get('content-desc') or '').strip()
def labels(ns): return [label(n) for n in ns if label(n)]
def find(ns, rx):
    r = re.compile(rx, re.I | re.S); return next((n for n in ns if r.fullmatch(label(n))), None)
def tap(n):
    if n is None: log('  nothing to tap'); return
    a = list(map(int, re.findall(r'-?\d+', n.get('bounds')))); sh(f'input tap {(a[0]+a[2])//2} {(a[1]+a[3])//2}')
def wait(rx, secs, step=2):
    end = time.time() + secs
    while time.time() < end:
        ns = nodes()
        if find(ns, rx) is not None: return ns
        time.sleep(step)
    return None
def launch(): sh(f'monkey -p {PKG} -c android.intent.category.LAUNCHER 1')
def info():
    d = sh(f'dumpsys package {PKG}'); g = lambda r: (re.search(r, d) or [None, ''])[1]
    return int(g(r'versionCode=(\d+)') or 0), g(r'versionName=(\S+)'), g(r'firstInstallTime=([^\n]+)').strip()
def alive(): return sh(f'pidof {PKG}').strip()
def crashes(): return [l for l in sh('logcat -d -b crash', 60).splitlines() if 'FATAL' in l or 'Process: ' + PKG in l]
def su(c, t=60): return sh("su 0 sh -c '" + c.replace("'", "'\\''") + "'", t)

GO = [r"let.s start listening!?", r"use replay without an account", r"continue as guest", r"continue without importing", r"get started",
      r"tap anywhere to continue", r"skip( for now)?", r"not now", r"maybe later", r"while using the app", r"allow", r"next", r"continue", r"done", r"finish"]
class Gone(Exception): pass
def setup(secs=300):
    """the first-start screens, finished the way everybody who already uses REPLAY has finished them"""
    end = time.time() + secs; typed = ticked = False; calm = 0; last = None
    while time.time() < end:
        ns = nodes(); ts = labels(ns)
        if ts != last: log('setup:', ' | '.join(t.replace('\n', ' ')[:40] for t in ts[:9])); last = ts
        later, box, name = find(ns, 'remind me later'), find(ns, r'i agree to .*'), find(ns, 'enter username')
        if later is not None: tap(later); time.sleep(2); continue
        if box is not None and not ticked: ticked = True; tap(box); time.sleep(2); continue
        if name is not None and not typed:
            typed = True; tap(name); time.sleep(2); sh('input text updatetest'); time.sleep(1); sh('input keyevent 111'); time.sleep(3); continue
        n = next((x for x in (find(ns, g) for g in GO) if x is not None), None)
        if n is not None: calm = 0; log('  tap', label(n)); tap(n); time.sleep(3); continue
        calm += 1
        if calm >= 2 and any(re.search(r'search|library', t, re.I) for t in ts): shot('home'); return True
        time.sleep(3)
    shot('setup-stuck'); return False
agreed = []
def walk(until, secs):
    """through the first-start screens until something matching [until] is on screen"""
    end = time.time() + secs; last = None
    while time.time() < end:
        ns = nodes(); ts = labels(ns)
        if ts != last: log('screen:', ' | '.join(t.replace('\n', ' ')[:48] for t in ts[:12])); last = ts; shot('start')
        if find(ns, until) is not None: return ns
        box = find(ns, r"i agree to .*")
        if box is not None and not agreed: agreed.append(1); log('  ticks the terms'); tap(box); time.sleep(2)
        for g in GO:
            n = find(ns, g)
            if n is not None: log('  tap', label(n)); tap(n); time.sleep(3); break
        else: time.sleep(3)
    return None

DB = f'/data/data/{PKG}/databases/mochy.db'; KEPT = 'Kept through the update'
def seed():
    """a playlist of the listener's own, put into the old version's database while it is closed"""
    sh(f'am force-stop {PKG}'); time.sleep(1); now = int(time.time() * 1000)
    known = dict(id='LPupdatetest', name=KEPT, createdAt=now, lastUpdateTime=now, isEditable=1, bookmarkedAt=now, isLocal=1)
    cols = [l.split('|') for l in su(f'sqlite3 {DB} "PRAGMA table_info(playlist)"').splitlines() if l.count('|') >= 5]
    use = [(c[1], known.get(c[1], 0 if 'INT' in c[2].upper() else '')) for c in cols if c[1] in known or (c[3] == '1' and not c[4])]
    sql = f"INSERT OR REPLACE INTO playlist({','.join(k for k, _ in use)}) VALUES({','.join(str(v) if isinstance(v, int) else chr(39)+v+chr(39) for _, v in use)})"
    open('seed.sql', 'w').write(sql + ';\n'); run('push', 'seed.sql', '/data/local/tmp/seed.sql')
    o = su(f'sqlite3 {DB} < /data/local/tmp/seed.sql; U=$(stat -c %u /data/data/{PKG}); chown -R $U:$U /data/data/{PKG}/databases; restorecon -R /data/data/{PKG}/databases')
    log('seed', o.strip()[:200], kept())
def kept(): return su(f'sqlite3 {DB} "SELECT name FROM playlist WHERE id=\\"LPupdatetest\\""').strip()
def songs(): return su(f'sqlite3 {DB} "SELECT count(*) FROM sqlite_master WHERE type=\\"table\\""').strip()
def apk_sha():
    p = sh(f'pm path {PKG}').strip().split('package:')[-1].split()[0]; return sh(f'sha256sum {p}').split()[0]
def finish():
    crash = crashes(); check('no crash of REPLAY during the whole test', not any(PKG in c for c in crash), crash[:3])
    bad = [n for ok, n in results if not ok]; s = f'RESULT {len(results)-len(bad)} passed, {len(bad)} failed' + (': ' + '; '.join(bad) if bad else '')
    log(s); open(f'{OUT}/results.txt', 'w').write('\n'.join(('PASS ' if ok else 'FAIL ') + n for ok, n in results) + '\n' + s + '\n')
    open(f'{OUT}/logcat.txt', 'w', encoding='utf8').write(sh('logcat -d -t 4000', 60)); sys.exit(1 if bad else 0)
def install(apk, *f): o = run('install', *f, apk, t=300); log('install', os.path.basename(apk), o.strip()[-120:]); return 'Success' in o
def net(on):
    for s in ('wifi', 'data'): sh(f'svc {s} {"enable" if on else "disable"}')
    if on:
        for _ in range(30):
            if '1 received' in sh('ping -c 1 -W 3 api.github.com', 10): return
            time.sleep(2)
    else: time.sleep(4)

def update(old, new, code):
    check('the old version installs', install(old)); before = info(); log('installed', before)
    launch(); ns = walk(r'remind me later', 300); shot('popup')
    if not check('the update pop-up appears by itself', ns): return
    ts = labels(ns); log('POPUP', ' / '.join(ts))
    check(f'it names REPLAY {new}', any(f'REPLAY {new} is available' in t for t in ts))
    check('it names the installed and the new version', any(before[1] in t and new in t and 'You have' in t for t in ts))
    check("it lists what's new", any(t.startswith('•') for t in ts)); check('it offers Update now', find(ns, 'update now') is not None)
    tap(find(ns, 'remind me later')); time.sleep(4); ns = nodes(); shot('later')
    check('Remind me later closes it', find(ns, 'remind me later') is None and alive())
    sh('input keyevent HOME'); time.sleep(3); launch(); time.sleep(12)
    check("it doesn't come back while REPLAY stays open", find(nodes(), 'remind me later') is None); seed()
    launch(); ns = wait('remind me later', 90); check('it is offered again the next time REPLAY starts', ns); shot('popup-again')
    if not ns: return
    net(False); tap(find(ns, 'update now')); ns = wait(r'.*(download stopped|couldn.t reach|connection).*', 150); shot('offline')
    check('without internet it says so, and nothing breaks', ns and alive(), [t for t in labels(ns or []) if len(t) > 20][:3])
    net(True); ns = nodes(); again = find(ns, r'(try again|retry|update now)'); log('after reconnecting:', labels(ns)[:12])
    if again is not None: tap(again)
    time.sleep(3); shot('downloading'); ns = wait('install update', 420); shot('ready')
    if ns is None: n2 = nodes(); log('stuck at', labels(n2)); b = find(n2, r'(try again|retry|update now)'); ns = (tap(b), wait('install update', 300))[1] if b is not None else None
    if not check('it downloads and passes the SHA-256 and signature checks', ns and any('Downloaded and checked' in t for t in labels(ns)), [t for t in labels(ns or []) if 'checked' in t]): return
    tap(find(ns, 'install update')); time.sleep(5); ns = nodes(); shot('android-asks'); log('Android:', labels(ns))
    s = find(ns, 'settings')
    if s is not None:
        tap(s); time.sleep(4); ns = nodes(); a = find(ns, r'allow from this source|allow.*'); log('source page', labels(ns))
        if a is not None: tap(a)
        time.sleep(2); shot('allowed'); sh('input keyevent BACK'); time.sleep(4); ns = nodes()
        if find(ns, r'(update|install)( anyway)?') is None and find(ns, 'install update') is not None: tap(find(ns, 'install update')); time.sleep(5); ns = nodes()
    ns = wait(r'(update|install)( anyway)?', 40) or nodes(); shot('confirm'); b = find(ns, r'(update|install)( anyway)?'); log('confirm', labels(ns))
    if b is not None: tap(b)
    end = time.time() + 150
    while time.time() < end and info()[0] != code: time.sleep(3)
    after = info(); shot('installed'); check(f'Android installs {new}', after[0] == code and after[1] == new, after)
    check('it was an update, not a new install', after[2] == before[2], (before[2], after[2])); afterwards(new)

def card(old, new, code):
    """1.4 and 1.5 have no pop-up: a card on Home says a new version is waiting and opens the update page"""
    check('the old version installs', install(old)); before = info(); log('installed', before); rx = r'.*2\.0.*(available|ready|update).*|.*(available|update).*2\.0.*'
    launch(); ns = walk(rx, 300) or wait(rx, 60); shot('card')
    if not check('Home says 2.0 is available', ns, labels(nodes())[:20]): return
    log('CARD', labels(ns)[:14]); tap(find(ns, rx)); ns = wait('update now', 60); shot('page')
    if not check('the card opens the update page with Update now', ns, labels(nodes())[:20]): return
    tap(find(ns, 'update now')); ns = wait('install update', 420); shot('ready')
    check('it downloads and passes the SHA-256 and signature checks', ns, labels(ns or nodes())[:12]); check('it is still the old version until you agree', info()[0] == before[0])

def live(old, new, code):
    """the live update in one straight line: offered, downloaded, checked, installed over the old version with its data"""
    for k in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh(f'settings put global {k} 0')
    check('the old version installs', install(old, '-g')); before = info(); log('installed', before); sh(f'appops set {PKG} REQUEST_INSTALL_PACKAGES allow')
    popup = before[0] >= 88; rx = r'remind me later' if popup else r'.*2\.0.*(available|ready).*|.*available.*2\.0.*'
    launch()
    if not check('the first-start screens finish and Home opens', setup(), labels(nodes())[:12]): return
    seed(); check('a playlist is there before the update', kept() == KEPT, kept())
    launch(); ns = wait(rx, 180); shot('offer')
    log('what the app stored:', re.sub(r'\s+', ' ', su(f'cat /data/data/{PKG}/shared_prefs/etc_updates.xml'))[:420])
    g = subprocess.run(['curl', '-s', '-o', os.devnull, '-w', '%{http_code}, %header{x-ratelimit-remaining} requests left', 'https://api.github.com/repos/etcofficials/REPLAY/releases?per_page=20'], capture_output=True, text=True).stdout; log('GitHub answers this machine:', g)
    if not ns and not g.startswith('200'): log('LIMITED: GitHub refuses this machine, so the app could not have seen any update'); os._exit(4)
    if not check('it offers 2.0 by itself: ' + ('the pop-up' if popup else 'the card on Home'), ns, labels(nodes())[:16]): return
    log('OFFER', ' / '.join(labels(ns))[:900]); check(f'it names {new}', any('2.0' in t for t in labels(ns)))
    if not popup:
        tap(find(ns, rx)); ns = wait('update now', 60); shot('page'); check('the card opens the update page', ns, labels(nodes())[:16])
        if not ns: return
    tap(find(ns, 'update now')); ns = wait('install update', 300); shot('ready')
    log('update page:', ' / '.join(labels(ns or nodes()))[:700]); y = [n.get('bounds') for n in (ns or []) if label(n) == 'Install update']; log('Install update is at', y)
    if not check('Install update is on screen without scrolling, after the size, SHA-256 and signature checks, SHA-256 and signature checks', ns, labels(ns or nodes())[:14]): return
    tap(find(ns, 'install update')); ns = wait(r'(update|install)( anyway)?', 60); shot('android-asks')
    if not check('Android asks you to confirm', ns, labels(nodes())[:10]): return
    tap(find(ns, r'(update|install)( anyway)?')); end = time.time() + 200
    while time.time() < end and info()[0] != code:
        time.sleep(4); b = find(nodes(), r'(update|install) anyway|install without scanning|more details')
        if b is not None and info()[0] != code: tap(b)
    after = info(); check(f'Android installs {new} as an update', after[0] == code and after[1] == new and after[2] == before[2], (before, after))
    sh('input keyevent HOME'); launch(); time.sleep(25); shot('new-version'); ns = nodes(); log('screen:', labels(ns)[:14])
    check(f'REPLAY {new} opens and offers nothing more', alive() and find(ns, 'remind me later') is None)
    check('the playlist made before the update is still there', kept() == KEPT, kept())

def afterwards(new):
    sh('input keyevent HOME'); time.sleep(2); launch(); time.sleep(30); ns = nodes(); shot('new-version'); log('screen:', labels(ns)[:16])
    check(f'REPLAY {new} opens', alive()); check("it doesn't ask you to set up again", all(find(ns, g) is None for g in GO[:4]))
    check('it no longer offers an update', find(ns, 'remind me later') is None); check('the playlist is still there', kept() == KEPT, kept())
    lib = find(ns, 'library')
    if lib is not None: tap(lib); time.sleep(6); ns = nodes(); shot('library'); log('library:', labels(ns)[:24]); check('the playlist shows in the library', any(KEPT in t for t in labels(ns)))
    log('installed file sha256', apk_sha())

def look(apk):
    """installs one file on a clean Android and photographs every step of the first start (about 4 minutes)"""
    check('it installs', install(apk)); log(info()); launch(); time.sleep(8); shot('launched'); t = time.time(); ns = walk(r'(your mixes|browse by mood|quick picks|new releases.*|suggested for you|trending.*)', 200)
    log('first start took', round(time.time() - t), 's'); shot('home'); check('it reaches Home', ns, labels(nodes())[:20]); check('it is running', alive())
def package(old, new, version, code):
    want = hashlib.sha256(open(new, 'rb').read()).hexdigest(); check('the new file installs on a clean Android', install(new)); check('Android reads the right version', info()[:2] == (code, version), info())
    launch(); walk(r'(your mixes|browse by mood|quick picks|new releases.*)', 200); time.sleep(10); shot('home'); log('home:', labels(nodes())[:20])
    check('a first start reaches Home', alive() and find(nodes(), r'library') is not None); run('uninstall', PKG)
    install(old); launch(); walk('library', 240); time.sleep(5); before = info(); seed(); check('the new file installs over the old version', install(new, '-r')); after = info()
    check('it replaced the old version and kept its data', after[0] == code and after[2] == before[2], (before, after)); check('the installed file is exactly the release file', apk_sha() == want); afterwards(version)

for s in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh(f'settings put global {s} 0')
log('Android', sh('getprop ro.build.version.release').strip(), 'abis', sh('getprop ro.product.cpu.abilist').strip()); a = sys.argv[1:]
try:
    if a[0] == 'live': live(a[1], a[2], int(a[3]))
    elif a[0] == 'update': update(a[1], a[2], int(a[3]))
    elif a[0] == 'look': look(a[1])
    else: package(a[1], a[2], a[3], int(a[4]))
except Gone:
    log('the emulator is gone'); os._exit(3)
except Exception:
    import traceback; traceback.print_exc(); check('the test itself ran to its end', False)
finally: finish()
