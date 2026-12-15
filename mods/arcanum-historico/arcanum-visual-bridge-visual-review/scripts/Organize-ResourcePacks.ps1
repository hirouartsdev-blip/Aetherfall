param(
    [string]$Profile = 'C:\Users\Alan\curseforge\minecraft\Instances\Minezinho',
    [switch]$PlanOnly
)
$ErrorActionPreference = 'Stop'
$profileRoot = [IO.Path]::GetFullPath($Profile)
$optionsPath = Join-Path $profileRoot 'options.txt'
$packsRoot = Join-Path $profileRoot 'resourcepacks'
if (-not (Test-Path -LiteralPath $optionsPath -PathType Leaf)) { throw 'options.txt não encontrado.' }

# The screen lists the highest priority first; options.txt stores the reverse.
# A single player-animation pack avoids competing EMF/OptiFine model definitions.
$highestFirst = @(
    '[1.6] Enhanced Boss Bars.zip',
    'Ars Nouveau Refresh 1.2.0.zip',
    'waystones_1.21.1.zip',
    "§9Drodi's Arsenal [V1.4.1].zip",
    '§eTorches§8-§eReimagined§0_§8[v1.8]§0.zip',
    'LowOnFire 1.21.3.zip',
    'cubic-sun-moon-v1.8.5.zip',
    '-1.21.2 Fresh Moves v3.1 (With Animated Eyes).zip',
    'FA+All_Extensions-v1.8.1.zip',
    'FreshAnimations_v1.10.4.zip',
    'MandalasGUI+Dakmode_1.21.8_v3.1.zip'
)
$disabled = @(
    [ordered]@{ Name = 'FA+Player-v1.1.zip'; Reason = 'O jogador escolheu Fresh Moves com olhos animados.' },
    [ordered]@{ Name = 'Ars_Loafers.zip'; Reason = 'Declara pack_format 48, sem faixa de compatibilidade para 1.21.1 (34).' }
)
$hashes = [ordered]@{}
foreach ($name in $highestFirst) {
    $packPath = Join-Path $packsRoot $name
    if (-not (Test-Path -LiteralPath $packPath -PathType Leaf)) { throw "Pacote não encontrado: $name" }
    $hashes[$name] = (Get-FileHash -LiteralPath $packPath -Algorithm SHA256).Hash
}
$lowestFirst = @($highestFirst)
[Array]::Reverse($lowestFirst)
$selected = @('vanilla', 'mod_resources') + @($lowestFirst | ForEach-Object { 'file/' + $_ })
$selectedJson = ConvertTo-Json -InputObject $selected -Compress
$before = [IO.File]::ReadAllText($optionsPath)
if ($before -notmatch '(?m)^resourcePacks:') { throw 'Campo resourcePacks ausente.' }
$after = [regex]::Replace($before, '(?m)^resourcePacks:[^\r\n]*', ('resourcePacks:' + $selectedJson))
if ($before -match '(?m)^incompatibleResourcePacks:') {
    $after = [regex]::Replace($after, '(?m)^incompatibleResourcePacks:[^\r\n]*', 'incompatibleResourcePacks:[]')
}
$expectedOther = [regex]::Replace($before, '(?m)^(resourcePacks|incompatibleResourcePacks):[^\r\n]*', '')
$actualOther = [regex]::Replace($after, '(?m)^(resourcePacks|incompatibleResourcePacks):[^\r\n]*', '')
if ($expectedOther -cne $actualOther) { throw 'Uma preferência não relacionada seria alterada.' }
$report = [ordered]@{
    Timestamp = (Get-Date).ToString('o')
    Profile = $profileRoot
    HighestPriorityFirst = $highestFirst
    Disabled = $disabled
    PackSha256 = $hashes
    Changed = ($before -cne $after)
    Installed = $false
    Backup = $null
}
if ($PlanOnly) { $report | ConvertTo-Json -Depth 5; exit 0 }
if ($report.Changed) {
    $backupRoot = Join-Path $profileRoot ('arcanum-backups\resourcepacks-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
    New-Item -ItemType Directory -Path $backupRoot -Force | Out-Null
    $backupPath = Join-Path $backupRoot 'options.txt'
    Copy-Item -LiteralPath $optionsPath -Destination $backupPath
    try {
        [IO.File]::WriteAllText($optionsPath, $after, [Text.UTF8Encoding]::new($false))
        if ([IO.File]::ReadAllText($optionsPath) -cne $after) { throw 'Falha na conferência de options.txt.' }
    } catch {
        Copy-Item -LiteralPath $backupPath -Destination $optionsPath -Force
        throw
    }
    $report.Backup = $backupPath
}
foreach ($name in $highestFirst) {
    if ((Get-FileHash -LiteralPath (Join-Path $packsRoot $name) -Algorithm SHA256).Hash -ne $hashes[$name]) {
        throw "O conteúdo do pacote mudou durante a organização: $name"
    }
}
$report.Installed = $true
$projectRoot = Split-Path -Parent $PSScriptRoot
$reportPath = Join-Path $projectRoot 'docs\RESOURCEPACK_INSTALLATION.json'
$report | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $reportPath -Encoding utf8
$report | ConvertTo-Json -Depth 5
