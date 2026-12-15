param(
    [string]$Instance = 'C:\Users\Alan\curseforge\minecraft\Instances\Minezinho',
    [string]$Manifest = 'docs\validation\set01-preview\preview-manifest.json',
    [switch]$PlanOnly,
    [switch]$ShowSourceFingerprint
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 3
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$previewScope = 'Set01 preview: Esmagar and Furacão de Fogo only; no full-modpack, shader or multiplayer approval.'
Add-Type -AssemblyName System.IO.Compression.FileSystem

function Assert-Within([string]$Path, [string]$Root) {
    $full = [IO.Path]::GetFullPath($Path)
    $prefix = [IO.Path]::GetFullPath($Root).TrimEnd('\', '/') + [IO.Path]::DirectorySeparatorChar
    if (-not $full.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase)) {
        throw "Caminho fora do diretório autorizado: $full"
    }
    # Reparse points could redirect an otherwise valid path into another directory.
    $ancestor = $full
    while ($ancestor -and $ancestor.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase)) {
        if (Test-Path -LiteralPath $ancestor) {
            if ((Get-Item -LiteralPath $ancestor).Attributes -band [IO.FileAttributes]::ReparsePoint) {
                throw "Caminho redirecionado não permitido: $ancestor"
            }
        }
        $ancestor = Split-Path -Parent $ancestor
    }
    return $full
}

function Resolve-ProjectFile([string]$Path) {
    if ([string]::IsNullOrWhiteSpace($Path)) { throw 'Caminho de evidência ausente.' }
    $full = if ([IO.Path]::IsPathRooted($Path)) { $Path } else { Join-Path $projectRoot $Path }
    $full = Assert-Within $full $projectRoot
    if (-not (Test-Path -LiteralPath $full -PathType Leaf)) { throw "Arquivo ausente: $full" }
    return $full
}

function Assert-Hash([string]$Path, [string]$Expected) {
    if ($Expected -notmatch '^[A-Fa-f0-9]{64}$') { throw "SHA256 ausente ou inválido: $Path" }
    $actual = (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash
    if ($actual -ne $Expected) { throw "SHA256 diferente do validado: $Path" }
    return $actual
}

function Get-SourceFingerprint {
    $sourceRoot = Join-Path $projectRoot 'src\main'
    $files = @(Get-ChildItem -LiteralPath $sourceRoot -File -Recurse)
    $files += Get-Item -LiteralPath (Join-Path $projectRoot 'build.gradle'), (Join-Path $projectRoot 'gradle.properties')
    $rows = [Collections.Generic.List[string]]::new()
    foreach ($file in $files) {
        $null = Assert-Within $file.FullName $projectRoot
        $relative = $file.FullName.Substring($projectRoot.Length + 1).Replace('\', '/')
        $rows.Add($relative + ':' + (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash)
    }
    $rows.Sort([StringComparer]::Ordinal)
    $hash = [Security.Cryptography.SHA256]::Create()
    try {
        $bytes = [Text.Encoding]::UTF8.GetBytes(($rows -join "`n") + "`n")
        return [BitConverter]::ToString($hash.ComputeHash($bytes)).Replace('-', '')
    } finally { $hash.Dispose() }
}

if ($ShowSourceFingerprint) {
    [ordered]@{ algorithm='sha256-path-sha256-v1'; sha256=(Get-SourceFingerprint) } | ConvertTo-Json
    return
}

function Get-JarModIds([string]$Path) {
    $archive = [IO.Compression.ZipFile]::OpenRead($Path)
    try {
        $entry = $archive.GetEntry('META-INF/neoforge.mods.toml')
        if (-not $entry) { $entry = $archive.GetEntry('META-INF/mods.toml') }
        if (-not $entry) { return }
        $reader = [IO.StreamReader]::new($entry.Open())
        try { $contents = $reader.ReadToEnd() } finally { $reader.Dispose() }
        foreach ($block in [regex]::Matches($contents, '(?ms)^\s*\[\[mods\]\][^\r\n]*\r?\n(.*?)(?=^\s*\[|\z)')) {
            $id = [regex]::Match($block.Groups[1].Value, '(?m)^\s*modId\s*=\s*["\x27]([^"\x27]+)["\x27]')
            if ($id.Success) { $id.Groups[1].Value }
        }
    } finally { $archive.Dispose() }
}

function Assert-CompiledJar([string]$Path) {
    $archive = [IO.Compression.ZipFile]::OpenRead($Path)
    $checkedClasses = 0
    try {
        foreach ($directory in @('build\classes\java\main', 'build\resources\main')) {
            $base = Join-Path $projectRoot $directory
            if (-not (Test-Path -LiteralPath $base -PathType Container)) { throw "Saída compilada ausente: $base" }
            foreach ($file in Get-ChildItem -LiteralPath $base -File -Recurse) {
                $null = Assert-Within $file.FullName $projectRoot
                $relative = $file.FullName.Substring($base.Length + 1).Replace('\', '/')
                $entry = $archive.GetEntry($relative)
                if (-not $entry) { throw "O JAR não contém a saída compilada: $relative" }
                $stream = $entry.Open()
                $hasher = [Security.Cryptography.SHA256]::Create()
                try { $entryHash = [BitConverter]::ToString($hasher.ComputeHash($stream)).Replace('-', '') }
                finally { $hasher.Dispose(); $stream.Dispose() }
                if ($entryHash -ne (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash) {
                    throw "O JAR difere das classes/recursos usados no teste: $relative"
                }
                if ($relative.EndsWith('.class', [StringComparison]::Ordinal)) { $checkedClasses++ }
            }
        }
        $jarClasses = @($archive.Entries | Where-Object FullName -Like '*.class')
        if ($checkedClasses -eq 0 -or $jarClasses.Count -ne $checkedClasses) {
            throw 'O conjunto de classes do JAR difere da saída principal compilada.'
        }
    } finally { $archive.Dispose() }
}

function Read-Evidence($Entry, [string]$Label, [string]$ArtifactSha) {
    if ($null -eq $Entry -or $Entry.testedArtifactSha256 -ne $ArtifactSha) {
        throw "A evidência $Label não está vinculada ao JAR deste preview."
    }
    $path = Resolve-ProjectFile $Entry.path
    $null = Assert-Hash $path $Entry.sha256
    $report = Get-Content -Raw -LiteralPath $path | ConvertFrom-Json
    if ($report.status -ne 'PASS') { throw "A evidência $Label não passou: $path" }
    if ($report.PSObject.Properties.Name -contains 'failures' -and @($report.failures).Count -gt 0) {
        throw "A evidência $Label contém falhas."
    }
    if ($report.PSObject.Properties.Name -contains 'failure' -and $report.failure) {
        throw "A evidência $Label contém uma falha."
    }
    return $report
}

function Get-ModInventory([string]$Directory) {
    foreach ($file in Get-ChildItem -LiteralPath $Directory -File -Filter '*.jar' | Sort-Object Name) {
        $null = Assert-Within $file.FullName $Directory
        [ordered]@{ name=$file.Name; sha256=(Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash;
            modIds=@(Get-JarModIds $file.FullName) }
    }
}

function Get-GameProcessState {
    $java = @(Get-Process -Name java, javaw -ErrorAction SilentlyContinue)
    if ($java.Count -eq 0) { return [ordered]@{ safe=$true; reason='Nenhum processo Java ativo.' } }
    try {
        $processes = @(Get-CimInstance Win32_Process -ErrorAction Stop | Where-Object { $_.Name -in @('java.exe','javaw.exe') })
        foreach ($process in $processes) {
            if ([string]::IsNullOrWhiteSpace($process.CommandLine) -or
                $process.CommandLine -match '(?i)minecraft|neoforge|modlauncher|fabric|--gameDir') {
                return [ordered]@{ safe=$false; reason='Há um cliente Minecraft ativo ou um processo Java cuja finalidade não pôde ser confirmada.' }
            }
        }
        return [ordered]@{ safe=$true; reason='Processos Java identificados; nenhum cliente Minecraft ativo.' }
    } catch {
        return [ordered]@{ safe=$false; reason='Há Java ativo e o sistema não permitiu verificar sua linha de comando. Feche os clientes Minecraft antes de instalar.' }
    }
}

$manifestPath = Resolve-ProjectFile $Manifest
$manifestHash = (Get-FileHash -LiteralPath $manifestPath -Algorithm SHA256).Hash
$validation = Get-Content -Raw -LiteralPath $manifestPath | ConvertFrom-Json
if ($validation.status -ne 'PASS' -or $validation.PSObject.Properties.Name -notcontains 'schemaVersion' -or
    $validation.schemaVersion -ne 1 -or $validation.kind -ne 'arcanum-set01-preview') {
    throw 'Este instalador exige um manifesto PASS específico do preview Set01 (schemaVersion 1).'
}
if ($validation.sourceSnapshot.algorithm -ne 'sha256-path-sha256-v1' -or
    $validation.sourceSnapshot.sha256 -ne (Get-SourceFingerprint)) {
    throw 'As fontes/recursos atuais diferem do conjunto validado neste preview.'
}
$artifactPath = Resolve-ProjectFile $validation.artifact.path
$artifactName = [IO.Path]::GetFileName($artifactPath)
if ($artifactName -notlike 'arcanum_visual_bridge*.jar') { throw 'O artefato do preview precisa ser o JAR do Arcanum.' }
$artifactSha = Assert-Hash $artifactPath $validation.artifact.sha256
$artifactIds = @(Get-JarModIds $artifactPath)
if ($artifactIds.Count -ne 1 -or $artifactIds[0] -ne 'arcanum_visual_bridge') { throw 'O artefato deve conter somente o mod Arcanum Visual Bridge.' }
Assert-CompiledJar $artifactPath

$unitEvidence = @($validation.evidence.unitTests)
$unitDirectory = Join-Path $projectRoot 'build\test-results\test'
$currentTests = @(Get-ChildItem -LiteralPath $unitDirectory -File -Filter 'TEST-*.xml')
if ($unitEvidence.Count -eq 0 -or $unitEvidence.Count -ne $currentTests.Count) { throw 'O manifesto deve incluir todos os relatórios JUnit atuais.' }
$seenTests = @{}
$testCount = 0
$executedTestCount = 0
foreach ($entry in $unitEvidence) {
    if ($entry.testedArtifactSha256 -ne $artifactSha) { throw 'Os testes de unidade não estão vinculados ao JAR do preview.' }
    $path = Resolve-ProjectFile $entry.path
    $null = Assert-Within $path $unitDirectory
    if ($seenTests.ContainsKey($path)) { throw 'Relatório JUnit duplicado no manifesto.' }
    $seenTests[$path] = $true
    $null = Assert-Hash $path $entry.sha256
    [xml]$suite = Get-Content -Raw -LiteralPath $path
    if ($null -eq $suite.testsuite -or [int]$suite.testsuite.failures -ne 0 -or [int]$suite.testsuite.errors -ne 0) {
        throw "Testes de unidade incompletos ou com falha: $path"
    }
    $testCount += [int]$suite.testsuite.tests
    $executedTestCount += [int]$suite.testsuite.tests - [int]$suite.testsuite.skipped
}
foreach ($file in $currentTests) { if (-not $seenTests.ContainsKey($file.FullName)) { throw 'Há relatório JUnit atual omitido do manifesto.' } }
if ($executedTestCount -le 0) { throw 'Nenhum teste de unidade executado.' }

$crush = Read-Evidence $validation.evidence.crushGameplay 'CrushGameplaySmoke' $artifactSha
$hit = $crush.observations.primaryImpact
$escape = $crush.observations.escape
if ($crush.observations.manaChargedOncePerArsCast -ne $true -or $hit.arsDamageEvents -ne 1 -or
    $hit.serverAnvilImpactSounds -ne 1 -or (@($hit.clientPhases) -join ',') -ne 'MARK,FALL,IMPACT' -or
    $escape.arsDamageEvents -ne 0 -or $escape.healthAfter -ne $escape.healthBefore -or
    $escape.totalServerAnvilImpactSounds -ne 1 -or (@($escape.clientPhases) -join ',') -ne 'MARK,CANCEL') {
    throw 'O smoke real de Esmagar não comprova dano/mana/som únicos e cancelamento ao escapar.'
}
$hurricane = Read-Evidence $validation.evidence.hurricaneFireGameplay 'HurricaneFireGameplaySmoke' $artifactSha
$field = $hurricane.observations.hybridField
$absorption = $hurricane.observations.fireAbsorption
if ($field.maximumRadius -le $field.initialRadius -or $field.horizontalTravel -le 0 -or
    $field.targetMaximumFireTicks -le 0 -or $field.clientFireLayerOnSameId -ne $true -or
    $absorption.projectileDiscardedIntoField -ne $true -or $absorption.singleFieldDuringAbsorption -ne $true -or
    $absorption.clientFireLayerOnOriginalId -ne $true) {
    throw 'O smoke real de Furacão não comprova crescimento, avanço, fogo e absorção no mesmo campo.'
}
$visual = Read-Evidence $validation.evidence.visual 'CrushVisualSmoke' $artifactSha
if ($validation.evidence.visual.coordinatorApproved -ne $true -or $validation.evidence.visual.approvedBy -ne 'root') {
    throw 'As imagens deste preview ainda precisam da revisão explícita do coordenador.'
}
$screenshots = @($validation.evidence.visual.screenshots)
foreach ($key in @('crushMark','crushFall','crushImpact','fireHurricaneClose')) {
    $images = @($screenshots | Where-Object key -EQ $key)
    if ($images.Count -ne 1) { throw "Captura visual ausente/duplicada: $key" }
    $null = Assert-Hash (Resolve-ProjectFile $images[0].path) $images[0].sha256
}

$instanceRoot = [IO.Path]::GetFullPath($Instance).TrimEnd('\', '/')
if (-not (Test-Path -LiteralPath $instanceRoot -PathType Container)) { throw 'Perfil CurseForge não encontrado.' }
if ((Get-Item -LiteralPath $instanceRoot).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'O perfil não pode ser um caminho redirecionado.' }
$metadataPath = Assert-Within (Join-Path $instanceRoot 'minecraftinstance.json') $instanceRoot
$metadata = Get-Content -Raw -LiteralPath $metadataPath | ConvertFrom-Json
if ($metadata.gameVersion -ne '1.21.1' -or $validation.runtime.minecraft -ne '1.21.1' -or
    $metadata.baseModLoader.name -ne ('neoforge-' + $validation.runtime.neoforge)) {
    throw 'O perfil deve usar Minecraft 1.21.1 e a mesma versão NeoForge validada no preview.'
}
$modsRoot = Assert-Within (Join-Path $instanceRoot 'mods') $instanceRoot
if (-not (Test-Path -LiteralPath $modsRoot -PathType Container)) { throw 'Diretório de mods do perfil não encontrado.' }
$before = @(Get-ModInventory $modsRoot)
foreach ($required in @('ars_nouveau','irons_spellbooks')) {
    if (@($validation.dependencies | Where-Object modId -EQ $required).Count -ne 1) { throw "Dependência testada não declarada: $required" }
}
$seenDependencies = @{}
foreach ($dependency in $validation.dependencies) {
    if ($seenDependencies.ContainsKey($dependency.modId)) { throw 'Dependência duplicada no manifesto.' }
    $seenDependencies[$dependency.modId] = $true
    $matches = @($before | Where-Object { $_.modIds -contains $dependency.modId })
    if ($matches.Count -ne 1 -or $matches[0].sha256 -ne $dependency.sha256) {
        throw "O perfil difere da dependência testada ($($dependency.modId)); o preview não substitui outros mods."
    }
}
$oldAddons = @($before | Where-Object { $_.modIds -contains 'arcanum_visual_bridge' -or $_.name -like 'arcanum_visual_bridge*.jar' })
foreach ($old in $oldAddons) {
    if ($old.modIds.Count -ne 1 -or $old.modIds[0] -ne 'arcanum_visual_bridge') {
        throw "Arquivo ambíguo; não será removido automaticamente: $($old.name)"
    }
}
$destination = Assert-Within (Join-Path $modsRoot $artifactName) $modsRoot
$processState = Get-GameProcessState
$plan = [ordered]@{ status='PLAN_ONLY'; scope=$previewScope; instance=$instanceRoot;
    artifact=[ordered]@{ source=$artifactPath; name=$artifactName; sha256=$artifactSha };
    sourceSnapshot=$validation.sourceSnapshot; manifest=[ordered]@{ path=$manifestPath; sha256=$manifestHash };
    unitTestCount=$testCount; executedUnitTestCount=$executedTestCount;
    dependencies=$validation.dependencies; replacement=@($oldAddons);
    processState=$processState; before=$before }
if ($PlanOnly) { $plan | ConvertTo-Json -Depth 9; return }
if (-not $processState.safe) { throw $processState.reason }

# No profile mutation occurs before all evidence, dependencies and process checks pass.
$backupRoot = Assert-Within (Join-Path $instanceRoot ('arcanum-backups\set01-preview-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))) $instanceRoot
$pending = Assert-Within (Join-Path $modsRoot ($artifactName + '.preview-pending-' + [Guid]::NewGuid().ToString('N'))) $modsRoot
$removed = [Collections.Generic.List[object]]::new()
$placed = $false
$startedReplacing = $false
New-Item -ItemType Directory -Path $backupRoot | Out-Null
try {
    foreach ($old in $oldAddons) {
        $source = Assert-Within (Join-Path $modsRoot $old.name) $modsRoot
        $null = Assert-Hash $source $old.sha256
        $saved = Assert-Within (Join-Path $backupRoot $old.name) $backupRoot
        Copy-Item -LiteralPath $source -Destination $saved
        $null = Assert-Hash $saved $old.sha256
    }
    $plan.status = 'BACKED_UP'
    $plan | ConvertTo-Json -Depth 9 | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $backupRoot 'installation.json')
    $null = Assert-Hash $artifactPath $artifactSha
    $null = Assert-Hash $manifestPath $manifestHash
    if ($validation.sourceSnapshot.sha256 -ne (Get-SourceFingerprint)) {
        throw 'As fontes/recursos mudaram após o preflight; nenhum addon foi substituído.'
    }
    Copy-Item -LiteralPath $artifactPath -Destination $pending
    $null = Assert-Hash $pending $artifactSha
    $latest = @(Get-ModInventory $modsRoot)
    if (($latest | ConvertTo-Json -Depth 6 -Compress) -ne ($before | ConvertTo-Json -Depth 6 -Compress)) {
        throw 'A lista de mods mudou após o preflight; nenhum addon foi substituído.'
    }
    $processState = Get-GameProcessState
    if (-not $processState.safe) { throw $processState.reason }
    $startedReplacing = $true
    foreach ($old in $oldAddons) {
        $oldPath = Assert-Within (Join-Path $modsRoot $old.name) $modsRoot
        $null = Assert-Hash $oldPath $old.sha256
        Remove-Item -LiteralPath $oldPath
        $removed.Add($old)
    }
    Move-Item -LiteralPath $pending -Destination $destination
    $placed = $true
    $null = Assert-Hash $destination $artifactSha
    $after = @(Get-ModInventory $modsRoot)
    foreach ($original in $before | Where-Object { $_.modIds -notcontains 'arcanum_visual_bridge' }) {
        $preserved = @($after | Where-Object name -EQ $original.name)
        if ($preserved.Count -ne 1 -or $preserved[0].sha256 -ne $original.sha256) { throw "Outro mod mudou durante a instalação: $($original.name)" }
    }
    $plan.status = 'INSTALLED_PREVIEW'
    $plan['backup'] = $backupRoot
    $plan['after'] = $after
    $plan['time'] = Get-Date -Format o
    $plan | ConvertTo-Json -Depth 9 | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $backupRoot 'installation.json')
    Write-Output "Preview Set01 instalado: $destination"
    Write-Output "Backup verificado: $backupRoot"
    Write-Output $previewScope
} catch {
    $installError = $_
    $rollbackErrors = [Collections.Generic.List[string]]::new()
    if ($placed -and (Test-Path -LiteralPath $destination)) {
        try { $null = Assert-Hash $destination $artifactSha; Remove-Item -LiteralPath $destination }
        catch { $rollbackErrors.Add($_.Exception.Message) }
    }
    if ($startedReplacing) {
        foreach ($old in $removed) {
            try {
                $saved = Assert-Within (Join-Path $backupRoot $old.name) $backupRoot
                $original = Assert-Within (Join-Path $modsRoot $old.name) $modsRoot
                $null = Assert-Hash $saved $old.sha256
                if (Test-Path -LiteralPath $original) {
                    $null = Assert-Hash $original $old.sha256
                } else { Copy-Item -LiteralPath $saved -Destination $original }
                $null = Assert-Hash $original $old.sha256
            } catch { $rollbackErrors.Add($_.Exception.Message) }
        }
    }
    $failureReport = [ordered]@{ status=$(if($rollbackErrors.Count){'ROLLBACK_INCOMPLETE'}else{'FAILED_ADDON_RESTORED'});
        scope=$previewScope; error=$installError.Exception.Message; rollbackErrors=@($rollbackErrors);
        instance=$instanceRoot; backup=$backupRoot; manifestSha256=$manifestHash }
    $failureReport | ConvertTo-Json -Depth 9 | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $backupRoot 'installation-failure.json')
    if ($rollbackErrors.Count) { throw "Instalação falhou; restauração requer revisão. Backup: $backupRoot. $($rollbackErrors -join '; ')" }
    throw $installError
} finally {
    if (Test-Path -LiteralPath $pending) { Remove-Item -LiteralPath $pending }
}
