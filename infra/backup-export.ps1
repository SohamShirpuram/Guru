<#
.SYNOPSIS
    Encrypted PostgreSQL backup export helper for Windows (DPAPI ProtectedData).
.DESCRIPTION
    Runs pg_dump inside the specified Docker PostgreSQL container using custom format (-Fc)
    and encrypts the resulting dump at rest using Windows CurrentUser DPAPI.
    Never writes plaintext credentials or unencrypted permanent backups to git-tracked paths.
#>
param(
    [string]$ContainerName = "guru-postgres-1",
    [string]$DatabaseName = "janaseva",
    [string]$DbUser = "municipal_migration",
    [string]$OutputDir = "$env:LOCALAPPDATA\JanaSeva\backups"
)

$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Security

if (-not (Test-Path $OutputDir)) {
    New-Item -ItemType Directory -Path $OutputDir -Force | Out-Null
}

$timestamp = Get-Date -Format "yyyyMMdd-HHmmss"
$rawFile = Join-Path $OutputDir "janaseva-$timestamp.dump"
$encFile = "$rawFile.dpapi"

Write-Host "Exporting PostgreSQL database '$DatabaseName' from container '$ContainerName'..."
docker exec $ContainerName pg_dump -U $DbUser -Fc $DatabaseName > $rawFile
if ($LASTEXITCODE -ne 0) {
    if (Test-Path $rawFile) { Remove-Item $rawFile -Force }
    throw "pg_dump failed with exit code $LASTEXITCODE"
}

$plainBytes = [System.IO.File]::ReadAllBytes($rawFile)
$protectedBytes = [System.Security.Cryptography.ProtectedData]::Protect(
    $plainBytes,
    $null,
    [System.Security.Cryptography.DataProtectionScope]::CurrentUser
)
[System.IO.File]::WriteAllBytes($encFile, $protectedBytes)
Remove-Item $rawFile -Force

Write-Host "Encrypted backup written to: $encFile" -ForegroundColor Green
