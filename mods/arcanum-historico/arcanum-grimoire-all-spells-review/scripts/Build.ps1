param([string[]]$Tasks = @('build'))
$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
# Java/Gradle argument files on Windows can misdecode accented directory names.
# A temporary ASCII drive alias accesses this same checkout, without copying files.
$buildDrive = @('R', 'S', 'T', 'U') | Where-Object {
    -not (Test-Path -LiteralPath ($_ + ':\'))
} | Select-Object -First 1
if (-not $buildDrive) { throw 'Nenhuma letra livre entre R: e U: para o build isolado.' }
$driveName = $buildDrive + ':'
$driveRoot = $driveName + '\'
& subst.exe $driveName $projectRoot
if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath (Join-Path $driveRoot 'build.gradle'))) {
    throw 'Não foi possível criar o alias temporário para o build.'
}
$buildExit = 1
try {
    & (Join-Path $driveRoot 'gradlew.bat') -p $driveRoot @Tasks
    $buildExit = $LASTEXITCODE
} finally {
    & subst.exe $driveName /d
}
exit $buildExit
