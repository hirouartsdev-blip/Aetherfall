param(
    [string]$Instance = 'C:\Users\Alan\curseforge\minecraft\Instances\Minezinho',
    [switch]$PlanOnly
)
$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$instanceRoot = [IO.Path]::GetFullPath($Instance)
$instanceMetadataPath = Join-Path $instanceRoot 'minecraftinstance.json'
if (-not (Test-Path -LiteralPath $instanceMetadataPath)) { throw 'Perfil CurseForge não encontrado.' }
$instanceMetadata = Get-Content -Raw -LiteralPath $instanceMetadataPath | ConvertFrom-Json
if ($instanceMetadata.gameVersion -ne '1.21.1' -or $instanceMetadata.baseModLoader.name -notlike 'neoforge-*') {
    throw 'Este addon requer Minecraft 1.21.1 NeoForge.'
}
$modsRoot = Join-Path $instanceRoot 'mods'
if (-not (Test-Path -LiteralPath $modsRoot -PathType Container)) { throw 'Diretório de mods do perfil não encontrado.' }

# Read declared mod IDs rather than assuming every installed JAR keeps its download name.
Add-Type -AssemblyName System.IO.Compression.FileSystem
function Get-JarModIds([string]$JarPath) {
    $archive = [IO.Compression.ZipFile]::OpenRead($JarPath)
    try {
        $entry = $archive.GetEntry('META-INF/neoforge.mods.toml')
        if (-not $entry) { $entry = $archive.GetEntry('META-INF/mods.toml') }
        if (-not $entry) { return }
        $reader = [IO.StreamReader]::new($entry.Open())
        try { $text = $reader.ReadToEnd() } finally { $reader.Dispose() }
        foreach ($block in [regex]::Matches($text, '(?ms)^\s*\[\[mods\]\][^\r\n]*\r?\n(.*?)(?=^\s*\[|\z)')) {
            $id = [regex]::Match($block.Groups[1].Value, '(?m)^\s*modId\s*=\s*["\x27]([^"\x27]+)["\x27]')
            if ($id.Success) { $id.Groups[1].Value }
        }
    } finally { $archive.Dispose() }
}

$before = @(Get-ChildItem -LiteralPath $modsRoot -Filter '*.jar' | ForEach-Object {
    [ordered]@{
        name=$_.Name; sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash
        modIds=@(Get-JarModIds $_.FullName)
    }
})
$stagingPath = Join-Path $projectRoot 'build\profile-smoke-staging.json'
$staging = $null
if (Test-Path -LiteralPath $stagingPath) {
    $staging = Get-Content -Raw -LiteralPath $stagingPath | ConvertFrom-Json
}
$compatibility = [ordered]@{
    windDependency=[ordered]@{ status='not-required'; source=$null }
    irisSodium=[ordered]@{ status='not-present'; iris=@(); sodium=@(); replacement=$null }
}

function Stop-Revalidation([string]$Reason) {
    # Preflight failure writes only a workspace report: no profile backup or mod mutation.
    $report = [ordered]@{
        status='REVALIDATION_REQUIRED'; phase='preflight'; reason=$Reason; time=(Get-Date -Format o)
        instance=$instanceRoot; minecraft=$instanceMetadata.gameVersion; loader=$instanceMetadata.baseModLoader.name
        before=$before; installed=@(); replaced=@(); backup=$null; compatibility=$compatibility
    }
    $report | ConvertTo-Json -Depth 9 | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $projectRoot 'docs\INSTALACAO_MINEZINHO.json')
    throw $Reason
}

function Get-VerifiedStagedFile([string]$Name, [string]$Origin, [string]$Url,
                               [string]$Sha256, [string]$PublishedSha512 = '') {
    if (-not $staging) { throw 'Prepare e valide o teste isolado antes de instalar as dependências corrigidas.' }
    $entries = @($staging.files | Where-Object name -eq $Name)
    if ($entries.Count -ne 1) { throw "Metadados de staging ausentes ou duplicados: $Name" }
    $entry = $entries[0]
    if ($entry.origin -ne $Origin -or $entry.downloadUrl -ne $Url -or $entry.sha256 -ne $Sha256) {
        throw "Origem ou SHA256 do staging não corresponde ao arquivo oficial verificado: $Name"
    }
    $source = Join-Path $projectRoot ('build\profile-test-mods\' + $Name)
    if (-not (Test-Path -LiteralPath $source -PathType Leaf)) { throw "Arquivo verificado do staging ausente: $Name" }
    if ((Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash -ne $Sha256) {
        throw "SHA256 do arquivo de staging diferente do esperado: $Name"
    }
    if ($PublishedSha512) {
        if ($entry.publishedSha512 -ne $PublishedSha512 -or $entry.sha512 -ne $PublishedSha512 -or
            (Get-FileHash -LiteralPath $source -Algorithm SHA512).Hash -ne $PublishedSha512) {
            throw "SHA512 diferente do publicado pelo Modrinth: $Name"
        }
    }
    return $source
}

$originalDependencies = @(
    'irons_spellbooks-1.21.1-3.16.3.jar',
    'irons_lib-1.21.1-2.2.0.jar',
    'geckolib-neoforge-1.21.1-4.9.3.jar',
    'curios-neoforge-9.5.1+1.21.1.jar',
    'player-animation-lib-forge-2.0.4+1.21.1.jar',
    'sable-neoforge-1.21.1-2.0.6.jar'
)
$artifactName = 'arcanum_visual_bridge-1.21.1-0.3.1.jar'
$artifactPath = Join-Path $projectRoot ('build\libs\' + $artifactName)
if (-not (Test-Path -LiteralPath $artifactPath)) { throw 'Compile o addon com gradlew.bat build antes de instalar.' }
# All copies are original dependency JARs, with no resource repackaging.
$installSources = @($artifactPath, (Join-Path $projectRoot 'local-mods\ars_nouveau-1.21.1-5.13.3.jar'))
$validationPath = Join-Path $projectRoot 'docs\validation\0.3.1\runtime-manifest.json'
if (-not (Test-Path -LiteralPath $validationPath)) { throw 'A versão 0.3.1 ainda precisa concluir a validação no jogo antes de instalar.' }
$validation = Get-Content -Raw -LiteralPath $validationPath | ConvertFrom-Json
if ($validation.status -ne 'PASS' -or $validation.artifactSha256 -ne (Get-FileHash -LiteralPath $artifactPath -Algorithm SHA256).Hash) {
    throw 'O JAR não corresponde à versão 0.3.1 validada no jogo.'
}
$talentName = 'skilltree-1.21.1-1.0.3-arcanum.4.jar'
$talentSource = Join-Path $projectRoot ('local-optional-mods\' + $talentName)
if (-not (Test-Path -LiteralPath $talentSource) -or $validation.talentSha256 -ne (Get-FileHash -LiteralPath $talentSource -Algorithm SHA256).Hash) {
    throw 'O Passive Skill Tree não corresponde ao port privado validado junto com o addon.'
}
$existingTalents = @($before | Where-Object { $_.modIds -contains 'skilltree' })
$previousTalentHash = '3F98A14E2F855E0116059DC9C0B637F9D395287857612518EB77B007C9AD65DE'
if ($existingTalents.Count -gt 1 -or ($existingTalents.Count -eq 1 -and
    $existingTalents[0].sha256 -notin @($validation.talentSha256, $previousTalentHash))) {
    Stop-Revalidation 'O perfil contém outra versão do Skill Tree. Preserve os dados e revalide essa versão antes de substituir.'
}
$installSources += $talentSource

$windName = 'wind_spellbooks-1.0.5.jar'
$windSha256 = '2B3507ABFA36DF18BD49B289778CE59D1C3E3D9DC10B4E7AAE4CBE0756815D40'
$windUrl = 'https://mediafilez.forgecdn.net/files/8485/822/wind_spellbooks-1.0.5.jar'
$existingWind = @($before | Where-Object { ($_.modIds -contains 'wind_spellbooks') -or $_.name -like 'wind_spellbooks*.jar' })
$hasWindBridge = @($before | Where-Object { ($_.modIds -contains 'ironsable_wind') -or $_.name -like 'ironsable-wind*.jar' }).Count -gt 0
if ($existingWind.Count -gt 1) { Stop-Revalidation 'Há mais de um Wind Spellbooks instalado; revalide o perfil sem criar outra cópia.' }
if ($hasWindBridge -and $existingWind.Count -eq 0) {
    $installSources += Get-VerifiedStagedFile $windName 'CurseForge official 8485822' $windUrl $windSha256
    $compatibility.windDependency.status = 'add-tested-missing-dependency'
    $compatibility.windDependency.source = [ordered]@{ name=$windName; sha256=$windSha256; url=$windUrl }
} elseif ($existingWind.Count -eq 1) {
    $compatibility.windDependency.status = 'existing-preserved'
    $compatibility.windDependency.source = $existingWind[0]
}

# Only the exact observed incompatible pair is eligible for the tested Iris replacement.
# Original Iris hash comes from the read-only Minezinho inventory; Sodium is also anchored
# in profile-smoke-staging.json. The beta's SHA512 is the published Modrinth KduFYu4t hash.
$oldIrisName = 'iris-neoforge-1.8.12+mc1.21.1.jar'
$oldIrisSha256 = '3E3F94D2D5CDCB8145C4385D521974AA2D8669B2CC212351F70CF06488182E83'
$sodiumName = 'sodium-neoforge-0.8.13+mc1.21.1.jar'
$sodiumSha256 = '575D187B15328D7BDDD8A9B1BEE64333C22C14735F5780EC49EAC0CD5503C08D'
$newIrisName = 'iris-neoforge-1.8.14-beta.1+mc1.21.1.jar'
$newIrisSha256 = '60D5F8BF52F25E9986440F4A4270A6BD986D9CFF994510E1108AC1547063B314'
$newIrisSha512 = '33FDDB430E16222902EAC75B8B3D57C381B0F3CC729F3B56C4628DF12CA108F23A0B11E2FEB167923D6D14D1FC7E8EE1A977EC421B19D1951BDCA74C4092B9C5'
$newIrisUrl = 'https://cdn.modrinth.com/data/YL57xq9U/versions/KduFYu4t/iris-neoforge-1.8.14-beta.1%2Bmc1.21.1.jar'
$existingIris = @($before | Where-Object { ($_.modIds -contains 'iris') -or ($_.modIds.Count -eq 0 -and $_.name -like 'iris-*.jar') })
$existingSodium = @($before | Where-Object { ($_.modIds -contains 'sodium') -or ($_.modIds.Count -eq 0 -and $_.name -like 'sodium-*.jar') })
$compatibility.irisSodium.iris = $existingIris
$compatibility.irisSodium.sodium = $existingSodium
$irisToReplace = $null
if ($existingIris.Count -gt 0) {
    if ($existingIris.Count -ne 1 -or $existingSodium.Count -ne 1) {
        $compatibility.irisSodium.status = 'revalidation-required'
        Stop-Revalidation 'O par Iris/Sodium mudou ou está duplicado; os arquivos foram preservados. Revalide o perfil atual antes de instalar.'
    }
    $iris = $existingIris[0]
    $sodium = $existingSodium[0]
    if ($sodium.name -ne $sodiumName -or $sodium.sha256 -ne $sodiumSha256) {
        $compatibility.irisSodium.status = 'revalidation-required'
        Stop-Revalidation 'O Sodium instalado não é o 0.8.13 examinado; o instalador não trocará Iris às cegas. Revalide o novo par.'
    }
    $sodiumStage = @($staging.files | Where-Object name -eq $sodiumName)
    if (-not $staging -or $sodiumStage.Count -ne 1 -or $sodiumStage[0].origin -ne 'profile-original' -or
        $sodiumStage[0].sha256 -ne $sodiumSha256) {
        throw 'O staging não registra o Sodium original cujo par Iris foi testado.'
    }
    if ($iris.name -eq $oldIrisName -and $iris.sha256 -eq $oldIrisSha256) {
        $installSources += Get-VerifiedStagedFile $newIrisName 'Modrinth official KduFYu4t' $newIrisUrl $newIrisSha256 $newIrisSha512
        $irisToReplace = Join-Path $modsRoot $oldIrisName
        $compatibility.irisSodium.status = 'replace-exact-tested-incompatible-pair'
        $compatibility.irisSodium.replacement = [ordered]@{
            name=$newIrisName; sha256=$newIrisSha256; publishedSha512=$newIrisSha512; url=$newIrisUrl
        }
    } elseif ($iris.name -eq $newIrisName -and $iris.sha256 -eq $newIrisSha256) {
        $compatibility.irisSodium.status = 'tested-pair-already-present'
    } else {
        $compatibility.irisSodium.status = 'revalidation-required'
        Stop-Revalidation 'O Iris instalado mudou desde o teste; os arquivos foram preservados. Revalide o novo par Iris/Sodium.'
    }
}

foreach ($dependency in $originalDependencies) {
    if (-not (Test-Path -LiteralPath (Join-Path $modsRoot $dependency))) {
        $installSources += Join-Path $projectRoot ('local-mods\' + $dependency)
    }
}
foreach ($source in $installSources) {
    if (-not (Test-Path -LiteralPath $source)) { throw "Dependência ausente: $source" }
}
$installPlan = @($installSources | ForEach-Object {
    [ordered]@{ source=$_; name=[IO.Path]::GetFileName($_); sha256=(Get-FileHash -LiteralPath $_ -Algorithm SHA256).Hash }
})
# This installer never silently installs duplicate older Ars/bridge versions.
$existingArs = @(Get-ChildItem -LiteralPath $modsRoot -Filter 'ars_nouveau*.jar')
if ($existingArs | Where-Object Name -ne 'ars_nouveau-1.21.1-5.13.3.jar') {
    throw 'Outra versão do Ars já instalada. Atualize de forma explícita antes de instalar a ponte.'
}
$otherBridge = @(Get-ChildItem -LiteralPath $modsRoot -Filter 'arcanum_visual_bridge*.jar' |
    Where-Object Name -ne $artifactName)
$previousTalent = @($existingTalents | Where-Object sha256 -eq $previousTalentHash)

if ($PlanOnly) {
    [ordered]@{
        status='PLAN_ONLY'; instance=$instanceRoot; before=$before; install=$installPlan
        backupBeforeRemoval=@($otherBridge.Name) + @($previousTalent.name) + @($irisToReplace | Where-Object { $_ })
        compatibility=$compatibility
    } | ConvertTo-Json -Depth 9
    return
}

$backupRoot = Join-Path $instanceRoot ('arcanum-backups\' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
New-Item -ItemType Directory -Path $backupRoot -Force | Out-Null
$replaced = @()
foreach ($talent in $previousTalent) {
    $oldPath = Join-Path $modsRoot $talent.name
    $savedPath = Join-Path $backupRoot $talent.name
    Copy-Item -LiteralPath $oldPath -Destination $savedPath
    if ((Get-FileHash -LiteralPath $savedPath -Algorithm SHA256).Hash -ne $previousTalentHash) {
        throw 'O backup do port anterior falhou; original preservado.'
    }
    Remove-Item -LiteralPath $oldPath
    $replaced += $talent.name
}
if ($irisToReplace) {
    $irisBackup = Join-Path $backupRoot $oldIrisName
    Copy-Item -LiteralPath $irisToReplace -Destination $irisBackup
    if ((Get-FileHash -LiteralPath $irisBackup -Algorithm SHA256).Hash -ne $oldIrisSha256) {
        throw 'O backup do Iris original falhou na verificação de integridade; original preservado.'
    }
    # Remove only the single exact file whose verified backup has just been saved.
    Remove-Item -LiteralPath $irisToReplace
    $replaced += $oldIrisName
}
foreach ($olderBridge in $otherBridge) {
    Move-Item -LiteralPath $olderBridge.FullName -Destination (Join-Path $backupRoot $olderBridge.Name)
    $replaced += $olderBridge.Name
}
$installed = @()
foreach ($plan in $installPlan) {
    $source = $plan.source
    $sourceName = $plan.name
    if ((Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash -ne $plan.sha256) {
        throw "O arquivo de origem mudou depois do preflight: $sourceName"
    }
    $destination = Join-Path $modsRoot $sourceName
    if (Test-Path -LiteralPath $destination) {
        if ((Get-FileHash -LiteralPath $source).Hash -eq (Get-FileHash -LiteralPath $destination).Hash) { continue }
        Copy-Item -LiteralPath $destination -Destination (Join-Path $backupRoot $sourceName)
    }
    Copy-Item -LiteralPath $source -Destination $destination
    if ((Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash -ne $plan.sha256) {
        throw "A cópia instalada falhou na verificação SHA256: $sourceName"
    }
    $installed += [ordered]@{ name=$sourceName; sha256=(Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash }
}
$report = [ordered]@{
    status='INSTALLED'; version='0.3.1'; time=(Get-Date -Format o)
    instance=$instanceRoot; minecraft=$instanceMetadata.gameVersion; loader=$instanceMetadata.baseModLoader.name
    before=$before; installed=$installed; replaced=$replaced; backup=$backupRoot
    compatibility=$compatibility; stagingMetadata=$stagingPath; runtimeValidation=$validationPath; sources=$installPlan
}
$report | ConvertTo-Json -Depth 9 | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $backupRoot 'installation.json')
$report | ConvertTo-Json -Depth 9 | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $projectRoot 'docs\INSTALACAO_MINEZINHO.json')
Write-Output "Instalado em $instanceRoot"
$installed | ForEach-Object { Write-Output $_.name }
