param(
    [string]$AndroidSdk = $env:ANDROID_HOME,
    [string]$BuildTools = "",
    [string]$Output = ""
)

# Build 栖光校园 without Gradle using only Android SDK build-tools + JDK 17+.
# Usage: powershell -ExecutionPolicy Bypass -File scripts/build-windows.ps1
$ErrorActionPreference = "Stop"
if (-not $AndroidSdk) { $AndroidSdk = $env:ANDROID_SDK_ROOT }
if (-not $AndroidSdk -or -not (Test-Path $AndroidSdk)) { throw "Set ANDROID_HOME or pass -AndroidSdk" }
$root = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
if (-not $BuildTools) {
    $BuildTools = Get-ChildItem (Join-Path $AndroidSdk "build-tools") -Directory |
        Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1 -ExpandProperty FullName
}
$platforms = Get-ChildItem (Join-Path $AndroidSdk "platforms") -Directory | Sort-Object Name -Descending
if (-not $platforms) { throw "No Android platform found in SDK" }
$androidJar = Join-Path $platforms[0].FullName "android.jar"
$build = Join-Path $root "build"
$gen = Join-Path $build "gen"
$classes = Join-Path $build "classes"
$dexDir = Join-Path $build "dex"
foreach ($d in $build, $gen, $classes, $dexDir) {
    if (Test-Path $d) { Remove-Item $d -Recurse -Force }
    New-Item -ItemType Directory -Force $d | Out-Null
}
$manifestDir = Join-Path $build "manifest"
New-Item -ItemType Directory -Force $manifestDir | Out-Null
$manifestText = [IO.File]::ReadAllText((Join-Path $root "app\src\main\AndroidManifest.xml"), [Text.Encoding]::UTF8)
$manifestText = $manifestText.Replace('<manifest xmlns:android="http://schemas.android.com/apk/res/android">',
    '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="cn.wtc.dianfei">')
$manifest = Join-Path $manifestDir "AndroidManifest.xml"
[IO.File]::WriteAllText($manifest, $manifestText, (New-Object Text.UTF8Encoding($false)))

Write-Host "[1/6] aapt2 compile/link"
$resZip = Join-Path $build "res.zip"
& (Join-Path $BuildTools "aapt2.exe") compile --dir (Join-Path $root "app\src\main\res") -o $resZip | Out-Host
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }
$unsigned = Join-Path $build "base-unsigned.apk"
& (Join-Path $BuildTools "aapt2.exe") link -o $unsigned -I $androidJar --manifest $manifest `
    --java $gen --min-sdk-version 21 --target-sdk-version 33 --version-code 6 --version-name 1.5 `
    -A (Join-Path $root "app\src\main\assets") --auto-add-overlay $resZip | Out-Host
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[2/6] javac"
$sources = @()
$sources += Get-ChildItem (Join-Path $root "app\src\main\java") -Recurse -Filter *.java | ForEach-Object FullName
$sources += Get-ChildItem $gen -Recurse -Filter *.java | ForEach-Object FullName
& javac -nowarn -Xlint:-options --release 8 -encoding UTF-8 -cp $androidJar -d $classes @sources
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "[3/6] d8"
$classFiles = Get-ChildItem $classes -Recurse -Filter *.class | ForEach-Object FullName
& (Join-Path $BuildTools "d8.bat") --release --min-api 21 --lib $androidJar --output $dexDir @classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }
$dex = Join-Path $dexDir "classes.dex"

Write-Host "[4/6] package + zipalign"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$full = Join-Path $build "full-unsigned.apk"
Copy-Item $unsigned $full -Force
$zip = [System.IO.Compression.ZipFile]::Open($full, "Update")
$entry = $zip.CreateEntry("classes.dex", [System.IO.Compression.CompressionLevel]::Optimal)
$outStream = $entry.Open()
$inStream = [IO.File]::OpenRead($dex)
try { $inStream.CopyTo($outStream) } finally { $inStream.Dispose(); $outStream.Dispose(); $zip.Dispose() }
$aligned = Join-Path $build "aligned.apk"
& (Join-Path $BuildTools "zipalign.exe") -f -p 4 $full $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "[5/6] local debug key"
$ks = Join-Path $build "local-debug.keystore"
if (-not (Test-Path $ks)) {
    & keytool -genkeypair -keystore $ks -storepass android -keypass android -alias localdebug `
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Qiguang Campus Local Build, O=Local, C=CN" | Out-Host
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}
if (-not $Output) { $Output = Join-Path $build "QiguangCampus-local-debug.apk" }
Write-Host "[6/6] sign -> $Output"
& (Join-Path $BuildTools "apksigner.bat") sign --ks $ks --ks-key-alias localdebug `
    --ks-pass pass:android --key-pass pass:android --out $Output $aligned
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }
Write-Host "Done: $Output"
