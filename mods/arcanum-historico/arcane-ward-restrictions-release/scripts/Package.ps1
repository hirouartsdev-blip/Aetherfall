param([string]$Version = '0.2.1', [switch]$RequireJeiCheck)
$ErrorActionPreference = 'Stop'
$wardRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$wardOutput = Join-Path $wardRoot ('delivery\' + $Version)
$wardJar = Join-Path $wardRoot ('build\libs\arcane-ward-1.21.1-' + $Version + '.jar')
$wardSourceJar = Join-Path $wardRoot ('build\libs\arcane-ward-1.21.1-' + $Version + '-sources.jar')
$wardServerLog = Join-Path $wardRoot 'run-smoke\logs\latest.log'
$wardClientLog = Join-Path $wardRoot 'run-jei-client\logs\latest.log'
$wardServerText = [IO.File]::ReadAllText($wardServerLog)
$wardClientText = [IO.File]::ReadAllText($wardClientLog)
$wardServerChecks = [regex]::Match($wardServerText, '\[ARCANE_WARD_SMOKE\] PASS (\d+) assertions')
$wardClientChecks = [regex]::Match($wardClientText, '\[ARCANE_WARD_JEI_SMOKE\] PASS (\d+) assertions')
if (-not $wardServerChecks.Success -or $wardServerText.Contains('[ARCANE_WARD_SMOKE] FAIL')) {
    throw 'Complete as verificações de servidor antes de empacotar.'
}
$wardJeiCompleted = $wardClientChecks.Success -and -not $wardClientText.Contains('[ARCANE_WARD_JEI_SMOKE] FAIL')
if ($RequireJeiCheck -and -not $wardJeiCompleted) { throw 'A verificação opcional do cliente JEI não foi concluída.' }
$wardTestCount = 0
Get-ChildItem -LiteralPath (Join-Path $wardRoot 'build\test-results\test') -Filter 'TEST-*.xml' | ForEach-Object {
    [xml]$wardTest = Get-Content -LiteralPath $_.FullName
    if ([int]$wardTest.testsuite.failures -ne 0 -or [int]$wardTest.testsuite.errors -ne 0) { throw 'Há testes unitários com falha.' }
    $wardTestCount += [int]$wardTest.testsuite.tests
}
New-Item -ItemType Directory -Path $wardOutput -Force | Out-Null
Copy-Item -LiteralPath $wardJar, $wardSourceJar -Destination $wardOutput -Force
Copy-Item -LiteralPath (Join-Path $wardRoot 'README.md') -Destination (Join-Path $wardOutput 'GUIA.md') -Force
Copy-Item -LiteralPath $wardServerLog -Destination (Join-Path $wardOutput 'validacao-servidor.log') -Force
if ($wardJeiCompleted) { Copy-Item -LiteralPath $wardClientLog -Destination (Join-Path $wardOutput 'validacao-jei-cliente.log') -Force }
Copy-Item -LiteralPath (Join-Path $wardRoot 'artifacts\0.2.0\totem-waystone-compact-preview.png') -Destination $wardOutput -Force
[ordered]@{
    version = ('1.21.1-' + $Version); minecraft = '1.21.1'; neoforge = '21.1.257+'
    irons_spellbooks = '1.21.1-3.16.3'; arcanumValidated = '1.21.1-0.4.10'; jeiApiVersion = '19.51.0.418'
    unitTests = $wardTestCount; serverAssertions = [int]$wardServerChecks.Groups[1].Value
    jeiClientCompleted = $wardJeiCompleted
    jeiClientAssertions = $(if ($wardJeiCompleted) { [int]$wardClientChecks.Groups[1].Value } else { $null })
    sha256 = (Get-FileHash -LiteralPath $wardJar -Algorithm SHA256).Hash
    maxApproachDistanceBlocks = 15; approachDistance = 'min(15, radius * 15 / 96)'; privatePreviewSeconds = 30
} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $wardOutput 'manifesto.json') -Encoding utf8
Add-Type -AssemblyName System.IO.Compression.FileSystem
$wardZipPath = Join-Path $wardOutput ('arcane-ward-' + $Version + '-projeto.zip')
$wardZipStream = [IO.File]::Open($wardZipPath, [IO.FileMode]::Create)
$wardZip = [IO.Compression.ZipArchive]::new($wardZipStream, [IO.Compression.ZipArchiveMode]::Create)
try {
    $wardFiles = @('README.md', '.gitignore', 'build.gradle', 'settings.gradle', 'gradle.properties', 'gradlew', 'gradlew.bat') |
        ForEach-Object { Get-Item -LiteralPath (Join-Path $wardRoot $_) }
    $wardFiles += @('src', 'gradle', 'scripts') | ForEach-Object { Get-ChildItem -LiteralPath (Join-Path $wardRoot $_) -Recurse -File }
    foreach ($wardFile in $wardFiles) {
        $wardRelative = $wardFile.FullName.Substring($wardRoot.Length + 1).Replace('\', '/')
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($wardZip, $wardFile.FullName, ('arcane-ward/' + $wardRelative),
            [IO.Compression.CompressionLevel]::Optimal) | Out-Null
    }
} finally { $wardZip.Dispose(); $wardZipStream.Dispose() }
Get-ChildItem -LiteralPath $wardOutput | Select-Object Name, Length
