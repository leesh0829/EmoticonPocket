# 개발 및 릴리즈 안내

[앱 소개와 설치 방법](../README.md)

PC 전용 앱은 [`desktop`](../desktop/README.md)에 있으며 키보드를 포함하지 않습니다. Android Gradle 빌드와 별도로 `desktop/package.json`의 npm 명령으로 검증·배포 ZIP을 생성합니다.

- Java 17 소스, JDK 21 빌드
- Android min SDK 28 / compile·target SDK 35
- 프로젝트의 Gradle Wrapper 사용
- WSL 또는 Linux에서 빌드·JVM 테스트 가능. Android Studio GUI나 에뮬레이터는 필요하지 않습니다.

SDK 경로는 로컬 `local.properties` 또는 `ANDROID_HOME`으로 지정합니다. 검증 명령은 다음과 같습니다.

```bash
bash scripts/verify.sh
```

Python 릴리즈 메타데이터 테스트, Android JVM 테스트, debug/release APK 빌드를 실행합니다. 서명 환경변수가 없으면 로컬 release APK는 서명되지 않으며 게시용으로 사용하지 않습니다. 검증 기록은 `docs/validation-*.txt`에 있습니다. JVM 검증과 별도로 실제 갤럭시의 타건·화면 회전·메신저 첨부·설치 확인이 필요합니다.

## 버전 정책

`versionName`은 사용자에게 보이는 버전이고, `versionCode`는 업데이트 순서를 판단하는 내부 번호입니다. `versionCode`는 배포할 때마다 증가시킵니다. 현재 표시 버전 `0.12`의 내부 번호는 `26`입니다. 표시 버전을 다시 시작한 `0.1`의 내부 번호는 `15`로, 이전 `0.14` 설치본에서도 업데이트할 수 있습니다.

## 릴리즈 만들기

Android·PC를 함께 검증하려면 `desktop`에서 `npm ci`를 마친 뒤 저장소 루트에서 `bash scripts/verify-release.sh`를 실행합니다. Android JVM 테스트·APK 빌드와 Electron 테스트·Windows x64 ZIP 빌드를 수행합니다. GUI 디스플레이가 없는 Linux에서는 Xvfb가 필요합니다.

1. `app/build.gradle`의 `versionCode`를 증가시키고 `versionName`을 변경합니다.
2. 해당 버전 태그를 푸시합니다. 예: 버전 `0.2`라면 `v0.2`.
3. GitHub Actions가 두 플랫폼의 테스트·빌드와 Android 서명을 마친 뒤 APK, PC ZIP, `update.json`, `checksums.txt`를 초안 릴리즈에 올립니다. 업로드가 완료되면 공개하고 최신 릴리즈로 지정합니다. Actions에서 워크플로를 수동 실행할 수도 있습니다.

PC 앱 버전은 `desktop/package.json`과 lockfile을 함께 갱신합니다. 현재 PC 버전은 `0.2.0`이며, Android `v0.12` 릴리즈에 함께 배포합니다. Windows ZIP은 설치 프로그램이나 Windows 실행 파일을 WSL에서 실행하지 않고 생성합니다.

태그와 앱 버전이 다르면 게시하지 않습니다. 릴리즈 서명에는 저장소의 암호화된 Actions secrets를 사용합니다.

- `ANDROID_SIGNING_KEY_BASE64`: 기존 서명 키 파일을 Base64로 인코딩한 값
- `ANDROID_STORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

키 파일이나 비밀번호를 소스에 커밋하지 마세요. 같은 서명 키를 유지해야 기존 설치 위에 업데이트할 수 있습니다. 로컬 서명 빌드는 `ANDROID_RELEASE_KEYSTORE`, `ANDROID_RELEASE_STORE_PASSWORD`, `ANDROID_RELEASE_KEY_ALIAS`, `ANDROID_RELEASE_KEY_PASSWORD` 환경변수를 사용합니다. 내부 앱 ID `app.conpocket`은 기존 설치와 데이터 호환성을 위해 유지합니다.

로컬 게시 파일 생성은 서명된 release 빌드 후 실행합니다.

```bash
python3 scripts/release_assets.py --tag v0.12
```

앱의 업데이트 확인에는 공개 릴리즈의 `update.json`이 필요합니다. APK를 수동 업로드한다면 이 파일과 일치하는 APK도 함께 올려야 합니다.
