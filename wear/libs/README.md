# Samsung Health Sensor SDK

워치 앱은 갤럭시 워치의 생체신호(PPG·피부전도 EDA·심박)를 읽으려고 Samsung Health Sensor SDK 를 쓴다
(`sensor/GalaxySensorStreamer.kt`). 이 폴더에 `samsung-health-sensor-api.aar` 이 있어야 빌드된다.

1. https://developer.samsung.com/health/sensor/overview.html 에서 SDK(1.4.0 이상, EDA 지원)를 받는다.
2. 압축을 풀어 나온 `samsung-health-sensor-api.aar` 를 이 폴더(`wear/libs/`)에 넣는다.

## 워치 준비
- 갤럭시 워치8 시리즈 이상 (피부전도 EDA 는 워치8부터 지원. 없으면 스트레스 탐지를 못 한다)
- Health Sensor Service 1.6.5 이상
- 개발·테스트: 워치 설정 → 애플리케이션 → Health Sensor Service → 제목을 10번쯤 탭 → 개발자 모드 켜기
  (켜지 않으면 `SDK_POLICY_ERROR` 로 데이터가 오지 않는다)
- 배포: 삼성 파트너 승인(패키지 이름·서명 등록)이 필요하다
- 첫 실행 때 신체 센서 권한을 허용해야 한다

에뮬레이터에는 생체 센서가 없다. 에뮬레이터로 시연하려면
`WatchSensorReplay.ENABLED = true`(WESAD 기록 재생), `DemoAudio.USE_TEST_AUDIO = true`(테스트 음성)로 바꾼다.
