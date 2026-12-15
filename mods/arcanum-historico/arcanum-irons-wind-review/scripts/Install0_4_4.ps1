[CmdletBinding()]
param()

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

$profileRoot = 'C:\Users\Alan\curseforge\minecraft\Instances\Minezinho'
$moduleRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$modsRoot = Join-Path $profileRoot 'mods'
$savesRoot = Join-Path $profileRoot 'saves'
$docsRoot = Join-Path $moduleRoot 'docs'
$expectedName = 'arcanum-1.21.1-0.4.4.jar'
$expectedVersion = '1.21.1-0.4.4'
$releasePath = Join-Path $docsRoot 'RELEASE_0_4_4.json'
$baselineName = 'arcanum-1.21.1-0.4.3.jar'
$baselineVersion = '1.21.1-0.4.3'
$baselineHash = '9CA082A36B2893ECF734F2E80B83930F46F394541AA4BE10695C7C3E80090F8F'
$ownedNamePattern = '^arcanum-[0-9].+\.jar$'

function Assert-WithinRoot([string] $Path, [string] $Root) {
    $absolute = [IO.Path]::GetFullPath($Path)
    $rootAbsolute = [IO.Path]::GetFullPath($Root).TrimEnd('\')
    if (-not $absolute.StartsWith($rootAbsolute + '\', [StringComparison]::OrdinalIgnoreCase)) {
        throw "Path escapes the intended directory: $absolute"
    }
    return $absolute
}

function Assert-PlainDirectory([string] $Path) {
    $item = Get-Item -LiteralPath $Path
    if (-not $item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        throw "Expected an ordinary directory, not a link: $Path"
    }
}

function Get-Sha256([string] $Path) {
    return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToUpperInvariant()
}

function Assert-MinecraftClosed {
    # Inspect command lines, allowing unrelated Java/Gradle processes to remain open.
    $profilePattern = [regex]::Escape($profileRoot)
    $minecraftPattern = '(?i)(net\.minecraft\.client\.main\.Main|net\.neoforged\.fml\.startup\.Client|--launchTarget(?:=|\s+)(?:neo)?forgeclient(?:dev)?\b)'
    $running = @(Get-CimInstance Win32_Process | Where-Object {
        $_.Name -match '^javaw?\.exe$' -and
        ($_.CommandLine -match $minecraftPattern -or $_.CommandLine -match $profilePattern)
    })
    if ($running.Count -gt 0) {
        throw "Minecraft is running (process IDs: $($running.ProcessId -join ', ')). Close it before installing."
    }
}

function Read-ModJar([string] $Path, [switch] $ValidatePilot) {
    $archive = [IO.Compression.ZipFile]::OpenRead($Path)
    try {
        $toml = $archive.GetEntry('META-INF/neoforge.mods.toml')
        if ($null -eq $toml) { throw "Missing NeoForge mod metadata: $Path" }
        $reader = [IO.StreamReader]::new($toml.Open())
        try { $text = $reader.ReadToEnd() } finally { $reader.Dispose() }
        $blocks = [regex]::Matches($text, '(?ms)^\s*\[\[mods\]\]\s*\r?\n(?<body>.*?)(?=^\s*\[\[|\z)')
        if ($blocks.Count -ne 1) { throw "Expected exactly one mod declaration: $Path" }
        $body = $blocks[0].Groups['body'].Value
        $idMatch = [regex]::Match($body, '(?m)^\s*modId\s*=\s*"(?<value>[^"\r\n]+)"')
        $versionMatch = [regex]::Match($body, '(?m)^\s*version\s*=\s*"(?<value>[^"\r\n]+)"')
        if (-not $idMatch.Success -or -not $versionMatch.Success) { throw "Incomplete mod declaration: $Path" }
        $id = $idMatch.Groups['value'].Value
        $version = $versionMatch.Groups['value'].Value
        if ($ValidatePilot) {
            if ($id -ne 'arcanum' -or $version -ne $expectedVersion) {
                throw "Unexpected pilot mod identity/version: $id $version"
            }
            $foreign = @($archive.Entries | Where-Object {
                $_.FullName -match '^assets/([^/]+)/' -and $Matches[1] -ne 'arcanum'
            })
            if ($foreign.Count -gt 0) { throw "The pilot embeds foreign asset namespaces: $($foreign[0].FullName)" }
            if (@($archive.Entries | Where-Object { $_.FullName -match '^META-INF/jarjar/.+\.jar$' }).Count -gt 0) {
                throw 'The pilot must not embed original mod JARs.'
            }
        }
        return [pscustomobject]@{ ModId = $id; Version = $version }
    } finally { $archive.Dispose() }
}

function Get-CoreAddons {
    $items = @(Get-ChildItem -LiteralPath $modsRoot -File | Where-Object { $_.Name -match $ownedNamePattern })
    foreach ($item in $items) {
        $path = Assert-WithinRoot $item.FullName $modsRoot
        if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Refusing linked mod file: $path" }
        $metadata = Read-ModJar $path
        $requiredId = 'arcanum'
        if ($metadata.ModId -ne $requiredId) { throw "Owned-looking filename contains another mod: $path ($($metadata.ModId))" }
        [pscustomobject]@{
            Name = $item.Name; OriginalPath = $path; Sha256 = (Get-Sha256 $path)
            Bytes = $item.Length; ModId = $metadata.ModId; Version = $metadata.Version
        }
    }
}

function Write-Json([object] $Value, [string] $Path) {
    $Value | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath $Path -Encoding utf8
}

function Copy-SaveSnapshot([Collections.IDictionary] $Snapshot) {
    $saveSource = Assert-WithinRoot $Snapshot.Source $profileRoot
    $saveDestination = Assert-WithinRoot $Snapshot.Destination $backupRoot
    Assert-PlainDirectory $saveSource
    if (Test-Path -LiteralPath $saveDestination) { throw "Save snapshot destination already exists: $saveDestination" }
    $entries = @(Get-ChildItem -LiteralPath $saveSource -Recurse -Force)
    if (@($entries | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }).Count -gt 0) {
        throw 'Save snapshot source contains linked files or directories.'
    }
    $records = @(foreach ($file in @($entries | Where-Object { -not $_.PSIsContainer })) {
        $sourceFile = Assert-WithinRoot $file.FullName $saveSource
        [pscustomobject]@{
            RelativePath = [IO.Path]::GetRelativePath($saveSource, $sourceFile)
            Bytes = $file.Length; Sha256 = (Get-Sha256 $sourceFile)
        }
    })
    $Snapshot.Files = $records
    $Snapshot.FileCount = $records.Count
    $Snapshot.Bytes = [long](($records | Measure-Object -Property Bytes -Sum).Sum)
    $Snapshot.Status = 'COPYING'
    Write-Json $manifest $manifestPath
    Copy-Item -LiteralPath $saveSource -Destination $saveDestination -Recurse -Force
    Assert-PlainDirectory $saveDestination
    $copiedEntries = @(Get-ChildItem -LiteralPath $saveDestination -Recurse -Force)
    if (@($copiedEntries | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }).Count -gt 0) {
        throw 'Save snapshot destination contains linked files or directories.'
    }
    $copiedFiles = @($copiedEntries | Where-Object { -not $_.PSIsContainer })
    if ($copiedFiles.Count -ne $records.Count) { throw 'Save snapshot file count differs from the captured source.' }
    $copiedByName = @{}
    foreach ($copiedFile in $copiedFiles) {
        $copiedPath = Assert-WithinRoot $copiedFile.FullName $saveDestination
        $copiedByName[[IO.Path]::GetRelativePath($saveDestination, $copiedPath)] = $copiedFile
    }
    foreach ($record in $records) {
        if (-not $copiedByName.ContainsKey($record.RelativePath)) { throw "Missing save snapshot file: $($record.RelativePath)" }
        $copy = $copiedByName[$record.RelativePath]
        if ($copy.Length -ne $record.Bytes -or (Get-Sha256 $copy.FullName) -ne $record.Sha256) {
            throw "Save snapshot hash/size mismatch: $($record.RelativePath)"
        }
    }
    $Snapshot.Status = 'VERIFIED'
    $Snapshot.VerifiedAtUtc = [DateTime]::UtcNow.ToString('o')
}

Assert-PlainDirectory $profileRoot
Assert-PlainDirectory $modsRoot
Assert-PlainDirectory $moduleRoot
$releasePath = Assert-WithinRoot $releasePath $docsRoot
$releaseFile = Get-Item -LiteralPath $releasePath
if ($releaseFile.PSIsContainer -or ($releaseFile.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
    throw 'Expected the ordinary release manifest docs/RELEASE_0_4_4.json.'
}
$release = Get-Content -LiteralPath $releasePath -Raw | ConvertFrom-Json
$jarProperty = $release.PSObject.Properties['jar']
if ($null -eq $jarProperty) { $jarProperty = $release.PSObject.Properties['artifactPath'] }
$hashProperty = $release.PSObject.Properties['sha256']
$bytesProperty = $release.PSObject.Properties['bytes']
$versionProperty = $release.PSObject.Properties['version']
if ($null -eq $jarProperty -or $null -eq $hashProperty -or $null -eq $bytesProperty -or $null -eq $versionProperty) {
    throw 'Release manifest must declare jar, sha256, bytes, and version.'
}
if ([string]$versionProperty.Value -ne '0.4.4' -or [string]$hashProperty.Value -notmatch '^[A-Fa-f0-9]{64}$' -or [string]$bytesProperty.Value -notmatch '^[0-9]+$') {
    throw 'Release manifest version/hash/byte count is invalid.'
}
$expectedHash = ([string]$hashProperty.Value).ToUpperInvariant()
$expectedBytes = [long]$bytesProperty.Value
if ($expectedBytes -le 0 -or -not [IO.Path]::IsPathFullyQualified([string]$jarProperty.Value)) {
    throw 'Release must declare a positive byte count and an absolute JAR path.'
}
$sourcePath = Assert-WithinRoot ([string]$jarProperty.Value) $moduleRoot
$source = Get-Item -LiteralPath $sourcePath
if ($source.PSIsContainer -or ($source.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $source.Name -ne $expectedName) {
    throw "Expected the ordinary final pilot JAR named $expectedName."
}
if ($source.Length -ne $expectedBytes) { throw 'Source JAR byte count differs from the release manifest.' }
if ((Get-Sha256 $sourcePath) -ne $expectedHash) { throw 'Source JAR hash does not match the approved package.' }
$null = Read-ModJar $sourcePath -ValidatePilot
$profileInfo = Get-Content -LiteralPath (Join-Path $profileRoot 'minecraftinstance.json') -Raw | ConvertFrom-Json
if ($profileInfo.gameVersion -ne '1.21.1' -or $profileInfo.baseModLoader.name -ne 'neoforge-21.1.257') {
    throw 'Minezinho Minecraft/NeoForge versions differ from the verified pilot target.'
}
Assert-MinecraftClosed
$legacy = @(Get-ChildItem -LiteralPath $modsRoot -File | Where-Object { $_.Name -match '^arcanum_visual_bridge-.+\.jar$' })
if ($legacy.Count -gt 0) { throw 'Unexpected legacy Arcanum bridge present. The 0.4.4 upgrade requires the sole verified 0.4.3 core.' }
$originals = @(Get-CoreAddons)
if ($originals.Count -ne 1 -or $originals[0].Name -ne $baselineName -or $originals[0].Version -ne $baselineVersion -or $originals[0].Sha256 -ne $baselineHash) {
    throw 'Active core baseline changed. Expected exactly arcanum-1.21.1-0.4.3.jar with SHA256 9CA082A36B2893ECF734F2E80B83930F46F394541AA4BE10695C7C3E80090F8F.'
}

$backupParent = Assert-WithinRoot (Join-Path $profileRoot 'arcanum-backups') $profileRoot
if (-not (Test-Path -LiteralPath $backupParent)) { $null = New-Item -ItemType Directory -Path $backupParent }
Assert-PlainDirectory $backupParent
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss-fff'
$backupRoot = Assert-WithinRoot (Join-Path $backupParent ('install-0.4.4-' + $stamp)) $backupParent
if (Test-Path -LiteralPath $backupRoot) { throw "Backup directory already exists: $backupRoot" }
$null = New-Item -ItemType Directory -Path $backupRoot
Assert-PlainDirectory $backupRoot
if (-not (Test-Path -LiteralPath $docsRoot)) { $null = New-Item -ItemType Directory -Path $docsRoot }
Assert-PlainDirectory $docsRoot
$stagePath = Assert-WithinRoot (Join-Path $backupRoot 'pilot-staged.tmp') $backupRoot
$finalPath = Assert-WithinRoot (Join-Path $modsRoot $expectedName) $modsRoot
$manifestPath = Assert-WithinRoot (Join-Path $backupRoot 'INSTALL_MANIFEST.json') $backupRoot
$saveBackupPath = Assert-WithinRoot (Join-Path $backupRoot 'saves') $backupRoot
$resultPath = Assert-WithinRoot (Join-Path $docsRoot 'INSTALL_RESULT_0_4_4.json') $docsRoot
$packagePath = Assert-WithinRoot (Join-Path $docsRoot 'PACKAGE_0_4_4.json') $docsRoot
$moved = [Collections.Generic.List[object]]::new()
$installedMoved = $false
$manifest = [ordered]@{
    Status = 'PREPARED'; CheckedAtUtc = [DateTime]::UtcNow.ToString('o'); Profile = $profileRoot
    Backup = $backupRoot; NewJar = $expectedName; NewHash = $expectedHash; OriginalAddons = $originals
    ReleaseManifest = $releasePath; ReleaseManifestSha256 = (Get-Sha256 $releasePath); NewBytes = $expectedBytes
    ExpectedBaseline = [ordered]@{Name=$baselineName; Version=$baselineVersion; Sha256=$baselineHash}
    Scope = 'Only the verified Arcanum core JAR; the separate skill-tree addon, other mods, configurations, and worlds are preserved.'
    SaveSnapshot = [ordered]@{Status='PENDING'; Source=$savesRoot; Destination=$saveBackupPath; FileCount=0; Bytes=0; Files=@(); VerifiedAtUtc=$null}
    Rollback = 'Close Minecraft. Move the new Arcanum JAR out of mods, then restore each original addon after checking its recorded SHA256. If a world was opened/saved under the new pilot, preserve its current folder elsewhere and restore its complete pre-migration copy from backup/saves. Restoring only the JAR cannot recover removed legacy items/entities. This installer never moves, deletes, or modifies source worlds.'
}

try {
    Copy-Item -LiteralPath $sourcePath -Destination $stagePath
    if ((Get-Sha256 $stagePath) -ne $expectedHash) { throw 'Staged pilot copy failed hash verification.' }
    Write-Json ([ordered]@{Status='VERIFIED_PACKAGE'; Jar=$sourcePath; Bytes=$source.Length; Sha256=$expectedHash; ModId='arcanum'; Version=$expectedVersion; CheckedAtUtc=[DateTime]::UtcNow.ToString('o')}) $packagePath
    Write-Json $manifest $manifestPath
    Copy-SaveSnapshot $manifest.SaveSnapshot
    Write-Json $manifest $manifestPath
    Assert-MinecraftClosed
    $currentCores = @(Get-CoreAddons)
    if ($currentCores.Count -ne 1 -or $currentCores[0].Name -ne $baselineName -or $currentCores[0].Version -ne $baselineVersion -or $currentCores[0].Sha256 -ne $baselineHash) {
        throw 'Active core baseline changed while preparing the backup; no addon will be moved.'
    }
    foreach ($original in $originals) {
        if ((Get-Sha256 $original.OriginalPath) -ne $original.Sha256) { throw "Addon changed before replacement: $($original.Name)" }
        $backupPath = Assert-WithinRoot (Join-Path $backupRoot $original.Name) $backupRoot
        Move-Item -LiteralPath $original.OriginalPath -Destination $backupPath
        $moved.Add([pscustomobject]@{Original=$original; BackupPath=$backupPath})
        if ((Get-Sha256 $backupPath) -ne $original.Sha256) { throw "Backup hash mismatch: $($original.Name)" }
    }
    if (Test-Path -LiteralPath $finalPath) { throw 'The pilot target appeared during installation; refusing to overwrite it.' }
    Move-Item -LiteralPath $stagePath -Destination $finalPath
    $installedMoved = $true
    if ((Get-Sha256 $finalPath) -ne $expectedHash) { throw 'Installed pilot hash verification failed.' }
    $active = @(Get-CoreAddons)
    if ($active.Count -ne 1 -or $active[0].Name -ne $expectedName -or $active[0].Version -ne $expectedVersion -or $active[0].Sha256 -ne $expectedHash -or $active[0].Bytes -ne $expectedBytes) {
        throw 'Expected exactly one verified Arcanum addon after installation.'
    }
    $manifest.Status = 'INSTALLED'
    $manifest['CompletedAtUtc'] = [DateTime]::UtcNow.ToString('o')
    $manifest['InstalledJar'] = $finalPath
    Write-Json $manifest $manifestPath
    Write-Json $manifest $resultPath
    Write-Output "Installed $expectedName. Verified backup: $backupRoot"
} catch {
    $failure = $_.Exception.Message
    if ($manifest.SaveSnapshot.Status -ne 'VERIFIED') { $manifest.SaveSnapshot.Status = 'FAILED' }
    $rollbackErrors = [Collections.Generic.List[string]]::new()
    if ($installedMoved -and (Test-Path -LiteralPath $finalPath)) {
        try {
            $failedPath = Assert-WithinRoot (Join-Path $backupRoot ('failed-pilot-' + $expectedName)) $backupRoot
            Move-Item -LiteralPath $finalPath -Destination $failedPath
        } catch { $rollbackErrors.Add($_.Exception.Message) }
    }
    for ($i = $moved.Count - 1; $i -ge 0; $i--) {
        $record = $moved[$i]
        try {
            $restorePath = Assert-WithinRoot $record.Original.OriginalPath $modsRoot
            if (Test-Path -LiteralPath $restorePath) { throw "Cannot restore over an existing file: $restorePath" }
            if ((Get-Sha256 $record.BackupPath) -ne $record.Original.Sha256) { throw "Backup changed; manual recovery required: $($record.BackupPath)" }
            Move-Item -LiteralPath $record.BackupPath -Destination $restorePath
            if ((Get-Sha256 $restorePath) -ne $record.Original.Sha256) { throw "Restored addon hash mismatch: $restorePath" }
        } catch { $rollbackErrors.Add($_.Exception.Message) }
    }
    $manifest.Status = if ($rollbackErrors.Count -eq 0) { 'FAILED_ROLLED_BACK' } else { 'FAILED_MANUAL_RECOVERY_REQUIRED' }
    $manifest['Failure'] = $failure
    $manifest['RollbackErrors'] = @($rollbackErrors)
    $manifest['CompletedAtUtc'] = [DateTime]::UtcNow.ToString('o')
    try { Write-Json $manifest $manifestPath; Write-Json $manifest $resultPath } catch { Write-Warning "Could not write installation failure report: $($_.Exception.Message)" }
    throw "Pilot installation failed: $failure. Rollback status: $($manifest.Status). Backup: $backupRoot"
}


