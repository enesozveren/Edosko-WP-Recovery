# Edosko WP release keystore olusturur (bir kez calistirin)

$ErrorActionPreference = "Stop"
$ProjectDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$StoreFile = Join-Path $ProjectDir "edosko-release.jks"
$PropsFile = Join-Path $ProjectDir "keystore.properties"

if (Test-Path $StoreFile) {
    Write-Host "Keystore zaten var: $StoreFile" -ForegroundColor Yellow
    exit 0
}

$javaHome = $env:JAVA_HOME
if (-not $javaHome) {
    $javaCmd = Get-Command keytool -ErrorAction SilentlyContinue
    if (-not $javaCmd) {
        Write-Host "[HATA] JAVA_HOME veya keytool bulunamadi." -ForegroundColor Red
        exit 1
    }
} else {
    $env:PATH = "$javaHome\bin;$env:PATH"
}

$storePass = "EdoskoWp2026!"
$keyPass = "EdoskoWp2026!"
$alias = "edosko"
$dname = "CN=Edosko WP, OU=Mobile, O=Edosko, L=TR, ST=TR, C=TR"

Write-Host "Release keystore olusturuluyor: $StoreFile" -ForegroundColor Cyan
keytool -genkeypair -v `
    -keystore $StoreFile `
    -alias $alias `
    -keyalg RSA `
    -keysize 2048 `
    -validity 10000 `
    -storepass $storePass `
    -keypass $keyPass `
    -dname $dname

@"
storeFile=edosko-release.jks
storePassword=$storePass
keyAlias=$alias
keyPassword=$keyPass
"@ | Set-Content -Path $PropsFile -Encoding ASCII

Write-Host "[OK] keystore.properties yazildi." -ForegroundColor Green
Write-Host "Uretim icin sifreleri mutlaka degistirin!" -ForegroundColor Yellow
