param(
    [int]$VersionCode = 489,
    [string]$VersionName = "2.0.489",
    [string]$JdkHome = "",
    [string]$BuildTools = "",
    [string]$AndroidJar = "",
    [string]$KeystorePassword = ""
)
$ErrorActionPreference = 'Continue'

$root = $PSScriptRoot
$outDir = Join-Path $root 'out'
$buildDir = Join-Path $root 'build'
$clsDir = Join-Path $buildDir 'classes'
$dexDir = Join-Path $buildDir 'dex'

# ---------- 定位工具链 ----------
function Find-First($patterns) {
    foreach ($p in $patterns) {
        foreach ($m in (Get-ChildItem $p -Recurse -File -ErrorAction SilentlyContinue)) { return $m.FullName }
    }
    return $null
}

if (-not $JdkHome) {
    foreach ($c in @('D:\Tools\jdk21', "$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Java", "$env:JAVA_HOME")) {
        if ($c -and (Test-Path $c)) { $JdkHome = $c; break }
    }
}
$javacExe = Get-ChildItem $JdkHome -Recurse -Filter javac.exe -File -ErrorAction SilentlyContinue | Select-Object -First 1
$javaExe  = Get-ChildItem $JdkHome -Recurse -Filter java.exe  -File -ErrorAction SilentlyContinue | Select-Object -First 1
$keytool  = Get-ChildItem $JdkHome -Recurse -Filter keytool.exe -File -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $javacExe) { throw "javac not found. Pass -JdkHome <path to JDK 17+>" }

if (-not $BuildTools) {
    foreach ($c in @('D:\Tools\android-build-tools', "$env:LOCALAPPDATA\Android\Sdk\build-tools")) {
        if ($c -and (Test-Path $c)) { $BuildTools = $c; break }
    }
}
$aapt2     = Get-ChildItem $BuildTools -Recurse -Filter aapt2.exe     -File -EA SilentlyContinue | Select-Object -First 1
$zipalign  = Get-ChildItem $BuildTools -Recurse -Filter zipalign.exe  -File -EA SilentlyContinue | Select-Object -First 1
$apksigner = Get-ChildItem $BuildTools -Recurse -Filter apksigner.jar -File -EA SilentlyContinue | Select-Object -First 1
$d8jar     = Get-ChildItem $BuildTools -Recurse -Filter d8.jar        -File -EA SilentlyContinue | Select-Object -First 1
if (-not $aapt2 -or -not $zipalign -or -not $apksigner -or -not $d8jar) {
    throw "aapt2 / zipalign / apksigner / d8 not found. Pass -BuildTools <path to Android build-tools>"
}

if (-not $AndroidJar) {
    $cand = Get-ChildItem $BuildTools -Recurse -Filter android.jar -File -EA SilentlyContinue | Select-Object -First 1
    if (-not $cand) {
        foreach ($c in @('D:\Tools\android-build-tools\platform', "$env:LOCALAPPDATA\Android\Sdk\platforms")) {
            if (Test-Path $c) { $cand = Get-ChildItem $c -Recurse -Filter android.jar -File -EA SilentlyContinue | Select-Object -First 1; break }
        }
    }
    if (-not $cand) { throw "android.jar not found. Pass -AndroidJar <path to platforms/android-XX/android.jar>" }
    $AndroidJar = $cand.FullName
}

"javac     = $($javacExe.FullName)"
"java      = $($javaExe.FullName)"
"android   = $AndroidJar"
"aapt2     = $($aapt2.FullName)"

# ---------- 清理 ----------
if (Test-Path $buildDir) { Remove-Item $buildDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $clsDir | Out-Null
New-Item -ItemType Directory -Force -Path $dexDir | Out-Null
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

# ---------- 编译 ----------
$sources = Get-ChildItem (Join-Path $root 'src') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
"compile $($sources.Count) java files"
& $javacExe.FullName -source 8 -target 8 -encoding UTF-8 -nowarn -bootclasspath $AndroidJar -d $clsDir $sources 2>&1 | Select-Object -Last 6
if ($LASTEXITCODE -ne 0) { throw "javac failed: $LASTEXITCODE" }

# ---------- dex ----------
$classFiles = Get-ChildItem $clsDir -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& $javaExe.FullName -cp $d8jar.FullName com.android.tools.r8.D8 --min-api 23 --lib $AndroidJar --output $dexDir @classFiles 2>&1 | Select-Object -Last 6
if ($LASTEXITCODE -ne 0) { throw "d8 failed: $LASTEXITCODE" }
$dex = Join-Path $dexDir 'classes.dex'
if (-not (Test-Path $dex)) { throw "classes.dex not produced" }
"dex size = " + (Get-Item $dex).Length

# ---------- manifest ----------
$mf = [System.IO.File]::ReadAllText((Join-Path $root 'AndroidManifest.xml'), [System.Text.Encoding]::UTF8)
$mf = $mf -replace 'android:versionCode="\d+"', ('android:versionCode="{0}"' -f $VersionCode)
$mf = $mf -replace 'android:versionName="[^"]*"', ('android:versionName="{0}"' -f $VersionName)
$tmpManifest = Join-Path $buildDir 'AndroidManifest.build.xml'
[System.IO.File]::WriteAllText($tmpManifest, $mf, (New-Object System.Text.UTF8Encoding($false)))

$unsigned = Join-Path $outDir 'app-unsigned.apk'
$withdex  = Join-Path $outDir 'app-withdex.apk'
$aligned  = Join-Path $outDir 'app-aligned.apk'
$final    = Join-Path $outDir ("game-bridge-{0}.apk" -f $VersionCode)
foreach ($f in @($unsigned, $withdex, $aligned, $final)) { if (Test-Path $f) { Remove-Item $f -Force } }

& $aapt2.FullName link -o $unsigned --manifest $tmpManifest -I $AndroidJar --min-sdk-version 23 --target-sdk-version 29 2>&1 | Select-Object -Last 6
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed: $LASTEXITCODE" }

& python (Join-Path $root 'adddex.py') $unsigned $dex $withdex
if ($LASTEXITCODE -ne 0) { throw "adddex failed" }

& $zipalign.FullName -f -p 4 $withdex $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

# ---------- keystore（不存在则自动生成；密码只保存在本地） ----------
$ks = Join-Path $root 'joyose.keystore'
$ksPasswordFile = Join-Path $root 'joyose.keystore.password'
if (-not $KeystorePassword) { $KeystorePassword = $env:JOYOSE_KEYSTORE_PASSWORD }
if (-not $KeystorePassword -and (Test-Path $ksPasswordFile)) {
    $KeystorePassword = [System.IO.File]::ReadAllText($ksPasswordFile).Trim()
}
if (-not $KeystorePassword -and (Test-Path $ks)) {
    throw "Keystore exists but no password was provided. Pass -KeystorePassword, set JOYOSE_KEYSTORE_PASSWORD, or restore joyose.keystore.password."
}
if (-not $KeystorePassword) {
    $KeystorePassword = [Guid]::NewGuid().ToString('N')
    [System.IO.File]::WriteAllText($ksPasswordFile, $KeystorePassword, (New-Object System.Text.UTF8Encoding($false)))
}
if (-not (Test-Path $ks)) {
    "generating keystore ..."
    & $keytool.FullName -genkeypair -keystore $ks -alias joyose -keyalg RSA -keysize 2048 `
        -validity 10000 -storepass $KeystorePassword -keypass $KeystorePassword `
        -dname "CN=Game Bridge, O=Local, C=CN" 2>&1 | Select-Object -Last 3
    if (-not (Test-Path $ks)) { throw "keystore generation failed" }
}

& $javaExe.FullName -jar $apksigner.FullName sign --ks $ks --ks-key-alias joyose `
    --ks-pass "pass:$KeystorePassword" --key-pass "pass:$KeystorePassword" `
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true `
    --out $final $aligned 2>&1 | Select-Object -Last 4
if ($LASTEXITCODE -ne 0) { throw "apksigner failed: $LASTEXITCODE" }

& $javaExe.FullName -jar $apksigner.FullName verify --print-certs $final 2>&1 | Select-Object -First 3
"----"
Get-Item $final | Select-Object FullName, Length | Format-List
"sha256 = " + (Get-FileHash $final -Algorithm SHA256).Hash.ToLower()
"versionCode = $VersionCode / $versionName = $VersionName"
""
"next: adb install -r `"$final`""
