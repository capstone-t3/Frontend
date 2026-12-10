<#
  발표 데모 영상: 폰·워치 에뮬레이터 화면을 각각 녹화(scrcpy)한 뒤 한 화면(1920x1080)으로 합친다(ffmpeg).
  에뮬레이터 창 크기·위치와 상관없이 기기 화면만 깔끔하게 녹화된다.

  사용법:
    .\tools\demo-record.ps1 start   # 녹화 시작 (백그라운드)
    .\tools\demo-record.ps1 stop    # 녹화 종료 + 합치기 → demo-video\demo_<시각>.mp4

  필요: winget install Genymobile.scrcpy / winget install Gyan.FFmpeg
#>
param(
    [Parameter(Mandatory)][ValidateSet('start', 'stop')][string]$Action,
    [string]$OutDir = (Join-Path $PSScriptRoot '..\demo-video')
)
$ErrorActionPreference = 'Stop'

function Find-Exe([string]$name) {
    $cmd = Get-Command $name -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $hit = Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages" -Recurse -Filter "$name.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $hit) { throw "$name 을(를) 찾을 수 없어요" }
    return $hit.FullName
}

$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
# scrcpy 내장 adb 는 버전이 달라 adb 서버를 재시작 → 워치 연결(forward/reverse)이 끊긴다. SDK adb 를 쓰게 한다.
$env:ADB = $adb
New-Item -ItemType Directory -Force $OutDir | Out-Null
$OutDir = (Resolve-Path $OutDir).Path
$state = Join-Path $OutDir '.recording.json'

if ($Action -eq 'start') {
    if (Test-Path $state) { throw "이미 녹화 중이에요. 먼저 stop 하세요." }
    $phone = $null; $watch = $null
    foreach ($line in (& $adb devices) | Select-Object -Skip 1) {
        if ($line -notmatch '^(\S+)\s+device$') { continue }
        $s = $Matches[1]
        if ((& $adb -s $s shell getprop ro.build.characteristics) -match 'watch') { $watch = $s } else { $phone = $s }
    }
    if (-not $phone -or -not $watch) { throw "폰($phone)·워치($watch) 에뮬레이터가 모두 켜져 있어야 해요" }

    $scrcpy = Find-Exe 'scrcpy'
    $stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
    $files = @{ phone = Join-Path $OutDir "phone_$stamp.mkv"; watch = Join-Path $OutDir "watch_$stamp.mkv" }
    $procs = @{}
    foreach ($k in 'phone', 'watch') {
        $serial = if ($k -eq 'phone') { $phone } else { $watch }
        # 각자 콘솔 창(최소화)에서 실행 → stop 때 Ctrl+C 를 보내 파일을 정상적으로 마무리한다
        $procs[$k] = Start-Process $scrcpy -PassThru -WindowStyle Minimized -ArgumentList @(
            '-s', $serial, '--no-window', '--no-audio', '--max-fps=30', '--video-bit-rate=8M',
            "--record=$($files[$k])"
        ) -RedirectStandardOutput "$($files[$k]).log" -RedirectStandardError "$($files[$k]).err.log"
        # 두 개를 동시에 켜면 adb 터널 포트가 겹쳐 하나가 녹화를 못 하는 경우가 있어 차례로 켠다
        $deadline = (Get-Date).AddSeconds(15)
        while ((Get-Date) -lt $deadline -and -not (Select-String -Path "$($files[$k]).log", "$($files[$k]).err.log" -Pattern 'Recording started' -Quiet -ErrorAction SilentlyContinue)) {
            Start-Sleep -Milliseconds 300
        }
    }
    @{ stamp = $stamp; phone = $files.phone; watch = $files.watch; pids = @($procs.phone.Id, $procs.watch.Id) } |
        ConvertTo-Json | Set-Content $state -Encoding utf8
    Start-Sleep 3
    foreach ($p in $procs.Values) { if ($p.HasExited) { throw "scrcpy 가 바로 종료됐어요 (pid $($p.Id))" } }
    Write-Output "녹화 시작: 폰 $phone / 워치 $watch"
    return
}

# stop
if (-not (Test-Path $state)) { throw "녹화 중이 아니에요" }
$st = Get-Content $state -Raw | ConvertFrom-Json
# scrcpy 는 Ctrl+C 를 받아야 녹화 파일을 마무리한다 (강제 종료하면 빈 파일).
# 다른 프로세스 콘솔에 Ctrl+C 를 보내려면 그 콘솔에 붙어야 하므로 pid 마다 별도 powershell 로 보낸다.
$sendCtrlC = @'
param([int]$TargetPid)
Add-Type -Namespace W -Name K -MemberDefinition @"
[DllImport("kernel32.dll")] public static extern bool FreeConsole();
[DllImport("kernel32.dll")] public static extern bool AttachConsole(uint p);
[DllImport("kernel32.dll")] public static extern bool SetConsoleCtrlHandler(System.IntPtr h, bool add);
[DllImport("kernel32.dll")] public static extern bool GenerateConsoleCtrlEvent(uint e, uint g);
"@
[W.K]::FreeConsole() | Out-Null
if ([W.K]::AttachConsole($TargetPid)) {
    [W.K]::SetConsoleCtrlHandler([System.IntPtr]::Zero, $true) | Out-Null
    [W.K]::GenerateConsoleCtrlEvent(0, 0) | Out-Null
    Start-Sleep -Milliseconds 500
}
'@
$helper = Join-Path $env:TEMP 'demo-record-ctrlc.ps1'
Set-Content $helper $sendCtrlC -Encoding utf8
foreach ($id in $st.pids) {
    Start-Process powershell -WindowStyle Hidden -Wait -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $helper, $id
}
foreach ($id in $st.pids) {
    $p = Get-Process -Id $id -ErrorAction SilentlyContinue
    if ($p -and -not $p.WaitForExit(10000)) { Stop-Process -Id $id -Force; Write-Warning "scrcpy(pid $id) 강제 종료" }
}
Remove-Item $state

$ffmpeg = Find-Exe 'ffmpeg'
$out = Join-Path $OutDir "demo_$($st.stamp).mp4"
# 두 녹화는 차례로 시작해 워치가 조금 늦게 시작됨 → 파일이 생긴 시각 차이만큼 워치를 뒤로 민다
$delay = ((Get-Item $st.watch).CreationTime - (Get-Item $st.phone).CreationTime).TotalSeconds
$delay = [Math]::Max(0, $delay).ToString('0.000', [Globalization.CultureInfo]::InvariantCulture)
# scrcpy 는 화면이 안 바뀌면 프레임을 안 남김 → 워치는 마지막 화면을 끝까지 유지(overlay 기본 eof_action=repeat),
# 영상 길이는 폰 기준. 폰도 마지막 화면을 3초 더 보여 준다.
# 1920x1080 검정 배경 위에 폰(높이 1000) 왼쪽, 워치(600x600) 오른쪽
$filter = 'color=c=black:s=1920x1080:r=30[bg];' +
          '[0:v]scale=-2:1000,setpts=PTS-STARTPTS,tpad=stop_mode=clone:stop_duration=3[p];' +
          "[1:v]scale=600:600,setpts=PTS-STARTPTS+$delay/TB[w];" +
          '[bg][p]overlay=x=380:y=40:shortest=1[t];' +
          '[t][w]overlay=x=1000:y=240:eof_action=repeat,format=yuv420p[v]'
& $ffmpeg -hide_banner -loglevel error -y -i $st.phone -i $st.watch -filter_complex $filter -map '[v]' `
    -c:v libx264 -preset veryfast -crf 20 -movflags +faststart $out
if ($LASTEXITCODE -ne 0) { throw "ffmpeg 합치기 실패" }
Write-Output "완료: $out"
Write-Output "원본(각각): $($st.phone) / $($st.watch)"
