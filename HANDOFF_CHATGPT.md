# LabelPrintApp 이어서 수정하기 (인수인계 프롬프트)

아래 내용을 읽고 이 안드로이드 앱을 이어서 수정해 주세요. 답변과 앱 안의 문구는 한국어로 써 주세요.

## 최신 상태: v1.12 (2026-12-11, 아래 과거 기록보다 우선)

- 사용자 요청: 인쇄 도중 프린터가 멈추거나 오류가 나도 실제로 찍힌 장수를 정확히 알고 싶음.
- GoDEX 매뉴얼 사이트에 접속하지 못해 프린터의 장수 세기 명령은 쓰지 않음(확인되지 않은 명령에 기대지 않음).
- v1.12: "한 장씩 확인하며 인쇄"(`PrinterSettings.countEach`, 기본 켬). `PrintCounter`가 ^P1 작업을 한 장씩 보내고 `~S,CHECK`로 인쇄 중(50/60) 뒤 준비(00)를 확인한 다음 장을 보냄. 50을 못 봤으면 한 장 시간(`labelMs`)의 80%가 지난 뒤의 00만 인정.
  - 보내기 전 오류(NOT_READY)·연결 실패(SEND_FAILED)는 찍힌 장수가 정확. 보낸 장을 찍는 중 오류(ERROR)·응답 없음(NO_REPLY)이면 그 한 장은 불확실(uncertain=1)로 두고 사람에게 "제대로 찍혔음 / 안 찍힘·불량"을 물음.
  - 인쇄 중 진행 막대와 "지금 장까지 찍고 멈춤". 멈춘 뒤 "남은 N장 이어서 인쇄"는 같은 인쇄 기록에 더함.
  - `PrintLog`에 `requested, uncertain, verified` 추가. 기록 화면에 "7장 찍음 (요청 10장)", 확인 안 된 장 표시. 예전 방식(한 번에 보냄)은 "N장 보냄"으로 표시.
  - 단위 테스트 58개 통과(새 `PrintCounterTest` 11개, 가짜 프린터로 오류·멈춤·연결 끊김 시나리오). 실제 프린터에서 확인 필요: 한 장마다 멈췄다 나가는 속도, 오류 해제 후 프린터가 멈췄던 장을 다시 찍는지.

## 이전 상태: v1.11 (2026-12-02)

- 사용자가 v1.10 인쇄가 잘 된다고 확인. PDF·PNG·JPG를 라벨 영역에 맞춰 인쇄하는 기능을 요청.
- v1.11: 인쇄 영역마다 "글자 / 그림 (PDF·PNG·JPG)"을 고름. `PrintArea`에 `image, imagePath, imageName, imageFit, trimWhite, dither, threshold` 추가(Store에 저장, 예전 데이터는 글자 영역으로 읽힘).
  - 파일 고르기는 안드로이드 문서 선택기(`rememberFilePicker`, OpenDocument)라 폰 저장소·다운로드·구글 드라이브 모두 됨. 종류는 파일 앞부분으로 판별(`ImageFit.kindOf`).
  - PDF는 `PdfRenderer`로 고른 쪽을 300dpi(긴 변 최대 3000px) 흰 바탕 PNG로 바꿔 `files/images/areas/`에 저장. PNG·JPG도 EXIF 회전 반영, 투명은 흰색으로 채워 PNG로 저장. 여러 쪽이면 쪽 선택 창.
  - 인쇄 때 `Imaging.renderImage`가 영역 크기(dot)에 맞춰 그림(맞춤: 비율 유지/꽉 채우기/늘리기, 흰 여백 자동 자르기)을 그리고 `ImageFit.toMono`로 흑백(기준값 또는 Floyd–Steinberg 디더링, 진하기 40~230)으로 바꿈. 이후 회전·거꾸로·위치 보정·EZPL `Q` 전송은 글자 영역과 같은 경로.
  - 라벨 설정에 "라벨 전체를 영역으로", "그림 비율로 영역 맞추기"(`Ezpl.fullLabelArea`, `Ezpl.fitAreaToAspect`) 버튼과 흑백 미리보기.
  - 그림 영역은 배치번호·Best Before 필수 조건에서 빠짐(`Ezpl.uses`). 파일이 없으면 저장·인쇄를 막음(`Ezpl.missingImage`). 안 쓰는 그림 파일은 `Store.cleanAreaImages`가 정리(설정 복사로 여러 라벨이 같은 파일을 쓸 수 있어 참조를 확인).
  - 단위 테스트 47개 통과(새 `ImageFitTest` 13개). 실제 폰·프린터 인쇄는 사용자 확인 필요.

## 이전 상태: v1.10 (2026-11-12)

- 사용자가 v1.9 거꾸로 인쇄 적용 시 인쇄됨을 확인. Windows 설정 사진은 용지 폭47mm/길이300mm, Portrait 180°. 앱에서 전체 인쇄 위치를 이동하도록 요청.
- v1.10: `LabelTemplate.printOffsetXmm/printOffsetYmm` 기본0. 인쇄 화면에서 0.1/0.5/1mm 화살표 이동 또는 부호 있는 mm 직접 입력, 즉시 라벨별 저장/초기화. 회전 후 프린터 좌표(미리보기 기준 오른쪽/아래가 양수)에 더함. 미리보기도 동일한 `areaPlacement`를 사용. 영역 밖으로 벗어나면 인쇄 차단. 기존 라벨 설정 복사 시 거꾸로 옵션과 보정값도 복사함.

- 사용자가 v1.2 실제 인쇄 성공과 이후 300 × 47mm 라벨의 중간 멈춤 해소를 확인함. 현재 문제는 v1.8에서 거꾸로 인쇄를 저장해도 결과가 같다는 보고임. 기존 코드의 원인은 확정하지 못했으며 저장 실수라고 단정하지 말 것.
- v1.3~1.8에는 사진 등록, 인쇄 기록, 머리말 선택, 설정 복사, 사진 크롭, 무지 라벨 문구 목록, 앱 배치 저장과 선택적 Apps Script 시트 동기화, 거꾸로 인쇄가 추가됨. 시트 쓰기 연동은 실제 확인 전임.
- v1.9: 인쇄 화면에서 거꾸로 인쇄를 즉시 저장하며 바꿀 수 있음. 앱 버전 표시, 용지 진행 방향 미리보기(위쪽이 먼저 나옴), 전송 결과와 로그에 방향 및 전송 데이터 SHA-256 앞 12자리 추가.
- `Imaging.buildJob`은 기본 방향(t.rotation)으로 비트맵을 돌린 후 `Ezpl.pack(..., upsideDown)`에서 두 축을 뒤집음. 위치는 `Ezpl.areaPlacement`에서 180도 보정. 홀수 폭 비트맵의 바이트 패딩 전에 뒤집도록 테스트함. 300 × 47mm 라벨의 네 방향 위치 반전도 테스트함. 실제 프린터 결과는 사용자의 확인이 필요함.
- 버전별 소스와 태그는 GitHub, APK는 기존 Drive 폴더에 배포. 빌드는 JDK 17, 기존 GRADLE_USER_HOME=C:/Users/GGPC/.gradle로 `gradlew.bat clean assembleDebug testDebugUnitTest` 사용.

## 0. 과거 상태 (v1.2)

- **버전 관리는 GitHub**: https://github.com/nzfreeman/MobilelabelPrint (`main` 브랜치, 버전마다 `vX.Y` 태그). 빌드 결과물, APK, `local.properties`는 `.gitignore`로 제외.
- **v1.2에서 사진 기반 영역 설정을 없애고 수동 입력으로 바꿈.**
  - 라벨 설정(`EditScreen.kt`): 라벨 가로·세로·간격(mm), 프린터에서 먼저 나오는 쪽, 인쇄 영역 개수(1~4), 영역마다 왼쪽·위에서의 위치와 가로·세로(mm), 인쇄할 내용, 글자 크기(pt), 굵게, 가운데 정렬.
  - 모델: `PrintArea`(xMm, yMm, wMm, hMm, text, fontPt, bold, centered), `LabelTemplate.areas`. 내용의 `{BATCH}`, `{MFG}`, `{BB}`가 입력값으로 바뀜. MFG가 비면 `{MFG}`가 있는 줄은 빠짐.
  - 인쇄: `Imaging.buildJob`이 영역마다 비트맵을 그려 EZPL `Q` 그래픽을 하나씩 넣음(`Ezpl.areaPlacement`, `Ezpl.job(graphics)`).
  - 미리보기: `Imaging.previewLabel`이 입력한 크기의 흰 라벨 위에 영역(빨간 사각형)과 글자를 그림.
  - 목록·인쇄 화면은 `PrintScreen.kt`로 옮김. 사진 촬영/갤러리/드라이브 라벨 가져오기 버튼과 `fitArea`(영역 자동 확대)는 삭제. 지정한 pt가 영역보다 크면 줄이고 경고를 보여 줌.
  - 예전에 저장한 라벨은 불러올 때 `Ezpl.legacyAreas`로 mm 영역 하나로 자동 변환.
- **아직 확인 안 된 것**: v1.2는 빌드와 단위 테스트만 통과했고 실제 폰·프린터에서는 찍어 보지 않음. "인쇄 도중 멈춤"의 원인도 확정되지 않음(7번 참고). 멈출 때 프린터 LED 색과 앱에 뜨는 문구를 사용자에게 받아야 함.

## 1. 앱이 하는 일

꿀 제품 라벨에 **배치번호, Best Before, MFG Date**를 덧인쇄하는 안드로이드 앱입니다.

- 라벨 디자인 사진(구글 드라이브 공개 폴더에서 받음)을 불러와 인쇄할 빈 영역을 정합니다.
- 구글 시트에서 배치 목록(배치번호, MGO/UMF용 Best Before 등)을 읽어 고를 수 있습니다.
- "무지 라벨"은 사진 없이 문구 템플릿(`{BATCH}`, `{MFG}`, `{BB}`) 전체를 인쇄합니다.
- 글자는 안드로이드 Canvas로 **비트맵을 그려서** 프린터에 1bpp 그래픽(EZPL `Q` 명령)으로 보냅니다. 프린터 내장 글꼴은 쓰지 않습니다.

## 2. 프린터와 연결

- 프린터: **Godex EZ2350i**, 300 dpi, 열전사/감열, 최대 용지 폭 약 60 mm
- 연결: 와이파이 같은 망에서 **raw TCP 192.168.68.55:9100**
- 명령어: Godex **EZPL**
  - 작업 머리: `^Q길이,간격` `^W폭` `^H농도(0~19)` `^P매수` `^S속도(2~7)` `^AT`/`^AD` `^C1` `^R왼쪽여백` `^E정지위치` `^L`
  - 그래픽: `Qx,y,한줄바이트수,높이` + 비트맵 바이트 + `E`
  - 상태 조회: `~S,CHECK` → 두 자리 코드. **00 준비, 50 인쇄 중, 60 데이터 처리 중은 정상**입니다. 01/02 용지 없음·걸림, 03 리본 없음, 04 헤드 열림, 09 문법 오류, 20 일시정지 등.
  - 오류 해제: `~S,CANCEL`

## 3. 프로젝트 구조

위치: `C:\Users\GGPC\Documents\VectorCraft\LabelPrintApp` (Kotlin, Jetpack Compose, git 저장소 아님)

| 파일 | 내용 |
|---|---|
| `app/build.gradle.kts` | applicationId `com.labelprint.godex`, versionCode / versionName |
| `app/src/main/java/com/labelprint/godex/Models.kt` | `NRect`, `PrintOptions`(글자 크기 `fontPt`, 글꼴, 굵게, 줄 배치 등), `LabelTemplate`(폭/길이 mm, 회전, 인쇄 영역, 여백, anchor), `PrinterSettings`(IP, 농도, 속도 등) |
| `Ezpl.kt` | 인쇄 문구 만들기, 영역 좌표 변환(`areaInLabel`, `mmBox`, `withMmBox`, `placement`), 1bpp 변환(`pack`), EZPL 작업 만들기(`job`), 상태 코드 해석(`statusText`, `isOk`, `isBusy`) |
| `Imaging.kt` | 사진 불러오기, 빈 영역 자동 찾기, **글자 그리기 `renderText`**, 지정 크기에 맞춰 영역 넓히기 `fitArea`, 인쇄 데이터 `buildJob`, 미리보기 `preview` |
| `MainActivity.kt` | 화면들(라벨 목록, 인쇄 화면, 설정). 인쇄 버튼 처리와 인쇄 후 상태 확인은 600줄 근처 |
| `EditScreen.kt` | 라벨 설정 화면(종이 가로/세로 mm, 라벨 간격, "프린터에서 먼저 나오는 쪽" 회전, 인쇄 영역) |
| `Net.kt` | 구글 드라이브/시트 읽기, `PrinterClient`(9100 포트 송신, 상태 조회) |
| `SheetData.kt` | 시트 CSV 파싱, 날짜 형식 변환 |
| `Store.kt` | 라벨·설정 JSON 저장/불러오기 |
| `app/src/test/.../EzplTest.kt`, `SheetDataTest.kt` | 단위 테스트 |

좌표 개념: "디자인 방향"(라벨을 글자가 바로 보이게 놓은 방향)과 "프린터 방향"(폭 = 헤드 방향, 길이 = 용지 진행 방향)이 따로 있습니다. `rotation`이 90/270이면 디자인 가로 = 프린터 길이입니다(`Ezpl.designSize`).

## 4. 빌드 방법 (Windows)

시스템에 JAVA_HOME이 없으므로 직접 지정해야 합니다.

```bash
cd /c/Users/GGPC/Documents/VectorCraft/LabelPrintApp
export JAVA_HOME=/c/Users/GGPC/android-dev/jdk/jdk-17.0.21+9
./gradlew.bat assembleDebug testDebugUnitTest
```

- Android SDK: `C:/Users/GGPC/android-dev/sdk` (`local.properties`에 설정됨), Gradle 8.7
- 결과물: `app/build/outputs/apk/debug/app-debug.apk`

## 5. APK 배포 규칙

- 수정해서 빌드할 때마다 `app/build.gradle.kts`의 **versionCode를 1 올리고 versionName도 올립니다**.
- APK 이름을 `LabelPrintApp-v버전.apk`로 바꿔서 구글 드라이브 폴더
  https://drive.google.com/drive/folders/16E_GTyJwjxE41ZNT6naiXq0V116jb3pp 에 올립니다.
- 현재 버전: **1.1 (versionCode 2)**. 파일 `LabelPrintApp-v1.1.apk`가 프로젝트 폴더에 있습니다. 드라이브 업로드는 아직 안 됐습니다(자동 업로드가 권한 문제로 막혀서 직접 올려야 함).

## 6. 지금까지 된 것

- 인쇄 자체는 잘 됩니다(배치번호, Best Before, MFG Date).
- v1.1에서 고친 것:
  1. **글자 크기 설정이 안 먹는 문제.** 원인: `fontPt`는 `renderText`까지 제대로 전달되지만, 지정 크기가 인쇄 영역보다 크면 들어갈 때까지 줄였고, 그 결과가 자동(0) 모드의 최대 크기와 같아서 바뀌지 않는 것처럼 보였음. 수정: `Imaging.fitArea`가 지정 크기에 필요한 크기만큼 인쇄 영역을 라벨 여백 안에서 넓힘(anchor 쪽 가장자리는 고정). `buildJob`, `preview`, 인쇄 전 확인 모두 이 넓힌 영역을 씀. 넓혔으면 미리보기 아래에 안내 문구, 여백 안에도 안 들어가면 줄였다는 경고가 나옴.
  2. **"1장을 보냈지만 프린터가 오류 상태입니다: 상태 코드 50".** 원인: 50은 "인쇄 중"인데, 보낸 뒤 1.5초 만에 상태를 물어보고 00이 아니면 오류로 처리했음. 수정: 50/60을 정상으로 보고(`Ezpl.isOk`, `isBusy`), (라벨 길이+간격)/속도 × 매수만큼 기다린 뒤 확인, 아직 50/60이면 2초 간격으로 최대 15번 더 확인.
  3. 라벨 설정 화면에서 프린터 기준 폭이 60 mm를 넘으면 빨간 경고를 띄움.

## 7. 남은 문제와 지금까지 파악한 것

1. **인쇄가 되다가 도중에 멈춤.** 사용자 화면에서 용지 설정이 47×143 mm와 300×47 mm 사이에서 바뀌어 있었음. 가장 유력한 원인은 `^Q`(길이)/`^W`(폭)로 보내는 값이 실제 라벨과 달라서 프린터가 간격 센서로 라벨을 찾다가 멈추는 것. 확인할 것:
   - 실제 라벨 크기와 롤 방향(어느 쪽이 먼저 나오는지)을 사용자에게 확인하고, `EditScreen.kt`의 가로/세로/회전 값이 맞게 저장되는지 확인.
   - `EditScreen.kt`의 `NumField`는 `remember { mutableStateOf(value) }`로 처음 값만 기억함. 숫자를 입력하는 도중의 값(예: "1", "14")마다 즉시 템플릿이 바뀌고 `withMmBox`로 영역이 잘림. 회전을 바꿔도 칸의 글자는 새로 고쳐지지 않음. 300 같은 엉뚱한 값이 여기서 생겼을 수 있음.
   - 상태 확인을 위한 두 번째 TCP 연결이 인쇄 중에 끼어드는 것이 원인일 가능성도 낮게나마 있음(v1.1에서는 인쇄가 끝날 시간만큼 기다린 뒤 물어봄).
   - `^E`(정지 위치), `^AT`/`^AD` 설정이 라벨 종류와 맞는지.
2. **글자 크기**: v1.1 수정이 실제 인쇄에서 원하는 대로 나오는지 사용자 확인이 필요함. 영역이 넓어지면 라벨 디자인과 겹칠 수 있음.

## 8. 다음 할 일

1. 사용자가 v1.1로 인쇄해 보고 결과(특히 멈춤 여부, 라벨 설정 화면 캡처)를 받는다.
2. 멈춤이 계속되면 위 7-1 항목을 차례로 확인하고, 필요하면 `NumField`를 입력이 끝났을 때(포커스 해제 또는 확인 버튼) 값을 반영하도록 고친다.
3. 고칠 때마다 단위 테스트를 돌리고, 버전을 올려 빌드하고, 5번 규칙대로 드라이브에 올린다.
