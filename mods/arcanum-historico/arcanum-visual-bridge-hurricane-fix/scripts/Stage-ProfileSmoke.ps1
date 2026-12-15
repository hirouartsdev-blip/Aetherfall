param(
    [string]$Instance = 'C:\Users\Alan\curseforge\minecraft\Instances\Minezinho'
)
$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$instanceRoot = [IO.Path]::GetFullPath($Instance)
$profileModsRoot = Join-Path $instanceRoot 'mods'
$metadataPath = Join-Path $instanceRoot 'minecraftinstance.json'
if (-not (Test-Path -LiteralPath $metadataPath)) { throw 'Perfil CurseForge não encontrado.' }
$metadata = Get-Content -Raw -LiteralPath $metadataPath | ConvertFrom-Json
if ($metadata.gameVersion -ne '1.21.1' -or $metadata.baseModLoader.name -notlike 'neoforge-*') {
    throw 'O teste isolado requer um perfil Minecraft 1.21.1 NeoForge.'
}

# Only workspace directories are writable. This script never changes the source profile.
$cacheRoot = Join-Path $projectRoot 'build\profile-test-mods'
$stageRoot = Join-Path $projectRoot 'runs\visual-smoke\mods'
$reportPath = Join-Path $projectRoot 'build\profile-smoke-staging.json'
New-Item -ItemType Directory -Path $cacheRoot -Force | Out-Null
New-Item -ItemType Directory -Path $stageRoot -Force | Out-Null
$localNames = @{}
Get-ChildItem -LiteralPath (Join-Path $projectRoot 'local-mods') -Filter '*.jar' | ForEach-Object {
    $localNames[$_.Name] = $true
}
Get-ChildItem -LiteralPath (Join-Path $projectRoot 'local-optional-mods') -Filter '*.jar' | ForEach-Object {
    $localNames[$_.Name] = $true
}
# The validated previous private port is superseded only in the isolated test classpath.
# Its original profile file remains intact until the new runtime validation is complete.
$oldPrivatePstHash = '3F98A14E2F855E0116059DC9C0B637F9D395287857612518EB77B007C9AD65DE'

$windName = 'wind_spellbooks-1.0.5.jar'
$windPath = Join-Path $cacheRoot $windName
$windUrl = 'https://mediafilez.forgecdn.net/files/8485/822/wind_spellbooks-1.0.5.jar'
$windSha256 = '2B3507ABFA36DF18BD49B289778CE59D1C3E3D9DC10B4E7AAE4CBE0756815D40'
if (-not (Test-Path -LiteralPath $windPath)) {
    Invoke-WebRequest -Uri $windUrl -OutFile $windPath
}
if ((Get-FileHash -LiteralPath $windPath -Algorithm SHA256).Hash -ne $windSha256) {
    throw 'O JAR Wind do staging não corresponde ao arquivo oficial já verificado.'
}

$irisApiUrl = 'https://api.modrinth.com/v2/version/KduFYu4t'
$irisVersion = Invoke-RestMethod -Uri $irisApiUrl
if ($irisVersion.version_number -ne '1.8.14-beta.1+1.21.1-neoforge') {
    throw 'A versão Iris retornada não é a esperada para o teste de Sodium 0.8.'
}
$irisFile = @($irisVersion.files | Where-Object primary)[0]
if ($irisFile.filename -ne 'iris-neoforge-1.8.14-beta.1+mc1.21.1.jar' -or
    ([Uri]$irisFile.url).Host -ne 'cdn.modrinth.com' -or -not $irisFile.hashes.sha512) {
    throw 'Os metadados oficiais do Iris estão incompletos ou inesperados.'
}
$irisPath = Join-Path $cacheRoot $irisFile.filename
if (-not (Test-Path -LiteralPath $irisPath)) {
    Invoke-WebRequest -Uri $irisFile.url -OutFile $irisPath
}
if ((Get-FileHash -LiteralPath $irisPath -Algorithm SHA512).Hash -ne $irisFile.hashes.sha512) {
    throw 'O JAR Iris não corresponde ao SHA512 publicado no Modrinth.'
}

$sources = @()
foreach ($jar in Get-ChildItem -LiteralPath $profileModsRoot -Filter '*.jar') {
    if ($jar.Name -eq 'skilltree-1.21.1-1.0.3-arcanum.3.jar' -and
        (Get-FileHash -LiteralPath $jar.FullName -Algorithm SHA256).Hash -eq $oldPrivatePstHash) { continue }
    # Main dependencies stay on the build classpath. The full original Sodium wrapper
    # belongs in the mods folder, so NeoForge can discover its internal mod normally.
    if ($localNames.ContainsKey($jar.Name) -or $jar.Name -like 'arcanum_visual_bridge*.jar' -or
        $jar.Name -like 'iris-neoforge-*.jar' -or $jar.Name -like 'wind_spellbooks*.jar') { continue }
    $sources += [ordered]@{ path=$jar.FullName; origin='profile-original'; url=$null; publishedSha512=$null }
}
$sources += [ordered]@{ path=$windPath; origin='CurseForge official 8485822'; url=$windUrl; publishedSha512=$null }
$sources += [ordered]@{ path=$irisPath; origin='Modrinth official KduFYu4t'; url=$irisFile.url; publishedSha512=$irisFile.hashes.sha512 }

$expectedNames = @{}
foreach ($source in $sources) { $expectedNames[[IO.Path]::GetFileName($source.path)] = $true }
foreach ($existing in Get-ChildItem -LiteralPath $stageRoot -Filter '*.jar') {
    if (-not $expectedNames.ContainsKey($existing.Name)) {
        throw "JAR inesperado no diretório isolado; preservado sem alteração: $($existing.Name)"
    }
}

Add-Type -AssemblyName System.IO.Compression.FileSystem
$staged = @()
foreach ($source in $sources) {
    $name = [IO.Path]::GetFileName($source.path)
    $destination = Join-Path $stageRoot $name
    $sha256 = (Get-FileHash -LiteralPath $source.path -Algorithm SHA256).Hash
    if (Test-Path -LiteralPath $destination) {
        if ((Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash -ne $sha256) {
            throw "JAR diferente já existe no staging; preservado sem alteração: $name"
        }
    } else {
        Copy-Item -LiteralPath $source.path -Destination $destination
    }
    $modMetadata = $null
    $zip = [IO.Compression.ZipFile]::OpenRead($destination)
    try {
        $entry = $zip.GetEntry('META-INF/neoforge.mods.toml')
        if ($entry) {
            $reader = [IO.StreamReader]::new($entry.Open())
            try { $modMetadata = $reader.ReadToEnd() } finally { $reader.Dispose() }
        }
    } finally { $zip.Dispose() }
    $staged += [ordered]@{
        name=$name; source=$source.path; origin=$source.origin; destination=$destination
        sha256=$sha256; sha512=(Get-FileHash -LiteralPath $destination -Algorithm SHA512).Hash
        publishedSha512=$source.publishedSha512; downloadUrl=$source.url
        neoforgeMetadata=$modMetadata
    }
}
$report = [ordered]@{
    instanceReadOnly=$instanceRoot; minecraft=$metadata.gameVersion; loader=$metadata.baseModLoader.name
    staging=$stageRoot; excludedOriginalIris='iris-neoforge-1.8.12+mc1.21.1.jar'
    irisVersion=$irisVersion.version_number; irisVersionApi=$irisApiUrl
    count=$staged.Count; files=$staged
}
$report | ConvertTo-Json -Depth 7 | Set-Content -Encoding UTF8 -LiteralPath $reportPath
Write-Output "JARs preparados somente no teste isolado: $($staged.Count)"
Write-Output "Staging: $stageRoot"
Write-Output "Inventário e metadados: $reportPath"
