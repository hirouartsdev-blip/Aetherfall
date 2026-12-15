$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$artifact = Join-Path $projectRoot 'build/libs/arcanum_visual_bridge-1.21.1-0.3.1.jar'
$talent = Join-Path $projectRoot 'local-optional-mods/skilltree-1.21.1-1.0.3-arcanum.4.jar'
$destination = Join-Path $projectRoot 'docs/validation/0.3.1'
$runtime = Join-Path $projectRoot 'runs/visual-smoke'
$artifactTime = (Get-Item -LiteralPath $artifact).LastWriteTimeUtc
foreach ($source in Get-ChildItem -LiteralPath (Join-Path $projectRoot 'src/main') -Recurse -File) {
    if ($source.LastWriteTimeUtc -gt $artifactTime) { throw "Production source newer than final artifact: $($source.FullName)" }
}
$specifications = @(
    @{name='elemental-plain'; report='elemental-smoke-plain-report.json'; log='elemental-plain-031-final.log'},
    @{name='elemental-shader'; report='elemental-smoke-shader-report.json'; log='elemental-shader-031-final.log'},
    @{name='progression'; report='progression-smoke-report.json'; log='progression-031-final.log'},
    @{name='sustained'; report='sustained-smoke-report.json'; log='sustained-031-final.log'},
    @{name='wind'; report='wind-smoke-report.json'; log='wind-031-final.log'},
    @{name='temporal'; report='temporal-smoke-report.json'; log='temporal-031-final.log'},
    @{name='tornado'; report='tornado-smoke-report.json'; log='tornado-031-final.log'}
)
$reports = [ordered]@{}
foreach ($spec in $specifications) {
    $path = Join-Path $runtime $spec.report
    $report = Get-Content -Raw -LiteralPath $path | ConvertFrom-Json
    if ($report.status -ne 'PASS' -or @($report.failures).Count -ne 0) { throw "Native $($spec.name) did not pass." }
    if ([DateTimeOffset]::Parse($report.time).UtcDateTime -lt $artifactTime) { throw "Native $($spec.name) predates final production artifact." }
    if (-not (Test-Path -LiteralPath (Join-Path $projectRoot ('build/' + $spec.log)))) { throw "Missing native log: $($spec.log)" }
    $reports[$spec.name] = $report
}
foreach ($mode in @('elemental-plain','elemental-shader')) {
    if (@($reports[$mode].cases).Count -ne 19) { throw "Expected nineteen native visual cases in $mode" }
}
if (-not $reports['elemental-shader'].environment.shaderActive -or $reports['elemental-shader'].environment.shaderFallback
    -or -not $reports['elemental-shader'].environment.colorwheelCompatible) { throw 'Native visual BSL pipeline did not pass.' }
if ($reports['progression'].observations.nativeArcanumNodes -ne 301 -or $reports['progression'].observations.nativeSeparateTrees -ne 19) {
    throw 'Native progression did not load the expanded graph.'
}
if (@($reports['wind'].cases).Count -ne 5 -or -not $reports['wind'].initialTiltFixtureEnabled) { throw 'Five wind cases with native inclined Sable fixture required.' }
$units = @(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'build/test-results/test') -Filter 'TEST-*.xml' | ForEach-Object {
    [xml]$xml = Get-Content -Raw -LiteralPath $_.FullName
    [ordered]@{suite=$xml.testsuite.name; tests=[int]$xml.testsuite.tests; failures=[int]$xml.testsuite.failures; errors=[int]$xml.testsuite.errors}
})
$testCount = ($units | Measure-Object -Property tests -Sum).Sum
if ($testCount -ne 35 -or ($units | Where-Object { $_.failures -ne 0 -or $_.errors -ne 0 })) { throw 'Final unit tests did not pass.' }
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::OpenRead($artifact)
$foreign = @(); $classCount = 0
try {
    foreach ($entry in $zip.Entries) {
        if ($entry.FullName -match '^assets/(irons_spellbooks|chronomancy|ars_nouveau)/|/smoke/') { $foreign += $entry.FullName }
        if ($entry.FullName -notlike '*.class') { continue }
        $compiled = Join-Path $projectRoot ('build/classes/java/main/' + $entry.FullName)
        if (-not (Test-Path -LiteralPath $compiled)) { throw "Missing compiled production class $($entry.FullName)" }
        $stream = $entry.Open()
        try { $sha = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($stream)) } finally { $stream.Dispose() }
        if ($sha -ne (Get-FileHash -LiteralPath $compiled -Algorithm SHA256).Hash) { throw "Native compiled class differs from artifact: $($entry.FullName)" }
        $classCount++
    }
} finally { $zip.Dispose() }
if ($foreign.Count) { throw 'Production artifact contains a foreign resource or smoke class.' }
New-Item -ItemType Directory -Path $destination -Force | Out-Null
foreach ($spec in $specifications) {
    $folder = Join-Path $destination $spec.name
    New-Item -ItemType Directory -Path $folder -Force | Out-Null
    Copy-Item -LiteralPath (Join-Path $runtime $spec.report) -Destination (Join-Path $folder 'report.json')
    Copy-Item -LiteralPath (Join-Path $projectRoot ('build/' + $spec.log)) -Destination (Join-Path $folder 'runtime.log')
    $report = $reports[$spec.name]
    $names = switch ($spec.name) {
        'elemental-plain' { @(Get-ChildItem -LiteralPath (Join-Path $runtime 'screenshots') -Filter ($report.capturePrefix + '*.png') | Select-Object -ExpandProperty Name) }
        'elemental-shader' { @(Get-ChildItem -LiteralPath (Join-Path $runtime 'screenshots') -Filter ($report.capturePrefix + '*.png') | Select-Object -ExpandProperty Name) }
        'progression' { @('arcanum-debug-panel.png','arcanum-debug-mana-panel.png','arcanum-19-tree-selection.png','arcanum-native-talents.png','mana-spirit-normal.png','mana-spirit-reveal.png','mana-spirit-owner-facing.png','mana-spirit-debug-green.png') }
        'sustained' { @('sustained-wind-ward.png') }
        'wind' { @('wind-aboard_recoil.png','wind-external_pressure.png','wind-living_entity.png','wind-native_pursuit.png','wind-heavy_native_pursuit.png') }
        'temporal' { @('temporal-stasis.png') }
        'tornado' { @('tornado-native-ars.png') }
    }
    foreach ($name in $names) {
        $capture = Join-Path $runtime ('screenshots/' + $name)
        if ((Get-Item -LiteralPath $capture).LastWriteTimeUtc -lt $artifactTime) { throw "Native screenshot predates final artifact: $name" }
        Copy-Item -LiteralPath $capture -Destination (Join-Path $folder $name)
    }
}
Copy-Item -LiteralPath (Join-Path $projectRoot 'build/build-031-final.log') -Destination (Join-Path $destination 'build.log')
$manifest = [ordered]@{
    status='PASS'; version='0.3.1'; time=(Get-Date -Format o); minecraft='1.21.1'; neoForge='21.1.257'
    artifactSha256=(Get-FileHash -LiteralPath $artifact -Algorithm SHA256).Hash
    talentSha256=(Get-FileHash -LiteralPath $talent -Algorithm SHA256).Hash
    testCount=$testCount; unitTests=$units; compiledProductionClassesMatchingArtifact=$classCount
    foreignResourceEntries=$foreign; nativeReports=@($specifications | ForEach-Object { $_.name + '/report.json' })
    nativeArcanumTalentNodes=301; nativeSeparateTrees=19; visualCasesPerMode=19
    testedShader='BSL_v10.1.1 + Clrwl_1.0.5.zip'; clientManaHud='Ars; Iron native config Never from previous stage'
    limits=@('Integrated Minecraft client/server; administrative FakePlayers do not certify multiple remote clients.',
        'Chronomancy native path tested with the installed exact JAR; absent-mod fallback and every temporal immunity not tested.',
        'All-shader compatibility, every mod projectile and universal performance not claimed.',
        'Advanced spell parameter editor, continuous lasers, new grimoires and elemental hurricanes remain future stages.')
}
$manifest | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath (Join-Path $destination 'runtime-manifest.json') -Encoding utf8
$manifest | Select-Object status,version,artifactSha256,talentSha256,testCount,compiledProductionClassesMatchingArtifact | ConvertTo-Json
