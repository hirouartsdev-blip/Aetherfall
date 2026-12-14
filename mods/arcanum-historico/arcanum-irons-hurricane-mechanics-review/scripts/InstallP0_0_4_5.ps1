$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
Add-Type -AssemblyName System.IO.Compression.FileSystem
Add-Type -AssemblyName Microsoft.VisualBasic.Core
$stage = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$profile = 'C:\Users\Alan\curseforge\minecraft\Instances\Minezinho'
$mods = Join-Path $profile 'mods'
$source = Join-Path $stage 'build\libs\arcanum-1.21.1-0.4.5.jar'
$old = Join-Path $mods 'arcanum-1.21.1-0.4.3.jar'
$dest = Join-Path $mods 'arcanum-1.21.1-0.4.5.jar'
$pending = $dest + '.pending'
$expected = 'A58FBCBB7ECD993183C2569C3D0DEB62A37DB1DDF91B2BFC973DA4186D316404'
$previous = '9CA082A36B2893ECF734F2E80B83930F46F394541AA4BE10695C7C3E80090F8F'
function Sha([string]$path) { (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash }
function Closed {
    $clients = @(Get-CimInstance Win32_Process | Where-Object {
        $_.Name -match '^javaw?\.exe$' -and ($_.Name -eq 'javaw.exe' -or $_.CommandLine -match 'ClientEntry|net\.minecraft\.client|--launchTarget(?:=|\s+)\S*client|curseforge\\minecraft\\Instances\\Minezinho')
    })
    if ($clients.Count) { throw 'Minecraft is running; installation stopped.' }
}
function SaveHashes {
    $result = @{}
    Get-ChildItem -LiteralPath (Join-Path $profile 'saves') -Recurse -File | ForEach-Object { $result[$_.FullName] = Sha $_.FullName }
    return ,$result
}
Closed
foreach ($path in @($old,$dest,$pending)) {
    if ([IO.Path]::GetDirectoryName([IO.Path]::GetFullPath($path)) -ne $mods) { throw 'Unexpected install target' }
}
if ((Sha $source) -ne $expected -or (Sha $old) -ne $previous) { throw 'Source or baseline changed' }
if ((Get-Item -LiteralPath $old).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Linked baseline refused' }
if (Test-Path -LiteralPath $dest) { throw 'Target already exists' }
if (Test-Path -LiteralPath $pending) { throw 'Pending file already exists' }
$cores = @(Get-ChildItem -LiteralPath $mods -File | Where-Object Name -Match '^arcanum-[0-9].*\.jar$')
if ($cores.Count -ne 1 -or $cores[0].FullName -ne $old) { throw 'Unexpected active core set' }
$zip = [IO.Compression.ZipFile]::OpenRead($source)
try {
    $names = @($zip.Entries.FullName)
    if (@($names | Where-Object { $_ -like 'data/arcanum_visual_bridge/skill_trees/*.json' }).Count -ne 19) { throw 'Missing trees' }
    if (@($names | Where-Object { $_ -like 'data/arcanum_visual_bridge/skills/*.json' }).Count -ne 301) { throw 'Missing skills' }
    foreach ($entry in @('dev/arcanum/irons/skilltree/LegacyTreeAttributes.class','dev/arcanum/irons/manafamiliar/ManaFamiliarModule.class','dev/arcanum/irons/client/color/ManaFireballTrailParticleAtlasCache.class','arcanum.manacolor.recovery.mixins.json')) {
        if ($entry -notin $names) { throw "Missing entry: $entry" }
    }
    $reader = [IO.StreamReader]::new($zip.GetEntry('META-INF/neoforge.mods.toml').Open())
    try { $metadata = $reader.ReadToEnd() } finally { $reader.Dispose() }
    if ($metadata -notmatch 'version="1\.21\.1-0\.4\.5"' -or $metadata -notmatch 'arcanum.manacolor.recovery.mixins.json') { throw 'Wrong version or missing mixin registration' }
} finally { $zip.Dispose() }
$savesBefore = SaveHashes
Copy-Item -LiteralPath $source -Destination $pending
if ((Sha $pending) -ne $expected) { throw 'Staged copy hash mismatch' }
Closed
[Microsoft.VisualBasic.FileIO.FileSystem]::DeleteFile($old,[Microsoft.VisualBasic.FileIO.UIOption]::OnlyErrorDialogs,[Microsoft.VisualBasic.FileIO.RecycleOption]::SendToRecycleBin)
try { Move-Item -LiteralPath $pending -Destination $dest }
catch {
    $baseline = Join-Path $stage 'delivery\final-0.4.3\build\libs\arcanum-1.21.1-0.4.3.jar'
    if ((Sha $baseline) -eq $previous) { Copy-Item -LiteralPath $baseline -Destination $old }
    throw
}
if ((Sha $dest) -ne $expected) { throw 'Installed hash mismatch' }
$savesAfter = SaveHashes
if ($savesBefore.Count -ne $savesAfter.Count) { throw 'Save file count changed' }
foreach ($file in $savesBefore.Keys) { if ($savesAfter[$file] -ne $savesBefore[$file]) { throw "Save changed: $file" } }
$cores = @(Get-ChildItem -LiteralPath $mods -File | Where-Object Name -Match '^arcanum-[0-9].*\.jar$')
if ($cores.Count -ne 1 -or $cores[0].FullName -ne $dest) { throw 'Active core verification failed' }
$receipt = [ordered]@{version='0.4.5';installed=$true;path=$dest;sha256=$expected;bytes=(Get-Item -LiteralPath $dest).Length;previousVersion='0.4.3';oldJarDisposition='Recycle Bin';newBackups=0;saveFilesVerified=$savesBefore.Count;saveHashesUnchanged=$true;installedAtUtc=[DateTime]::UtcNow.ToString('o');gameplayTested=$false;build='PASS';focusedAcceptance='2 PASS';treeResourcesVerified=322}
$receipt | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $stage 'docs\INSTALL_RESULT_0_4_5.json') -Encoding utf8
'{"owner":"coordinator-root","version":"0.4.5","state":"installed-frozen"}' | Set-Content -LiteralPath (Join-Path $stage 'integration-owner.json') -Encoding utf8
$receipt | ConvertTo-Json -Compress
