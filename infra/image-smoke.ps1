param(
    [string]$ImageName = "jana-final:verify",
    [ValidateSet("prod", "dev")]
    [string]$Mode = "prod",
    [int]$HostPort = 18082
)
$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot

if ($Mode -eq "prod") {
    Push-Location $repoRoot
    try {
        docker image inspect $ImageName --format 'ImageSize={{.Size}} User={{.Config.User}}'
        if ($LASTEXITCODE -ne 0) { throw "Docker image $ImageName not found" }
        python (Join-Path $PSScriptRoot "production-smoke.py")
        if ($LASTEXITCODE -ne 0) { throw "Production smoke failed (exit $LASTEXITCODE)" }
    } finally {
        Pop-Location
    }
    exit 0
}

function Wait-JanaHealth {
    param([int]$Port)
    $limit = [DateTime]::UtcNow.AddSeconds(75)
    do {
        Start-Sleep -Seconds 2
        try {
            $r = Invoke-WebRequest "http://127.0.0.1:$Port/actuator/health" -UseBasicParsing -TimeoutSec 4
            if ($r.StatusCode -eq 200) {
                $parsed = $r.Content | ConvertFrom-Json
                if ($parsed.status -eq 'UP') {
                    Write-Host "Health UP (status=$($parsed.status))"
                    return
                }
            }
        } catch { }
    } while ([DateTime]::UtcNow -lt $limit)
    throw "No healthy JSON response from /actuator/health within timeout"
}

. (Join-Path $repoRoot "local.ps1")
$runId = [Guid]::NewGuid().ToString("N").Substring(0, 8)
$appName = "jana-smoke-dev-$runId"
docker image inspect $ImageName --format '{{.Size}} {{.Config.User}}'
docker run -d --name $appName --network jana-foundation_default --memory 512m -p "127.0.0.1:${HostPort}:9090" `
    -e PORT=9090 -e SPRING_PROFILES_ACTIVE=dev -e SERVER_ADDRESS=0.0.0.0 `
    -e 'SPRING_DATASOURCE_URL=jdbc:postgresql://postgres:5432/janaseva?connectTimeout=4&socketTimeout=10' `
    -e SPRING_DATA_REDIS_HOST=redis -e JANA_DB_PASSWORD -e JANA_MIGRATION_PASSWORD -e JANA_REDIS_PASSWORD $ImageName | Out-Null
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
try {
    Wait-JanaHealth -Port $HostPort
    docker exec $appName id
    docker stats --no-stream --format '{{.MemUsage}}' $appName
} finally {
    docker stop -t 20 $appName 2>$null | Out-Null
    docker rm -f $appName 2>$null | Out-Null
}
