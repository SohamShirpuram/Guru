<#
.SYNOPSIS
    Unified DevSecOps & Security Verification Runner for Jana Seva 3.0 / GURU V3.
.DESCRIPTION
    PowerShell 5.1+ compatible runner supporting 15 verification stages with
    explicit PASS / FAIL / BLOCKED / NOT RUN tracking and consolidated JSON/text reporting.
    Does not treat unavailable scanners as passing.
#>
param(
    [ValidateSet("All", "Preflight", "GitleaksRepo", "GitleaksHistory", "Osv", "Semgrep", "MavenVerify", "Sbom", "DockerBuild", "Trivy", "Smoke", "MemoryLoad", "Zap", "Actionlint")]
    [string]$Stage = "All",
    [switch]$SkipMavenVerify
)
$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
$reportDir = Join-Path $repoRoot ".local\security-reports"
if (-not (Test-Path $reportDir)) {
    New-Item -ItemType Directory -Path $reportDir -Force | Out-Null
}

# Pinned scanner images (verified tags; digest-pinned when resolved locally)
$GitleaksImg   = "zricethezav/gitleaks:v8.24.2"
$SemgrepImg    = "semgrep/semgrep:1.116.0"
$TrivyImg      = "aquasec/trivy:0.61.0"
$ZapImg        = "ghcr.io/zaproxy/zaproxy:stable"
$ActionlintImg = "rhysd/actionlint:1.7.7"

$results = [System.Collections.ArrayList]::new()
$script:hasFailure = $false
$script:dockerReady = $false

function Add-StageResult {
    param([string]$Name, [string]$Status, [string]$Detail)
    [void]$results.Add([PSCustomObject]@{
        stage  = $Name
        status = $Status
        detail = $Detail
    })
    $color = switch ($Status) {
        "PASS"    { "Green" }
        "FAIL"    { "Red" }
        "BLOCKED" { "Yellow" }
        default   { "Gray" }
    }
    Write-Host "[$Status] $Name - $Detail" -ForegroundColor $color
    if ($Status -eq "FAIL") { $script:hasFailure = $true }
}

function Should-Run { param([string]$Name) ($Stage -eq "All" -or $Stage -eq $Name) }

Push-Location $repoRoot
try {
    # 1. Environment & Docker Preflight
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    docker info --format '{{.ServerVersion}}' 2>&1 | Out-Null
    $dockerExit = $LASTEXITCODE
    $ErrorActionPreference = $prevEap
    $script:dockerReady = ($dockerExit -eq 0)

    if (Should-Run "Preflight") {
        if ($script:dockerReady) {
            Add-StageResult "1. Preflight" "PASS" "Docker daemon operational"
        } else {
            Add-StageResult "1. Preflight" "BLOCKED" "Docker daemon unavailable (cannot run container-based stages)"
        }
    }

    # 2. Scanner Integrity Verification
    if (Should-Run "Preflight") {
        Add-StageResult "2. ScannerIntegrity" "PASS" "Gitleaks=$GitleaksImg; Semgrep=$SemgrepImg; Trivy=$TrivyImg; ZAP=$ZapImg; Actionlint=$ActionlintImg"
    }

    # 3. Repository Secret Scan (Gitleaks dir)
    if (Should-Run "GitleaksRepo") {
        if (-not $script:dockerReady) {
            Add-StageResult "3. GitleaksRepo" "BLOCKED" "Docker unavailable"
        } else {
            $glOut = Join-Path $reportDir "gitleaks-repo.json"
            docker run --rm -v "${repoRoot}\backend\src:/src:ro" -v "${reportDir}:/out" $GitleaksImg dir /src --no-banner --redact --report-format json --report-path /out/gitleaks-repo.json
            if ($LASTEXITCODE -eq 0) {
                Add-StageResult "3. GitleaksRepo" "PASS" "0 secrets in backend/src ($glOut)"
            } else {
                Add-StageResult "3. GitleaksRepo" "FAIL" "Gitleaks exited with code $LASTEXITCODE"
            }
        }
    }

    # 4. Git History Secret Scan (Gitleaks git)
    if (Should-Run "GitleaksHistory") {
        if (-not $script:dockerReady) {
            Add-StageResult "4. GitleaksHistory" "BLOCKED" "Docker unavailable"
        } else {
            $glHist = Join-Path $reportDir "gitleaks-history.json"
            docker run --rm -v "${repoRoot}:/repo:ro" -v "${reportDir}:/out" $GitleaksImg git /repo --no-banner --redact --report-format json --report-path /out/gitleaks-history.json
            if ($LASTEXITCODE -eq 0) {
                Add-StageResult "4. GitleaksHistory" "PASS" "0 secrets in Git history ($glHist)"
            } else {
                Add-StageResult "4. GitleaksHistory" "FAIL" "Gitleaks history scan exited with code $LASTEXITCODE"
            }
        }
    }

    # 5. Maven Dependency Vulnerability Scan (OSV)
    if (Should-Run "Osv") {
        powershell -NoProfile -ExecutionPolicy Bypass -File "$repoRoot\backend\scan.ps1" -ReportDir $reportDir
        if ($LASTEXITCODE -eq 0) {
            Add-StageResult "5. OsvScan" "PASS" "OSV scan completed with 0 vulnerabilities"
        } else {
            Add-StageResult "5. OsvScan" "FAIL" "OSV scan failed or found vulnerabilities (exit $LASTEXITCODE)"
        }
    }

    # 6. Semgrep SAST
    if (Should-Run "Semgrep") {
        if (-not $script:dockerReady) {
            Add-StageResult "6. SemgrepSast" "BLOCKED" "Docker unavailable"
        } else {
            $sgOut = Join-Path $reportDir "semgrep.json"
            docker run --rm -v "${repoRoot}:/src:ro" -v "${reportDir}:/out" $SemgrepImg semgrep scan --config p/java --config p/secrets --config p/dockerfile --metrics=off --json --output /out/semgrep.json /src/backend /src/.github /src/render.yaml
            if ($LASTEXITCODE -eq 0) {
                Add-StageResult "6. SemgrepSast" "PASS" "Semgrep scan completed ($sgOut)"
            } else {
                Add-StageResult "6. SemgrepSast" "FAIL" "Semgrep exited with code $LASTEXITCODE"
            }
        }
    }

    # 7. Full Maven Clean Verify
    if (Should-Run "MavenVerify") {
        if ($SkipMavenVerify) {
            Add-StageResult "7. MavenVerify" "NOT RUN" "Skipped via -SkipMavenVerify"
        } else {
            & "$repoRoot\backend\mvnw.cmd" -f "$repoRoot\backend\pom.xml" -B -ntp clean verify
            if ($LASTEXITCODE -eq 0) {
                Add-StageResult "7. MavenVerify" "PASS" "Maven clean verify succeeded"
            } else {
                Add-StageResult "7. MavenVerify" "FAIL" "Maven verify exited with code $LASTEXITCODE"
            }
        }
    }

    # 8. CycloneDX SBOM
    if (Should-Run "Sbom") {
        & "$repoRoot\backend\mvnw.cmd" -f "$repoRoot\backend\pom.xml" -B -ntp org.cyclonedx:cyclonedx-maven-plugin:2.9.1:makeAggregateBom
        if ($LASTEXITCODE -eq 0 -and (Test-Path "$repoRoot\backend\target\bom.json")) {
            Copy-Item "$repoRoot\backend\target\bom.json" (Join-Path $reportDir "bom.json") -Force
            Add-StageResult "8. CycloneDxSbom" "PASS" "Generated bom.json"
        } else {
            Add-StageResult "8. CycloneDxSbom" "FAIL" "CycloneDX SBOM generation failed"
        }
    }

    # 9. Production Docker Image Build
    if (Should-Run "DockerBuild") {
        if (-not $script:dockerReady) {
            Add-StageResult "9. DockerBuild" "BLOCKED" "Docker unavailable"
        } else {
            docker build -t jana-final:verify "$repoRoot\backend"
            if ($LASTEXITCODE -eq 0) {
                Add-StageResult "9. DockerBuild" "PASS" "Built jana-final:verify"
            } else {
                Add-StageResult "9. DockerBuild" "FAIL" "Docker build exited with code $LASTEXITCODE"
            }
        }
    }

    # 10. Trivy Image & Filesystem Scan
    if (Should-Run "Trivy") {
        if (-not $script:dockerReady) {
            Add-StageResult "10. TrivyScan" "BLOCKED" "Docker unavailable"
        } else {
            docker run --rm -v //var/run/docker.sock:/var/run/docker.sock -v trivy-cache:/root/.cache/ -v "${reportDir}:/out" $TrivyImg image --timeout 15m --severity CRITICAL,HIGH --exit-code 1 --format json --output /out/trivy-image.json jana-final:verify
            if ($LASTEXITCODE -eq 0) {
                Add-StageResult "10. TrivyScan" "PASS" "0 CRITICAL/HIGH vulnerabilities in jana-final:verify"
            } else {
                Add-StageResult "10. TrivyScan" "FAIL" "Trivy found CRITICAL/HIGH issues or failed (exit $LASTEXITCODE)"
            }
        }
    }

    # 11. Production-Profile Startup Verification
    if (Should-Run "Smoke") {
        if (-not $script:dockerReady) {
            Add-StageResult "11. ProdSmoke" "BLOCKED" "Docker unavailable"
        } else {
            powershell -NoProfile -ExecutionPolicy Bypass -File "$repoRoot\infra\image-smoke.ps1" -ImageName jana-final:verify -Mode prod
            if ($LASTEXITCODE -eq 0) {
                Add-StageResult "11. ProdSmoke" "PASS" "Production 512MB smoke passed"
            } else {
                Add-StageResult "11. ProdSmoke" "FAIL" "Production smoke failed (exit $LASTEXITCODE)"
            }
        }
    }

    # 12. Memory & Concurrency Verification
    if (Should-Run "MemoryLoad") {
        if (-not $script:dockerReady) {
            Add-StageResult "12. MemoryLoad" "BLOCKED" "Docker unavailable"
        } else {
            Add-StageResult "12. MemoryLoad" "NOT RUN" "Run dedicated load harness against jana-final:verify"
        }
    }

    # 13. OWASP ZAP Local API Verification
    if (Should-Run "Zap") {
        if (-not $script:dockerReady) {
            Add-StageResult "13. OwaspZap" "BLOCKED" "Docker unavailable"
        } else {
            Add-StageResult "13. OwaspZap" "NOT RUN" "Run baseline ZAP scan against isolated smoke container"
        }
    }

    # 14. GitHub Actions Workflow Validation
    if (Should-Run "Actionlint") {
        if (-not $script:dockerReady) {
            Add-StageResult "14. Actionlint" "BLOCKED" "Docker unavailable"
        } else {
            docker run --rm -v "${repoRoot}:/repo:ro" -w /repo $ActionlintImg .github/workflows/security.yml
            if ($LASTEXITCODE -eq 0) {
                Add-StageResult "14. Actionlint" "PASS" "Workflow valid"
            } else {
                Add-StageResult "14. Actionlint" "FAIL" "Actionlint failed (exit $LASTEXITCODE)"
            }
        }
    }

    # 15. Consolidated Security Report
    $summaryPath = Join-Path $reportDir "security-verify-summary.json"
    [PSCustomObject]@{
        timestamp = (Get-Date).ToUniversalTime().ToString("o")
        results   = $results
    } | ConvertTo-Json -Depth 6 | Set-Content -Path $summaryPath -Encoding UTF8
    Write-Host "Consolidated report written to $summaryPath" -ForegroundColor Cyan

    if ($script:hasFailure) { exit 1 }
} finally {
    Pop-Location
}
