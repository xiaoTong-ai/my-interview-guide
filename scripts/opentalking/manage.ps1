param(
  [ValidateSet('install', 'start', 'status', 'stop')][string]$Action = 'status',
  [string]$Distribution = 'Ubuntu',
  [string]$ModelDirectory = '',
  [string]$NovaVideo = '',
  [string]$AtlasVideo = '',
  [ValidateRange(10, 30)][int]$Fps = 15,
  [ValidateRange(256, 1024)][int]$MaxLongEdge = 512
)
$ErrorActionPreference = 'Stop'
# WSL writes UTF-8 paths. Windows PowerShell may otherwise decode them using
# the system code page, corrupting Chinese directory names before invoking bash.
$previousConsoleOutputEncoding = [Console]::OutputEncoding
$previousOutputEncoding = $OutputEncoding
try {
  [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
  $OutputEncoding = [Console]::OutputEncoding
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
$runtimeEnv = @("OPENTALKING_QUICKTALK_FPS=$Fps", "OPENTALKING_QUICKTALK_MAX_LONG_EDGE=$MaxLongEdge")
foreach ($asset in @(@{ Name = 'NOVA'; Path = $NovaVideo }, @{ Name = 'ATLAS'; Path = $AtlasVideo })) {
  if (-not $asset.Path) { continue }
  $resolvedVideo = (Resolve-Path -LiteralPath $asset.Path).Path
  $linuxVideo = & wsl.exe -d $Distribution -- wslpath -a $resolvedVideo.Replace('\', '/')
  if ($LASTEXITCODE -ne 0 -or -not $linuxVideo) { throw "Unable to resolve $($asset.Name) video path in WSL." }
  $runtimeEnv += "INTERVIEW_AVATAR_$($asset.Name)_VIDEO=$($linuxVideo.Trim())"
}
if ($ModelDirectory) {
  $resolvedModels = (Resolve-Path -LiteralPath $ModelDirectory).Path
  $linuxModels = & wsl.exe -d $Distribution -- wslpath -a $resolvedModels.Replace('\', '/')
  if ($LASTEXITCODE -ne 0 -or -not $linuxModels) { throw 'Unable to resolve the model directory in WSL.' }
  $linuxModels = $linuxModels.Trim()
  $runtimeEnv += "INTERVIEW_AVATAR_MODELS=$linuxModels"
}
& wsl.exe -d $Distribution -- env @runtimeEnv bash $linuxPath $Action
if ($LASTEXITCODE -ne 0) { throw "OpenTalking $Action failed (exit $LASTEXITCODE)." }
} finally {
  [Console]::OutputEncoding = $previousConsoleOutputEncoding
  $OutputEncoding = $previousOutputEncoding
}
