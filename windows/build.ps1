# Monta a pasta da app para uma arquitetura (x64 ou ARM64) em windows/dist/<arch>: compila e junta o libVLC sem os módulos que não se usam.
param([Parameter(Mandatory)][ValidateSet('x64','ARM64')][string]$Arch, [int]$Build = 1)
$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
$version = (Get-Content "$here/../VERSAO" -Raw).Trim()
if ($version -notmatch '^\d+\.\d+$') { $version = "$(($version -split '\.')[0]).$(($version -split '\.')[1])" }
dotnet build "$here/FramePlay.csproj" -c Release -p:Platform=$Arch -p:Version="$version.$Build.0" -p:FileVersion="$version.$Build.0" -nologo -v:minimal | ForEach-Object {
  if ($_ -match '(\w+\.cs\(\d+,\d+\): error [^\[]+)') { Write-Host ('::error::' + $Matches[1]) }
  $_
}
if ($LASTEXITCODE) { throw "a compilação falhou" }
New-Item "$here/dist" -ItemType Directory -Force | Out-Null
Select-String -Path "$here/obj/project.assets.json" -Pattern '"((?:LibVLCSharp|Microsoft\.Web\.WebView2|VideoLAN\.LibVLC\.Windows)/[\d.]+)": *\{' -AllMatches |
  ForEach-Object { $_.Matches } | ForEach-Object { $_.Groups[1].Value } | Sort-Object -Unique | ForEach-Object { "pacote $_" | Tee-Object -Append "$here/dist/medidas.txt" }
$out = "$here/bin/$Arch/Release/net481"
$dist = "$here/dist/$($Arch.ToLower())"
Remove-Item $dist -Recurse -Force -ErrorAction SilentlyContinue
New-Item $dist -ItemType Directory | Out-Null
Get-ChildItem $out -File -Recurse | Where-Object { $_.Extension -notin '.pdb', '.xml' -and $_.FullName -notmatch '[\\/](libvlc|runtimes)[\\/]' } | ForEach-Object { Copy-Item $_.FullName $dist }
# o carregador do WebView2 da arquitetura certa
$nuget = if ($env:NUGET_PACKAGES) { $env:NUGET_PACKAGES } else { "$env:USERPROFILE/.nuget/packages" }
$wv = Get-ChildItem "$nuget/microsoft.web.webview2" -Directory | Sort-Object { [version]$_.Name } | Select-Object -Last 1
Copy-Item "$($wv.FullName)/runtimes/win-$($Arch.ToLower())/native/WebView2Loader.dll" $dist -Force
# libVLC oficial (VideoLAN): do pacote NuGet; se o pacote não trouxer a arquitetura, o zip oficial da mesma versão
$pkg = Get-ChildItem "$nuget/videolan.libvlc.windows" -Directory | Sort-Object { [version]$_.Name } | Select-Object -Last 1
$src = "$($pkg.FullName)/build/$($Arch.ToLower())"
$origem = "NuGet VideoLAN.LibVLC.Windows $($pkg.Name)"
if (-not (Test-Path "$src/libvlc.dll")) {
  if ($Arch -ne 'ARM64') { throw "o pacote não traz libvlc para $Arch" }
  $v = '3.0.23'
  $zip = "$env:TEMP/vlc-$v-winarm64.zip"
  $url = "https://download.videolan.org/pub/videolan/vlc/$v/winarm64/vlc-$v-winarm64.zip"
  curl.exe -fsSL --retry 3 $url -o $zip
  $sum = (curl.exe -fsSL --retry 3 "$url.sha256").Split(' ')[0]
  if ((Get-FileHash $zip -Algorithm SHA256).Hash -ne $sum.ToUpper()) { throw "a soma do VLC ARM64 não confere" }
  Expand-Archive $zip "$env:TEMP/vlcarm" -Force
  $src = "$env:TEMP/vlcarm/vlc-$v"
  $origem = "zip oficial $v winarm64"
}
$vlc = "$dist/libvlc/win-$($Arch.ToLower())"
New-Item "$vlc/plugins" -ItemType Directory -Force | Out-Null
Copy-Item "$src/libvlc.dll", "$src/libvlccore.dll" $vlc
Copy-Item "$src/plugins/*" "$vlc/plugins" -Recurse
$antes = (Get-ChildItem $vlc -Recurse -File | Measure-Object Length -Sum).Sum
# fora o que um leitor não usa: interfaces, gravação/transmissão, codificadores, visualizações, descoberta na rede, controlo remoto
foreach ($d in 'access_output', 'gui', 'lua', 'mux', 'stream_out', 'visualization', 'control', 'services_discovery', 'video_splitter') { Remove-Item "$vlc/plugins/$d" -Recurse -Force -ErrorAction SilentlyContinue }
Get-ChildItem "$vlc/plugins" -Recurse -File -Include 'libx264*', 'libx265*', 'libx26410b*', 'libt140_plugin.dll', 'libaccess_screen*', 'libdshow_plugin.dll', 'libdvb*', 'libdtv*', 'libvnc_plugin.dll', 'libdvdnav_plugin.dll', 'libdvdread_plugin.dll', 'libvcd_plugin.dll', 'libcdda_plugin.dll' | Remove-Item -Force
# da gravação só o que o motor de legendas usa para ouvir um trecho do filme (transcode -> WAV)
foreach ($p in 'stream_out/libstream_out_transcode_plugin.dll', 'stream_out/libstream_out_standard_plugin.dll', 'mux/libmux_wav_plugin.dll', 'access_output/libaccess_output_file_plugin.dll') {
  New-Item (Split-Path "$vlc/plugins/$p") -ItemType Directory -Force | Out-Null
  Copy-Item "$src/plugins/$p" "$vlc/plugins/$p"
}
$depois = (Get-ChildItem $vlc -Recurse -File | Measure-Object Length -Sum).Sum
"libVLC $Arch ($origem): {0:N0} MB, sem os módulos que não se usam {1:N0} MB" -f ($antes / 1MB), ($depois / 1MB) | Tee-Object -Append "$here/dist/medidas.txt"
Copy-Item "$here/../LICENSE.md" "$dist/LICENCA.txt"
# motor de legendas: o jar e uma JRE reduzida da arquitetura (o jlink deste PC monta as duas, a partir dos jmods de cada JDK)
$jdk = if ($Arch -eq 'ARM64') { $env:JDK_ARM64 } else { $env:JDK_X64 }
if (-not $jdk) { throw "falta JDK_X64/JDK_ARM64 (o workflow define-os)" }
if (-not (Test-Path "$here/dist/motor/motor.jar")) { python "$here/motor/compilar.py" "$here/dist/motor"; if ($LASTEXITCODE) { throw "o motor não compila" } }
& "$env:JDK_X64/bin/jlink" --module-path "$jdk/jmods" --add-modules java.base,jdk.crypto.ec --strip-debug --no-man-pages --no-header-files --compress=zip-0 --output "$dist/motor/jre"   # quem comprime é o instalador (melhor, e as duas arquiteturas juntas)
if ($LASTEXITCODE) { throw "jlink falhou" }
Copy-Item "$here/dist/motor/motor.jar", "$here/../android/app/src/main/assets/silero_v5_16k.bin", "$here/dist/tradutor/gfbergamot-$($Arch.ToLower())/gfbergamot.dll" "$dist/motor"
"motor de legendas ${Arch}: {0:N0} MB" -f ((Get-ChildItem "$dist/motor" -Recurse -File | Measure-Object Length -Sum).Sum / 1MB) | Tee-Object -Append "$here/dist/medidas.txt"
"app $Arch instalada: {0:N0} MB" -f ((Get-ChildItem $dist -Recurse -File | Measure-Object Length -Sum).Sum / 1MB) | Tee-Object -Append "$here/dist/medidas.txt"
