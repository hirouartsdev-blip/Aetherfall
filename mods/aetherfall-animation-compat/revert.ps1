# Execute somente com o Minecraft fechado. Move os arquivos adicionados para
# uma pasta de quarentena, sem apagar os mods nem restaurar opções de shader.
$ErrorActionPreference = 'Stop'
$manifestPath = Join-Path $PSScriptRoot 'installation.json'
$manifest = Get-Content -LiteralPath $manifestPath -Raw | ConvertFrom-Json
$instancePath = [IO.Path]::GetFullPath($manifest.instance)
$running = Get-CimInstance Win32_Process -Filter "Name = 'javaw.exe' OR Name = 'java.exe'" |
    Where-Object { $_.CommandLine -and $_.CommandLine.Contains($instancePath) }
if ($running) { throw 'Salve e feche o Minecraft deste perfil antes de reverter.' }

$prepared = @()
foreach ($change in $manifest.changes) {
    $target = [IO.Path]::GetFullPath((Join-Path $instancePath $change.path))
    if (-not $target.StartsWith($instancePath + '\', [StringComparison]::OrdinalIgnoreCase)) {
        throw 'Arquivo fora do perfil. Reversão interrompida.'
    }
    if (-not (Test-Path -LiteralPath $target)) { continue }
    if (-not $change.previously_existed -and $target.EndsWith('.jar')) {
        $digest = (Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($digest -ne $change.sha256) { throw "Arquivo modificado desde a instalação: $target" }
    }
    $prepared += [PSCustomObject]@{ target = $target; change = $change }
}

$quarantine = Join-Path $manifest.backup ('reverted-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $quarantine | Out-Null
foreach ($item in $prepared) {
    $destination = [IO.Path]::GetFullPath((Join-Path $quarantine $item.change.path))
    if (-not $destination.StartsWith([IO.Path]::GetFullPath($quarantine) + '\', [StringComparison]::OrdinalIgnoreCase)) {
        throw 'Destino inválido.'
    }
    New-Item -ItemType Directory -Path (Split-Path -Parent $destination) -Force | Out-Null
    if ($item.change.kind -eq 'json5_boolean') {
        # Mantém quaisquer outros ajustes feitos pelo usuário depois da instalação.
        Copy-Item -LiteralPath $item.target -Destination $destination
        $text = [IO.File]::ReadAllText($item.target)
        $pattern = '("' + [regex]::Escape($item.change.field) + '"\s*:\s*)(true|false)'
        if ([regex]::Matches($text, $pattern).Count -ne 1) { throw 'Opção ambígua. Consulte o backup.' }
        $value = ([string]$item.change.previous_value).ToLowerInvariant()
        $updated = [regex]::Replace($text, $pattern, ('${1}' + $value))
        [IO.File]::WriteAllText($item.target, $updated, (New-Object Text.UTF8Encoding($false)))
        continue
    }
    Move-Item -LiteralPath $item.target -Destination $destination
    if ($item.change.previously_existed) {
        $original = Join-Path (Join-Path $manifest.backup 'before') $item.change.path
        Copy-Item -LiteralPath $original -Destination $item.target
    }
}
Write-Output 'Integração revertida. Arquivos preservados na pasta do backup.'
