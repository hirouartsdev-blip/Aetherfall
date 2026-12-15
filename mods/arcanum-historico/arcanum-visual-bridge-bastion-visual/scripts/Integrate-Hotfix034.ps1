param([Parameter(Mandatory)][string]$ExpectedSha256)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 3
$snapshot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$workspace = [IO.Path]::GetFullPath((Split-Path -Parent $snapshot))
$production = [IO.Path]::GetFullPath((Join-Path $workspace 'arcanum-visual-bridge'))
function SafePath([string]$Root, [string]$Relative) {
    $path = [IO.Path]::GetFullPath((Join-Path $Root $Relative))
    $prefix = $Root.TrimEnd('\') + '\'
    if (-not $path.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase)) { throw 'Caminho fora da integração.' }
    $part = $path
    while ($part -and $part.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase)) {
        if ((Test-Path -LiteralPath $part) -and ((Get-Item -LiteralPath $part).Attributes -band [IO.FileAttributes]::ReparsePoint)) {
            throw "Caminho redirecionado: $part"
        }
        $part = Split-Path -Parent $part
    }
    return $path
}
function Hash([string]$Path) { return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash }
foreach ($root in @($workspace, $snapshot, $production)) {
    if ((Get-Item -LiteralPath $root).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Raiz redirecionada.' }
}
$baseline = Get-Content -Raw -LiteralPath (SafePath $snapshot 'docs/BASELINE_0_3_3.json') | ConvertFrom-Json
$icons = Get-Content -Raw -LiteralPath (SafePath $snapshot 'docs/BASELINE_0_3_3_ICONS.json') | ConvertFrom-Json
$hurricane = Get-Content -Raw -LiteralPath (SafePath $snapshot 'docs/HURRICANE_HANDOFF.json') | ConvertFrom-Json
$hammer = Get-Content -Raw -LiteralPath (SafePath $snapshot 'docs/CRUSH_HAMMER_HANDOFF.json') | ConvertFrom-Json
$expected = [Collections.Generic.Dictionary[string,string]]::new([StringComparer]::OrdinalIgnoreCase)
foreach ($entry in $baseline.mainFiles) { $expected[$entry.path.Replace('\','/')] = $entry.sha256 }
foreach ($entry in $icons.files) { $expected[$entry.path.Replace('\','/')] = $entry.sha256 }
$allowedMain = @($hurricane.files.path | Where-Object { $_ -like 'src/main/*' }) + @(
    $hammer.productionFile, 'src/main/java/dev/arcanum/visualbridge/server/SpellPresetCommands.java')
$actualProduction = @(Get-ChildItem -LiteralPath (SafePath $production 'src/main') -Recurse -File)
if ($actualProduction.Count -ne $expected.Count) { throw 'Produção recebeu arquivos inesperados; merge deve ser reavaliado.' }
foreach ($entry in $expected.GetEnumerator()) {
    $target = SafePath $production $entry.Key
    if (-not (Test-Path -LiteralPath $target) -or (Hash $target) -ne $entry.Value) { throw "Produção mudou após baseline: $($entry.Key)" }
}
foreach ($file in Get-ChildItem -LiteralPath (SafePath $snapshot 'src/main') -Recurse -File) {
    $relative = [IO.Path]::GetRelativePath($snapshot, $file.FullName).Replace('\','/')
    if ($allowedMain -contains $relative) { continue }
    if (-not $expected.ContainsKey($relative) -or (Hash $file.FullName) -ne $expected[$relative]) { throw "Mudança não autorizada no pacote: $relative" }
}
foreach ($entry in $hurricane.files) {
    if ((Hash (SafePath $snapshot $entry.path)) -ne $entry.sha256) { throw "Handoff Furacão divergente: $($entry.path)" }
}
if ((Hash (SafePath $snapshot $hammer.productionFile)) -ne $hammer.productionFileSha256) { throw 'Handoff martelo divergente.' }
$oldProperties = Get-Content -Raw -LiteralPath (SafePath $production 'gradle.properties')
$newProperties = Get-Content -Raw -LiteralPath (SafePath $snapshot 'gradle.properties')
if ($oldProperties.Replace('mod_version=0.3.3','mod_version=0.3.4') -ne $newProperties) { throw 'Gradle contém alterações fora da versão.' }
$artifactRelative = 'build/libs/arcanum_visual_bridge-1.21.1-0.3.4.jar'
$artifact = SafePath $snapshot $artifactRelative
if ((Hash $artifact) -ne $ExpectedSha256) { throw 'JAR mudou após revisão.' }
$paths = @($hurricane.files.path) + @(
    'docs/HURRICANE_HANDOFF.json', 'docs/CRUSH_HAMMER_HANDOFF.json', $hammer.productionFile,
    'src/main/java/dev/arcanum/visualbridge/server/SpellPresetCommands.java',
    'gradle.properties', 'README.md', 'scripts/Install-TestBuild.ps1', 'docs/PACKAGE_0_3_4.json', $artifactRelative,
    'build/libs/arcanum_visual_bridge-1.21.1-0.3.4-sources.jar')
$paths = @($paths | Select-Object -Unique)
$backup = SafePath $workspace ('arcanum-backups/integration-0.3.4-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
New-Item -ItemType Directory -Path $backup | Out-Null
$records = @()
foreach ($relative in $paths + @('docs/INSTALACAO_MINEZINHO.json')) {
    $target = SafePath $production $relative
    $prior = $null
    if (Test-Path -LiteralPath $target) {
        $prior = Hash $target
        $saved = SafePath $backup $relative
        New-Item -ItemType Directory -Path (Split-Path -Parent $saved) -Force | Out-Null
        Copy-Item -LiteralPath $target -Destination $saved
        if ((Hash $saved) -ne $prior) { throw 'Backup de fontes divergente.' }
    }
    if ($relative -ne 'docs/INSTALACAO_MINEZINHO.json') {
        $source = SafePath $snapshot $relative
        $records += [ordered]@{path=$relative;previousSha256=$prior;sha256=(Hash $source)}
    }
}
$manifest = [ordered]@{
    version='0.3.4'; createdAtUtc=[DateTime]::UtcNow.ToString('o'); sourceSnapshot=$snapshot
    production=$production; previousInstalledSha256=$icons.installedArtifactSha256
    sourceBackup=$backup; sha256=$ExpectedSha256; files=$records
    build='assemble -x test --offline: SUCCESS'; focusedTests=@{
        source='mechanics handoff, identical HurricaneFlow sources'; tests=6; failures=0; errors=0; skipped=0
        report='docs/validation/hurricane-hotfix/HurricaneFlowTest.xml'; rerunByIntegrator=$false
    }; clientRunForThisDelivery=$false; installed=$false
    scope=@('Hurricane capture and travelling airflow', 'animated vortex clouds', 'recognizable Crush hammer', 'preset label')
}
$manifest | ConvertTo-Json -Depth 7 | Set-Content -LiteralPath (SafePath $backup 'integration-plan.json') -Encoding utf8
foreach ($record in $records) {
    $target = SafePath $production $record.path
    $source = SafePath $snapshot $record.path
    if ($record.previousSha256) {
        if ((Hash $target) -ne $record.previousSha256) { throw "Arquivo mudou durante merge: $($record.path)" }
    } elseif (Test-Path -LiteralPath $target) { throw "Novo arquivo apareceu durante merge: $($record.path)" }
    if ((Hash $source) -ne $record.sha256) { throw 'Snapshot mudou durante merge.' }
    New-Item -ItemType Directory -Path (Split-Path -Parent $target) -Force | Out-Null
    Copy-Item -LiteralPath $source -Destination $target
    if ((Hash $target) -ne $record.sha256) { throw 'Cópia de fontes divergente.' }
}
$manifest | ConvertTo-Json -Depth 7 | Set-Content -LiteralPath (SafePath $production 'docs/INTEGRACAO_0_3_4.json') -Encoding utf8
[ordered]@{status='INTEGRATED'; version='0.3.4'; sourceBackup=$backup; copiedFiles=$records.Count; sha256=$ExpectedSha256} | ConvertTo-Json
