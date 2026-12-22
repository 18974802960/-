$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Path bundle,out -Force | Out-Null
node ci/test.cjs
if ($LASTEXITCODE -ne 0) { throw 'Unit tests failed' }
$node = (Get-Command node.exe).Source
Copy-Item $node bundle\node.exe
Copy-Item studio.cjs bundle\
$license = Join-Path (Split-Path $node) 'LICENSE'
if (Test-Path $license) { Copy-Item $license bundle\Node-LICENSE.txt }
Write-Host 'Obtaining FFmpeg and FFprobe from the Gyan Windows distribution'
curl.exe --fail --location --retry 3 --output build\ff.zip https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip
if ($LASTEXITCODE -ne 0) { throw 'Cannot download FFmpeg' }
Expand-Archive build\ff.zip -DestinationPath build\ff
$bin=(Get-ChildItem build\ff -Filter ffmpeg.exe -Recurse | Select-Object -First 1).Directory
Copy-Item "$bin\ffmpeg.exe","$bin\ffprobe.exe" bundle\
Copy-Item "$($bin.Parent.FullName)\LICENSE*" bundle\
Set-Content bundle\Sources.txt -Encoding utf8 -Value 'FFmpeg GPL binaries from https://www.gyan.dev/ffmpeg/builds/ . Source and build instructions https://www.gyan.dev/ffmpeg/builds/#source-code and https://github.com/FFmpeg/FFmpeg . Node.js from https://nodejs.org/ .'
& .\bundle\node.exe .\bundle\studio.cjs --check
if ($LASTEXITCODE -ne 0) { throw 'Smoke test failed' }
$iscc=Join-Path ${env:ProgramFiles(x86)} 'Inno Setup 6\ISCC.exe'
if (!(Test-Path $iscc)) {
  choco install innosetup -y --no-progress
  if ($LASTEXITCODE -ne 0) { throw 'Unable to install Inno Setup' }
}
& $iscc ci\installer.iss
if ($LASTEXITCODE -ne 0) { throw 'Installer compilation failed' }
Get-FileHash out\Jianliu-Windows-Setup.exe
