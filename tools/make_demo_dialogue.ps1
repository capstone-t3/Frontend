# 에뮬레이터 시연용 대화 음성(아이·보호자) 생성.
# 워치 에뮬레이터가 PC 마이크를 못 쓸 때, 디버그 빌드의 워치가 마이크 대신 이 음성을 녹음 버퍼에 넣는다 (DemoAudio.kt).
# Windows 한국어 TTS(Microsoft Heami) 사용. 아이 대사는 높은 음·빠르게, 보호자 대사는 기본 음.
# 출력: wear/src/main/assets/demo_dialogue.wav (16kHz, mono, 16bit PCM)
#
# 사용 (프로젝트 루트):  powershell -ExecutionPolicy Bypass -File tools/make_demo_dialogue.ps1

Add-Type -AssemblyName System.Speech

$out = Join-Path $PSScriptRoot "..\wear\src\main\assets\demo_dialogue.wav"
$out = [System.IO.Path]::GetFullPath($out)

# (화자, 대사, 대사 뒤 쉬는 시간 ms)
$lines = @(
    @("child", "싫어! 싫어! 너무 시끄러워!", 900),
    @("adult", "하늘아, 왜 그래? 마트 음악 소리가 너무 커?", 900),
    @("child", "귀 아파! 싫어! 집에 갈래!", 900),
    @("adult", "괜찮아, 엄마 여기 있어. 소리가 커서 많이 놀랐구나.", 1000),
    @("child", "으앙... 싫어... 집에 갈래...", 1200),
    @("adult", "그래, 귀 막아도 돼. 사람 없는 조용한 데로 가자.", 1000),
    @("child", "싫어... 시끄러워...", 1200),
    @("adult", "엄마 손 잡고 천천히 숨 쉬어 보자. 하나, 둘, 셋.", 1500)
)

function Esc([string]$t) { [System.Security.SecurityElement]::Escape($t) }

$body = ""
foreach ($l in $lines) {
    if ($l[0] -eq "child") {
        $body += "<prosody pitch='+35%' rate='+15%'>$(Esc $l[1])</prosody>"
    } else {
        $body += "<prosody pitch='-5%' rate='-5%'>$(Esc $l[1])</prosody>"
    }
    $body += "<break time='$($l[2])ms'/>"
}
$ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='ko-KR'><voice name='Microsoft Heami Desktop'>$body</voice></speak>"

$s = New-Object System.Speech.Synthesis.SpeechSynthesizer
$fmt = New-Object System.Speech.AudioFormat.SpeechAudioFormatInfo(16000, [System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen, [System.Speech.AudioFormat.AudioChannel]::Mono)
$s.SetOutputToWaveFile($out, $fmt)
$s.SpeakSsml($ssml)
$s.Dispose()
$len = (Get-Item $out).Length
Write-Output ("{0} : {1:N0} bytes, {2:N1} s" -f $out, $len, (($len - 44) / 32000.0))
