param([Parameter(Mandatory=$true)][string]$ProfileCopy)
$ErrorActionPreference='Stop'
$targetRoot=[IO.Path]::GetFullPath($ProfileCopy).TrimEnd('\')
$production=[IO.Path]::GetFullPath('C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0').TrimEnd('\')
if($targetRoot -eq $production){throw 'Este instalador é somente para cópias. O perfil original não é um destino permitido.'}
if(!(Test-Path -LiteralPath (Join-Path $targetRoot 'mods') -PathType Container)){throw 'Escolha uma cópia existente com pasta mods.'}
$active=Get-CimInstance Win32_Process -Filter "Name = 'java.exe'" | Where-Object {$_.CommandLine -and $_.CommandLine.Replace('/','\').IndexOf($targetRoot,[StringComparison]::OrdinalIgnoreCase) -ge 0}
if($active){throw 'Feche os processos Java desta cópia antes de instalar.'}
$packageRoot=Split-Path -Parent $PSScriptRoot
$jars=@(Get-ChildItem -LiteralPath (Join-Path $packageRoot 'mods') -Filter '*.jar' | Where-Object Name -NotLike '*sources*')
if($jars.Count -ne 1){throw 'O pacote deve conter exatamente um JAR instalável.'};$jar=$jars[0]
$other=Get-ChildItem -LiteralPath (Join-Path $targetRoot 'mods') -Filter 'aetherfall-reward-balance-*.jar' | Where-Object Name -NE $jar.Name
if($other){throw 'Outra versão do mod está nesta cópia. Preserve-a fora de mods antes de instalar.'}
$backupRoot=Join-Path $targetRoot ('backups\aetherfall-rewards\'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'-'+[guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($backupRoot) | Out-Null
[IO.Directory]::CreateDirectory((Join-Path $targetRoot 'config')) | Out-Null
$spec=@(@{Source=$jar.FullName;Relative=('mods\'+$jar.Name)},@{Source=(Join-Path $packageRoot 'config\aetherfall-rewards.json');Relative='config\aetherfall-rewards.json'})
$records=@();$index=0
foreach($entry in $spec){
    $destination=[IO.Path]::GetFullPath((Join-Path $targetRoot $entry.Relative))
    if(!$destination.StartsWith($targetRoot+'\',[StringComparison]::OrdinalIgnoreCase)){throw 'Destino fora da cópia.'}
    $previous=Test-Path -LiteralPath $destination;$backup=Join-Path $backupRoot ('original-'+$index)
    $originalHash=$null
    if($previous){Copy-Item -LiteralPath $destination -Destination $backup;$originalHash=(Get-FileHash -LiteralPath $backup -Algorithm SHA256).Hash}
    $records+=@{relative=$entry.Relative;backup=$backup;previous=$previous;originalHash=$originalHash;installedHash=(Get-FileHash -LiteralPath $entry.Source -Algorithm SHA256).Hash};$index++
}
$receipt=Join-Path $backupRoot 'recibo.json'
@{schema=1;profile=$targetRoot;files=$records;date=(Get-Date -Format o)} | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $receipt -Encoding utf8
for($i=0;$i -lt $spec.Count;$i++){Copy-Item -LiteralPath $spec[$i].Source -Destination (Join-Path $targetRoot $records[$i].relative) -Force}
Write-Output "Instalado somente na cópia: $targetRoot"
Write-Output "Recibo para reversão: $receipt"
