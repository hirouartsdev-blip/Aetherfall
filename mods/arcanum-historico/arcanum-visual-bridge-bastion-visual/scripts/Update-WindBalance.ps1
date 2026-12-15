param(
    [string]$Instance = 'C:\Users\Alan\curseforge\minecraft\Instances\Minezinho',
    [switch]$PlanOnly
)
$ErrorActionPreference = 'Stop'
$instanceRoot = [IO.Path]::GetFullPath($Instance)
$candidates = @(
    (Join-Path $instanceRoot 'config\arcanum-physics-server.toml'),
    (Join-Path $instanceRoot 'defaultconfigs\arcanum-physics-server.toml')
)
$savesRoot = Join-Path $instanceRoot 'saves'
if (Test-Path -LiteralPath $savesRoot) {
    foreach ($world in Get-ChildItem -LiteralPath $savesRoot -Directory) {
        $candidates += Join-Path $world.FullName 'serverconfig\arcanum-physics-server.toml'
    }
}
$updates = @()
foreach ($path in $candidates) {
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { continue }
    $original = [IO.File]::ReadAllText($path)
    $changed = [regex]::Replace($original, '(?ms)^\[windChannel\][^\r\n]*\r?\n.*?(?=^\[|\z)', {
        param($section)
        $text = $section.Value
        $text = [regex]::Replace($text, '(?m)^(\s*minimumManaPerSecond\s*=\s*)20(?:\.0+)?(\s*(?:#.*)?)$', '${1}5.0${2}')
        $text = [regex]::Replace($text, '(?m)^(\s*manaCostMultiplier\s*=\s*)1(?:\.0+)?(\s*(?:#.*)?)$', '${1}0.25${2}')
        if ($text -notmatch '(?m)^\s*mobForceMultiplier\s*=') {
            $text = [regex]::Replace($text, '^(\[windChannel\][^\r\n]*\r?\n)', '$1mobForceMultiplier = 4.0' + [Environment]::NewLine)
        }
        $text
    })
    if ($changed -cne $original) {
        $updates += [pscustomobject]@{ path=$path; relative=$path.Substring($instanceRoot.Length + 1); content=$changed; beforeSha256=(Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash }
    }
}
if ($PlanOnly) { $updates | Select-Object path,beforeSha256 | ConvertTo-Json; return }
$backup = Join-Path $instanceRoot ('arcanum-backups\wind-balance-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
foreach ($update in $updates) {
    if ((Get-FileHash -LiteralPath $update.path -Algorithm SHA256).Hash -ne $update.beforeSha256) { throw 'A configuração mudou durante o planejamento.' }
    $destination = Join-Path $backup $update.relative
    New-Item -ItemType Directory -Path (Split-Path -Parent $destination) -Force | Out-Null
    Copy-Item -LiteralPath $update.path -Destination $destination
    [IO.File]::WriteAllText($update.path, $update.content, [Text.UTF8Encoding]::new($false))
}
$report = [ordered]@{ time=(Get-Date -Format o); backup=$backup; changes=@($updates | Select-Object path,beforeSha256); notes='Only old defaults 20 -> 5 mana/sec and 1 -> 0.25 cost multiplier are migrated. Existing custom values and Sable force are preserved. New mob default is 4.' }
$projectRoot = Split-Path -Parent $PSScriptRoot
$report | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $projectRoot 'docs\WIND_BALANCE_INSTALLATION.json') -Encoding UTF8
$updates | Select-Object path
