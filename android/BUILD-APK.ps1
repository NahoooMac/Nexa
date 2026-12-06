# Builds NEXA Finance locally. Requires Android SDK 35 and a compatible JDK.
# Run from PowerShell in this folder: .\BUILD-APK.ps1
[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
$project = $PSScriptRoot
if (-not $env:ANDROID_HOME) {
    $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    if (Test-Path $sdk) { $env:ANDROID_HOME = $sdk }
    elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT }
}
if (-not $env:ANDROID_HOME -or -not (Test-Path (Join-Path $env:ANDROID_HOME 'platforms\android-35\android.jar'))) {
    throw 'Install Android SDK Platform 35 through Android Studio SDK Manager and set ANDROID_HOME.'
}
if (-not $env:JAVA_HOME) {
    $studioJava = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
    if (Test-Path (Join-Path $studioJava 'bin\java.exe')) { $env:JAVA_HOME = $studioJava }
}
if ($env:JAVA_HOME) {
    $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
    if (-not (Test-Path $java)) { throw 'JAVA_HOME does not point to a valid JDK.' }
    $env:Path = (Join-Path $env:JAVA_HOME 'bin') + ';' + $env:Path
}
if (-not (Get-Command java -ErrorAction SilentlyContinue)) { throw 'Install JDK 17 or a compatible Android Studio JDK.' }

$gradle = Join-Path $project 'gradlew.bat'
if (-not (Test-Path $gradle)) {
    $toolDir = Join-Path $project '.build-tools'
    $gradle = Join-Path $toolDir 'gradle-8.9\bin\gradle.bat'
    if (-not (Test-Path $gradle)) {
        New-Item -ItemType Directory -Path $toolDir -Force | Out-Null
        $archive = Join-Path $toolDir 'gradle-8.9-bin.zip'
        $url = 'https://services.gradle.org/distributions/gradle-8.9-bin.zip'
        Write-Host 'Downloading official Gradle 8.9 to the project folder...'
        Invoke-WebRequest -Uri $url -OutFile $archive
        $expected = ([string](Invoke-RestMethod -Uri "$url.sha256")).Trim()
        if ($expected -notmatch '^[a-fA-F0-9]{64}$' -or (Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash -ne $expected) {
            throw 'Gradle distribution checksum verification failed.'
        }
        Expand-Archive -LiteralPath $archive -DestinationPath $toolDir
    }
}
Push-Location $project
try {
    & $gradle --no-daemon testDebugUnitTest assembleDebug
    if ($LASTEXITCODE -ne 0) { throw 'Gradle build or unit tests failed.' }
    $apk = Join-Path $project 'app\build\outputs\apk\debug\app-debug.apk'
    if (-not (Test-Path $apk)) { throw 'Build finished without the expected APK.' }
    $destination = Join-Path $project 'NEXA-Finance.apk'
    Copy-Item -LiteralPath $apk -Destination $destination -Force
    Write-Host "APK ready: $destination"
} finally { Pop-Location }
