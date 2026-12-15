$ErrorActionPreference = 'Stop'
$receiptFile = Join-Path $PSScriptRoot 'installation.json'
if (-not (Test-Path -LiteralPath $receiptFile)) {
    $receiptFile = Join-Path ([IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\delivery'))) 'installation.json'
}
$receipt = Get-Content -LiteralPath $receiptFile -Raw | ConvertFrom-Json
$running = @(Get-CimInstance Win32_Process | Where-Object {
    ($_.Name -in @('java.exe','javaw.exe')) -and
    ($_.CommandLine -notmatch 'GradleDaemon|GradleWorkerMain|jdt\.ls|javap') -and
    ($_.CommandLine -match 'cpw\.mods\.bootstraplauncher\.BootstrapLauncher|net\.minecraft\.client\.main\.Main|net\.neoforged\.devlaunch\.Main')
})
if ($running.Count -gt 0) { throw 'Feche o Minecraft antes de remover o complemento.' }
$profilePath = [IO.Path]::GetFullPath($receipt.profile)
$targetPath = [IO.Path]::GetFullPath((Join-Path $profilePath $receipt.added_jar))
$allowedPath = [IO.Path]::GetFullPath((Join-Path $profilePath 'mods\aetherfall-pack-fixes-1.21.1-0.1.0.jar'))
if ($targetPath -ne $allowedPath) { throw 'Caminho inesperado; nada foi removido.' }
if (-not (Test-Path -LiteralPath $targetPath)) { Write-Output 'Complemento ja removido.'; exit 0 }
if ((Get-FileHash -LiteralPath $targetPath -Algorithm SHA256).Hash -ne $receipt.jar_sha256) {
    throw 'O complemento foi alterado depois da instalacao; nada foi removido.'
}
Remove-Item -LiteralPath $targetPath
Write-Output 'Somente Aetherfall Pack Fixes foi removido. Mundos, mods existentes e configuracoes foram preservados.'
