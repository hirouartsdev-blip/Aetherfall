$ErrorActionPreference = 'Stop'
$projectPath = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$profilePath = 'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0 - Epic Fight (beta)'
$oldHash = '1a8baff703395f8152f0786d15d4e681c16429e5395b473eb42ba98e9c1f0b2e'
$newHash = 'bd5997d89565643218a41441883ab4054158de1c6405e2ed8d89215ff4a00fd7'
$oldName = 'aetherfall-expeditions-1.21.1-0.1.3.jar'
$newName = 'aetherfall-expeditions-1.21.1-0.1.4.jar'
$modsPath = Join-Path $profilePath 'mods'
$oldPath = Join-Path $modsPath $oldName
$newPath = Join-Path $modsPath $newName
$sourcePath = Join-Path $projectPath ('build\libs\' + $newName)
$running = @(Get-Process -Name java,javaw -ErrorAction SilentlyContinue | Where-Object {$_.MainWindowTitle -match 'Minecraft'})
if ($running.Count) { throw 'Ainda existe Minecraft aberto; não substituir o perfil ativo.' }
$visualRoot = Join-Path $projectPath 'run-visual-beacon-native'
if (-not (Test-Path -LiteralPath (Join-Path $visualRoot 'VISUAL-PASS.txt')) -or (Test-Path -LiteralPath (Join-Path $visualRoot 'VISUAL-FAIL.txt'))) { throw 'A verificação visual final ainda não passou.' }
$visual = Get-Content -LiteralPath (Join-Path $visualRoot 'BEACON-VISUAL-MANIFEST.json') -Raw | ConvertFrom-Json
if ($visual.status -ne 'PASS' -or $visual.screenshots.Count -ne 4) { throw 'Resultado visual incompleto.' }
if ((Get-FileHash -LiteralPath $oldPath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $oldHash) { throw 'O JAR instalado mudou desde a revisão.' }
if ((Get-FileHash -LiteralPath $sourcePath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $newHash) { throw 'O JAR novo difere da versão testada.' }
if (Test-Path -LiteralPath $newPath) { throw 'O arquivo de destino já existe; revisar a instalação.' }
$protected = @()
foreach ($name in @('options.txt','config\iris.properties','config\entityculling.json','config\aetherfall_expeditions-common.toml')) {
    $path = Join-Path $profilePath $name
    if (Test-Path -LiteralPath $path) { $protected += @{path=$name;sha256=(Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant()} }
}
$otherModsBefore = @(Get-ChildItem -LiteralPath $modsPath -File | Where-Object {$_.Name -ne $oldName} | ForEach-Object { "$($_.Name)|$($_.Length)|$($_.LastWriteTimeUtc.Ticks)" } | Sort-Object)
$stamp = [TimeZoneInfo]::ConvertTimeBySystemTimeZoneId([DateTime]::UtcNow,'E. South America Standard Time').ToString('yyyyMMdd-HHmmss')
$backupPath = Join-Path $profilePath ('backups\codex-expeditions-beacon-' + $stamp)
if (Test-Path -LiteralPath $backupPath) { throw 'A pasta de backup já existe.' }
New-Item -ItemType Directory -Path $backupPath | Out-Null
$backupJar = Join-Path $backupPath $oldName
Copy-Item -LiteralPath $oldPath -Destination $backupJar
if ((Get-FileHash -LiteralPath $backupJar -Algorithm SHA256).Hash.ToLowerInvariant() -ne $oldHash) { throw 'O backup não conferiu.' }
try {
    Copy-Item -LiteralPath $sourcePath -Destination $newPath
    if ((Get-FileHash -LiteralPath $newPath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $newHash) { throw 'A cópia instalada não conferiu.' }
    if (-not [IO.Path]::GetFullPath($oldPath).StartsWith([IO.Path]::GetFullPath($modsPath) + '\',[StringComparison]::OrdinalIgnoreCase)) { throw 'Caminho de remoção fora da pasta de mods autorizada.' }
    Remove-Item -LiteralPath $oldPath
} catch {
    if ((Test-Path -LiteralPath $oldPath) -and (Test-Path -LiteralPath $newPath)) { Remove-Item -LiteralPath $newPath }
    throw
}
$otherModsAfter = @(Get-ChildItem -LiteralPath $modsPath -File | Where-Object {$_.Name -ne $newName} | ForEach-Object { "$($_.Name)|$($_.Length)|$($_.LastWriteTimeUtc.Ticks)" } | Sort-Object)
if (@(Compare-Object $otherModsBefore $otherModsAfter).Count) { throw 'O inventário dos outros mods mudou durante a instalação.' }
foreach ($item in $protected) {
    if ((Get-FileHash -LiteralPath (Join-Path $profilePath $item.path) -Algorithm SHA256).Hash.ToLowerInvariant() -ne $item.sha256) { throw ('Configuração mudou: ' + $item.path) }
}
$receipt = [ordered]@{
    installedAt=$stamp;timezone='America/Sao_Paulo';profile=$profilePath
    version='1.21.1-0.1.4';installedJar=$newPath;sha256=$newHash
    oldJarBackup=$backupJar;oldSHA256=$oldHash;backupVerified=$true;installedVerified=$true
    otherModsUnchanged=$otherModsBefore.Count;protectedSettings=$protected
    visualTest='PASS: four colors, vanilla reference, distances 42/96/192 and camera 310 blocks above base.'
    shaderValidation='Static inspection of installed Iris/BSL path; isolated graphics test without shaders.'
    targetProfileRestarted=$false;worldFilesModified=$false;configurationFilesModified=$false
}
$json = $receipt | ConvertTo-Json -Depth 5
$json | Set-Content -LiteralPath (Join-Path $backupPath 'INSTALACAO.json') -Encoding utf8
$json | Set-Content -LiteralPath (Join-Path $projectPath 'validation\INSTALACAO_BETA.json') -Encoding utf8
@'
Para reverter somente este ajuste visual: fechar completamente o Minecraft,
retirar de mods aetherfall-expeditions-1.21.1-0.1.4.jar e recolocar o JAR
0.1.3 desta pasta de backup. Não manter as duas versões na pasta mods.
Nenhum arquivo do mundo, configuração de expedição ou shader foi substituído.
'@ | Set-Content -LiteralPath (Join-Path $backupPath 'REVERSAO.txt') -Encoding utf8
Write-Output $json
