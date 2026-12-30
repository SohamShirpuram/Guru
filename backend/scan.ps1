param(
    [string]$ReportDir = ""
)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$repoRoot = Split-Path -Parent $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($ReportDir)) {
    $ReportDir = Join-Path $repoRoot ".local\security-reports"
}
if (-not (Test-Path $ReportDir)) {
    New-Item -ItemType Directory -Path $ReportDir -Force | Out-Null
}

$mvnw = if ($IsLinux -or $IsMacOS) { "./mvnw" } else { ".\mvnw.cmd" }
& $mvnw -B -ntp dependency:tree "-DoutputFile=target/tree.txt"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$coordMap = @{}
foreach ($line in Get-Content target/tree.txt | Select-Object -Skip 1) {
    if ($line -notmatch '([\w.-]+:[\w.-]+):\w+:(?:[^: ]+:)?([^: ]+):(compile|test|provided|runtime)\s*$') {
        throw "Unexpected dependency format: $line"
    }
    $pkg = $Matches[1]
    $ver = $Matches[2]
    $scope = $Matches[3]
    $coordKey = "$pkg@$ver"
    if (-not $coordMap.ContainsKey($coordKey)) {
        $coordMap[$coordKey] = @{
            package = @{ ecosystem = 'Maven'; name = $pkg }
            version = $ver
            scopes  = [System.Collections.Generic.HashSet[string]]::new()
        }
    }
    [void]$coordMap[$coordKey].scopes.Add($scope)
}

if ($coordMap.Count -eq 0) { throw 'Empty dependency tree' }

$uniqueCoords = @($coordMap.Values)
$queries = @($uniqueCoords | ForEach-Object { @{ package = $_.package; version = $_.version } })

$findings = @()
for ($i = 0; $i -lt $queries.Count; $i += 100) {
    $end = [Math]::Min($i + 99, $queries.Count - 1)
    $batch = @($queries[$i..$end])
    $metaBatch = @($uniqueCoords[$i..$end])
    $response = $null
    for ($attempt = 0; $attempt -lt 3; $attempt++) {
        try {
            $body = (@{ queries = @($batch) } | ConvertTo-Json -Depth 6)
            $response = Invoke-RestMethod "https://api.osv.dev/v1/querybatch" -Method Post -ContentType "application/json" -Body $body -TimeoutSec 30
            break
        } catch {
            if ($attempt -eq 2) { throw }
            Start-Sleep -Seconds (1 + $attempt)
        }
    }
    if ($null -eq $response -or $response.results.Count -ne $batch.Count) {
        throw 'Incomplete OSV response'
    }
    for ($j = 0; $j -lt $batch.Count; $j++) {
        foreach ($v in $response.results[$j].vulns) {
            $vulnId = $v.id
            $detail = $null
            try {
                $detail = Invoke-RestMethod "https://api.osv.dev/v1/vulns/$vulnId" -Method Get -TimeoutSec 20
            } catch {
                $detail = $null
            }
            $fixedVersions = @()
            if ($detail -and $detail.affected) {
                foreach ($aff in $detail.affected) {
                    foreach ($rng in $aff.ranges) {
                        foreach ($ev in $rng.events) {
                            if ($ev.fixed) { $fixedVersions += $ev.fixed }
                        }
                    }
                }
            }
            $severityVal = if ($detail -and $detail.database_specific -and $detail.database_specific.severity) {
                $detail.database_specific.severity
            } elseif ($detail -and $detail.severity) {
                ($detail.severity | ForEach-Object { "$($_.type):$($_.score)" }) -join ", "
            } else {
                "UNKNOWN"
            }
            $findings += [PSCustomObject]@{
                package       = $batch[$j].package.name
                version       = $batch[$j].version
                scopes        = @($metaBatch[$j].scopes)
                id            = $vulnId
                severity      = $severityVal
                summary       = if ($detail -and $detail.summary) { $detail.summary } else { "" }
                fixedVersions = @($fixedVersions | Select-Object -Unique)
            }
        }
    }
}

$reportObj = [PSCustomObject]@{
    timestamp          = (Get-Date).ToUniversalTime().ToString("o")
    uniqueDependencies = $uniqueCoords.Count
    vulnerabilityCount = $findings.Count
    findings           = $findings
}
$jsonPath = Join-Path $ReportDir "osv-report.json"
$txtPath = Join-Path $ReportDir "osv-summary.txt"
$reportObj | ConvertTo-Json -Depth 8 | Set-Content -Path $jsonPath -Encoding UTF8

$summaryLines = @(
    "OSV checked $($uniqueCoords.Count) unique Maven dependencies (timestamp: $($reportObj.timestamp))"
    "Vulnerabilities found: $($findings.Count)"
)
foreach ($f in $findings) {
    $summaryLines += " - $($f.package)@$($f.version) [$($f.scopes -join ',')] -> $($f.id) ($($f.severity)) fixed: $($f.fixedVersions -join ', ')"
}
$summaryLines | Set-Content -Path $txtPath -Encoding UTF8
$summaryLines | ForEach-Object { Write-Host $_ }

if ($findings.Count -gt 0) { exit 1 }
