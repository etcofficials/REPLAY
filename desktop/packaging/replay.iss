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
