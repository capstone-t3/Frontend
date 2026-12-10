# 토닥 — Frontend (보호자 앱 · 워치 앱)

발달장애 아동의 스트레스 신호를 **갤럭시 워치**로 감지하고, 그 순간의 상황(녹음)을 AI가 정리해
보호자에게 **근거 있는 대응 방법**을 제안하는 서비스의 안드로이드 앱입니다.

```
워치(생체신호·녹음) ──▶ 서버(AI 스트레스 탐지) ──▶ 보호자 앱 알림
                                                     │
            보호자 확인·상황 설명 ──▶ 서버(상황 요약·대응 후보) ──▶ 대응 → 기록
```

## 모듈

| 모듈 | 설명 |
|---|---|
| `app` | 보호자용 폰 앱 (Android 14 이상) |
| `wear` | 아동이 차는 워치 앱 (Wear OS, 갤럭시 워치) |

두 앱은 Wearable Data Layer로 통신하려고 applicationId(`com.example.capstone`)가 같습니다.

## 주요 기능

**보호자 앱**
- 아이 프로필 등록 (의사소통 방식, 불편한 자극, 평소 불편 신호, 선호 활동, 행동 유형)
- 워치 연결 및 관찰 세션 시작·종료
- 스트레스 감지 알림과 감지 전후 생체신호 그래프 (피부 반응·심박수·움직임)
- AI 상황 요약, 감지 직전 녹음의 하이라이트 구간 다시 듣기
- 보호자 설명 입력(말하기·글) → 아이에게 맞춘 대응 후보와 근거·적용 조건
- 대응 결과 기록과 효과 평가, 기록 목록

**워치 앱**
- 관찰 중 생체신호 수집 → 1초마다 서버로 전송 (서버가 60초 단위로 AI 판정)
  - Samsung Health Sensor SDK: PPG(맥파), EDA(피부전도), 심박수 / 안드로이드 가속도 센서
  - AI 학습 데이터(WESAD, E4 손목)와 같은 형식으로 변환: BVP 64Hz · ACC 32Hz · EDA 4Hz
- 관찰 중 마이크 녹음을 메모리에만 보관 → 감지되면 직전 최대 5분만 m4a로 잘라 폰으로 전송

## 기술 스택

- Kotlin, Jetpack Compose(Material3), MVVM(`AppViewModel`)
- Navigation Compose, Retrofit + kotlinx-serialization, OkHttp
- Wearable Data Layer(play-services-wearable), Coroutines
- Samsung Health Sensor SDK (워치)
- AGP 9.3.3, Kotlin 2.2.10, compile/targetSdk 37

## 빌드·실행

1. Android Studio로 프로젝트를 엽니다.
2. **Samsung Health Sensor SDK**: `samsung-health-sensor-api.aar`를 `wear/libs/`에 넣습니다 → [wear/libs/README.md](wear/libs/README.md)
3. (선택) 서버 주소: `local.properties`에 `api.baseUrl=http://<서버>:8080/` (없으면 기본 개발 서버)
4. `app`은 폰에, `wear`는 워치에 각각 설치합니다.
   두 앱의 applicationId가 같아서 `:wear:installDebug`는 연결된 폰의 앱까지 덮어씁니다. 기기를 지정해 설치하세요.

### 실제 기기 요구 사항
- 폰: Android 14 이상, 워치와 페어링
- 워치: **갤럭시 워치8 시리즈 이상** (피부전도 EDA 측정 필요), Health Sensor Service 1.6.5 이상
- 개발 중에는 워치의 Health Sensor Service **개발자 모드**를 켜야 센서 데이터가 나옵니다 (방법은 `wear/libs/README.md`)
- 첫 실행 때 마이크·신체 센서·알림 권한을 허용합니다

### 에뮬레이터로 시연하기
에뮬레이터에는 생체 센서와 실제 대화가 없어서 아래 디버그 옵션을 켭니다.

| 옵션 | 파일 | 내용 |
|---|---|---|
| `WatchSensorReplay.ENABLED = true` | `wear/.../sensor/WatchSensorReplay.kt` | WESAD 기록 재생 (관찰 약 3분 뒤 감지) |
| `DemoAudio.USE_TEST_AUDIO = true` | `wear/.../recording/DemoAudio.kt` | 녹음에 테스트 대화 음성(금쪽이)을 넣음 |
| `DemoRecording.ENABLED = true` | `app/.../debug/DemoRecording.kt` | 화면의 디버그 패널 숨김 (영상 촬영용) |

## 폴더 구조

```
app/src/main/java/com/example/capstone/
  ui/              AppViewModel, navigation, screens(화면), components, theme
  data/            LocalStore, Mappers, remote/(Retrofit API·DTO)
  watch/           폰 ↔ 워치 통신 (세션 시작·감지·녹음 수신)
  recording/       폰 마이크 녹음 (테스트용)
  notification/    감지 알림
  debug/           디버그·데모용 패널과 플래그

wear/src/main/java/com/example/capstone/wear/
  sensor/          GalaxySensorStreamer(실제 센서), WatchSensorReplay(디버그 재생), SensorBatchSender
  recording/       WatchRecordingService(녹음 링버퍼·자르기·AAC 인코딩), DemoAudio
  link/            폰 명령 수신, 세션 상태
  ui/              워치 화면

tools/             데모 녹화(demo-record.ps1), 영상 편집, 서버 음성 파이프라인 테스트
```

## 관련 저장소
- Backend: 서버 API, AI 스트레스 탐지, 상황 요약·대응 가이드(RAG)
