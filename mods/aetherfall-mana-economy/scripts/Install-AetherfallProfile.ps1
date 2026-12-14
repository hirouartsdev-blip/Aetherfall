$ErrorActionPreference = 'Stop'
$profilePath = 'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0'
$projectPath = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$releasePath = Join-Path $projectPath 'delivery\aetherfall-mana-0.1.0-20261018-232730'
function Assert-GameClosed {
    $running = @(Get-CimInstance Win32_Process | Where-Object {
        $_.Name -match '^javaw?\.exe$' -and $_.CommandLine -match '(minecraft|modlauncher|forgeclient|neoforge|clientCheckRunVmArgs|smokeRunVmArgs)'
    })
    if ($running.Count) { throw 'Minecraft está aberto. Nenhum arquivo do perfil será substituído.' }
}
Assert-GameClosed
$instance = Get-Content -LiteralPath (Join-Path $profilePath 'minecraftinstance.json') -Raw | ConvertFrom-Json
if ($instance.name -ne 'Aetherfall 2.0' -or $instance.gameVersion -ne '1.21.1' -or $instance.baseModLoader.name -ne 'neoforge-21.1.259') { throw 'Perfil ou versão diferente da versão validada.' }
$changes = @(
    @{source='mod\aetherfall-mana-economy-1.21.1-0.1.0.jar';target='mods\aetherfall-mana-economy-1.21.1-0.1.0.jar';sha256='a55c64a4cbbc07da3f7bdd333e5376ea6e6984425c52b4d21a6304996a203a58'},
    @{source='configuracoes\aetherfall-mana-server.toml';target='config\aetherfall-mana-server.toml';sha256='88b88a949a9f172b54915df97b77723b4e37a15a9c4916e4741c137f05e3a1f2'},
    @{source='configuracoes\aetherfall-mana-costs.json';target='config\aetherfall-mana-costs.json';sha256='5d3898830cc17325fccfa01c01873d88ce12e63d7016b856c42ee5a26d0d8730'}
)
foreach ($item in $changes) {
    if (Test-Path -LiteralPath (Join-Path $profilePath $item.target)) { throw ('Já existe o arquivo de destino: ' + $item.target) }
    if ((Get-FileHash -LiteralPath (Join-Path $releasePath $item.source) -Algorithm SHA256).Hash.ToLowerInvariant() -ne $item.sha256) { throw 'O arquivo da release não corresponde ao validado.' }
}
$dependencyHashes = @{
    'irons_spellbooks-1.21.1-3.16.3.jar'='13d644474ddba4f8478b4ce68294687fd509c994b3f344a224142b102dbe6f73'
    'arcanum-1.21.1-0.4.18.jar'='4abc2175bf206f3d17e406da583a6bd44c276f79ccb1b1208a8d190057d862a8'
    'arcane-ward-1.21.1-0.4.0.jar'='117c93f7e3fe1a941a10cb58c1eb4f3ac109252ca831e4ac9f17c5a0b0898d93'
}
foreach ($name in $dependencyHashes.Keys) {
    if ((Get-FileHash -LiteralPath (Join-Path $profilePath ('mods\' + $name)) -Algorithm SHA256).Hash.ToLowerInvariant() -ne $dependencyHashes[$name]) { throw ('Dependência diferente: ' + $name) }
}
$localNow = [TimeZoneInfo]::ConvertTimeBySystemTimeZoneId([DateTime]::UtcNow,'E. South America Standard Time')
$backupPath = Join-Path $profilePath ('backups\codex-mana-' + $localNow.ToString('yyyyMMdd-HHmmss'))
if (Test-Path -LiteralPath $backupPath) { throw 'A pasta de backup já existe.' }
New-Item -ItemType Directory -Path $backupPath | Out-Null
$before = @()
foreach ($folder in @('mods','config','defaultconfigs','saves')) {
    $original = Join-Path $profilePath $folder
    if (-not (Test-Path -LiteralPath $original)) { continue }
    foreach ($file in Get-ChildItem -LiteralPath $original -File -Recurse -Force) {
        $before += [PSCustomObject]@{path=$file.FullName.Substring($profilePath.Length + 1);sha256=(Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant();bytes=$file.Length}
    }
    Copy-Item -LiteralPath $original -Destination $backupPath -Recurse -Force
}
$before | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $backupPath 'ARQUIVOS_ANTES.json') -Encoding utf8
foreach ($file in $before) {
    if ((Get-FileHash -LiteralPath (Join-Path $backupPath $file.path) -Algorithm SHA256).Hash.ToLowerInvariant() -ne $file.sha256) { throw ('Backup não conferiu: ' + $file.path) }
}
Write-Output ('Backup completo verificado: ' + $before.Count + ' arquivos em ' + $backupPath)
Assert-GameClosed
foreach ($item in $changes) {
    Copy-Item -LiteralPath (Join-Path $releasePath $item.source) -Destination (Join-Path $profilePath $item.target)
    if ((Get-FileHash -LiteralPath (Join-Path $profilePath $item.target) -Algorithm SHA256).Hash.ToLowerInvariant() -ne $item.sha256) { throw ('Cópia não conferiu: ' + $item.target) }
}
foreach ($file in $before) {
    if ((Get-FileHash -LiteralPath (Join-Path $profilePath $file.path) -Algorithm SHA256).Hash.ToLowerInvariant() -ne $file.sha256) { throw ('Arquivo anterior mudou: ' + $file.path) }
}
$receipt = [ordered]@{
    installedAt=$localNow.ToString('o');profile=$profilePath;mod='Aetherfall Mana Economy';version='1.21.1-0.1.0'
    authorization='Pedido direto do usuário para instalar no perfil Aetherfall 2.0.'
    backup=$backupPath;originalFilesVerified=$before.Count;changes=$changes;allHashesMatch=$true
    runtimeStatus='Instalado e verificado em disco. Minecraft não foi iniciado após esta instalação; testes anteriores em ambiente isolado.'
    worldsModified=$false;settingsModified=$false;oldModsModified=$false
}
$receiptJson = $receipt | ConvertTo-Json -Depth 6
$receiptJson | Set-Content -LiteralPath (Join-Path $backupPath 'INSTALACAO.json') -Encoding utf8
New-Item -ItemType Directory -Force -Path (Join-Path $projectPath 'installations') | Out-Null
$receiptJson | Set-Content -LiteralPath (Join-Path $projectPath ('installations\installed-' + $localNow.ToString('yyyyMMdd-HHmmss') + '.json')) -Encoding utf8
@'
Instalação: Aetherfall Mana Economy 1.21.1-0.1.0.
Foram adicionados somente o JAR em mods e os dois arquivos aetherfall-mana em config.
Minecraft não foi iniciado nem o mundo foi alterado durante a instalação.

Para reverter a instalação, feche completamente Minecraft/servidor e retire:
  mods\aetherfall-mana-economy-1.21.1-0.1.0.jar
  config\aetherfall-mana-server.toml
  config\aetherfall-mana-costs.json
Nenhum desses três arquivos existia antes desta instalação.

Se já jogou com a nova economia e também quiser desfazer gastos e doações,
restaure conjuntamente o mundo correspondente da pasta saves deste backup.
Não restaure somente um registro de mana por cima de dados atuais da barreira.
As pastas mods, config, defaultconfigs e saves deste backup são cópias anteriores.
Os hashes e os caminhos exatos estão em INSTALACAO.json e ARQUIVOS_ANTES.json.
'@ | Set-Content -LiteralPath (Join-Path $backupPath 'REVERSAO.txt') -Encoding utf8
Write-Output $receiptJson
