# 포토클린 (PhotoClean) — 안드로이드 네이티브 앱

> **광고 0 · 서버 0 · 계정 0 · 1회 결제(₩9,900) 안드로이드 사진·동영상 정리 앱**
> `business/photoclean-spec.md` 설계서의 불변식 8가지를 실제 Kotlin + Jetpack Compose 코드로 구현한 프로젝트입니다.

- 패키지명(applicationId): `com.photoclean.app`
- 버전: `versionCode = 1`, `versionName = "1.0.0"`
- SDK: `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26` (Android 8.0+)
- 스택: Kotlin 2.2.21 · Jetpack Compose (Material 3, Compose BOM 2025.06.01) · AGP 8.11.1 · Gradle 8.13 · JDK 17
- 결제: Google Play Billing Library 7.1.1 · 1회성 인앱 상품 `photoclean_pro_once`

---

## 1. 핵심 보장 (설계 불변식 ↔ 코드)

| 불변식 | 구현 위치 |
|---|---|
| ① 삭제는 3단계 (스와이프 → 검토 그리드 → OS 확인) | `SwipeReviewScreen` → `TrashConfirmScreen`(1.4초 길게 누르기) → `SafeDeleteManager.createTrashRequest()` → OS 확인창 |
| ② 자동 삭제 금지 · 사전 체크 0개 | `PhotoAnalyzer` 는 후보만 제안. `TrashConfirmScreen` 확정 버튼은 1.4초 홀드. Pro 일괄 선택도 빈 체크박스에서 시작 |
| ③ 한 번의 삭제는 한 범위 | 휴지통 검토 목록(현재 세션에서 사용자가 담은 항목)에만 `createTrashRequest` 1회 요청 |
| ④ 숫자는 실측 | `MediaStore` 의 실제 `SIZE` 합계만 사용 (`Formatters.bytes`, `AnalysisSummary`) |
| ⑤ 광고 0 = 네트워크 0 | `AndroidManifest.xml` 에 `INTERNET` 권한 **없음**. 광고·분석 SDK 의존성 0 |
| ⑥ 구독 없음 | Billing 은 `ProductType.INAPP` 1회성 상품만. 갱신·체험·해지 개념 없음 |
| ⑦ 진행은 항목 단위로 저장 | `SessionStore.saveDecision()` 즉시 `SharedPreferences.apply()` + 스냅샷 JSON |
| ⑧ 정직한 안내 | `ReceiptScreen` — "휴지통에 있는 동안은 공간이 늘지 않아요" + `지금 바로 공간 비우기` |

### 권한 (매니페스트에 선언된 전부)

```xml
<uses-permission android:name="android.permission.READ_MEDIA_IMAGES" />          <!-- Android 13+ -->
<uses-permission android:name="android.permission.READ_MEDIA_VIDEO" />           <!-- Android 13+ -->
<uses-permission android:name="android.permission.READ_MEDIA_VISUAL_USER_SELECTED" /> <!-- Android 14+ 부분 허용 -->
<uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE"
    android:maxSdkVersion="32" />                                                <!-- Android 12L 이하 -->

<!-- Play Billing Library(7.1.1)가 내부 datatransport 매니페스트로 자동 병합하는 네트워크 권한을 제거 -->
<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" tools:node="remove" />
```

- **최종 APK 의 권한은 다음이 전부입니다** (실제 빌드 후 `aapt2 dump permissions` 로 확인함):

  ```
  android.permission.READ_MEDIA_IMAGES
  android.permission.READ_MEDIA_VIDEO
  android.permission.READ_MEDIA_VISUAL_USER_SELECTED
  android.permission.READ_EXTERNAL_STORAGE (maxSdkVersion=32)
  com.android.vending.BILLING                      ← Google Play 1회 결제용 Play 전용 서명 권한
  com.photoclean.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION (앱 내부용)
  ```

- **`INTERNET` · `ACCESS_NETWORK_STATE` 권한 없음** — 광고 SDK 0, 분석 SDK 0, 서버 전송 0을 최종 APK 매니페스트 수준에서 증명합니다.
  Play Billing Library 는 자체 매니페스트로 `INTERNET`·`ACCESS_NETWORK_STATE` 를 병합해 오지만, Play 결제는 앱이 직접 네트워크를 쓰지 않고 **Play 스토어 앱과 IPC 로 통신**(실제 네트워크는 `INTERNET` 권한을 가진 Play 스토어가 처리)하므로 두 권한을 `tools:node="remove"` 로 제거해도 결제가 동작합니다. 워크플로의 **Verify zero network permissions in APK** 단계가 릴리스마다 두 권한이 되살아나지 않았는지 검사합니다.
- 위치·연락처·카메라·마이크 권한 없음. EXIF GPS 는 읽지도 않습니다.
- `android:allowBackup="false"` — 앱 데이터(정리 결정·스캔 캐시)는 기기 밖으로 백업되지 않습니다.

---

## 2. 프로젝트 구조

```
photoclean-android/
├── settings.gradle.kts / build.gradle.kts / gradle.properties
├── gradle/libs.versions.toml            # 버전 카탈로그
├── gradle/wrapper/ + gradlew(.bat)      # Gradle 8.13 래퍼 (바로 실행 가능)
├── .github/workflows/android-build.yml  # GitHub Actions 자동 APK/AAB 빌드
├── store/
│   ├── privacy-policy.html              # 한국어 개인정보처리방침 (Play 등록용)
│   └── play-store-listing.md            # 스토어 등록 문구 초안 (앱 이름·설명·키워드)
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/…                    # 앱 이름, 테마(라이트/다크), 런처 아이콘
        │   └── java/com/photoclean/app/
        │       ├── MainActivity.kt
        │       ├── PhotoCleanApp.kt     # Scaffold·권한 요청·Photo Picker·화면 전환
        │       ├── MainViewModel.kt     # 상태 + 세션 복원/저장 + 화면 이동
        │       ├── model/Models.kt      # MediaItem, CleanCategory, 후보/그룹/AnalysisResult
        │       ├── data/
        │       │   ├── MediaScanner.kt       # MediaStore 사진·동영상 스캔 + URI 가져오기
        │       │   ├── PhotoAnalyzer.kt      # dHash(64bit)·라플라시안 분산·그룹핑·스크린샷·대용량
        │       │   ├── SafeDeleteManager.kt  # createTrashRequest / createDeleteRequest
        │       │   └── SessionStore.kt       # 결정 즉시 저장 + 스냅샷 + 이어하기
        │       ├── billing/BillingManager.kt # 1회성 인앱 결제 스켈레톤
        │       ├── export/ReportExporter.kt  # Pro: 정리 리포트 PDF
        │       ├── util/Formatters.kt · MediaPermissions.kt
        │       └── ui/
        │           ├── theme/Color.kt · Type.kt · Theme.kt
        │           ├── components/Common.kt · Thumbnails.kt
        │           └── screens/
        │               ├── ScanHomeScreen.kt
        │               ├── SwipeReviewScreen.kt
        │               ├── TrashConfirmScreen.kt
        │               ├── ReceiptScreen.kt
        │               └── ProDialog.kt
        └── test/java/com/photoclean/app/data/PhotoAnalysisCoreTest.kt
```

---

## 3. 판정 로직 요약 (`PhotoAnalysisCore`)

| 카테고리 | 규칙 | 비고 |
|---|---|---|
| **중복·연사** | 같은 SHA-256 내용 해시(완전 중복) **또는** 촬영시각 2초 이내 + 같은 해상도 + 64비트 dHash 해밍 거리 ≤ 12 → Union-Find 그룹 | 그룹에서 가장 선명한 1장을 **지킬 1장(keeper)** 으로 남기고 나머지만 후보. 카드 아래 필름스트립으로 그룹 전체 비교 |
| **스크린샷** | 파일명·경로 키워드(`screenshot`, `스크린샷`, `캡처`, `capture` …) **또는** 세로 비율 ≥ 1.8 & 높이 ≥ 1200px (`IMG_` 로 시작하는 카메라 파일명 제외) | — |
| **흔들림·저화질** | 256px 회색조에서 4이웃 라플라시안 응답 **분산**이 낮은 하위 구간(하위 25% + 절대 임계 100 미만, 또는 30 미만) | **'의심' 표시만.** 자동 선택·자동 삭제 없음 |
| **대용량 파일** | 동영상 ≥ 80MB (용량 내림차순, 동영상 먼저) · 원본 사진 ≥ 12MB | 동영상 카드에는 **재생 미리보기**(VideoView 다이얼로그) 필수 |

- 인사이트 문구: 가장 큰 건이 동영상이면 *"가장 큰 건 동영상 3개(1.97GB)예요. 사진만 지우면 100MB도 안 줄어요."* 를 스캔 화면에 표시.
- 스캔한 사진은 임시 캐시(`filesDir/scan_cache.json`)에만 저장되고, **네트워크로 전송하는 코드가 존재하지 않습니다.**
- 순수 로직(그룹핑·스크린샷·흔들림·대용량)은 `PhotoAnalysisCore` 로 분리해 JVM 단위 테스트(`PhotoAnalysisCoreTest`, 9개)로 검증합니다.

### 삭제 안전장치

- Android 11+(API 30+): `MediaStore.createTrashRequest()` → OS 확인창 → **30일 휴지통**. 영구 삭제는 `MediaStore.createDeleteRequest()` 를 "지금 바로 공간 비우기" + 앱 확인 대화상자 뒤에만 사용.
- Android 10 이하(API 26–29): 시스템 휴지통 API가 없으므로 화면에 정직하게 안내하고 영구 삭제만 시도(`ContentResolver.delete`). 시스템이 거부한 항목은 실패로 표시하며 임의로 우회하지 않습니다.
- 확정 버튼은 **1.4초 길게 누르기** — 손을 떼면 즉시 취소.

---

## 4. Android Studio 에서 실행

1. **Android Studio Narwhal 2025.1.2 이상** (AGP 8.11.1 · JDK 17 요구)을 설치합니다.
2. Android SDK Manager 에서 **Android SDK Platform 36** 과 **Build-Tools 36.0.0** 을 설치합니다.
3. Android Studio → *Open* → 이 폴더(`business/photoclean-android`)를 엽니다. Gradle 8.13 래퍼가 포함되어 있어 별도 설정 없이 동기화됩니다.
4. 에뮬레이터(이미지 몇 장이 있는 Android 14/15/16 기기) 또는 안드로이드 폰을 연결하고 **Run ▶**.
5. 첫 화면에서 `내 폰 사진 불러오기` → 사진/동영상 읽기 권한 허용 → 스캔이 끝나면 카테고리 또는 `정리 시작하기`.

### 명령줄 빌드

```bash
# JDK 17 과 ANDROID_HOME(SDK 36)이 설정된 환경에서
./gradlew testDebugUnitTest     # 판정 로직 단위 테스트
./gradlew assembleDebug         # app/build/outputs/apk/debug/app-debug.apk
./gradlew bundleRelease         # app/build/outputs/bundle/release/app-release.aab
./gradlew assembleRelease       # 서명 설정이 있으면 서명된 APK (Play 등록은 AAB 권장)
```

- 릴리스 서명은 환경 변수 또는 루트의 `keystore.properties`(git 제외)로 주입합니다.

```properties
# keystore.properties (절대 커밋하지 마세요)
storeFile=/절대경로/photoclean-release.jks
storePassword=********
keyAlias=photoclean
keyPassword=********
```

```bash
keytool -genkeypair -v -keystore photoclean-release.jks -alias photoclean \
  -keyalg RSA -keysize 2048 -validity 10000
```

---

## 5. GitHub Actions 로 APK / AAB 빌드

워크플로 파일: `.github/workflows/android-build.yml` (이 폴더를 저장소 루트로 올렸을 때 동작합니다)

1. GitHub 에 새 저장소를 만들고 이 폴더의 내용을 푸시합니다.

   ```bash
   cd business/photoclean-android
   git init && git add . && git commit -m "PhotoClean v1.0.0 Android project"
   git branch -M main
   git remote add origin https://github.com/<계정>/<저장소>.git
   git push -u origin main
   ```

2. `main` 에 푸시하거나 Actions 탭에서 **Android Build → Run workflow** 를 누르면 다음을 자동 수행합니다.
   - JDK 17 · Android SDK Platform 36 · Build-Tools 36.0.0 설치
   - `./gradlew testDebugUnitTest`
   - `./gradlew assembleDebug` → `app-debug.apk`
   - `aapt2 dump permissions` 로 최종 APK 에 `INTERNET`·`ACCESS_NETWORK_STATE` 가 없는지 검증 (있으면 빌드 실패)
   - `./gradlew bundleRelease` → `app-release.aab`
   - 결과물을 **Artifacts** (`photoclean-build-<번호>`)로 업로드 (30일 보관)
3. **서명된 릴리스 AAB** 를 만들려면 저장소 *Settings → Secrets and variables → Actions* 에 다음 시크릿을 추가합니다.

   | 시크릿 이름 | 값 |
   |---|---|
   | `PHOTOCLEAN_KEYSTORE_BASE64` | `base64 -w 0 photoclean-release.jks` 결과 |
   | `PHOTOCLEAN_KEYSTORE_PASSWORD` | 키스토어 비밀번호 |
   | `PHOTOCLEAN_KEY_ALIAS` | 키 별칭 (예: `photoclean`) |
   | `PHOTOCLEAN_KEY_PASSWORD` | 키 비밀번호 |

   시크릿이 없으면 서명 없는 AAB 가 만들어집니다(Play Console 업로드 전 서명 필요).
4. 빌드한 `app-debug.apk` 는 테스터에게 직접 전달해 설치해 볼 수 있습니다. (인앱 결제는 Play 스토어에서 설치한 빌드에서만 동작합니다.)

---

## 6. Google Play 출시 절차 (개인 개발자 계정)

> 아래 요건은 `business/track4-app-rules.md` 에서 공식 문서 기준으로 확인한 내용입니다.

### 6-1. 계정 준비
- Play Console 등록비 **US$25 1회** (선불카드 불가). 개인 계정은 **신분증 + 본인 명의 카드** 확인, 한국 개인 계정은 **개발자 전화번호 OTP 인증**(스토어에 공개됨)이 필요합니다.
- 유료 기능(인앱 결제)을 배포하는 한국 개발자는 Play Console 에 **사업자등록번호 · 통신판매업 신고번호 · 발급 기관명**을 입력해야 합니다. (사업자등록·통신판매업 신고 선행 — 세무·행정 절차는 별도 확인)

### 6-2. 앱 등록
1. Play Console → **앱 만들기** (앱 이름 `포토클린`, 기본 언어 한국어, 무료 앱, 광고 포함 여부 **아니요**).
2. **앱 콘텐츠** 메뉴에서 다음을 모두 완료합니다.
   - **개인정보처리방침 URL**: `store/privacy-policy.html` 을 웹에 공개(GitHub Pages / Notion 공개 페이지 / 개인 도메인 등)한 주소를 입력. 파일 안 `[연락받을 이메일]` 을 실제 연락처로 바꾼 뒤 올리세요.
   - **데이터 안전성**: 아래 6-4 표대로 신고.
   - **콘텐츠 등급**: IARC 설문(폭력·성적·도박·광고 없음 → 전체 이용가 수준).
   - **타깃층**: 만 13세 이상(또는 전체). 아동·가족 대상 아님.
   - **광고**: 광고 포함 안 함.
3. **앱 액세스**: 모든 핵심 기능이 사진 읽기 권한만 허용하면 사용 가능하다고 안내(계정·로그인 없음). 심사용 계정 정보 없음.
4. **스토어 등록정보**: `store/play-store-listing.md` 초안을 사용. 앱 아이콘(512×512)·그래픽 이미지(1024×500)·스크린샷(최소 2장, 전화 1080×1920 권장)을 준비합니다.
5. **수익화 → 인앱 상품**: 상품 ID **`photoclean_pro_once`**, 가격 **₩9,900**, 유형 *1회성 인앱 상품*(구독 아님), 설명 "정식 버전: 정리 리포트 PDF 내보내기 · 대용량 일괄 선택 모드". 활성화 후 `BillingManager` 가 자동으로 상품 정보를 조회합니다.

### 6-3. 비공개 테스트 12명 × 연속 14일 (신규 개인 계정 필수)
2023-11-13 이후 생성된 개인 계정은 프로덕션 접근 전에 **비공개 테스트 참여자 12명 이상이 14일 연속 opt-in** 을 유지해야 합니다.

1. 먼저 **내부 테스트(internal testing)** 트랙으로 본인·지인 2~3명이 스캔→스와이프→휴지통→영구 비우기, Android 14 부분 허용, 회전·다크 모드, 앱 종료 후 이어하기를 점검합니다. (내부 테스트는 요건 없음)
2. **비공개 테스트(closed testing)** 트랙 만들기 → **테스터 12명 이상**의 Google 계정 이메일을 목록으로 추가하거나 Google 그룹을 연결합니다. (리뷰어·지인·커뮤니티에서 모집, 공식 문서도 지인 모집을 안내)
3. **서명된 AAB** 를 비공개 테스트 트랙에 업로드 → 검토 후 링크 배포. 테스터는 각자 **Play 스토어 링크에서 opt-in** 하고 앱을 설치해야 합니다.
4. 테스터에게 **14일 연속 테스트에 남아 있어 달라**고 미리 안내합니다. 중간에 opt-out 하면 그 사람은 카운트에서 제외되고 기간이 다시 계산될 수 있습니다.
5. Play Console 대시보드에서 12명×14일 요건 충족이 표시되면 **프로덕션 접근 신청** → 앱 설계·테스트 과정·출시 준비도 질문에 답변합니다.
6. 개인 계정 소유자는 **Play Console 모바일 앱의 안드로이드 기기 접근 확인(device verification)** 도 완료해야 배포할 수 있습니다.

> 실무 메모: 인앱 결제 테스트는 *설정 → 라이선스 테스트* 에 테스터 이메일을 등록하면 실제 청구 없이 결제 흐름을 검증할 수 있습니다. 테스터가 Play 스토어에서 설치한 빌드여야 Billing 이 동작합니다.

### 6-4. 데이터 안전성 신고 가이드 (Play Console → 앱 콘텐츠 → 데이터 안전성)

포토클린은 **수집·공유하는 데이터가 없습니다.** 아래처럼 신고합니다.

| 설문 항목 | 답변 |
|---|---|
| 앱이 사용자 데이터를 수집하거나 공유하나요? | **아니요** |
| 데이터 암호화 전송 | 해당 없음(전송 없음) |
| 사용자가 데이터 삭제를 요청할 수 있나요? | 해당 없음(계정 없음. 기기 설정 → 앱 정보 → 저장용량 삭제 또는 앱 삭제로 모든 로컬 데이터 삭제) |
| **사진 및 동영상** | "수집하지 않음". *참고:* Play 데이터 안전성에서 사진·동영상 "접근"은 기기에서 처리되고 수집·전송되지 않으면 신고 대상 아님. 설문에 기기 내 처리 목적을 적는 항목이 있으면 "앱 기능(사진 정리)"으로 기재 |
| **파일 및 문서** | 수집하지 않음 |
| **위치** | 수집하지 않음 (요청하지도, EXIF 위치를 읽지도 않음) |
| **개인 정보(이름·이메일 등)** | 수집하지 않음 (계정·로그인 없음) |
| **금융 정보** | 수집하지 않음 (결제는 Google Play 가 처리, 앱은 결제 수단 정보를 받지 않음) |
| **앱 활동 / 기기 또는 기타 ID** | 수집하지 않음 (분석 SDK 없음) |
| 광고 또는 마케팅 목적으로 데이터 사용 | 아니요 |
| 데이터 삭제 요청 | 해당 없음 |

추가로, **앱에 `INTERNET` 권한이 없다는 사실**을 데이터 안전성 검토 메모나 앱 설명에 남겨 두면 심사 시 근거가 됩니다. 매니페스트 병합 결과는 빌드 후 다음으로 확인할 수 있습니다.

```bash
./gradlew :app:processReleaseManifest
# app/build/intermediates/merged_manifest/release/AndroidManifest.xml 에 uses-permission 목록 확인
```

---

## 7. 알려진 한계와 정직한 메모

- **Android 10 이하**: 시스템 휴지통(30일 복구) API 가 없어 `createTrashRequest` 를 쓸 수 없습니다. 화면에서 안내 후 영구 삭제만 시도하며, 시스템이 거부한 항목은 지우지 못합니다. 실제 배포 기준은 **Android 11+ 권장**.
- **Android 14+ 부분 허용**: "선택한 사진만 허용" 상태에서는 선택한 사진만 스캔됩니다. 스캔 화면 상단 배너로 전체 접근을 안내합니다.
- **사진 선택(Picker)으로 불러온 항목**: OS 보안 정책상 `createTrashRequest` 가 거부될 수 있습니다(임시 읽기 권한). 이 경우 OS/앱 메시지로 안내하며, 갤러리 앱에서 직접 정리하는 것이 안전합니다. 기본 경로는 MediaStore 전체 스캔입니다.
- **스캔 속도**: 사진 1장당 256px 썸네일을 한 장씩 IO 로 디코딩합니다. 수천 장이면 수십 초~1분 이상 걸릴 수 있으며, 화면에 진행 장수를 표시합니다. 스캔 결과는 스냅샷으로 저장되어 다음 실행 때 다시 스캔하지 않아도 이어서 정리할 수 있습니다.
- **흔들림 의심 판정**은 절대 기준(라플라시안 분산) + 상대 백분위(하위 25%)를 함께 쓰는 보수적 휴리스틱입니다. 어두운 사진도 낮게 나올 수 있어 **"의심"이라는 표현만** 쓰고 후보에서 사용자가 직접 결정합니다.
- **결제(Billing)**: Play 스토어에 등록된 상품 ID `photoclean_pro_once` 가 있어야 결제창이 열립니다. 디버그 APK 사이드로드 상태에서는 "상품 정보를 불러오지 못했어요" 안내만 표시됩니다. 실제 구매가 이뤄지면 Google Play 구매 내역으로 복원됩니다.
- **리포트 PDF**: Android 10+ 는 `Download/PhotoClean/` 에 저장(저장 권한 불필요), Android 9 이하는 앱 전용 Documents 폴더에 저장됩니다.

---

## 8. 검증 기록

- 판정 로직 JVM 단위 테스트: `app/src/test/java/com/photoclean/app/data/PhotoAnalysisCoreTest.kt` (9개)
- 이 프로젝트는 작성 후 JDK 17 + Android SDK Platform 36 + Build-Tools 36.0.0 환경에서 직접 빌드해 확인했습니다.
  - `./gradlew testDebugUnitTest` → **9 tests, 0 failures**
  - `./gradlew assembleDebug` → `app-debug.apk` 생성 성공 (컴파일 경고 0)
  - `./gradlew bundleRelease` → R8 축소·리소스 축소·lintVital 통과, `app-release.aab` 생성 성공
  - `aapt2 dump permissions app-debug.apk` → `INTERNET`·`ACCESS_NETWORK_STATE` 없음 확인 (위 1장의 권한 목록 그대로)
  - 릴리스 병합 매니페스트도 동일하게 네트워크 권한이 제거된 것을 확인
- 미리 빌드된 산출물(로컬 검증용, `.gitignore` 의 `/dist/`):
  - `dist/photoclean-v1.0.0-debug.apk` — 폰에 바로 설치해 체험 가능 (디버그 서명)
  - `dist/photoclean-v1.0.0-release-unsigned.aab` — 서명 전 릴리스 AAB
- GitHub Actions 에서도 같은 빌드·테스트·권한 검증 단계가 실행됩니다.
- 출시 전 체크리스트
  - [ ] `store/privacy-policy.html` 연락처 이메일 채우기 → 공개 URL 호스팅
  - [ ] Play Console 인앱 상품 `photoclean_pro_once` (₩9,900, 1회성) 등록
  - [ ] 릴리스 키스토어 생성 → GitHub Secrets 등록 → 서명된 AAB 확인
  - [ ] 내부 테스트 → 비공개 테스트 12명 × 14일 → 프로덕션 접근 신청
  - [ ] 실기기에서 Android 14 "선택한 사진만 허용" · Android 11 휴지통 30일 복구 왕복 확인
