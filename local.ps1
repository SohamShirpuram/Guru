$ErrorActionPreference='Stop'
if (!(Test-Path .env)) {
    $lines=foreach($line in Get-Content .env.example){
        if ($line.EndsWith('PASSWORD=')) {$line+[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))}
        else {$line}
    }
    New-Item -Path .env -ItemType File -Value ($lines -join "`n") | Out-Null
}
foreach($line in Get-Content .env){
    if($line -match '^(JANA_DB_ADMIN_PASSWORD|JANA_DB_PASSWORD|JANA_MIGRATION_PASSWORD|JANA_REDIS_PASSWORD|JANA_PG_PORT|JANA_REDIS_PORT)=([a-zA-Z0-9]+)$'){
        if ($Matches[1] -ne 'JANA_DB_ADMIN_PASSWORD') {
            [Environment]::SetEnvironmentVariable($Matches[1],$Matches[2],'Process')
        }
    } else {throw 'Expected local alphanumeric settings only'}
}
$env:SPRING_PROFILES_ACTIVE='dev'

