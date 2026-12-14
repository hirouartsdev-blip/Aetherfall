param([string[]]$Tasks = @('build'))
$ErrorActionPreference = 'Stop'
$taskProjectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$taskDrive = @('P:', 'Q:', 'R:', 'S:', 'T:', 'U:', 'V:', 'W:', 'X:', 'Y:', 'Z:') |
    Where-Object { -not (Test-Path -LiteralPath ($_ + '\')) } | Select-Object -First 1
if (-not $taskDrive) { throw 'No free drive letter is available for the temporary build alias.' }
& subst $taskDrive $taskProjectRoot
if ($LASTEXITCODE -ne 0) { throw 'Could not create the temporary build alias.' }
$taskLocationPushed = $false
try {
    Push-Location ($taskDrive + '\')
    $taskLocationPushed = $true
    & .\gradlew.bat @Tasks --offline --no-daemon
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed with exit code $LASTEXITCODE." }
} finally {
    if ($taskLocationPushed) { Pop-Location }
    & subst $taskDrive /D
}
