param(
    [string]$Original = 'D:\ALTERAÇÕES DE MODS\IceAndFire-CE-1.21.1_Hiro_ImmersiveAI_PORT\IceAndFire-CE-1.21.1-arch-old'
)
$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$originalRoot = [IO.Path]::GetFullPath($Original)
$docsRoot = Join-Path $projectRoot 'docs'
$baseline = @(Get-Content -Raw -LiteralPath (Join-Path $docsRoot 'ORIGINAL_SHA256.json') | ConvertFrom-Json)
$known = @{}
$changed = [Collections.Generic.List[object]]::new()
$originalChanges = [Collections.Generic.List[string]]::new()
$patch = [Text.StringBuilder]::new()
$utf8 = [Text.UTF8Encoding]::new($false)
foreach ($entry in $baseline) {
    $relative = $entry.Path.Replace('\', '/')
    $known[$relative] = $true
    $originalFile = Join-Path $originalRoot $entry.Path
    if (-not (Test-Path -LiteralPath $originalFile -PathType Leaf) -or (Get-FileHash -LiteralPath $originalFile -Algorithm SHA256).Hash -ne $entry.SHA256) {
        $originalChanges.Add($entry.Path)
    }
    $file = Join-Path $projectRoot $entry.Path
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) { throw "Arquivo da cópia ausente: $($entry.Path)" }
    $hash = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash
    if ($hash -eq $entry.SHA256) { continue }
    $changed.Add([pscustomobject]@{ Path=$relative; Kind='MODIFIED'; BeforeSHA256=$entry.SHA256; AfterSHA256=$hash })
    $diff = @(& git -c core.quotepath=false -c core.autocrlf=false diff --no-index --no-color --unified=3 -- $originalFile $file 2>$null)
    $hunk = -1
    for ($i=0; $i -lt $diff.Count; $i++) { if ($diff[$i].StartsWith('@@ ')) { $hunk=$i; break } }
    if ($hunk -lt 0) { throw "Não foi possível gerar diff de texto: $($entry.Path)" }
    [void]$patch.AppendLine("diff --git a/$relative b/$relative")
    [void]$patch.AppendLine("--- a/$relative")
    [void]$patch.AppendLine("+++ b/$relative")
    for ($i=$hunk; $i -lt $diff.Count; $i++) { [void]$patch.AppendLine($diff[$i]) }
}
foreach ($sourceSet in @('common/src', 'fabric/src', 'neoforge/src')) {
    $sourceRoot = Join-Path $projectRoot $sourceSet
    foreach ($file in Get-ChildItem -LiteralPath $sourceRoot -Recurse -File) {
        $relative = $file.FullName.Substring($projectRoot.Length + 1).Replace('\', '/')
        if ($known.ContainsKey($relative)) { continue }
        $changed.Add([pscustomobject]@{ Path=$relative; Kind='ADDED'; BeforeSHA256=$null; AfterSHA256=(Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash })
        $lines = [IO.File]::ReadAllLines($file.FullName)
        [void]$patch.AppendLine("diff --git a/$relative b/$relative")
        [void]$patch.AppendLine('new file mode 100644')
        [void]$patch.AppendLine('--- /dev/null')
        [void]$patch.AppendLine("+++ b/$relative")
        [void]$patch.AppendLine("@@ -0,0 +1,$($lines.Length) @@")
        foreach ($line in $lines) { [void]$patch.AppendLine('+' + $line) }
    }
}
[IO.File]::WriteAllText((Join-Path $docsRoot 'HIRO_OPTIMIZED_CHANGES.patch'), $patch.ToString().Replace("`r`n", "`n"), $utf8)
[IO.File]::WriteAllText((Join-Path $docsRoot 'ALL_CHANGED_FILES.json'), (ConvertTo-Json -InputObject @($changed | Sort-Object Path) -Depth 5), $utf8)
$preservation = [ordered]@{ VerifiedFiles=$baseline.Count; ChangedOriginalFiles=@($originalChanges); OriginalPreserved=($originalChanges.Count -eq 0); Time=(Get-Date -Format o) }
[IO.File]::WriteAllText((Join-Path $docsRoot 'ORIGINAL_PRESERVATION_CHECK.json'), ($preservation | ConvertTo-Json -Depth 4), $utf8)
if ($originalChanges.Count -gt 0) { throw 'O original difere do manifesto inicial; consulte ORIGINAL_PRESERVATION_CHECK.json.' }
Write-Output "Original preservado: $($baseline.Count) arquivos. Patch completo: $($changed.Count) arquivos, incluindo novos fontes."
