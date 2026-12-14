param([Parameter(Mandatory=$true)][string]$Receipt)
$ErrorActionPreference='Stop'
$receiptPath=(Resolve-Path -LiteralPath $Receipt).Path
$data=Get-Content -LiteralPath $receiptPath -Raw | ConvertFrom-Json
if($data.schema -ne 1){throw 'Recibo incompatível.'}
$targetRoot=[IO.Path]::GetFullPath($data.profile).TrimEnd('\')
$production=[IO.Path]::GetFullPath('C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0').TrimEnd('\')
if($targetRoot -eq $production){throw 'Este script de cópia não modifica o perfil original.'}
$backupRoot=Split-Path -Parent $receiptPath
if(!$backupRoot.StartsWith((Join-Path $targetRoot 'backups\aetherfall-rewards')+'\',[StringComparison]::OrdinalIgnoreCase)){throw 'Recibo fora da pasta de backup desta cópia.'}
$active=Get-CimInstance Win32_Process -Filter "Name = 'java.exe'" | Where-Object {$_.CommandLine -and $_.CommandLine.Replace('/','\').IndexOf($targetRoot,[StringComparison]::OrdinalIgnoreCase) -ge 0}
if($active){throw 'Feche os processos Java desta cópia antes de reverter.'}
foreach($entry in $data.files){
    $destination=[IO.Path]::GetFullPath((Join-Path $targetRoot $entry.relative));$original=[IO.Path]::GetFullPath($entry.backup)
    if(!$destination.StartsWith($targetRoot+'\',[StringComparison]::OrdinalIgnoreCase) -or !$original.StartsWith($backupRoot+'\',[StringComparison]::OrdinalIgnoreCase)){throw 'Caminho inválido no recibo.'}
    if($entry.relative -notmatch '^(mods\\aetherfall-reward-balance-[^\\]+\.jar|config\\aetherfall-rewards\.json)$'){throw 'Arquivo não pertence a esta instalação.'}
    if(Test-Path -LiteralPath $destination){$hash=(Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash;if($hash -ne $entry.installedHash -and $hash -ne $entry.originalHash){throw "Arquivo alterado depois da instalação: $destination"}}
    if($entry.previous -and (!(Test-Path -LiteralPath $original) -or (Get-FileHash -LiteralPath $original -Algorithm SHA256).Hash -ne $entry.originalHash)){throw 'Backup ausente ou alterado.'}
}
foreach($entry in $data.files){
    $destination=[IO.Path]::GetFullPath((Join-Path $targetRoot $entry.relative))
    if($entry.previous){Copy-Item -LiteralPath $entry.backup -Destination $destination -Force}
    elseif(Test-Path -LiteralPath $destination){Remove-Item -LiteralPath $destination}
}
Write-Output 'JAR/configuração revertidos. Mundos, itens, Lootr e diários de orçamento foram preservados.'
