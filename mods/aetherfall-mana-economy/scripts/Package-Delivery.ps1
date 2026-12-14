param([string]$Destination)
$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
if (-not $Destination) { $Destination = Join-Path $projectRoot ('delivery\aetherfall-mana-0.1.0-' + (Get-Date -Format 'yyyyMMdd-HHmmss')) }
$packageRoot = [IO.Path]::GetFullPath($Destination)
if (Test-Path -LiteralPath $packageRoot) { throw 'A pasta de entrega já existe. Escolha uma pasta nova.' }
foreach ($marker in @('run-smoke\MANA-PASS.txt', 'run-client-check\CLIENT-PASS.txt', 'docs\RESULTADOS_DOS_TESTES.txt')) {
    if (-not (Test-Path -LiteralPath (Join-Path $projectRoot $marker))) { throw "Falta validação: $marker" }
}
if ((Get-Content -LiteralPath (Join-Path $projectRoot 'run-smoke\MANA-PASS.txt') -Raw) -notmatch '^COMPLETE:') { throw 'O teste de reinício real ainda não foi concluído.' }
New-Item -ItemType Directory -Path $packageRoot | Out-Null
foreach ($folder in @('mod','codigo','configuracoes','documentacao','auditoria')) { New-Item -ItemType Directory -Path (Join-Path $packageRoot $folder) | Out-Null }
Copy-Item -LiteralPath (Join-Path $projectRoot 'build\libs\aetherfall-mana-economy-1.21.1-0.1.0.jar') -Destination (Join-Path $packageRoot 'mod')
Copy-Item -LiteralPath (Join-Path $projectRoot 'build\libs\aetherfall-mana-economy-1.21.1-0.1.0-sources.jar') -Destination (Join-Path $packageRoot 'codigo')
foreach ($item in @('src','gradle','scripts','build.gradle','settings.gradle','gradle.properties','gradlew','gradlew.bat','.gitignore','LICENSE.txt')) {
    Copy-Item -LiteralPath (Join-Path $projectRoot $item) -Destination (Join-Path $packageRoot 'codigo') -Recurse
}
Copy-Item -LiteralPath (Join-Path $projectRoot 'docs') -Destination (Join-Path $packageRoot 'documentacao') -Recurse
Copy-Item -LiteralPath (Join-Path $projectRoot 'run-smoke\config\aetherfall-mana-server.toml') -Destination (Join-Path $packageRoot 'configuracoes')
Copy-Item -LiteralPath (Join-Path $projectRoot 'src\main\resources\data\aetherfall_mana\spell_costs.json') -Destination (Join-Path $packageRoot 'configuracoes\aetherfall-mana-costs.json')
# Explicit allow-list: no dependency JARs, decompiled classes, third-party assets, worlds or player data.
foreach ($name in @('altar-potions-audit.json','altar-potions-audit.md','arcanum-mana-audit.json','arcanum-mana-audit.md','server-config-resolution.md','login-equipment-timing.md','sleep-finished-listeners.json','catalogue-validation.json','proposed-spell-costs.json','spell-cost-overrides.json','tabela-custos-magias.csv','tabela-custos-nivel-1.csv','runtime-spells-baseline.json','runtime-spells-integrated.json','runtime-clock-tests.json','runtime-mana-mechanics-tests.json','runtime-spell-cost-tests.json','runtime-spell-effects.json','runtime-day-rest-tests.json','runtime-login-timing-tests.json','runtime-client-tests.json','runtime-restart-tests.json','profile-verification.json','jar-verification.json','test-summary.json','runtime-birth-tests.json','day-rest-compatibility.md')) {
    $source = Join-Path $projectRoot ('audit\' + $name)
    if (Test-Path -LiteralPath $source) { Copy-Item -LiteralPath $source -Destination (Join-Path $packageRoot 'auditoria') }
}
Copy-Item -LiteralPath (Join-Path $projectRoot 'build\test-results\test') -Destination (Join-Path $packageRoot 'auditoria\junit') -Recurse
$manifest = Get-ChildItem -LiteralPath $packageRoot -File -Recurse | ForEach-Object {
    [PSCustomObject]@{path=$_.FullName.Substring($packageRoot.Length + 1).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLower();bytes=$_.Length}
}
$manifest | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $packageRoot 'SHA256.json') -Encoding utf8
Compress-Archive -Path (Join-Path $packageRoot '*') -DestinationPath ($packageRoot + '.zip') -CompressionLevel Optimal
Write-Output $packageRoot
Write-Output ($packageRoot + '.zip')



