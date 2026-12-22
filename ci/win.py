"""REPLAY for Windows on a clean PC, driven by mouse clicks on what's on screen (read with OCR).
   win.py update <old setup> <old version> <new version> <new code>   the whole update, from the pop-up to the new version running
   win.py package <old setup> <old version> <new setup> <new version>   the new setup itself: over the old version, uninstalled, then fresh"""
import csv, ctypes, ctypes.wintypes as wt, glob, hashlib, io, json, os, subprocess, sys, time, winreg
from PIL import Image, ImageGrab, ImageOps
U = ctypes.windll.user32
try: U.SetProcessDPIAware()
except Exception: pass
OUT = 'out'; os.makedirs(OUT, exist_ok=True); shots = 0; results = []
APP = os.path.join(os.environ['LOCALAPPDATA'], 'Programs', 'REPLAY'); EXE = os.path.join(APP, 'REPLAY.exe'); DATA = os.path.join(os.environ['APPDATA'], 'REPLAY')
TESS = next((p for p in (r'C:\Program Files\Tesseract-OCR\tesseract.exe', r'C:\ProgramData\chocolatey\bin\tesseract.exe') if os.path.exists(p)), 'tesseract')
KEPT = 'Kept through the update'

def log(*a): print(time.strftime('%H:%M:%S'), *[str(x).encode('ascii', 'replace').decode() for x in a], flush=True)
def check(name, ok, detail=''):
    results.append((bool(ok), name)); log('PASS' if ok else 'FAIL', name, '|', str(detail)[:300]); return bool(ok)
def ps(c, t=90): return subprocess.run(['powershell', '-NoProfile', '-Command', c], capture_output=True, text=True, timeout=t).stdout.strip()
def sha(p):
    h = hashlib.sha256()
    with open(p, 'rb') as f:
        for b in iter(lambda: f.read(1 << 20), b''): h.update(b)
    return h.hexdigest()

def window():
    found = []
    @ctypes.WINFUNCTYPE(ctypes.c_bool, wt.HWND, wt.LPARAM)
    def cb(h, _):
        b = ctypes.create_unicode_buffer(200); U.GetWindowTextW(h, b, 200); c = ctypes.create_unicode_buffer(200); U.GetClassNameW(h, c, 200)
        if b.value == 'REPLAY' and U.IsWindowVisible(h) and c.value.startswith('SunAwt'): found.append(h)
        return True
    U.EnumWindows(cb, 0); return found[0] if found else None
def wait_window(secs):
    end = time.time() + secs
    while time.time() < end:
        h = window()
        if h:
            time.sleep(2); sw, sh_ = U.GetSystemMetrics(0), U.GetSystemMetrics(1); U.ShowWindow(h, 9)
            U.SetWindowPos(h, -1, 0, 0, min(1280, sw), min(820, sh_), 0x0040); U.SetForegroundWindow(h); time.sleep(1); return h
        time.sleep(1)
def grab(name=None):
    global shots
    r = wt.RECT(); h = window()
    if h: U.GetWindowRect(h, ctypes.byref(r))
    im = ImageGrab.grab() if not h else ImageGrab.grab((max(r.left, 0), max(r.top, 0), r.right, r.bottom))
    if name: shots += 1; im.save(f'{OUT}/{shots:02d}-{name}.png')
    return im
def lines(im):
    """the text on screen: [(text, x, y)] by line, in screen coordinates (the window sits at 0,0)"""
    big = ImageOps.autocontrast(ImageOps.invert(im.convert('L'))).resize((im.width * 2, im.height * 2), Image.LANCZOS); big.save('ocr.png')
    tsv = subprocess.run([TESS, 'ocr.png', '-', '--psm', '11', 'tsv'], capture_output=True, timeout=90).stdout.decode('utf8', 'replace'); rows = {}
    for r in csv.DictReader(io.StringIO(tsv), delimiter='\t', quoting=csv.QUOTE_NONE):
        if (r.get('text') or '').strip() and float(r['conf']) > 20:
            rows.setdefault((r['block_num'], r['par_num'], r['line_num']), []).append((r['text'], int(r['left']) // 2, int(r['top']) // 2, int(r['width']) // 2, int(r['height']) // 2))
    return list(rows.values())
def text(ls): return ' / '.join(' '.join(w[0] for w in l) for l in ls)
def spot(ls, phrase):
    """the middle of [phrase] on screen, or None; the lowest one when it's there twice, as buttons sit below the text"""
    want = phrase.lower().split(); at = []
    for l in ls:
        ws = [w[0].lower().strip('.,:…') for w in l]
        for i in range(len(ws) - len(want) + 1):
            if ws[i:i + len(want)] == want: a, b = l[i], l[i + len(want) - 1]; at.append(((a[1] + b[1] + b[3]) // 2, a[2] + a[4] // 2))
    return max(at, key=lambda q: q[1]) if at else None
def see(phrase, secs, name=None, step=2):
    end = time.time() + secs; ls = []
    while time.time() < end:
        ls = lines(grab())
        if spot(ls, phrase): 
            if name: grab(name)
            return ls
        time.sleep(step)
    if name: grab(name + '-missing')
    log('  waited for', phrase, 'but saw:', text(ls)[:500]); return None
U.WindowFromPoint.argtypes = [wt.POINT]; U.WindowFromPoint.restype = wt.HWND; U.PostMessageW.argtypes = [wt.HWND, wt.UINT, wt.WPARAM, wt.LPARAM]; U.GetForegroundWindow.restype = wt.HWND
U.ScreenToClient.argtypes = [wt.HWND, ctypes.POINTER(wt.POINT)]; U.SetWindowPos.argtypes = [wt.HWND, wt.HWND, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_int, wt.UINT]
class MI(ctypes.Structure): _fields_ = [('dx', wt.LONG), ('dy', wt.LONG), ('data', wt.DWORD), ('flags', wt.DWORD), ('time', wt.DWORD), ('extra', ctypes.c_size_t)]
class INPUT(ctypes.Structure): _fields_ = [('type', wt.DWORD), ('mi', MI)]
def what(h):
    c = ctypes.create_unicode_buffer(200); U.GetClassNameW(h, c, 200); t = ctypes.create_unicode_buffer(200); U.GetWindowTextW(h, t, 200); return f'{h} {c.value!r} {t.value!r}'
def send(flags, x=0, y=0):
    i = INPUT(0, MI(x * 65536 // U.GetSystemMetrics(0) + 1, y * 65536 // U.GetSystemMetrics(1) + 1, 0, flags, 0, 0)); return U.SendInput(1, ctypes.byref(i), ctypes.sizeof(INPUT))
def changed(before): 
    a, b = before.convert('L').resize((160, 100)), grab().convert('L').resize((160, 100)); return sum(abs(x - y) > 12 for x, y in zip(a.getdata(), b.getdata())) > 60
def click(p):
    """a real mouse click; if this machine doesn't pass mouse input on, the same click handed to the window under the pointer"""
    before = grab(); moved = U.SetCursorPos(*p); c = wt.POINT(); U.GetCursorPos(ctypes.byref(c)); under = U.WindowFromPoint(wt.POINT(*p))
    log('  click', p, 'cursor', (c.x, c.y), 'moved', moved, 'under it:', what(under), '| front:', what(U.GetForegroundWindow()))
    n = send(0x8001, *p); time.sleep(.3); n += send(0x0002); time.sleep(.08); n += send(0x0004); time.sleep(1.5)
    if changed(before): log('  the mouse click worked, sent', n); return
    q = wt.POINT(*p); U.ScreenToClient(under, ctypes.byref(q)); lp = (q.y << 16) | (q.x & 0xffff)
    for m, w in ((0x200, 0), (0x201, 1), (0x202, 0)): U.PostMessageW(under, m, w, lp); time.sleep(.12)
    time.sleep(1.5); log('  the mouse click did nothing (sent', n, '); handed to the window:', 'worked' if changed(before) else 'did nothing either')

def start(): subprocess.Popen([EXE], cwd=APP, creationflags=0x8 | 0x200); return wait_window(90)
def running(): return ps("@(Get-Process REPLAY -ErrorAction SilentlyContinue).Count") not in ('', '0')
def stop(): ps("Get-Process REPLAY -ErrorAction SilentlyContinue | Stop-Process -Force"); time.sleep(2)
def installed():
    """every REPLAY in Windows' list of apps: [(version, publisher)]"""
    out = []
    for root in (winreg.HKEY_CURRENT_USER, winreg.HKEY_LOCAL_MACHINE):
        try: k = winreg.OpenKey(root, r'Software\Microsoft\Windows\CurrentVersion\Uninstall')
        except OSError: continue
        for i in range(winreg.QueryInfoKey(k)[0]):
            s = winreg.OpenKey(k, winreg.EnumKey(k, i)); g = lambda n: (lambda: winreg.QueryValueEx(s, n)[0])
            try:
                if str(g('DisplayName')()).startswith('REPLAY'): out.append((g('DisplayVersion')(), g('Publisher')()))
            except OSError: pass
    return out
def setup(path): r = subprocess.run([path, '/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART'], timeout=400).returncode; log('setup', os.path.basename(path), 'exit', r, installed()); return r == 0
def jar(): return [os.path.basename(p).split('-')[2] for p in glob.glob(os.path.join(APP, 'app', 'replay-desktop-*.jar'))], [l.split('replay-desktop-')[1].split('-')[0] for l in open(os.path.join(APP, 'app', 'REPLAY.cfg')) if 'replay-desktop-' in l]
SONG = {'id': 'dQw4w9WgXcQ', 'title': 'Never Gonna Give You Up', 'duration': 213, 'thumbnail_url': None, 'album_id': None, 'album_name': None, 'explicit': False, 'artists': [{'id': None, 'name': 'Rick Astley'}]}
def settings(): return json.load(open(os.path.join(DATA, 'settings.json'), encoding='utf8'))
def put(**k): s = settings(); s.update(k); json.dump(s, open(os.path.join(DATA, 'settings.json'), 'w', encoding='utf8'))
def seed():
    os.makedirs(DATA, exist_ok=True); json.dump({'guest': True, 'theme': 'MIDNIGHT_DARK', 'volume': 0.37, 'kept_marker': 'yes'}, open(os.path.join(DATA, 'settings.json'), 'w', encoding='utf8'))
    json.dump({'liked': [SONG], 'playlists': [{'id': 'LPupdatetest', 'name': KEPT, 'thumb': '', 'songs': [SONG]}], 'albums': [], 'artists': [], 'history': [{'song': SONG, 'at': int(time.time() * 1000) - 86400000, 'ms': 200000}], 'pending': []}, open(os.path.join(DATA, 'library.json'), 'w', encoding='utf8'))
def kept():
    l = json.load(open(os.path.join(DATA, 'library.json'), encoding='utf8')); s = settings()
    return dict(playlist=[(p['name'], len(p['songs'])) for p in l['playlists']] == [(KEPT, 1)], liked=len(l['liked']) == 1, history=len(l['history']) >= 1, theme=s.get('theme') == 'MIDNIGHT_DARK', guest=s.get('guest') is True, other=s.get('kept_marker') == 'yes')
def files(): return {os.path.relpath(p, DATA): sha(p) for p in glob.glob(DATA + '/**', recursive=True) if os.path.isfile(p)}
def finish():
    grab('end'); bad = [n for ok, n in results if not ok]; s = f'RESULT {len(results)-len(bad)} passed, {len(bad)} failed' + (': ' + '; '.join(bad) if bad else ''); log(s)
    open(f'{OUT}/results.txt', 'w').write('\n'.join(('PASS ' if ok else 'FAIL ') + n for ok, n in results) + '\n' + s + '\n'); stop(); sys.exit(1 if bad else 0)
def block(on):
    n = 'replay-test-offline'; subprocess.run(['netsh', 'advfirewall', 'firewall'] + (['add', 'rule', 'name=' + n, 'dir=out', 'action=block', 'program=' + EXE, 'enable=yes'] if on else ['delete', 'rule', 'name=' + n]), capture_output=True); time.sleep(1)

def update(old_setup, old, new, code):
    check('the old version installs', setup(old_setup)); seed(); check('it starts', start()); ls = see('Remind me later', 90, 'popup')
    if not check('the update pop-up appears by itself', ls): return
    t = text(ls); log('POPUP', t[:1500]); check(f'it names REPLAY {new}', f'REPLAY {new} is available' in t); check('it names the installed and the new version', f'You have {old}' in t and f'version is {new}' in t)
    check("it lists what's new", 'New in this version' in t); check('it offers Update now', spot(ls, 'Update now'))
    click(spot(ls, 'Remind me later')); time.sleep(2); grab('later'); s = settings(); check('Remind me later closes it and is remembered', not spot(lines(grab()), 'Remind me later') and s.get('upd_snooze_code') == code, s.get('upd_snooze_code'))
    stop(); start(); time.sleep(20); grab('snoozed'); check("it doesn't come back at the next start within 24 hours", not spot(lines(grab()), 'Remind me later') and running())
    stop(); put(upd_snooze_until='0'); block(True); start(); ls = see('Update now', 60, 'popup-after-24h'); check('after 24 hours it is offered again', ls)
    if not ls: return
    click(spot(ls, 'Update now')); ls = see('Try again', 90, 'offline'); check('without internet it says so and offers Try again', ls and running(), [' '.join(w[0] for w in l) for l in (ls or []) if any(w[0].lower() in ('connection', 'download', 'reach', 'stopped') for w in l)])
    block(False); ls = ls or lines(grab()); p = spot(ls, 'Try again') or spot(ls, 'Update now'); click(p); time.sleep(3); grab('downloading'); ls = see('Install and restart', 300, 'ready')
    f = [p for p in glob.glob(DATA + '/updates/*') if p.endswith('.exe')]; check('it downloads and passes its SHA-256 check', ls and f, [(os.path.basename(p), os.path.getsize(p), sha(p)) for p in f])
    if not ls: return
    click(spot(ls, 'Install and restart')); t0 = time.time(); time.sleep(4)
    while time.time() - t0 < 240 and not any(v.startswith(new) for v, _ in installed()): grab('installing') if int(time.time() - t0) % 9 < 2 else None; time.sleep(2)
    check(f'the setup installs {new}', any(v.startswith(new) for v, _ in installed()), installed()); h = wait_window(120); check('REPLAY opens again by itself', h, f'{time.time() - t0:.0f} s after the click'); afterwards(new)

def afterwards(new):
    time.sleep(25); ls = lines(grab('new-version')); log('screen:', text(ls)[:700]); have, used = jar()
    check(f'the running app is {new}', used and all(v.startswith(new) for v in used), (have, used)); check('it is listed once in Windows, by ETC Labs', len(installed()) == 1 and installed()[0][1] == 'ETC Labs', installed())
    check('it no longer offers an update', not spot(ls, 'Remind me later')); k = kept(); check('playlist, liked song, history, theme and settings are all still there', all(k.values()), k)
    check('it is running normally', running()); log('left in the app folder', len(os.listdir(os.path.join(APP, 'app'))), 'files,', sum(os.path.getsize(p) for p in glob.glob(APP + '/**', recursive=True) if os.path.isfile(p)) >> 20, 'MB')

def package(old_setup, old, new_setup, new):
    check('the old version installs', setup(old_setup)); seed(); start(); time.sleep(15); stop(); open(os.path.join(DATA, 'session.json'), 'w').write('{"test":"a sign-in file"}'); before = files(); had, _ = jar()
    check('the new setup installs over it', setup(new_setup)); check("the setup doesn't touch any of the listener's files", files() == before, list(before)); os.remove(os.path.join(DATA, 'session.json')); check('it opens', start()); afterwards(new)
    check('it can play its own tools', os.path.exists(os.path.join(APP, 'app', 'resources', 'bin', 'ffmpeg.exe'))); stop(); keep = files()
    u = glob.glob(APP + '/unins*.exe'); subprocess.run([u[0], '/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART'], timeout=200); time.sleep(12); check("uninstalling removes the app and keeps the listener's data", not os.path.exists(EXE) and not installed() and files() == keep, os.listdir(APP) if os.path.exists(APP) else 'folder gone')
    os.rename(DATA, DATA + '-aside'); check('the new setup installs on a clean PC', setup(new_setup)); check('it opens for the first time', start()); time.sleep(12); ls = lines(grab('first-start')); log('first start:', text(ls)[:600]); check('it greets a new listener', spot(ls, 'Continue without an account') or spot(ls, 'Sign in') or 'REPLAY' in text(ls))
    p = spot(ls, 'Continue without an account'); 
    if p: click(p); time.sleep(20); ls = lines(grab('first-home')); log('home:', text(ls)[:700])
    check('it reaches Home without an account', running() and spot(ls, 'Home'))

log('screen', U.GetSystemMetrics(0), 'x', U.GetSystemMetrics(1)); a = sys.argv[1:]
try:
    if a[0] == 'update': update(a[1], a[2], a[3], int(a[4]))
    else: package(a[1], a[2], a[3], a[4])
finally: finish()
