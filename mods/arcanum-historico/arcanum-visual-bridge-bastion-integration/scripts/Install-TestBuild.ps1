param(
    [Parameter(Mandatory)][string]$Artifact,
    [Parameter(Mandatory)][string]$ExpectedSha256,
    [string]$Instance = 'C:\Users\Alan\curseforge\minecraft\Instances\Minezinho',
    [switch]$PlanOnly
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 3
Add-Type -AssemblyName System.IO.Compression.FileSystem
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$instanceRoot = [IO.Path]::GetFullPath($Instance).TrimEnd('\')

function ChildPath([string]$Root, [string]$Relative) {
    $full = [IO.Path]::GetFullPath((Join-Path $Root $Relative))
    $prefix = [IO.Path]::GetFullPath($Root).TrimEnd('\') + '\'
    if (-not $full.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase)) { throw 'Caminho fora do destino.' }
    $part = $full
    while ($part -and $part.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase)) {
        if ((Test-Path -LiteralPath $part) -and ((Get-Item -LiteralPath $part).Attributes -band [IO.FileAttributes]::ReparsePoint)) {
            throw "Caminho redirecionado: $part"
        }
        $part = Split-Path -Parent $part
    }
    return $full
}
function CheckHash([string]$Path, [string]$Expected) {
    $hash = (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash
    if ($hash -ne $Expected) { throw "Hash diferente do pacote revisado: $Path" }
    return $hash
}
function NoGame {
    $java = @(Get-Process java,javaw -ErrorAction SilentlyContinue)
    if ($java.Count -eq 0) { return }
    $details = @(Get-CimInstance Win32_Process -ErrorAction Stop | Where-Object Name -In @('java.exe','javaw.exe'))
    if ($details.Count -ne $java.Count) { throw 'Não foi possível identificar todos os processos Java.' }
    foreach ($process in $details) {
        if (-not $process.CommandLine -or $process.CommandLine -match '(?i)minecraft|neoforge|modlauncher|--gameDir') {
            throw 'Feche o Minecraft antes de substituir o addon.'
        }
    }
}
if ($ExpectedSha256 -notmatch '^[a-fA-F0-9]{64}$') { throw 'SHA256 inválido.' }
$artifactPath = [IO.Path]::GetFullPath($Artifact)
$null = ChildPath $projectRoot ([IO.Path]::GetRelativePath($projectRoot, $artifactPath))
$artifactName = [IO.Path]::GetFileName($artifactPath)
if ($artifactName -notmatch '^arcanum_visual_bridge-1\.21\.1-([0-9][a-zA-Z0-9.\-]*)\.jar$') { throw 'Artefato não reconhecido.' }
$version = $Matches[1]
$artifactHash = CheckHash $artifactPath $ExpectedSha256
$archive = [IO.Compression.ZipFile]::OpenRead($artifactPath)
try {
    $entry = $archive.GetEntry('META-INF/neoforge.mods.toml')
    if (-not $entry) { throw 'Metadados NeoForge ausentes.' }
    $reader = [IO.StreamReader]::new($entry.Open())
    try { $toml = $reader.ReadToEnd() } finally { $reader.Dispose() }
    if ($toml -notmatch '(?m)^\s*modId\s*=\s*"arcanum_visual_bridge"' -or $toml -notmatch [regex]::Escape($version)) { throw 'Mod/versão no JAR divergentes.' }
    if (@($archive.Entries | Where-Object { $_.FullName -match '^(io/redspace/|assets/irons_spellbooks/|assets/ars_nouveau/)' }).Count) {
        throw 'O addon não deve embutir recursos originais dos mods.'
    }
} finally { $archive.Dispose() }
if ((Get-Item -LiteralPath $instanceRoot).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Perfil redirecionado.' }
$metadata = Get-Content -Raw -LiteralPath (ChildPath $instanceRoot 'minecraftinstance.json') | ConvertFrom-Json
if ($metadata.gameVersion -ne '1.21.1' -or $metadata.baseModLoader.name -ne 'neoforge-21.1.257') { throw 'Versão do perfil divergente.' }
$modsRoot = ChildPath $instanceRoot 'mods'
$oldFiles = @(Get-ChildItem -LiteralPath $modsRoot -File -Filter 'arcanum_visual_bridge*.jar')
if ($oldFiles.Count -eq 1 -and $oldFiles[0].Name -eq $artifactName -and
        (Get-FileHash -LiteralPath $oldFiles[0].FullName).Hash -eq $artifactHash) { Write-Output 'O pacote já está instalado.'; return }
$before = @($oldFiles | ForEach-Object { @{name=$_.Name;sha256=(Get-FileHash -LiteralPath $_.FullName).Hash} })
foreach ($old in $before) {
    $oldArchive = [IO.Compression.ZipFile]::OpenRead((ChildPath $modsRoot $old.name))
    try {
        $oldEntry = $oldArchive.GetEntry('META-INF/neoforge.mods.toml')
        if (-not $oldEntry) { throw 'Arquivo antigo ambíguo; não será substituído.' }
        $oldReader = [IO.StreamReader]::new($oldEntry.Open())
        try { $oldToml = $oldReader.ReadToEnd() } finally { $oldReader.Dispose() }
        if ($oldToml -notmatch '(?m)^\s*modId\s*=\s*"arcanum_visual_bridge"') { throw 'Arquivo antigo não pertence ao addon.' }
    } finally { $oldArchive.Dispose() }
}
$plan = [ordered]@{ status='PLAN_ONLY';version=$version;artifact=$artifactPath;sha256=$artifactHash;instance=$instanceRoot;previousArtifacts=$before;
    purpose='Teste local autorizado; compilação e verificações focadas, sem aprovação geral de runtime.' }
if ($PlanOnly) { $plan | ConvertTo-Json -Depth 5; return }
NoGame
$backupRoot = ChildPath $instanceRoot ('arcanum-backups\install-' + $version + '-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
$destination = ChildPath $modsRoot $artifactName
$pending = ChildPath $modsRoot ($artifactName + '.pending-' + [Guid]::NewGuid().ToString('N'))
$removed = [Collections.Generic.List[object]]::new()
$placed = $false
New-Item -ItemType Directory -Path $backupRoot | Out-Null
try {
    foreach ($old in $before) {
        $source = ChildPath $modsRoot $old.name
        $saved = ChildPath $backupRoot $old.name
        $null = CheckHash $source $old.sha256
        Copy-Item -LiteralPath $source -Destination $saved
        $null = CheckHash $saved $old.sha256
    }
    $plan | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (ChildPath $backupRoot 'preflight.json') -Encoding utf8
    Copy-Item -LiteralPath $artifactPath -Destination $pending
    $null = CheckHash $pending $artifactHash
    NoGame
    if (@(Get-ChildItem -LiteralPath $modsRoot -File -Filter 'arcanum_visual_bridge*.jar').Count -ne $before.Count) { throw 'Addons mudaram durante preflight.' }
    foreach ($old in $before) {
        $source = ChildPath $modsRoot $old.name
        $null = CheckHash $source $old.sha256
        Remove-Item -LiteralPath $source
        $removed.Add($old)
    }
    Move-Item -LiteralPath $pending -Destination $destination
    $placed = $true
    $null = CheckHash $destination $artifactHash
    if (@(Get-ChildItem -LiteralPath $modsRoot -File -Filter 'arcanum_visual_bridge*.jar').Count -ne 1) { throw 'Mais de uma versão do addon.' }
    $plan.status = 'INSTALLED_TEST_BUILD'
    $plan['installedArtifact'] = $destination
    $plan['backup'] = $backupRoot
    $plan['installedAtUtc'] = [DateTime]::UtcNow.ToString('o')
    $plan['activeAddonCount'] = 1
    $plan | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (ChildPath $backupRoot 'installation.json') -Encoding utf8
    $plan | ConvertTo-Json -Depth 5
} catch {
    $errorRecord = $_
    if ($placed) { $null = CheckHash $destination $artifactHash; Remove-Item -LiteralPath $destination }
    foreach ($old in $removed) {
        $saved = ChildPath $backupRoot $old.name
        $restored = ChildPath $modsRoot $old.name
        $null = CheckHash $saved $old.sha256
        Copy-Item -LiteralPath $saved -Destination $restored
        $null = CheckHash $restored $old.sha256
    }
    throw $errorRecord
} finally {
    if (Test-Path -LiteralPath $pending) { Remove-Item -LiteralPath $pending }
}
