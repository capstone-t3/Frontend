<#
  폰 에뮬레이터와 Wear OS 에뮬레이터를 다시 연결한다.
  (페어링 기록은 유지되지만, 에뮬레이터를 켤 때마다 adb 포트 연결이 사라지므로 이 작업이 필요하다)

  사용법:
    .\tools\wear-bridge.ps1          # 한 번 연결하고 종료
    .\tools\wear-bridge.ps1 -Watch   # 켜두면 에뮬레이터가 재시작될 때마다 자동으로 다시 연결

  처음 한 번은 폰에서 Pixel Watch 앱으로 페어링이 되어 있어야 한다.
#>
param(
    [switch]$Watch,
    [int]$IntervalSec = 10
)

$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (-not (Test-Path $adb)) { $adb = 'adb' }

function Invoke-Adb {
    param([string[]]$AdbArgs)
    $out = & $adb @AdbArgs 2>$null
    return ($out | Out-String).Trim()
}

# 부팅이 끝난 에뮬레이터 중 폰/워치를 찾는다
function Get-Devices {
    $phone = $null; $watch = $null
    $lines = (Invoke-Adb @('devices')) -split "`r?`n" | Select-Object -Skip 1
    foreach ($line in $lines) {
        if ($line -notmatch '^(\S+)\s+device$') { continue }
        $serial = $Matches[1]
        if ((Invoke-Adb @('-s', $serial, 'shell', 'getprop', 'sys.boot_completed')) -ne '1') { continue }
        $chars = Invoke-Adb @('-s', $serial, 'shell', 'getprop', 'ro.build.characteristics')
        if ($chars -match 'watch') { $watch = $serial } else { $phone = $serial }
    }
    return @{ Phone = $phone; Watch = $watch }
}

function Send-WearOp {
    param([string]$Serial, [string]$Op)
    return Invoke-Adb @('-s', $Serial, 'shell', 'am', 'broadcast',
        '-a', 'com.google.android.gms.wearable.EMULATOR', '--es', 'operation', $Op)
}

function Test-Connected {
    param([string]$Serial)
    return (Send-WearOp $Serial 'get-pairing-status') -match 'Peer:\[\w+,true,true\]'
}

function Get-PeerStatus {
    param([string]$Serial)
    $s = Send-WearOp $Serial 'get-pairing-status'
    if ($s -match '(Peer:\[[^\]]*\])') { return $Matches[1] }
    return '(정보 없음)'
}

function Connect-Wear {
    param([string]$Phone, [string]$Watch)
    # 폰이 5601에서 대기하고 워치가 밖으로 접속한다
    Invoke-Adb @('-s', $Phone, 'forward', 'tcp:5602', 'tcp:5601') | Out-Null
    Invoke-Adb @('-s', $Watch, 'reverse', 'tcp:5601', 'tcp:5602') | Out-Null

    # 첫 새로고침에서 한쪽만 붙는 경우가 있어 최대 3번 시도
    for ($i = 1; $i -le 3; $i++) {
        Send-WearOp $Phone 'refresh-emulator-connection' | Out-Null
        Send-WearOp $Watch 'refresh-emulator-connection' | Out-Null
        Start-Sleep -Seconds 8
        if ((Test-Connected $Phone) -and (Test-Connected $Watch)) { return $true }
    }
    return $false
}

function Write-Status {
    param([string]$Phone, [string]$Watch)
    Write-Host "  폰   $Phone : $(Get-PeerStatus $Phone)"
    Write-Host "  워치 $Watch : $(Get-PeerStatus $Watch)"
}

if (-not $Watch) {
    $d = Get-Devices
    if (-not $d.Phone -or -not $d.Watch) {
        Write-Host "폰과 워치 에뮬레이터가 둘 다 부팅 완료 상태여야 합니다. (폰: $($d.Phone), 워치: $($d.Watch))" -ForegroundColor Yellow
        exit 1
    }
    Write-Host "연결 중... (폰 $($d.Phone), 워치 $($d.Watch))"
    if (Connect-Wear $d.Phone $d.Watch) {
        Write-Host '연결 완료' -ForegroundColor Green
        Write-Status $d.Phone $d.Watch
        exit 0
    }
    Write-Host '연결 실패. 처음 페어링이 안 되어 있거나 워치가 멈춘 상태일 수 있습니다.' -ForegroundColor Red
    Write-Status $d.Phone $d.Watch
    exit 1
}

Write-Host "자동 재연결 모드 ($IntervalSec 초마다 확인, 끄려면 Ctrl+C)"
$lastState = ''
while ($true) {
    $d = Get-Devices
    if ($d.Phone -and $d.Watch) {
        if ((Test-Connected $d.Phone) -and (Test-Connected $d.Watch)) {
            $state = "ok:$($d.Phone):$($d.Watch)"
            if ($state -ne $lastState) { Write-Host "$(Get-Date -Format HH:mm:ss) 연결됨 (폰 $($d.Phone), 워치 $($d.Watch))" -ForegroundColor Green }
        } else {
            Write-Host "$(Get-Date -Format HH:mm:ss) 연결 끊김 감지, 다시 연결 중..."
            if (Connect-Wear $d.Phone $d.Watch) {
                $state = "ok:$($d.Phone):$($d.Watch)"
                Write-Host "$(Get-Date -Format HH:mm:ss) 다시 연결됨" -ForegroundColor Green
            } else {
                $state = 'fail'
                Write-Host "$(Get-Date -Format HH:mm:ss) 다시 연결 실패, 잠시 후 재시도" -ForegroundColor Red
            }
        }
    } else {
        $state = 'waiting'
        if ($state -ne $lastState) { Write-Host "$(Get-Date -Format HH:mm:ss) 에뮬레이터 대기 중 (폰: $($d.Phone), 워치: $($d.Watch))" }
    }
    $lastState = $state
    Start-Sleep -Seconds $IntervalSec
}
