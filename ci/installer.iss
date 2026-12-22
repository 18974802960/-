[Setup]
AppId=JianliuStudio
AppName=Jianliu Studio
AppVersion=1.1
DefaultDirName={localappdata}\Programs\Jianliu
DefaultGroupName=Jianliu
PrivilegesRequired=lowest
OutputDir=..\out
OutputBaseFilename=Jianliu-Windows-Setup
Compression=lzma2/fast
SolidCompression=yes
ArchitecturesAllowed=x64compatible
WizardStyle=modern
[Files]
Source: "..\bundle\*"; DestDir: "{app}"; Flags: ignoreversion
[Icons]
Name: "{group}\Jianliu Studio"; Filename: "{app}\node.exe"; Parameters: """{app}\studio.cjs"""; WorkingDir: "{app}"
Name: "{autodesktop}\Jianliu Studio"; Filename: "{app}\node.exe"; Parameters: """{app}\studio.cjs"""; WorkingDir: "{app}"
[Run]
Filename: "{app}\node.exe"; Parameters: """{app}\studio.cjs"""; WorkingDir: "{app}"; Description: "Open Jianliu Studio"; Flags: postinstall nowait skipifsilent
