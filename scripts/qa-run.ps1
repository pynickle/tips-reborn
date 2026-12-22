<#
.SYNOPSIS
Syncs the Tips Reborn manual QA test kit and launches a Fabric or NeoForge dev client.

.DESCRIPTION
Copies sample local tips and the QA demo resource pack from docs/testing/ into the target
Minecraft game directory, installs sample-config-fast-test.json when missing (or when
-ResetConfig is specified), auto-detects JAVA_HOME from gradle.properties (minecraft_version),
and launches the requested Gradle runClient task.

Compatible with Windows PowerShell 5.1 and PowerShell 7+.

.PARAMETER Loader
Mod loader to run: 'fabric' (default) or 'neoforge'. Positional argument 0.

.PARAMETER TargetDir
Optional external .minecraft directory. When provided, deploys the QA test kit to TargetDir
and exits without running Gradle.

.PARAMETER ResetConfig
Overwrites an existing config/tips_reborn/config.json with docs/testing/sample-config-fast-test.json.

.PARAMETER NoLaunch
Deploys the QA test kit into <loader>\run and exits without running Gradle.

.EXAMPLE
.\scripts\qa-run.ps1
Deploys the QA kit into fabric\run and launches :fabric:runClient.

.EXAMPLE
.\scripts\qa-run.ps1 neoforge -ResetConfig
Resets config.json in neoforge\run and launches :neoforge:runClient.

.EXAMPLE
.\scripts\qa-run.ps1 fabric -NoLaunch
Stages the QA kit into fabric\run without launching Minecraft.

.EXAMPLE
.\scripts\qa-run.ps1 -TargetDir "C:\path\to\.minecraft"
Deploys the QA kit into an external launcher instance and exits.
#>
[CmdletBinding()]
param(
    [Parameter(Position = 0)]
    [ValidateSet('fabric', 'neoforge')]
    [string]$Loader = 'fabric',

    [string]$TargetDir = '',

    [switch]$ResetConfig,

    [switch]$NoLaunch
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

function Copy-TreeContent {
    param(
        [Parameter(Mandatory = $true)]
        [string]$SourceDir,

        [Parameter(Mandatory = $true)]
        [string]$DestDir
    )

    if (-not (Test-Path -LiteralPath $DestDir)) {
        New-Item -ItemType Directory -Force -Path $DestDir | Out-Null
    }

    Get-ChildItem -LiteralPath $SourceDir -Force | ForEach-Object {
        $targetPath = Join-Path $DestDir $_.Name
        if ($_.PSIsContainer) {
            Copy-TreeContent -SourceDir $_.FullName -DestDir $targetPath
        } else {
            Copy-Item -LiteralPath $_.FullName -Destination $targetPath -Force
        }
    }
}

function Get-MinecraftVersion {
    param(
        [Parameter(Mandatory = $true)]
        [string]$GradlePropertiesPath
    )

    if (-not (Test-Path -LiteralPath $GradlePropertiesPath)) {
        throw "gradle.properties not found at: $GradlePropertiesPath"
    }

    foreach ($line in Get-Content -LiteralPath $GradlePropertiesPath) {
        if ($line -match '^\s*#') {
            continue
        }
        if ($line -match '^\s*minecraft_version\s*=\s*(.+?)\s*$') {
            return $Matches[1].Trim()
        }
    }

    throw "Could not find 'minecraft_version' in $GradlePropertiesPath"
}

$repoRoot = Split-Path -Parent $PSScriptRoot
$qaRoot = Join-Path $repoRoot 'docs\testing'
$sampleTipsDir = Join-Path $qaRoot 'sample-local-tips'
$samplePackDir = Join-Path $qaRoot 'sample-resourcepack'
$sampleConfigFile = Join-Path $qaRoot 'sample-config-fast-test.json'
$sampleCategoriesFile = Join-Path $qaRoot 'sample-categories.json'
$gradlePropsPath = Join-Path $repoRoot 'gradle.properties'

foreach ($requiredPath in @($sampleTipsDir, $samplePackDir, $sampleConfigFile, $sampleCategoriesFile)) {
    if (-not (Test-Path -LiteralPath $requiredPath)) {
        throw "Required QA asset not found: $requiredPath"
    }
}

$isExternalTarget = -not [string]::IsNullOrWhiteSpace($TargetDir)
if ($isExternalTarget) {
    if ([System.IO.Path]::IsPathRooted($TargetDir)) {
        $destDir = [System.IO.Path]::GetFullPath($TargetDir)
    } else {
        $destDir = [System.IO.Path]::GetFullPath((Join-Path (Get-Location).Path $TargetDir))
    }
} else {
    $destDir = Join-Path $repoRoot "$Loader\run"
}

$destTipsDir = Join-Path $destDir 'config\tips_reborn\tips'
$destPackDir = Join-Path $destDir 'resourcepacks\tips_reborn_qa_demo'
$destConfigDir = Join-Path $destDir 'config\tips_reborn'
$destConfigFile = Join-Path $destConfigDir 'config.json'
$destCategoriesFile = Join-Path $destConfigDir 'categories.json'

New-Item -ItemType Directory -Force -Path $destTipsDir, $destPackDir | Out-Null

Write-Host "[QA] Target directory : $destDir"

Copy-TreeContent -SourceDir $sampleTipsDir -DestDir $destTipsDir
Write-Host "[QA] Local tips synced -> $destTipsDir"

Copy-Item -LiteralPath $sampleCategoriesFile -Destination $destCategoriesFile -Force
Write-Host "[QA] Custom categories synced -> $destCategoriesFile"

Copy-TreeContent -SourceDir $samplePackDir -DestDir $destPackDir
Write-Host "[QA] Resource pack synced -> $destPackDir"

if ($ResetConfig -or -not (Test-Path -LiteralPath $destConfigFile)) {
    Copy-Item -LiteralPath $sampleConfigFile -Destination $destConfigFile -Force
    if ($ResetConfig) {
        Write-Host "[QA] Config reset -> $destConfigFile"
    } else {
        Write-Host "[QA] Config installed -> $destConfigFile"
    }
} else {
    Write-Host "[QA] Config preserved (pass -ResetConfig to overwrite) -> $destConfigFile"
}

if ($isExternalTarget) {
    Write-Host "[QA] Deployment to external target complete. Exiting without launching Gradle."
    exit 0
}

if ($NoLaunch) {
    Write-Host "[QA] -NoLaunch specified. Staging complete without launching Gradle."
    exit 0
}

$mcVersion = Get-MinecraftVersion -GradlePropertiesPath $gradlePropsPath
if ($mcVersion -like '1.21*') {
    $preferredJavaHome = 'C:\Users\23304\.jdks\jdk-21.0.12.101-hotspot'
} else {
    $preferredJavaHome = 'D:\Program Files\Eclipse Adoptium\graalvm-jdk-25.0.3+9.1'
}

if (Test-Path -LiteralPath $preferredJavaHome) {
    $env:JAVA_HOME = $preferredJavaHome
    Write-Host "[QA] Minecraft $mcVersion detected -> JAVA_HOME=$env:JAVA_HOME"
} else {
    Write-Warning "[QA] Preferred JDK for Minecraft $mcVersion not found at '$preferredJavaHome'. Using current environment JAVA_HOME='$env:JAVA_HOME'."
}

$gradleTask = ":${Loader}:runClient"
$gradlewBat = Join-Path $repoRoot 'gradlew.bat'

Write-Host "[QA] Launching .\gradlew $gradleTask ..."

Push-Location -LiteralPath $repoRoot
try {
    & $gradlewBat $gradleTask
    $exitCode = $LASTEXITCODE
} finally {
    Pop-Location
}

if ($null -eq $exitCode) {
    $exitCode = 0
}
exit $exitCode
