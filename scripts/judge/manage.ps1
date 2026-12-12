param([ValidateSet('setup','start','status','stop')][string]$Action='status')
$ErrorActionPreference='Stop'
$workspace=[System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$runtime=Join-Path $workspace 'data/algorithm-judge'
$server=Join-Path $PSScriptRoot 'server.py'
$pidFile=Join-Path $runtime 'judge.pid'
$tokenFile=Join-Path $runtime 'token'
$image='eclipse-temurin@sha256:52caa0722fa695e3a66e032aaae9d3aac46662fdb8b63dfa81456050226eed75'
if ($Action -eq 'setup') {
  docker pull $image
  if ($LASTEXITCODE -ne 0) { throw 'Unable to obtain Java judge image. Start Docker Desktop first.' }
  New-Item -ItemType Directory -Path $runtime -Force | Out-Null
  if (-not (Test-Path -LiteralPath $tokenFile)) {
    $bytes=[System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32)
    [System.IO.File]::WriteAllText($tokenFile,[Convert]::ToBase64String($bytes))
  }
  $token=[System.IO.File]::ReadAllText($tokenFile)
  $envFile=Join-Path $workspace '.env'
  $raw=if (Test-Path -LiteralPath $envFile) { [System.IO.File]::ReadAllText($envFile) } else { '' }
  foreach ($setting in @('ALGORITHM_ENABLED=true','ALGORITHM_JUDGE_URL=http://127.0.0.1:8091',"ALGORITHM_JUDGE_TOKEN=$token")) {
    $key=$setting.Split('=',2)[0]; $pattern='(?m)^'+[regex]::Escape($key)+'=.*$'
    if ([regex]::IsMatch($raw,$pattern)) { $raw=[regex]::Replace($raw,$pattern,$setting) }
    else { $raw=$raw.TrimEnd()+"`r`n"+$setting+"`r`n" }
  }
  [System.IO.File]::WriteAllText($envFile,$raw,[System.Text.UTF8Encoding]::new($false))
  Write-Output 'Judge image ready; dedicated token configured in ignored local files. Run -Action start.'
  exit
}
if ($Action -eq 'status') {
  try { $health=Invoke-RestMethod 'http://127.0.0.1:8091/health' -TimeoutSec 3; Write-Output $health.status }
  catch { Write-Output 'Judge is not running' }
  exit
}
if (Test-Path -LiteralPath $pidFile) {
  $judgeProcessId=[int][System.IO.File]::ReadAllText($pidFile)
  $process=Get-CimInstance Win32_Process -Filter "ProcessId=$judgeProcessId" -ErrorAction SilentlyContinue
  if ($process -and $process.CommandLine.Contains($server)) {
    if ($Action -eq 'stop') { Stop-Process -Id $judgeProcessId; Write-Output 'Judge stopped; sandbox containers self-expire within 70 seconds'; exit }
    Write-Output 'Judge already running'; exit
  }
}
if ($Action -eq 'stop') { Write-Output 'Judge is not running'; exit }
if (-not (Test-Path -LiteralPath $tokenFile)) { throw 'Run setup first.' }
$python=(Get-Command python).Source
$previousJudgeToken=$env:JUDGE_TOKEN; $previousJudgeImage=$env:JUDGE_IMAGE
try {
  $env:JUDGE_TOKEN=[System.IO.File]::ReadAllText($tokenFile); $env:JUDGE_IMAGE=$image
  $process=Start-Process -FilePath $python -ArgumentList @('-u',"`"$server`"") -WorkingDirectory $workspace -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runtime 'judge.log') -RedirectStandardError (Join-Path $runtime 'judge-error.log')
  [System.IO.File]::WriteAllText($pidFile,$process.Id.ToString())
} finally { $env:JUDGE_TOKEN=$previousJudgeToken; $env:JUDGE_IMAGE=$previousJudgeImage }
Write-Output 'Judge started on loopback port 8091; restart the platform backend to load its configuration.'
