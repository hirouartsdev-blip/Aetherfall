$ErrorActionPreference = 'Stop'
$receiptPath = Join-Path $PSScriptRoot 'receipt.json'
if (-not (Test-Path -LiteralPath $receiptPath)) {
    $run = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'run.json') -Raw | ConvertFrom-Json
    $receiptPath = Join-Path $run.backup 'receipt.json'
}
$receipt = Get-Content -LiteralPath $receiptPath -Raw | ConvertFrom-Json
$profilePath = [IO.Path]::GetFullPath($receipt.profile)
$backupPath = [IO.Path]::GetDirectoryName([IO.Path]::GetFullPath($receiptPath))
$activeGame = @(Get-CimInstance Win32_Process | Where-Object {
    ($_.Name -in @('java.exe', 'javaw.exe')) -and
    ($_.CommandLine -notmatch 'GradleDaemon|GradleWorkerMain|jdt\.ls|javap') -and
    ($_.CommandLine -match 'cpw\.mods\.bootstraplauncher\.BootstrapLauncher|net\.minecraft\.client\.main\.Main|net\.fabricmc\.loader.*KnotClient|--launchTarget\s+(neo)?forgeclient')
})
if ($activeGame.Count -gt 0) { throw 'Feche o Minecraft antes de restaurar.' }
$files = @($receipt.changes.PSObject.Properties)
foreach ($file in $files) {
    $targetPath = [IO.Path]::GetFullPath((Join-Path $profilePath $file.Name))
    if (-not $targetPath.StartsWith($profilePath + '\', [StringComparison]::OrdinalIgnoreCase)) { throw 'Caminho fora do perfil.' }
    $sourcePath = Join-Path $backupPath $file.Name
    if ((Get-FileHash -LiteralPath $sourcePath -Algorithm SHA256).Hash -ne $file.Value.before_sha256) { throw "Backup alterado: $($file.Name)" }
    if ((Get-FileHash -LiteralPath $targetPath -Algorithm SHA256).Hash -ne $file.Value.after_sha256) {
        throw "Arquivo mudou depois da otimizacao; nenhuma restauracao feita: $($file.Name)"
    }
}
foreach ($file in $files) {
    Copy-Item -LiteralPath (Join-Path $backupPath $file.Name) -Destination (Join-Path $profilePath $file.Name) -Force
}
foreach ($file in $files) {
    if ((Get-FileHash -LiteralPath (Join-Path $profilePath $file.Name) -Algorithm SHA256).Hash -ne $file.Value.before_sha256) { throw 'Falha na verificacao da restauracao.' }
}
Write-Output 'Configuracoes anteriores restauradas e hashes SHA-256 conferidos.'
