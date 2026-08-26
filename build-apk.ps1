# WA Backup Prep APK derleme scripti

$ErrorActionPreference = "Stop"
$ProjectDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$SdkRoot = Join-Path $ProjectDir "android-sdk"
$DebugApkOut = Join-Path $ProjectDir "app\build\outputs\apk\debug\app-debug.apk"
$ReleaseApkOut = Join-Path $ProjectDir "app\build\outputs\apk\release\app-release.apk"
$ReleaseApk = Join-Path $ProjectDir "Edosko-WP.apk"
$KeystoreProps = Join-Path $ProjectDir "keystore.properties"

function Find-JavaHome {
    $projectJdk = Join-Path $ProjectDir ".jdk"
    if (Test-Path $projectJdk) {
        $dir = Get-ChildItem $projectJdk -Directory | Select-Object -First 1
        if ($dir) {
            $java = Join-Path $dir.FullName "bin\java.exe"
            if (Test-Path $java) { return $dir.FullName }
        }
    }
    $candidates = @(
        $env:JAVA_HOME,
        "C:\Program Files\Eclipse Adoptium\jdk-17*",
        "C:\Program Files\Microsoft\jdk-17*",
        "C:\Program Files\Java\jdk-17*",
        "C:\Program Files\ojdkbuild\*\*"
    )
    foreach ($c in $candidates) {
        if (-not $c) { continue }
        $resolved = Resolve-Path $c -ErrorAction SilentlyContinue
        if ($resolved) {
            $java = Join-Path $resolved[0] "bin\java.exe"
            if (Test-Path $java) { return $resolved[0].Path }
        }
    }
    $javaCmd = Get-Command java -ErrorAction SilentlyContinue
    if ($javaCmd) {
        return (Split-Path (Split-Path $javaCmd.Source))
    }
    return $null
}

function Install-Jdk {
    Write-Host "JDK bulunamadi. Portable JDK indiriliyor..." -ForegroundColor Yellow
    $jdkDir = Join-Path $ProjectDir ".jdk"
    if (Test-Path $jdkDir) { Remove-Item $jdkDir -Recurse -Force }
    New-Item -ItemType Directory -Path $jdkDir | Out-Null

    $jdkZip = Join-Path $env:TEMP "microsoft-jdk-17.zip"
    $url = "https://aka.ms/download-jdk/microsoft-jdk-17.0.20.1-windows-x64.zip"
    Invoke-WebRequest -Uri $url -OutFile $jdkZip -UseBasicParsing
    Expand-Archive -Path $jdkZip -DestinationPath $jdkDir -Force

    $jdkHome = Get-ChildItem $jdkDir -Directory | Select-Object -First 1
    if ($jdkHome) {
        return $jdkHome.FullName
    }
    return $null
}

function Ensure-AndroidSdk {
    if (-not (Test-Path $SdkRoot)) {
        New-Item -ItemType Directory -Path $SdkRoot | Out-Null
    }

    $cmdlineZip = Join-Path $env:TEMP "commandlinetools-win-latest.zip"
    $cmdlineDir = Join-Path $SdkRoot "cmdline-tools\latest"

    if (-not (Test-Path (Join-Path $cmdlineDir "bin\sdkmanager.bat"))) {
        Write-Host "Android command-line tools indiriliyor..." -ForegroundColor Yellow
        $url = "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip"
        Invoke-WebRequest -Uri $url -OutFile $cmdlineZip -UseBasicParsing
        $extractTemp = Join-Path $env:TEMP "android-cmdline"
        if (Test-Path $extractTemp) { Remove-Item $extractTemp -Recurse -Force }
        Expand-Archive -Path $cmdlineZip -DestinationPath $extractTemp -Force
        New-Item -ItemType Directory -Force -Path (Split-Path $cmdlineDir) | Out-Null
        if (Test-Path $cmdlineDir) { Remove-Item $cmdlineDir -Recurse -Force }
        Move-Item (Join-Path $extractTemp "cmdline-tools") $cmdlineDir
        Remove-Item $extractTemp -Recurse -Force -ErrorAction SilentlyContinue
    }

    $sdkmanager = Join-Path $cmdlineDir "bin\sdkmanager.bat"
    Write-Host "Android SDK paketleri kuruluyor (ilk seferde uzun surebilir)..." -ForegroundColor Yellow
    echo y | & $sdkmanager --sdk_root=$SdkRoot "platform-tools" "platforms;android-34" "build-tools;34.0.0" 2>&1 | Out-Host

    return $SdkRoot
}

Write-Host ""
Write-Host "Edosko WP APK derleniyor..." -ForegroundColor Cyan
Write-Host ""

$javaHome = Find-JavaHome
if (-not $javaHome) {
    $javaHome = Install-Jdk
}
if (-not $javaHome) {
    Write-Host "[HATA] Java bulunamadi. Android Studio ile acip Build > Build APK da kullanabilirsiniz." -ForegroundColor Red
    exit 1
}

$env:JAVA_HOME = $javaHome
$env:PATH = "$javaHome\bin;$env:PATH"
Write-Host "JAVA_HOME: $javaHome" -ForegroundColor Gray

$sdk = Ensure-AndroidSdk
$env:ANDROID_HOME = $sdk
$env:ANDROID_SDK_ROOT = $sdk

$localProps = Join-Path $ProjectDir "local.properties"
Set-Content -Path $localProps -Value "sdk.dir=$($sdk -replace '\\','\\')" -Encoding ASCII

Set-Location $ProjectDir

if (-not (Test-Path $KeystoreProps)) {
    Write-Host "Release keystore bulunamadi - olusturuluyor..." -ForegroundColor Yellow
    & (Join-Path $ProjectDir "generate-keystore.ps1")
}

$useRelease = Test-Path $KeystoreProps
$gradleTask = if ($useRelease) { "assembleRelease" } else { "assembleDebug" }
$ApkOut = if ($useRelease) { $ReleaseApkOut } else { $DebugApkOut }

if (-not (Test-Path "gradlew.bat")) {
    Write-Host "Gradle wrapper indiriliyor..." -ForegroundColor Yellow
    $gradleVer = "8.2"
    $gradleZip = Join-Path $env:TEMP "gradle-$gradleVer-bin.zip"
    Invoke-WebRequest -Uri "https://services.gradle.org/distributions/gradle-$gradleVer-bin.zip" -OutFile $gradleZip -UseBasicParsing
    $gradleDir = Join-Path $env:TEMP "gradle-$gradleVer"
    if (Test-Path $gradleDir) { Remove-Item $gradleDir -Recurse -Force }
    Expand-Archive $gradleZip $gradleDir -Force
    & "$gradleDir\gradle-$gradleVer\bin\gradle.bat" wrapper --gradle-version $gradleVer
}

Write-Host ""
Write-Host "Gradle build basliyor ($gradleTask)..." -ForegroundColor Yellow
& .\gradlew.bat $gradleTask --no-daemon

if ($LASTEXITCODE -ne 0) {
    Write-Host "[HATA] Derleme basarisiz." -ForegroundColor Red
    exit 1
}

if (Test-Path $ApkOut) {
    Copy-Item $ApkOut $ReleaseApk -Force
    Write-Host ""
    Write-Host "[OK] APK hazir:" -ForegroundColor Green
    Write-Host "  $ReleaseApk"
    $buildType = if ($useRelease) { "release (imzali)" } else { "debug" }
    Write-Host "  Tur: $buildType"
    $sizeMb = [math]::Round((Get-Item $ReleaseApk).Length / 1MB, 2)
    Write-Host "  Boyut: $sizeMb MB"
} else {
    Write-Host "[HATA] APK dosyasi bulunamadi." -ForegroundColor Red
    exit 1
}
