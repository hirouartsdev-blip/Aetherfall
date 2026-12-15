param(
    [string]$Instance = 'C:\Users\Alan\curseforge\minecraft\Instances\Minezinho',
    [switch]$PlanOnly
)
$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$instanceRoot = [IO.Path]::GetFullPath($Instance)
$metadata = Get-Content -Raw -LiteralPath (Join-Path $instanceRoot 'minecraftinstance.json') | ConvertFrom-Json
if ($metadata.gameVersion -ne '1.21.1' -or $metadata.baseModLoader.name -notlike 'neoforge-*') {
    throw 'O Ice otimizado requer Minecraft 1.21.1 NeoForge.'
}
$modsRoot = Join-Path $instanceRoot 'mods'
Add-Type -AssemblyName System.IO.Compression.FileSystem
function Read-ModIds([string]$JarPath) {
    $archive = [IO.Compression.ZipFile]::OpenRead($JarPath)
    try {
        $entry = $archive.GetEntry('META-INF/neoforge.mods.toml')
        if (-not $entry) { $entry = $archive.GetEntry('META-INF/mods.toml') }
        if (-not $entry) { return }
        $reader = [IO.StreamReader]::new($entry.Open())
        try { $content = $reader.ReadToEnd() } finally { $reader.Dispose() }
        foreach ($block in [regex]::Matches($content, '(?ms)^\s*\[\[mods\]\][^\r\n]*\r?\n(.*?)(?=^\s*\[|\z)')) {
            $id = [regex]::Match($block.Groups[1].Value, '(?m)^\s*modId\s*=\s*["\x27]([^"\x27]+)["\x27]')
            if ($id.Success) { $id.Groups[1].Value }
        }
    } finally { $archive.Dispose() }
}
$artifact = Join-Path $projectRoot 'neoforge\build\libs\IceAndFireCE-neoforge-2.0-beta.16-hiro-opt.1.jar'
$validation = Get-Content -Raw -LiteralPath (Join-Path $projectRoot 'docs\RUNTIME_VALIDATION.json') | ConvertFrom-Json
$artifactHash = (Get-FileHash -LiteralPath $artifact -Algorithm SHA256).Hash
if ($validation.status -ne 'PASS' -or $validation.artifactSha256 -ne $artifactHash) {
    throw 'Este JAR ainda não tem validação de execução correspondente. Preserve o perfil até concluir os testes.'
}
$sources = @([pscustomobject]@{ path=$artifact; name=[IO.Path]::GetFileName($artifact); sha256=$artifactHash; modId='iceandfire' })
$dependencyManifest = Get-Content -Raw -LiteralPath (Join-Path $projectRoot 'docs\RUNTIME_DEPENDENCIES.json') | ConvertFrom-Json
foreach ($dependency in $dependencyManifest) {
    $path = Join-Path $projectRoot ('artifacts\runtime-dependencies\' + $dependency.Filename)
    if ((Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash -ne $dependency.SHA256) { throw 'Uma dependência difere do hash oficial verificado.' }
    $ids = @(Read-ModIds $path)
    if ($ids.Count -ne 1) { throw 'Dependência com metadados inesperados.' }
    $sources += [pscustomobject]@{ path=$path; name=$dependency.Filename; sha256=$dependency.SHA256; modId=$ids[0] }
}
$before = @(Get-ChildItem -LiteralPath $modsRoot -Filter '*.jar' | ForEach-Object {
    [pscustomobject]@{ name=$_.Name; sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash; modIds=@(Read-ModIds $_.FullName) }
})
$copies = @()
$replacements = @()
foreach ($source in $sources) {
    if (@(Read-ModIds $source.path) -notcontains $source.modId) { throw 'Metadados do JAR de origem inesperados.' }
    $installed = @($before | Where-Object { $_.modIds -contains $source.modId })
    if ($installed.Count -gt 1) { throw "Mais de um JAR declara $($source.modId). Resolva a duplicação antes de instalar." }
    if ($installed.Count -eq 1 -and $installed[0].sha256 -eq $source.sha256) { continue }
    if ($installed.Count -eq 1 -and $source.modId -ne 'iceandfire') {
        throw "A versão instalada de $($source.modId) precisa ser testada antes de substituir." 
    }
    if ($installed.Count -eq 1) { $replacements += $installed[0].name }
    $sameName = @($before | Where-Object name -eq $source.name)
    if ($sameName.Count -gt 0 -and $sameName[0].modIds -notcontains $source.modId) {
        throw 'Um arquivo homônimo pertence a outro mod; não será substituído.'
    }
    $copies += $source
}
$report = [ordered]@{ status='PLAN_ONLY'; instance=$instanceRoot; artifactSha256=$artifactHash; before=$before; copies=$copies; replaced=$replacements; backup=$null; time=(Get-Date -Format o) }
if ($PlanOnly) { $report | ConvertTo-Json -Depth 7; exit 0 }
$backup = Join-Path $instanceRoot ('arcanum-backups\ice-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
New-Item -ItemType Directory -Path $backup -Force | Out-Null
$moved = @()
$copied = @()
try {
    foreach ($name in $replacements) {
        Move-Item -LiteralPath (Join-Path $modsRoot $name) -Destination $backup
        $moved += $name
    }
    foreach ($source in $copies) {
        $destination = Join-Path $modsRoot $source.name
        Copy-Item -LiteralPath $source.path -Destination $destination
        $copied += $source.name
        if ((Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash -ne $source.sha256) { throw 'Hash de instalação divergente.' }
    }
} catch {
    foreach ($name in $copied) {
        $destination = Join-Path $modsRoot $name
        if (Test-Path -LiteralPath $destination) { Remove-Item -LiteralPath $destination }
    }
    foreach ($name in $moved) { Move-Item -LiteralPath (Join-Path $backup $name) -Destination $modsRoot }
    throw
}
$report.status = 'INSTALLED'
$report.backup = $backup
$report | ConvertTo-Json -Depth 7 | Set-Content -LiteralPath (Join-Path $projectRoot 'docs\INSTALACAO_MINEZINHO.json') -Encoding UTF8
$report | ConvertTo-Json -Depth 7 | Set-Content -LiteralPath (Join-Path $backup 'installation.json') -Encoding UTF8
Write-Output "Instalado no Minezinho: $($copies.name -join ', ')"
