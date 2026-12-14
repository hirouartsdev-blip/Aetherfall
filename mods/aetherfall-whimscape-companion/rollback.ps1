$ErrorActionPreference = 'Stop'
if (@(Get-CimInstance Win32_Process | Where-Object { $_.Name -match '^javaw?\.exe$' }).Count -ne 0) { throw 'Feche o Minecraft antes de reverter.' }
$receiptPath = Join-Path $PSScriptRoot 'receipt.json'
if (-not (Test-Path -LiteralPath $receiptPath)) { throw 'Execute a copia de rollback.ps1 da pasta de backup.' }
$receipt = Get-Content -LiteralPath $receiptPath -Raw -Encoding UTF8 | ConvertFrom-Json
$profilePath = [IO.Path]::GetFullPath($receipt.profile)
$packsPath = [IO.Path]::GetFullPath((Join-Path $profilePath 'resourcepacks'))
foreach ($entry in $receipt.installed) {
    $targetPath = [IO.Path]::GetFullPath($entry.path)
    if ([IO.Path]::GetDirectoryName($targetPath) -ne $packsPath) { throw 'Caminho fora da pasta de resourcepacks.' }
    if ((Test-Path -LiteralPath $targetPath) -and ((Get-FileHash -LiteralPath $targetPath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $entry.sha256)) { throw "Pacote alterado desde a instalacao: $($entry.name)" }
}
$optionsPath = Join-Path $profilePath 'options.txt'
$text = [IO.File]::ReadAllText($optionsPath)
$match = [regex]::Match($text, '(?m)^resourcePacks:(\[[^\r\n]*\])')
if (-not $match.Success) { throw 'Selecao resourcePacks nao encontrada.' }
$selected = @($match.Groups[1].Value | ConvertFrom-Json)
$added = @($receipt.installed | ForEach-Object { 'file/' + $_.name })
$kept = @($selected | Where-Object { $_ -notin $added })
$newLine = 'resourcePacks:' + (ConvertTo-Json -InputObject $kept -Compress)
$updated = $text.Substring(0,$match.Index) + $newLine + $text.Substring($match.Index+$match.Length)
[IO.File]::WriteAllText($optionsPath,$updated,[Text.UTF8Encoding]::new($false))
foreach ($entry in $receipt.installed) { if (Test-Path -LiteralPath $entry.path) { Remove-Item -LiteralPath $entry.path } }
Write-Output 'Complementos desta instalacao removidos. As demais selecoes foram preservadas.'
