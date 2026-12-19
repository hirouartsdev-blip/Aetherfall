param([Parameter(Mandatory=$true)][string]$RunRoot, [Parameter(Mandatory=$true)][string]$CandidateJar, [string]$ExternalHarnessJar)
$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$runDirectory = [IO.Path]::GetFullPath($RunRoot)
$allowedParent = Join-Path $projectRoot 'test-instance'
if (-not $runDirectory.StartsWith($allowedParent + '\', [StringComparison]::OrdinalIgnoreCase)) { throw 'Run must be inside the isolated test-instance.' }
$manifestPath = Join-Path $runDirectory 'manifest.json'
$manifest = Get-Content -LiteralPath $manifestPath -Raw | ConvertFrom-Json
if ($manifest.runRoot -ne $runDirectory) { throw 'Run manifest path does not match.' }
if (Test-Path -LiteralPath (Join-Path $runDirectory 'console.log')) { throw 'Run already has console evidence; prepare a new run.' }
$candidate = [IO.Path]::GetFullPath($CandidateJar)
if (-not (Test-Path -LiteralPath $candidate -PathType Leaf)) { throw 'Candidate JAR missing.' }
if ([IO.Path]::GetFileName($candidate) -ne 'aetherfall-reward-balance-1.21.1-0.1.2.jar') { throw 'Expected version 0.1.2 JAR.' }
$serverRoot = Join-Path $runDirectory 'server'
$installedCandidate = Join-Path (Join-Path $serverRoot 'mods') ([IO.Path]::GetFileName($candidate))
Copy-Item -LiteralPath $candidate -Destination $installedCandidate
$candidateHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $candidate).Hash.ToLowerInvariant()
$installedCandidateHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $installedCandidate).Hash.ToLowerInvariant()
if ($candidateHash -ne $installedCandidateHash) { throw 'Copied candidate hash differs.' }
$harnessEvidence = $null
if ($ExternalHarnessJar) {
    $externalHarness = [IO.Path]::GetFullPath($ExternalHarnessJar)
    if (-not (Test-Path -LiteralPath $externalHarness -PathType Leaf)) { throw 'External harness JAR missing.' }
    $installedHarness = Join-Path (Join-Path $serverRoot 'mods') ([IO.Path]::GetFileName($externalHarness))
    Copy-Item -LiteralPath $externalHarness -Destination $installedHarness
    $harnessHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $externalHarness).Hash.ToLowerInvariant()
    if ((Get-FileHash -Algorithm SHA256 -LiteralPath $installedHarness).Hash.ToLowerInvariant() -ne $harnessHash) { throw 'Copied harness hash differs.' }
    $harnessEvidence = @{ source=$externalHarness; isolated=$installedHarness; sha256=$harnessHash; scope='Test-only external mod; not part of candidate or production profile' }
}
$buildDrive = @('V','W','X','Y','Z') | Where-Object { -not (Test-Path -LiteralPath ($_ + ':\')) } | Select-Object -First 1
if (-not $buildDrive) { throw 'No free temporary drive alias.' }
$driveName = $buildDrive + ':'
$driveRoot = $driveName + '\'
& subst.exe $driveName $projectRoot
if ($LASTEXITCODE -ne 0) { throw 'Temporary ASCII build alias failed.' }
$runExit = 1
try {
    $relativeRun = [IO.Path]::GetRelativePath($projectRoot, $runDirectory)
    $aliasServer = Join-Path (Join-Path $driveRoot $relativeRun) 'server'
    $arguments = @('-p', $driveRoot, '--init-script', (Join-Path $driveRoot 'scripts\fresh-regression.init.gradle'), ('-PfreshRuntimeDirectory=' + $aliasServer))
    $jvmFlags = @('-Daetherfall.rewards.testMode=true')
    if ($ExternalHarnessJar) {
        $arguments += '-PexternalRewardsHarness'
        $jvmFlags += @('-Daetherfall.rewards.validate=false','-Daetherfall.rewards.freshRegression=false','-Daetherfall.rewards.doubleChestRegression=true','-Xlog:class+load=info:file=../classload.log')
    } else {
        $arguments += @('-Pvalidate','-PfreshRegression')
        $jvmFlags += @('-Daetherfall.rewards.validate=true','-Daetherfall.rewards.freshRegression=true')
    }
    $arguments += 'runServer'
    @{ jvmFlags = $jvmFlags; mode = 'NeoForge 21.1.259 dedicated development server forgeserverdev, copied exact release JAR, loadedMods empty'; candidate = $candidate; candidateSha256 = $candidateHash; isolatedCandidate = $installedCandidate; isolatedCandidateSha256 = $installedCandidateHash; externalHarness = $harnessEvidence; exactInstalledLootr = $manifest.exactInstalledLootr; startUtc = (Get-Date).ToUniversalTime().ToString('o'); arguments = $arguments } | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $runDirectory 'launch.json') -Encoding utf8
    & (Join-Path $driveRoot 'gradlew.bat') @arguments 2>&1 | Tee-Object -FilePath (Join-Path $runDirectory 'console.log') | Out-Null
    $runExit = $LASTEXITCODE
    @{ exitCode = $runExit; endUtc = (Get-Date).ToUniversalTime().ToString('o') } | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $runDirectory 'exit.json') -Encoding utf8
} finally {
    & subst.exe $driveName /d
}
exit $runExit
