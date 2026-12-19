param([string]$Instance = 'C:\Users\Alan\curseforge\minecraft\Instances\Minezinho', [switch]$PlanOnly)
$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$instanceRoot = [IO.Path]::GetFullPath($Instance)
$metadata = Get-Content -LiteralPath (Join-Path $instanceRoot 'minecraftinstance.json') -Raw | ConvertFrom-Json
if ($metadata.gameVersion -ne '1.21.1' -or $metadata.baseModLoader.name -notlike 'neoforge-*') { throw 'Perfil incompatível.' }
$testReport = Get-Content -LiteralPath (Join-Path $projectRoot 'docs/validation/0.2.3/tornado-final/report.json') -Raw | ConvertFrom-Json
if ($testReport.status -ne 'PASS' -or -not $testReport.observations.colorwheelCompatible) { throw 'A compatibilidade real do shader ainda não foi validada.' }
$manifestPath = Join-Path $projectRoot 'docs/COLORWHEEL_PATCHER_DEPENDENCY.json'
$dependency = Get-Content -LiteralPath $manifestPath -Raw | ConvertFrom-Json
$jarSource = Join-Path $projectRoot ('artifacts/runtime-dependencies/' + $dependency.Filename)
if ((Get-FileHash -LiteralPath $jarSource -Algorithm SHA256).Hash -ne $dependency.SHA256) { throw 'Integridade do Patcher inválida.' }
$shaderName = 'BSL_v10.1.1 + Clrwl_1.0.5.zip'
$shaderSource = Join-Path $projectRoot ('runs/visual-smoke/shaderpacks/' + $shaderName)
$baseShader = Join-Path $instanceRoot 'shaderpacks/BSL_v10.1.1.zip'
$testedBase = Join-Path $projectRoot 'runs/visual-smoke/shaderpacks/BSL_v10.1.1.zip'
$baseHash = (Get-FileHash -LiteralPath $baseShader -Algorithm SHA256).Hash
if ($baseHash -ne (Get-FileHash -LiteralPath $testedBase -Algorithm SHA256).Hash) { throw 'O BSL original mudou desde o teste; revalide antes de aplicar.' }
$irisPath = Join-Path $instanceRoot 'config/iris.properties'
$irisBefore = [IO.File]::ReadAllText($irisPath)
$irisAfter = [regex]::Replace($irisBefore, '(?m)^shaderPack=.*$', 'shaderPack=' + $shaderName)
if ($irisAfter -eq $irisBefore -and $irisBefore -notmatch [regex]::Escape($shaderName)) { throw 'Preferência de shader não encontrada.' }
$destinations = @(
    [pscustomobject]@{ source=$jarSource; destination=(Join-Path $instanceRoot ('mods/' + $dependency.Filename)) },
    [pscustomobject]@{ source=$shaderSource; destination=(Join-Path $instanceRoot ('shaderpacks/' + $shaderName)) }
)
$report = [ordered]@{ status='PREPARED'; instance=$instanceRoot; shader=$shaderName; originalShaderSha256=$baseHash;
    patchedShaderSha256=(Get-FileHash -LiteralPath $shaderSource -Algorithm SHA256).Hash; backup=$null; alertsPreserved=$true;
    source=$dependency.OfficialDocumentation; time=(Get-Date -Format o) }
if ($PlanOnly) { $report | ConvertTo-Json; exit 0 }
$backup = Join-Path $instanceRoot ('arcanum-backups/colorwheel-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
New-Item -ItemType Directory -Path $backup -Force | Out-Null
Copy-Item -LiteralPath $irisPath -Destination (Join-Path $backup 'iris.properties')
$existing = @(); $created = @()
try {
    foreach ($entry in $destinations) {
        if (Test-Path -LiteralPath $entry.destination) {
            $saved = Join-Path $backup ([IO.Path]::GetFileName($entry.destination))
            Copy-Item -LiteralPath $entry.destination -Destination $saved
            $existing += [pscustomobject]@{ destination=$entry.destination; saved=$saved }
        } else { $created += $entry.destination }
        Copy-Item -LiteralPath $entry.source -Destination $entry.destination -Force
        if ((Get-FileHash -LiteralPath $entry.source -Algorithm SHA256).Hash -ne (Get-FileHash -LiteralPath $entry.destination -Algorithm SHA256).Hash) { throw 'Cópia inválida.' }
    }
    [IO.File]::WriteAllText($irisPath, $irisAfter, [Text.UTF8Encoding]::new($false))
    if ((Get-FileHash -LiteralPath $baseShader -Algorithm SHA256).Hash -ne $baseHash) { throw 'Integridade do BSL original alterada.' }
} catch {
    Copy-Item -LiteralPath (Join-Path $backup 'iris.properties') -Destination $irisPath -Force
    foreach ($entry in $existing) { Copy-Item -LiteralPath $entry.saved -Destination $entry.destination -Force }
    foreach ($path in $created) { if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path } }
    throw
}
$report.status = 'INSTALLED'; $report.backup = $backup
$report | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath (Join-Path $projectRoot 'docs/COLORWHEEL_INSTALLATION.json') -Encoding UTF8
$report | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath (Join-Path $backup 'installation.json') -Encoding UTF8
$dependency.Installed = $true
$dependency | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath $manifestPath -Encoding UTF8
Write-Output ('Correção instalada: ' + $shaderName)
