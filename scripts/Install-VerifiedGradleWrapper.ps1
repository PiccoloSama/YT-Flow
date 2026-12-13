#requires -Version 5.1
# Install official Gradle Wrapper files after verifying the Wrapper JAR checksum.
# Run from the project root or use: .\scripts\Install-VerifiedGradleWrapper.ps1
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$GradleCommit = '2ba2e7612d71111c28a471d1c68e0a7bf8605a7c'
$ExpectedWrapperJarSha256 = '621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8'
$ExpectedDistributionSha256 = 'b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b'
$RawBase = "https://raw.githubusercontent.com/gradle/gradle/$GradleCommit"

$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$WrapperDir = Join-Path $ProjectRoot 'gradle\wrapper'
$PropertiesFile = Join-Path $WrapperDir 'gradle-wrapper.properties'
$WrapperJar = Join-Path $WrapperDir 'gradle-wrapper.jar'
$CustomBootstrapSource = Join-Path $WrapperDir 'GradleWrapperMain.java'

if (-not (Test-Path -LiteralPath $PropertiesFile -PathType Leaf)) {
    throw "Missing file: $PropertiesFile. Run this script from the YT Flow project folder."
}

$PropertiesText = Get-Content -LiteralPath $PropertiesFile -Raw
if ($PropertiesText -notmatch [regex]::Escape($ExpectedDistributionSha256)) {
    throw 'The Gradle distribution SHA-256 in gradle-wrapper.properties does not match the approved value for Gradle 9.9.4.'
}
if ($PropertiesText -notmatch 'gradle-9\.9\.4-bin\.zip') {
    throw 'The project is not pinned to the expected Gradle 9.9.4 distribution.'
}

# Windows PowerShell 5.1 may otherwise negotiate older TLS defaults.
try {
    [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
} catch { }

$TempDir = Join-Path $env:TEMP ("ytflow-wrapper-" + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $TempDir | Out-Null

try {
    $JarTemp = Join-Path $TempDir 'gradle-wrapper.jar'
    $UnixScriptTemp = Join-Path $TempDir 'gradlew'
    $WindowsScriptTemp = Join-Path $TempDir 'gradlew.bat'

    Write-Host 'Downloading the official Gradle Wrapper JAR from the pinned Gradle commit...' -ForegroundColor Cyan
    Invoke-WebRequest -Uri "$RawBase/gradle/wrapper/gradle-wrapper.jar" -OutFile $JarTemp -UseBasicParsing

    $ActualJarSha256 = (Get-FileHash -LiteralPath $JarTemp -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($ActualJarSha256 -ne $ExpectedWrapperJarSha256) {
        throw "Wrapper JAR verification failed. Expected $ExpectedWrapperJarSha256, received $ActualJarSha256. The file will not be installed."
    }
    Write-Host 'The official Wrapper JAR SHA-256 matches.' -ForegroundColor Green

    Write-Host 'Downloading the official Gradle launch scripts...' -ForegroundColor Cyan
    Invoke-WebRequest -Uri "$RawBase/gradlew" -OutFile $UnixScriptTemp -UseBasicParsing
    Invoke-WebRequest -Uri "$RawBase/gradlew.bat" -OutFile $WindowsScriptTemp -UseBasicParsing

    $UnixScriptText = Get-Content -LiteralPath $UnixScriptTemp -Raw
    $WindowsScriptText = Get-Content -LiteralPath $WindowsScriptTemp -Raw
    # The official launcher scripts execute the Wrapper JAR with -jar. They do
    # not name GradleWrapperMain in their text; that class is selected by the
    # JAR manifest. Validate the official script signatures and JAR invocation.
    if ($UnixScriptText -notmatch '(?m)^#!/bin/sh\r?$' -or
        $UnixScriptText -notmatch 'gradle/wrapper/gradle-wrapper\.jar' -or
        $UnixScriptText -notmatch '(?m)^\s*-jar\s+') {
        throw 'The downloaded gradlew script does not match the official POSIX Wrapper launcher layout. Aborting.'
    }
    if ($WindowsScriptText -notmatch '(?im)^@if "%DEBUG%"=="" @echo off' -or
        $WindowsScriptText -notmatch 'gradle-wrapper\.jar' -or
        $WindowsScriptText -notmatch '(?i)-jar\s+') {
        throw 'The downloaded gradlew.bat script does not match the official Windows Wrapper launcher layout. Aborting.'
    }

    # Replace project bootstrap files only after all downloads and checks succeeded.
    Move-Item -LiteralPath $JarTemp -Destination $WrapperJar -Force
    Move-Item -LiteralPath $UnixScriptTemp -Destination (Join-Path $ProjectRoot 'gradlew') -Force
    Move-Item -LiteralPath $WindowsScriptTemp -Destination (Join-Path $ProjectRoot 'gradlew.bat') -Force

    $InstalledJarSha256 = (Get-FileHash -LiteralPath $WrapperJar -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($InstalledJarSha256 -ne $ExpectedWrapperJarSha256) {
        throw 'Final verification of the installed Wrapper JAR failed.'
    }

    if (Test-Path -LiteralPath $CustomBootstrapSource) {
        Remove-Item -LiteralPath $CustomBootstrapSource -Force
    }

    Write-Host ''
    Write-Host 'Done. The official Gradle Wrapper has been installed and verified.' -ForegroundColor Green
    Write-Host "Wrapper JAR SHA-256: $InstalledJarSha256"
    Write-Host 'Next: run .\gradlew.bat --version to download and verify Gradle 9.9.4.'
    Write-Host 'If that command succeeds, this source folder is ready for the next publication checks.'
}
finally {
    if (Test-Path -LiteralPath $TempDir) {
        Remove-Item -LiteralPath $TempDir -Recurse -Force -ErrorAction SilentlyContinue
    }
}
