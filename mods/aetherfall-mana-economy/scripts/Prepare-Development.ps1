param([string]$Profile='C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
$ErrorActionPreference='Stop'
$project=[IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$sourceMods=Join-Path ([IO.Path]::GetFullPath($Profile)) 'mods'
if(-not (Test-Path -LiteralPath $sourceMods)){throw 'Pasta de mods do perfil não encontrada.'}
$local=Join-Path $project 'local-mods'
$client=Join-Path $project 'client-mods'
$clientOnly=Join-Path $project 'client-only'
if([IO.Path]::GetFullPath($local).StartsWith([IO.Path]::GetFullPath($Profile),[StringComparison]::OrdinalIgnoreCase)){throw 'O desenvolvimento precisa ficar fora do perfil de jogo.'}
New-Item -ItemType Directory -Force -Path $local,$client,$clientOnly | Out-Null
$excluded=@('colorwheel_patcher','colorwheel-neoforge','immersivelanterns','iris-neoforge','irisveil','reeses-sodium','sodium-neoforge','sodiumdynamiclights','voicechat-neoforge')
$manifest=@()
foreach($jar in Get-ChildItem -LiteralPath $sourceMods -Filter '*.jar'){
    $name=$jar.Name
    $manifest+=@{file=$name;sha256=(Get-FileHash -LiteralPath $jar.FullName -Algorithm SHA256).Hash.ToLowerInvariant()}
    if($name -eq 'punchy-2.8c-neoforge-1.21.1.jar'){Copy-Item -LiteralPath $jar.FullName -Destination $clientOnly}
    else{Copy-Item -LiteralPath $jar.FullName -Destination $local}
    if(-not ($excluded | Where-Object {$name.StartsWith($_)})){Copy-Item -LiteralPath $jar.FullName -Destination $client}
}
$manifest | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $project 'audit/dependency-manifest.json') -Encoding UTF8
Write-Output 'Dependências copiadas somente para o desenvolvimento. Nenhum arquivo do perfil foi alterado.'
