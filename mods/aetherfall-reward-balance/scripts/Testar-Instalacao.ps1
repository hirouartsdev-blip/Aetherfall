$ErrorActionPreference='Stop'
$projectRoot=Split-Path -Parent $PSScriptRoot
$fixture=Join-Path $projectRoot ('validation\install-fixture-'+[guid]::NewGuid().ToString('N'))
$package=Join-Path $fixture 'package';$profile=Join-Path $fixture 'profile'
foreach($folder in @('package\mods','package\config','package\scripts','profile\mods','profile\config')){[IO.Directory]::CreateDirectory((Join-Path $fixture $folder)) | Out-Null}
$jar=Get-Item -LiteralPath (Join-Path $projectRoot 'build\libs\aetherfall-reward-balance-1.21.1-0.1.0.jar')
Copy-Item -LiteralPath $jar.FullName -Destination (Join-Path $package 'mods')
Copy-Item -LiteralPath (Join-Path $projectRoot 'src\main\resources\default-policy.json') -Destination (Join-Path $package 'config\aetherfall-rewards.json')
foreach($name in @('Instalar.ps1','Reverter.ps1')){Copy-Item -LiteralPath (Join-Path $PSScriptRoot $name) -Destination (Join-Path $package 'scripts')}
$install=Join-Path $package 'scripts\Instalar.ps1';$revert=Join-Path $package 'scripts\Reverter.ps1'
$destination=Join-Path $profile ('mods\'+$jar.Name);$configuration=Join-Path $profile 'config\aetherfall-rewards.json';$checks=0
function Assert-Test($condition,$message){if(!$condition){throw $message};$script:checks++}
& $install -ProfileCopy $profile | Out-Null
$receipt=Get-ChildItem -LiteralPath (Join-Path $profile 'backups\aetherfall-rewards') -Recurse -Filter recibo.json | Sort-Object LastWriteTime -Descending | Select-Object -First 1
Assert-Test ((Get-FileHash -LiteralPath $destination).Hash -eq (Get-FileHash -LiteralPath $jar.FullName).Hash) 'Installed JAR mismatch'
Assert-Test ((Get-FileHash -LiteralPath $configuration).Hash -eq (Get-FileHash -LiteralPath (Join-Path $package 'config\aetherfall-rewards.json')).Hash) 'Installed config mismatch'
& $revert -Receipt $receipt.FullName | Out-Null
Assert-Test (!(Test-Path -LiteralPath $destination) -and !(Test-Path -LiteralPath $configuration)) 'New files were not reverted'
[IO.File]::WriteAllText($destination,'old-jar-fixture');[IO.File]::WriteAllText($configuration,'{"older":true}')
$oldJar=(Get-FileHash -LiteralPath $destination).Hash;$oldConfig=(Get-FileHash -LiteralPath $configuration).Hash
& $install -ProfileCopy $profile | Out-Null
$receipt=Get-ChildItem -LiteralPath (Join-Path $profile 'backups\aetherfall-rewards') -Recurse -Filter recibo.json | Sort-Object LastWriteTime -Descending | Select-Object -First 1
[IO.File]::AppendAllText($configuration,'edited')
$rejected=$false;try{& $revert -Receipt $receipt.FullName | Out-Null}catch{$rejected=$true}
Assert-Test $rejected 'Edited config must be preserved for review'
Copy-Item -LiteralPath (Join-Path $package 'config\aetherfall-rewards.json') -Destination $configuration -Force
& $revert -Receipt $receipt.FullName | Out-Null
Assert-Test ((Get-FileHash -LiteralPath $destination).Hash -eq $oldJar -and (Get-FileHash -LiteralPath $configuration).Hash -eq $oldConfig) 'Previous files were not restored exactly'
$rejected=$false;try{& $install -ProfileCopy 'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0' | Out-Null}catch{$rejected=$true}
Assert-Test $rejected 'Production profile must be rejected before modifications'
@{status='PASS';checks=$checks;scope='Disposable fixture: install hashes, removal of new files, exact restoration, refusal to overwrite edited files, production guard';fixture=$fixture} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $projectRoot 'validation\installation.json') -Encoding utf8
Write-Output "Installation/rollback PASS ($checks checks)"
