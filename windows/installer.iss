; Instalador por utilizador (sem pedir administrador), um só para x64 e ARM64. Definir: Versao (ex.: 2.0.1.0), Nome (ficheiro), X64 e/ou ARM64 (pastas).
[Setup]
AppId={{6E0B7C3A-5F61-4C5E-9C0B-6D1F2A7E9B41}
AppName=FramePlay
AppVersion={#Versao}
AppVerName=FramePlay
AppPublisher=FramePlay
DefaultDirName={localappdata}\Programs\FramePlay
PrivilegesRequired=lowest
DisableDirPage=yes
DisableProgramGroupPage=yes
DisableReadyPage=yes
; só Windows 11
MinVersion=10.0.22000
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir=dist
OutputBaseFilename={#Nome}
Compression=lzma2/max
SolidCompression=yes
SetupIconFile=icon.ico
UninstallDisplayIcon={app}\FramePlay.exe
UninstallDisplayName=FramePlay
CloseApplications=yes
RestartApplications=no
WizardStyle=modern

[Languages]
Name: "pt"; MessagesFile: "compiler:Languages\Portuguese.isl"

[Messages]
pt.WinVersionTooLowError=O FramePlay precisa do Windows 11.

[Tasks]
Name: "desktopicon"; Description: "Atalho no ambiente de trabalho"

[InstallDelete]
; numa atualização não ficam módulos de versões anteriores do motor de vídeo
Type: filesandordirs; Name: "{app}\libvlc"
Type: filesandordirs; Name: "{app}\motor"

[Files]
#ifdef X64
#ifdef ARM64
Source: "{#X64}\*"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion; Check: not IsArm64
Source: "{#ARM64}\*"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion; Check: IsArm64
#else
Source: "{#X64}\*"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion
#endif
#else
Source: "{#ARM64}\*"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion
#endif
Source: "dist\MicrosoftEdgeWebview2Setup.exe"; DestDir: "{tmp}"; Flags: deleteafterinstall; Check: not WebView2Installed

[Icons]
Name: "{userprograms}\FramePlay"; Filename: "{app}\FramePlay.exe"
Name: "{userdesktop}\FramePlay"; Filename: "{app}\FramePlay.exe"; Tasks: desktopicon

[Run]
Filename: "{tmp}\MicrosoftEdgeWebview2Setup.exe"; Parameters: "/silent /install"; StatusMsg: "A instalar o Microsoft Edge WebView2…"; Check: not WebView2Installed
Filename: "{app}\FramePlay.exe"; Description: "Abrir o FramePlay"; Flags: nowait postinstall skipifsilent
; atualização feita dentro da app: volta a abrir
Filename: "{app}\FramePlay.exe"; Flags: nowait; Check: Relaunch

[Code]
function WebView2Installed: Boolean;
var v: String;
begin
  Result := (RegQueryStringValue(HKLM32, 'SOFTWARE\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}', 'pv', v) or
             RegQueryStringValue(HKCU, 'Software\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}', 'pv', v)) and (v <> '') and (v <> '0.0.0.0');
end;

function Relaunch: Boolean;
var i: Integer;
begin
  Result := False;
  for i := 1 to ParamCount do
    if CompareText(ParamStr(i), '/relaunch') = 0 then Result := True;
end;
