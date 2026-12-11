param(
  [ValidateSet('install', 'start', 'status', 'stop')][string]$Action = 'status',
  [string]$Distribution = 'Ubuntu',
  [string]$ModelDirectory = ''
)
$ErrorActionPreference = 'Stop'
if ($Action -eq 'install') {
  $entry = Get-ChildItem 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Lxss' |
    Get-ItemProperty | Where-Object DistributionName -eq $Distribution
  if (-not $entry) { throw "WSL distribution not found: $Distribution" }
  $base = $entry.BasePath.Replace('\\?\', '')
  $drive = [System.IO.DriveInfo]::new([System.IO.Path]::GetPathRoot($base))
  if ($drive.AvailableFreeSpace -lt 12GB) {
    throw 'The Windows drive holding this WSL distribution needs at least 12 GiB free before installing GPU dependencies. Move WSL or free space first.'
  }
}
$scriptWindowsPath = (Join-Path $PSScriptRoot 'manage.sh').Replace('\', '/')
$linuxPath = & wsl.exe -d $Distribution -- wslpath -a $scriptWindowsPath
if ($LASTEXITCODE -ne 0 -or -not $linuxPath) { throw 'WSL is unavailable. Check the distribution and disk state first.' }
$linuxPath = $linuxPath.Trim()
if ($ModelDirectory) {
  $resolvedModels = (Resolve-Path -LiteralPath $ModelDirectory).Path
  $linuxModels = & wsl.exe -d $Distribution -- wslpath -a $resolvedModels.Replace('\', '/')
  if ($LASTEXITCODE -ne 0 -or -not $linuxModels) { throw 'Unable to resolve the model directory in WSL.' }
  $linuxModels = $linuxModels.Trim()
  & wsl.exe -d $Distribution -- env "INTERVIEW_AVATAR_MODELS=$linuxModels" bash $linuxPath $Action
} else {
  & wsl.exe -d $Distribution -- bash $linuxPath $Action
}
if ($LASTEXITCODE -ne 0) { throw "OpenTalking $Action failed (exit $LASTEXITCODE)." }
