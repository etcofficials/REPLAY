; REPLAY for Windows installer (ETC Labs). Packs the Compose for Desktop app image (with its own Java runtime,
; yt-dlp and FFmpeg) into one setup file. Build: ISCC.exe /DAppVersion=1.0.0 /DSourceDir=<app image> replay.iss

#ifndef AppVersion
  #define AppVersion "1.0.0"
#endif
#ifndef SourceDir
  #define SourceDir "..\build\compose\binaries\main\app\REPLAY"
#endif

[Setup]
AppId={{6F1D3F0E-4C8B-4F7E-9A5B-2F3C0E7D9A41}
AppName=REPLAY
AppVersion={#AppVersion}
AppVerName=REPLAY {#AppVersion}
AppPublisher=ETC Labs
AppPublisherURL=https://github.com/etcofficials/REPLAY
AppSupportURL=https://github.com/etcofficials/REPLAY/issues
AppComments=REPLAY by ETC Labs. Your music. Your moment.
DefaultDirName={localappdata}\Programs\REPLAY
DefaultGroupName=ETC Labs
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
OutputBaseFilename=REPLAY-{#AppVersion}-windows-x64-setup
OutputDir=..\build\installer
SetupIconFile=replay.ico
UninstallDisplayIcon={app}\REPLAY.exe
LicenseFile=..\..\LICENSE
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\REPLAY"; Filename: "{app}\REPLAY.exe"
Name: "{autodesktop}\REPLAY"; Filename: "{app}\REPLAY.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\REPLAY.exe"; Description: "{cm:LaunchProgram,REPLAY}"; Flags: nowait postinstall skipifsilent

[Code]
// REPLAY runs yt-dlp and FFmpeg from its own folder. One still working when REPLAY closes keeps its file open, and a quiet
// update then can't replace it: Setup stops and the old version stays. So before Setup looks for files in use, REPLAY gets a
// few seconds to close by itself, and whatever still runs from REPLAY's own folder (and only from there) is ended.
function RunningFromApp(EndThem: Boolean): Integer;
var
  Locator, Service, Found, Proc: Variant;
  Dir, Path: String;
  I: Integer;
begin
  Result := 0;
  try
    Dir := Lowercase(AddBackslash(ExpandConstant('{app}')));
    Locator := CreateOleObject('WbemScripting.SWbemLocator');
    Service := Locator.ConnectServer('.', 'root\CIMV2');
    Found := Service.ExecQuery('SELECT * FROM Win32_Process WHERE Name=''REPLAY.exe'' OR Name=''yt-dlp.exe'' OR Name=''ffmpeg.exe''');
    for I := 0 to Found.Count - 1 do
    begin
      try
        Proc := Found.ItemIndex(I);
        if not VarIsNull(Proc.ExecutablePath) then
        begin
          Path := Proc.ExecutablePath;
          if Pos(Dir, Lowercase(Path)) = 1 then
          begin
            Result := Result + 1;
            if EndThem then
              Proc.Terminate();
          end;
        end;
      except
        // it ended by itself in the meantime
      end;
    end;
  except
    Log('Could not list running programs: ' + GetExceptionMessage);
  end;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  I: Integer;
begin
  Result := '';
  I := 0;
  while (I < 10) and (RunningFromApp(False) > 0) do
  begin
    Sleep(500);
    I := I + 1;
  end;
  I := 0;
  while (I < 10) and (RunningFromApp(True) > 0) do
  begin
    Sleep(500);
    I := I + 1;
  end;
end;
