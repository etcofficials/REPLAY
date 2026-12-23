"""installs an old REPLAY, starts it, then runs a 2.0 setup with exactly the command the app itself uses, while its helpers work"""
import glob, json, os, subprocess, sys, time
APP=os.path.join(os.environ['LOCALAPPDATA'],'Programs','REPLAY'); EXE=APP+r'\REPLAY.exe'; DATA=os.path.join(os.environ['APPDATA'],'REPLAY')
old,new,label=[os.path.abspath(a) for a in sys.argv[1:3]]+[sys.argv[3]]; bad=0; want=sys.argv[4]=='works'
def ps(c): return subprocess.run(['powershell','-NoProfile','-Command',c],capture_output=True,text=True).stdout.strip()
def procs(): return ps("(Get-CimInstance Win32_Process | ? {$_.ExecutablePath -like '*\\Programs\\REPLAY\\*'} | %% {$_.Name}) -join ','".replace('%%','%'))
def used(): return [l.split('replay-desktop-')[1].split('-')[0] for l in open(APP+r'\app\REPLAY.cfg') if 'replay-desktop-' in l]
def kill(): ps("Get-Process REPLAY,yt-dlp,ffmpeg -ErrorAction SilentlyContinue | Stop-Process -Force"); time.sleep(2)
for n,mode in enumerate(['app closes','a helper is left running','app keeps running'],1):
    kill(); subprocess.run(f'"{old}" /VERYSILENT /SUPPRESSMSGBOXES /NORESTART /DIR="{APP}"'); os.makedirs(DATA,exist_ok=True)
    json.dump({'guest':True,'kept_marker':'yes'},open(DATA+r'\settings.json','w')); subprocess.Popen([EXE],cwd=APP,creationflags=0x208)
    t=time.time()
    while 'yt-dlp' not in procs() and time.time()-t<45: time.sleep(.5)
    print(label,n,mode,'| before',used(),'running',procs(),flush=True); log=os.path.abspath(f'{label}-{n}.log')
    cmd=f'timeout /t 2 /nobreak >nul & start /wait "" "{new}" /SILENT /SUPPRESSMSGBOXES /NORESTART /CLOSEAPPLICATIONS /LOG="{log}" & start "" "{EXE}"'
    if 'helper' in mode: subprocess.Popen([glob.glob(APP+'/app/resources/**/ffmpeg.exe',recursive=True)[0],'-loglevel','quiet','-re','-f','lavfi','-i','anullsrc','-t','170','-f','null','-'],stdin=subprocess.DEVNULL,creationflags=0x208); time.sleep(1)
    t=time.time(); p=subprocess.Popen('cmd /c '+cmd,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
    if mode[0]=='a' and mode!='app keeps running': ps("Get-Process REPLAY -ErrorAction SilentlyContinue | Stop-Process -Force")
    while time.time()-t<150 and not (os.path.exists(log) and 'Log closed' in open(log,errors='replace').read()): time.sleep(1)
    time.sleep(6); ok=used()==['2.0.0'] and json.load(open(DATA+r'\settings.json')).get('kept_marker')=='yes' and 'REPLAY.exe' in procs()
    print(label,n,'UPDATED' if ok else 'STAYED OLD',used(),f'{time.time()-t:.0f}s','running',procs(),flush=True); bad+=not ok
    if not ok: print('   '+'\n   '.join(l[24:].strip() for l in open(log,errors='replace').read().splitlines() if any(k in l.lower() for k in('in use','close','abort','cannot','error','failed','prevent','access','preparetoinstall','exit code')))[:1800],flush=True)
kill(); print(label,'RESULT',3-bad,'of 3 updated'); sys.exit(1 if want and bad else 0)
