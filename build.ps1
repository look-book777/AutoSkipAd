param(
    [string]$Toolchain = $env:ANDROID_TOOLCHAIN,
    [string]$BuildToolsVersion = "34.0.0",
    [string]$Platform = "android-34",
    [string]$KeyConfig = $env:KEYSTORE_CONFIG
)

$ErrorActionPreference = "Stop"
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path

if (-not $Toolchain) {
    throw "Toolchain path is required. Pass -Toolchain <dir> or set ANDROID_TOOLCHAIN environment variable."
}
if (-not $KeyConfig) {
    $KeyConfig = Join-Path $projectRoot "keystore.properties"
}
if (-not (Test-Path $KeyConfig)) {
    throw "Keystore properties file not found. Pass -KeyConfig <file> or create keystore.properties in project root."
}

$srcMain = Join-Path $projectRoot "app\src\main"
$buildDir = Join-Path $projectRoot "build"
$genDir = Join-Path $buildDir "gen"
$classesDir = Join-Path $buildDir "classes"
$dexDir = Join-Path $buildDir "dex"
$outDir = Join-Path $projectRoot "app\release"

$javacFile = Get-Item -LiteralPath (Join-Path $Toolchain "jdk\bin\javac.exe") -ErrorAction SilentlyContinue
if ($null -eq $javacFile) {
    $javacFile = Get-ChildItem -Path $Toolchain -Recurse -Filter "javac.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
}
if ($null -eq $javacFile) {
    throw "JDK not found under $Toolchain"
}
$jdkHome = $javacFile.Directory.Parent.FullName
$env:JAVA_HOME = $jdkHome
$env:PATH = "$($javacFile.Directory.FullName);$env:PATH"

$sdk = Join-Path $Toolchain "sdk"
$androidJar = Join-Path $sdk "platforms\$Platform\android.jar"
$buildTools = Join-Path $sdk "build-tools\$BuildToolsVersion"
$aapt2 = Join-Path $buildTools "aapt2.exe"
$d8 = Join-Path $buildTools "d8.bat"
$zipalign = Join-Path $buildTools "zipalign.exe"
$apksigner = Join-Path $buildTools "apksigner.bat"

foreach ($tool in @($androidJar, $aapt2, $d8, $zipalign, $apksigner)) {
    if (-not (Test-Path $tool)) {
        throw "Missing build tool: $tool"
    }
}

New-Item -ItemType Directory -Force -Path $genDir, $classesDir, $dexDir, $outDir | Out-Null

$resZip = Join-Path $buildDir "res.zip"
& $aapt2 compile --dir (Join-Path $srcMain "res") -o $resZip
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

$unsignedApk = Join-Path $buildDir "unsigned.apk"
& $aapt2 link -o $unsignedApk -I $androidJar --manifest (Join-Path $srcMain "AndroidManifest.xml") -R $resZip --java $genDir --min-sdk-version 24 --target-sdk-version 34 --version-code 1 --version-name "1.0" --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

$javaFiles = @()
$javaFiles += Get-ChildItem -Path (Join-Path $srcMain "java") -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
$javaFiles += Get-ChildItem -Path $genDir -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
$lambdaStubs = Join-Path $buildTools "core-lambda-stubs.jar"
$bootClasspath = "$androidJar;$lambdaStubs"
& javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath $bootClasspath -d $classesDir @javaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

$classFiles = Get-ChildItem -Path $classesDir -Recurse -Filter "*.class" | ForEach-Object { $_.FullName }
& $d8 --release --lib $androidJar --min-api 24 --output $dexDir @classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($unsignedApk, [System.IO.Compression.ZipArchiveMode]::Update)
$dexEntries = Get-ChildItem -Path $dexDir -Filter "classes*.dex" | Sort-Object Name
foreach ($dex in $dexEntries) {
    $entry = $zip.GetEntry($dex.Name)
    if ($null -ne $entry) { $entry.Delete() }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $dex.FullName, $dex.Name, [System.IO.Compression.CompressionLevel]::NoCompression) | Out-Null
}
$zip.Dispose()

$alignedApk = Join-Path $buildDir "aligned.apk"
& $zipalign -f -p 4 $unsignedApk $alignedApk
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

$props = @{}
Get-Content $KeyConfig | ForEach-Object {
    if ($_ -match '^\s*([^#=]+)\s*=\s*(.*)$') {
        $props[$matches[1].Trim()] = $matches[2].Trim()
    }
}
$keystore = $props["storeFile"]
if (-not $keystore -or -not (Test-Path $keystore)) {
    throw "Keystore file specified in properties not found: $keystore"
}

$finalApk = Join-Path $outDir "AutoSkipAd.apk"
& $apksigner sign --ks $keystore --ks-pass "pass:$($props['storePassword'])" --key-pass "pass:$($props['keyPassword'])" --ks-key-alias $props["keyAlias"] --out $finalApk $alignedApk
if ($LASTEXITCODE -ne 0) { throw "apksigner sign failed" }

& $apksigner verify --verbose $finalApk
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed" }

Write-Output "APK: $finalApk"
