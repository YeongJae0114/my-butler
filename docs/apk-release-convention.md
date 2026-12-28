# APK 버전 관리 및 Google Drive 배포 컨벤션

이 문서는 사람과 AI 에이전트 모두가 동일한 규칙으로 `my-butler`(Alex) APK의 버전을 올리고, 파일명을 짓고, Google Drive에 배포하기 위한 표준 규약입니다.

---

## 1. APK 파일명 규칙

```text
my-butler-v<MAJOR>.<MINOR>.<PATCH>-b<versionCode>-<YYYYMMDD>.apk
```

- **앱 식별자**: 항상 소문자 `my-butler` 고정 (공백·한글·언더스코어 금지)
- **버전 (`v<MAJOR>.<MINOR>.<PATCH>`)**: `app/build.gradle.kts`의 `versionName`과 **정확히 일치**
- **빌드 번호 (`b<versionCode>`)**: `app/build.gradle.kts`의 `versionCode`와 **정확히 일치**
- **빌드 날짜 (`<YYYYMMDD>`)**: 한국 시간(KST) 기준 빌드 날짜 8자리
- **예시**:
  - `my-butler-v0.3.0-b4-20261223.apk`
  - `my-butler-v0.4.0-b5-20261224.apk`
  - 같은 날 핫픽스 재빌드 시에도 `versionCode`를 1 올려 파일명 중복을 방지 (`my-butler-v0.4.1-b6-20261224.apk`)

---

## 2. `app/build.gradle.kts` 버전 올리기 기준

Google Drive에 새 APK를 올리기 전에 반드시 `app/build.gradle.kts`의 `defaultConfig`를 먼저 갱신합니다.

```kotlin
defaultConfig {
    applicationId = "com.mybutler.app"
    minSdk = 29
    targetSdk = 36
    versionCode = 5       // 매 배포마다 반드시 +1 (단조 증가, 안드로이드 덮어쓰기 설치 필수 조건)
    versionName = "0.3.1" // 아래 SemVer 규칙에 따라 증가
}
```

| 변경 유형 | `versionName` 증가 | `versionCode` | 예시 |
|---|---|---|---|
| **PATCH** (`0.3.0 → 0.3.1`) | 버그 수정, 문구/색상 조정, 타임아웃 보강 | `+1` | 음성 재생 오류 수정 |
| **MINOR** (`0.3.0 → 0.4.0`) | 새 화면·기능 추가 (하위 호환 유지) | `+1` | TTS 음성 설정 화면 추가 |
| **MAJOR** (`0.x.x → 1.0.0`) | 정식 1.0 릴리즈 또는 대규모 구조 변경 | `+1` | 정식 배포 전환 |

> **주의**: 안드로이드는 `versionCode`가 이전 설치본보다 낮거나 같으면 업데이트 설치를 거부할 수 있으므로, **같은 `versionName`이라도 재배포할 때는 `versionCode`를 반드시 `+1`** 합니다.

---

## 3. Google Drive 배포 위치 및 규칙

- **대상 폴더명**: `my-butler-apk`
- **Google Drive 폴더 ID**: `1F7Tzmrkb569tXS2K6ztevxzZS516tK3D`
- **폴더 URL**: https://drive.google.com/drive/folders/1F7Tzmrkb569tXS2K6ztevxzZS516tK3D
- **필수 MIME 타입**: `application/vnd.android.package-archive`
- **보관 정책**:
  - 이전 버전 APK를 덮어쓰거나 삭제하지 않고 **버전별로 누적 보관**합니다(문제 발생 시 즉시 직전 버전으로 롤백 가능).
  - 공유 권한은 기본 비공개(소유자 본인 Google 계정 전용)를 유지하며, 공개 링크(`anyone`)로 열지 않습니다.

---

## 4. AI 에이전트용 표준 빌드 & 업로드 절차

Google Drive 배포용 APK는 디버그 전용 `Alex 화면 모음` 앱을 제외하고 실제 `Alex` 앱 1개만 설치되도록 **항상 서명된 릴리즈 빌드(`assembleRelease`)**를 사용합니다.

> **서명 키 보안 규칙**:
> - 로컬 서명 키스토어(`C:\Users\yjl86\.android\my-butler-release.jks`)와 `keystore.properties`는 `.gitignore`로 제외되어 있으며 **절대 Git에 커밋하지 않습니다.**
> - 항상 같은 서명 키를 유지해야 이후 새 버전 APK를 기존 앱 위로 데이터 손실 없이 업데이트 설치할 수 있습니다(최초 디버그→릴리즈 전환 시에만 기존 디버그 앱을 1회 삭제 후 설치).

새 버전을 배포할 때 아래 순서를 그대로 따릅니다.

1. **버전 갱신**: `app/build.gradle.kts`의 `versionCode` (`+1`)와 `versionName` 수정.
2. **테스트 및 릴리즈 APK 빌드** (JDK 17 사용):
   ```powershell
   .\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
   ```
3. **컨벤션 파일명으로 복사**:
   - 원본: `app/build/outputs/apk/release/app-release.apk`
   - 대상 파일명: `my-butler-v<versionName>-b<versionCode>-<YYYYMMDD>.apk`
4. **Google Drive 업로드**:
   ```powershell
   gdrive mutate upload "<staging-path>\my-butler-v<versionName>-b<versionCode>-<YYYYMMDD>.apk" `
     --parent 1F7Tzmrkb569tXS2K6ztevxzZS516tK3D `
     --mime-type "application/vnd.android.package-archive"
   ```
5. **히스토리 기록**: 아래 5번 표에 새 버전 한 줄을 추가합니다.

---

## 5. 배포 히스토리

| 버전 (`versionName`) | 빌드 (`versionCode`) | 날짜 (KST) | APK 파일명 | 주요 변경 사항 |
|---|---|---|---|---|
| `0.3.0` | `b4` | 2026-12-23 | `my-butler-v0.3.0-b4-20261223.apk` | (디버그 빌드) 앱 내 TTS 음성 설정 화면(`VoiceSettingsScreen`) 추가, Gemini TTS(WAV)/Cloud TTS(MP3) 연동, 음성 요청 타임아웃 20초 보강 |
| `0.3.1` | `b5` | 2026-12-24 | `my-butler-v0.3.1-b5-20261224.apk` | 서명된 릴리즈 빌드로 전환 (`Alex 화면 모음` 디버그 테스트 앱 제외, 실제 `Alex` 앱 1개만 설치) |
| `0.3.2` | `b6` | 2026-12-25 | `my-butler-v0.3.2-b6-20261225.apk` | Google TTS 초반 볼륨 작아짐 보완(오디오 포커스·최대 볼륨 명시), 음성 요청 타임아웃 35초 확대 |
| `0.3.3` | `b7` | 2026-12-25 | `my-butler-v0.3.3-b7-20261225.apk` | Google TTS 단일 목소리(`Kore`) 통일, 현재 파트 우선 요청·실패 시 1회 재시도 후에만 안드로이드 기본 TTS 폴백 |
| `0.4.0` | `b8` | 2026-12-26 | `my-butler-v0.4.0-b8-20261226.apk` | 앱 사용성 전면 개선: 원탭 빠른 질문 칩·말로 풀 브리핑 호출·실시간 음성 파동·햅틱, 브리핑 이전/점프·답변 다시 듣기/스크롤, 홈 날씨 표시·통합 설정·알람 라벨/스누즈/브리핑 토글/미리 듣기, 무음 브리핑·대화 기록 화면 |
| `0.4.1` | `b9` | 2026-12-27 | `my-butler-v0.4.1-b9-20261227.apk` | Google TTS 초반 볼륨 작아짐 근본 개선: WAV를 `AudioTrack` 직접 출력으로 전환, `-75dB` 비가청 디더 350ms 앰프 워밍업 및 세션 AudioFocus 유지 |
| `0.4.2` | `b10` | 2026-12-27 | `my-butler-v0.4.2-b10-20261227.apk` | 브리핑·음성 출력을 `USAGE_ALARM` → `USAGE_MEDIA`(저지연)로 전환해 삼성/안드로이드 알람 강제 1~2초 페이드인 제거(미디어 볼륨 0일 때 알람 볼륨 자동 보정) |
| `0.4.3` | `b11` | 2026-12-27 | `my-butler-v0.4.3-b11-20261227.apk` | 브리핑 초반 3초 공백 제거(당일 음성 프리페치·실제 재생 시점 `Thinking→Speaking` 전환·간격 단축), 앱 시작 시 `IMPORTANCE_HIGH`+`setBypassDnd(true)` 알람 채널 즉시 등록(방해 금지 예외 앱 노출) |
| `0.4.4` | `b12` | 2026-12-27 | `my-butler-v0.4.4-b12-20261227.apk` | 시계 화면 전체 탭 시 오작동으로 듣기 진입하던 문제 제거, 전용 `Alex에게 묻기` 버튼으로만 듣기 진입(야간 모드 화면 밝히기는 유지) |
| `0.4.5` | `b13` | 2026-12-28 | `my-butler-v0.4.5-b13-20261228.apk` | 브리핑 준비 중 무한 대기/멈춤 수정(`AudioTrack` 저지연 예외 제거 및 `MediaPlayer` 폴백, 동일 문장 중복 TTS 요청 병합, 메인 스레드 상태 전환 보장) |
| `0.4.6` | `b14` | 2026-12-28 | `my-butler-v0.4.6-b14-20261228.apk` | 홈 하단 `[브리핑 듣기]`·`[Alex에게 묻기]` 배치 정리, 브리핑 `끝내기` 일반 버튼화, 브리핑 후 자동 질문 대기·야간 모드 시작 시간 설정 추가, 브리핑/대화 중 자동 복귀 방지, 실패 시 `다시 해보기` 및 시황 탭 새로고침 |
