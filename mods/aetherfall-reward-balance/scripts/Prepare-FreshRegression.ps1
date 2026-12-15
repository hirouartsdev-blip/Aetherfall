param([int]$Port = 25629, [string]$RunLabel = 'hotfix-0.1.2')
$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$sourceRoot = Join-Path $projectRoot 'test-instance'
if ($RunLabel -notmatch '^[A-Za-z0-9._-]+$') { throw 'Invalid run label.' }
$runName = $RunLabel + '-' + (Get-Date).ToUniversalTime().ToString('yyyyMMdd-HHmmss-fff')
$runRoot = Join-Path $sourceRoot $runName
$serverRoot = Join-Path $runRoot 'server'
$evidenceRoot = Join-Path $runRoot 'validation'
if (Test-Path -LiteralPath $runRoot) { throw 'Run directory already exists.' }
if (Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue) { throw "Port $Port is in use." }
$null = New-Item -ItemType Directory -Path $serverRoot, $evidenceRoot
$modsRoot = Join-Path $serverRoot 'mods'
$null = New-Item -ItemType Directory -Path $modsRoot
$modEvidence = @()
foreach ($source in Get-ChildItem -LiteralPath (Join-Path $sourceRoot 'mods') -Filter '*.jar' -File) {
    if ($source.Name -like 'aetherfall-reward-balance-*.jar') { throw 'Dev runtime must not contain another rewards JAR.' }
    $destination = Join-Path $modsRoot $source.Name
    $null = New-Item -ItemType HardLink -Path $destination -Target $source.FullName
    $modEvidence += @{ file = $source.Name; sha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $destination).Hash.ToLowerInvariant(); source = $source.FullName; mode = 'immutable-jar-hardlink' }
}
foreach ($folder in @('config','defaultconfigs','datapacks','moonlight-global-datapacks')) {
    $source = Join-Path $sourceRoot $folder
    if (Test-Path -LiteralPath $source) { Copy-Item -LiteralPath $source -Destination (Join-Path $serverRoot $folder) -Recurse }
}
# Only this artificial datapack is copied from the existing disposable test world.
# No level.dat, region, data, playerdata, Lootr inventory, or production world is read.
$fixturePack = Join-Path $sourceRoot 'reward-validation\datapacks\reward-tests'
$fixtureParent = Join-Path $serverRoot 'fresh-regression-world\datapacks'
$null = New-Item -ItemType Directory -Path $fixtureParent
Copy-Item -LiteralPath $fixturePack -Destination (Join-Path $fixtureParent 'reward-tests') -Recurse
Copy-Item -LiteralPath (Join-Path $sourceRoot 'eula.txt') -Destination (Join-Path $serverRoot 'eula.txt')
@"
online-mode=false
server-ip=127.0.0.1
server-port=$Port
level-name=fresh-regression-world
level-type=minecraft:flat
generate-structures=false
spawn-protection=0
view-distance=2
simulation-distance=2
max-tick-time=-1
initial-enabled-packs=vanilla,mod_data,file/reward-tests
"@ | Set-Content -LiteralPath (Join-Path $serverRoot 'server.properties') -Encoding utf8
$lootrName = 'lootr-neoforge-1.21.1-1.11.38.127.jar'
$productionLootr = Join-Path 'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0\mods' $lootrName
$productionHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $productionLootr).Hash.ToLowerInvariant()
$isolatedHash = (Get-FileHash -Algorithm SHA256 -LiteralPath (Join-Path $modsRoot $lootrName)).Hash.ToLowerInvariant()
if ($productionHash -ne $isolatedHash) { throw 'Isolated Lootr differs from the installed production Lootr.' }
$manifest = [ordered]@{
    version = '0.1.2'; runName = $runName; runRoot = $runRoot; serverRoot = $serverRoot; evidenceRoot = $evidenceRoot
    createdUtc = (Get-Date).ToUniversalTime().ToString('o'); source = $sourceRoot; port = $Port
    safety = 'New disposable flat world. No existing world content copied. Production read limited to Lootr JAR hash.'
    exactInstalledLootr = @{ file = $lootrName; sha256 = $productionHash }; mods = $modEvidence
}
$manifest | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath (Join-Path $runRoot 'manifest.json') -Encoding utf8
Write-Output $runRoot
