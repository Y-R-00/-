set -euo pipefail

mkdir -p .github/workflows gradle/wrapper app/src/main/res/xml app/src/main/res/values

cat << 'EOF_WORKFLOW' > .github/workflows/android-release.yml
name: Android Release Build & Publish

on:
  push:
    branches:
      - main
    tags:
      - 'v*.*.*'
  workflow_dispatch:
    inputs:
      version:
        description: 'Optional release version (e.g., 1.2.0). Leave blank to auto-generate.'
        required: false
        type: string

permissions:
  contents: write

concurrency:
  group: android-release-${{ github.ref }}
  cancel-in-progress: false

env:
  JAVA_VERSION: '17'
  GRADLE_OPTS: '-Dorg.gradle.daemon=false -Dorg.gradle.jvmargs=-Xmx4096m -Dfile.encoding=UTF-8'
  APP_DISPLAY_NAME: '𝙶𝙻𝙾𝙲𝙺 𝚈𝙾𝚄𝚂𝙸𝚅𝙰𝚁'
  ARTIFACT_PREFIX: 'GLOCK_YOUSIVAR'

jobs:
  build-and-release:
    name: Build APK & Publish GitHub Release
    runs-on: ubuntu-latest
    timeout-minutes: 45

    steps:
      - name: Checkout repository
        uses: actions/checkout@v4
        with:
          fetch-depth: 0

      - name: Set up JDK 17 (Temurin)
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: ${{ env.JAVA_VERSION }}

      - name: Set up Android SDK
        uses: android-actions/setup-android@v3
        with:
          packages: 'platform-tools'

      - name: Accept SDK licenses & install required platforms
        shell: bash
        run: |
          yes | sdkmanager --licenses > /dev/null 2>&1 || true
          sdkmanager "platforms;android-34" "platforms;android-35" "build-tools;35.0.0"
          sdkmanager "platforms;android-36" "platforms;android-37" "platforms;android-37.0" > /dev/null 2>&1 || true

      - name: Set up Gradle & cache
        uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '9.3.1'
          cache-read-only: false

      - name: Compute version & release metadata
        id: meta
        shell: bash
        env:
          INPUT_VERSION: ${{ inputs.version }}
          REF_TYPE: ${{ github.ref_type }}
          REF_NAME: ${{ github.ref_name }}
          RUN_NUMBER: ${{ github.run_number }}
        run: |
          set -euo pipefail

          VERSION_CODE="${RUN_NUMBER}"

          if [[ -n "${INPUT_VERSION}" ]]; then
            CLEAN_VERSION="${INPUT_VERSION#v}"
            VERSION_NAME="${CLEAN_VERSION}"
            RELEASE_TAG="v${CLEAN_VERSION}"
            IS_PRERELEASE="false"
            IS_LATEST="true"
          elif [[ "${REF_TYPE}" == "tag" && "${REF_NAME}" == v* ]]; then
            CLEAN_VERSION="${REF_NAME#v}"
            VERSION_NAME="${CLEAN_VERSION}"
            RELEASE_TAG="${REF_NAME}"
            IS_PRERELEASE="false"
            IS_LATEST="true"
          else
            VERSION_NAME="1.0.${RUN_NUMBER}"
            RELEASE_TAG="nightly-${RUN_NUMBER}"
            IS_PRERELEASE="true"
            IS_LATEST="false"
          fi

          if ! [[ "${VERSION_NAME}" =~ ^[0-9A-Za-z._-]+$ ]]; then
            echo "::error::Invalid version name: ${VERSION_NAME}"
            exit 1
          fi

          {
            echo "version_name=${VERSION_NAME}"
            echo "version_code=${VERSION_CODE}"
            echo "release_tag=${RELEASE_TAG}"
            echo "is_prerelease=${IS_PRERELEASE}"
            echo "is_latest=${IS_LATEST}"
          } >> "${GITHUB_OUTPUT}"

          {
            echo "VERSION_NAME=${VERSION_NAME}"
            echo "VERSION_CODE=${VERSION_CODE}"
          } >> "${GITHUB_ENV}"

          echo "Resolved version: ${VERSION_NAME} (code ${VERSION_CODE}), tag: ${RELEASE_TAG}, prerelease: ${IS_PRERELEASE}"

      - name: Configure Firebase (google-services.json)
        id: firebase
        shell: bash
        env:
          GOOGLE_SERVICES_JSON: ${{ secrets.GOOGLE_SERVICES_JSON }}
        run: |
          set -euo pipefail
          if [[ -n "${GOOGLE_SERVICES_JSON}" ]]; then
            printf '%s' "${GOOGLE_SERVICES_JSON}" > app/google-services.json
            python3 -m json.tool app/google-services.json > /dev/null
            echo "configured=true" >> "${GITHUB_OUTPUT}"
            echo "Firebase google-services.json written from GitHub Secrets and validated."
          elif [[ -f app/google-services.json ]]; then
            echo "configured=true" >> "${GITHUB_OUTPUT}"
            echo "Using existing app/google-services.json present in workspace."
          else
            echo "configured=false" >> "${GITHUB_OUTPUT}"
            echo "::warning::GOOGLE_SERVICES_JSON secret is not set. Building with MissingGoogleServicesStrategy.WARN."
          fi

      - name: Configure release signing keystore (with safe temporary fallback)
        id: signing
        shell: bash
        env:
          KEYSTORE_BASE64: ${{ secrets.KEYSTORE_BASE64 }}
          SECRET_KEYSTORE_PASSWORD: ${{ secrets.KEYSTORE_PASSWORD }}
          SECRET_KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
          SECRET_KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}
        run: |
          set -euo pipefail
          KS_FILE="${RUNNER_TEMP}/release.keystore"
          TARGET_ALIAS="upload"

          if [[ -n "${KEYSTORE_BASE64}" && -n "${SECRET_KEYSTORE_PASSWORD}" && -n "${SECRET_KEY_PASSWORD}" ]]; then
            printf '%s' "${KEYSTORE_BASE64}" | tr -d '\r\n ' | base64 --decode > "${KS_FILE}"
            if [[ ! -s "${KS_FILE}" ]]; then
              echo "::error::Decoded release.keystore is empty. Verify KEYSTORE_BASE64 secret."
              exit 1
            fi

            ACTIVE_ALIAS="${SECRET_KEY_ALIAS:-${TARGET_ALIAS}}"
            if [[ "${ACTIVE_ALIAS}" != "${TARGET_ALIAS}" ]]; then
              echo "Aligning ephemeral keystore alias '${ACTIVE_ALIAS}' -> '${TARGET_ALIAS}' (preserves exact key & SHA fingerprints)."
              keytool -changealias \
                -keystore "${KS_FILE}" \
                -storepass "${SECRET_KEYSTORE_PASSWORD}" \
                -alias "${ACTIVE_ALIAS}" \
                -destalias "${TARGET_ALIAS}" \
                -keypass "${SECRET_KEY_PASSWORD}"
            fi

            KS_PASS="${SECRET_KEYSTORE_PASSWORD}"
            K_PASS="${SECRET_KEY_PASSWORD}"
            echo "mode=production" >> "${GITHUB_OUTPUT}"
            echo "Using production signing keystore from GitHub Secrets."
          else
            echo "::warning::Release signing secrets not fully configured. Generating temporary self-signed keystore for CI build."
            TEMP_PASS="$(openssl rand -hex 24)"
            echo "::add-mask::${TEMP_PASS}"

            keytool -genkeypair -v \
              -keystore "${KS_FILE}" \
              -alias "${TARGET_ALIAS}" \
              -keyalg RSA \
              -keysize 2048 \
              -validity 10000 \
              -storepass "${TEMP_PASS}" \
              -keypass "${TEMP_PASS}" \
              -dname "CN=Glock Yousivar CI, OU=Mobile Release, O=Yousef Shaheen, L=Amman, ST=Amman, C=JO"

            KS_PASS="${TEMP_PASS}"
            K_PASS="${TEMP_PASS}"
            echo "mode=temporary" >> "${GITHUB_OUTPUT}"
            echo "Temporary self-signed keystore created at ${KS_FILE}."
          fi

          {
            echo "KEYSTORE_FILE=${KS_FILE}"
            echo "KEYSTORE_PATH=${KS_FILE}"
            echo "KEYSTORE_PASSWORD=${KS_PASS}"
            echo "STORE_PASSWORD=${KS_PASS}"
            echo "KEY_ALIAS=${TARGET_ALIAS}"
            echo "KEY_PASSWORD=${K_PASS}"
          } >> "${GITHUB_ENV}"

      - name: Build Android APK (release with R8, debug fallback if signing unresolved)
        id: build
        shell: bash
        run: |
          set -euo pipefail

          for required_file in settings.gradle.kts build.gradle.kts app/build.gradle.kts; do
            if [[ ! -f "${required_file}" ]]; then
              echo "::error::Required Gradle file missing at repository root: ${required_file}"
              exit 1
            fi
          done

          SDK_PATH="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
          if [[ -z "${SDK_PATH}" || ! -d "${SDK_PATH}" ]]; then
            echo "::error::ANDROID_HOME / ANDROID_SDK_ROOT is not configured."
            exit 1
          fi
          echo "Using Android SDK at: ${SDK_PATH}"

          GRADLE_VER="9.3.1"
          if [[ -f gradle/wrapper/gradle-wrapper.properties ]]; then
            DETECTED_VER="$(grep -oE 'gradle-[0-9]+(\.[0-9]+)+-bin\.zip' gradle/wrapper/gradle-wrapper.properties | head -n 1 | sed -E 's/^gradle-([0-9.]+)-bin\.zip$/\1/' || true)"
            if [[ -n "${DETECTED_VER}" ]]; then
              GRADLE_VER="${DETECTED_VER}"
            fi
          fi

          GRADLE_CMD=""
          if [[ -f ./gradlew && -f gradle/wrapper/gradle-wrapper.jar ]] && unzip -t gradle/wrapper/gradle-wrapper.jar >/dev/null 2>&1; then
            sed -i 's/\r$//' gradlew
            chmod +x gradlew
            GRADLE_CMD="./gradlew"
            echo "Using repository Gradle wrapper (${GRADLE_CMD})."
          else
            echo "::warning::Gradle wrapper missing or corrupt; bootstrapping Gradle ${GRADLE_VER}."
            rm -f gradle/wrapper/gradle-wrapper.jar
            if command -v gradle > /dev/null 2>&1; then
              if gradle wrapper --gradle-version "${GRADLE_VER}" --no-daemon && [[ -f ./gradlew ]] && unzip -t gradle/wrapper/gradle-wrapper.jar >/dev/null 2>&1; then
                sed -i 's/\r$//' gradlew
                chmod +x gradlew
                GRADLE_CMD="./gradlew"
                echo "Generated Gradle wrapper (${GRADLE_VER}) and enabled executable bit."
              else
                echo "::warning::Wrapper generation failed; falling back directly to 'gradle' command."
                GRADLE_CMD="gradle"
              fi
            else
              echo "::error::Neither valid ./gradlew nor system 'gradle' command is available."
              exit 1
            fi
          fi

          mkdir -p dist
          VERSION_NAME="${{ steps.meta.outputs.version_name }}"
          VERSION_CODE="${{ steps.meta.outputs.version_code }}"

          if "${GRADLE_CMD}" clean assembleRelease \
            -PversionName="${VERSION_NAME}" \
            -PversionCode="${VERSION_CODE}" \
            --stacktrace; then
            RAW_APK="$(find app/build/outputs/apk/release -maxdepth 1 -name '*.apk' | head -n 1)"
            if [[ -z "${RAW_APK}" || ! -f "${RAW_APK}" ]]; then
              echo "::error::Release APK was not found in app/build/outputs/apk/release."
              exit 1
            fi
            OUT_APK="dist/${ARTIFACT_PREFIX}-${VERSION_NAME}-release.apk"
            BUILD_VARIANT="release"
          else
            echo "::warning::assembleRelease failed; attempting assembleDebug fallback to produce an installable CI artifact."
            "${GRADLE_CMD}" assembleDebug \
              -PversionName="${VERSION_NAME}" \
              -PversionCode="${VERSION_CODE}" \
              --stacktrace
            RAW_APK="$(find app/build/outputs/apk/debug -maxdepth 1 -name '*.apk' | head -n 1)"
            if [[ -z "${RAW_APK}" || ! -f "${RAW_APK}" ]]; then
              echo "::error::Fallback debug APK was not found in app/build/outputs/apk/debug."
              exit 1
            fi
            OUT_APK="dist/${ARTIFACT_PREFIX}-${VERSION_NAME}-release-debugfallback.apk"
            BUILD_VARIANT="debug-fallback"
          fi

          cp "${RAW_APK}" "${OUT_APK}"
          APK_FILENAME="$(basename "${OUT_APK}")"
          APK_SIZE="$(du -h "${OUT_APK}" | cut -f1)"

          (
            cd dist
            sha256sum "${APK_FILENAME}" > SHA256SUMS.txt
          )

          APK_SHA256="$(awk '{print $1}' dist/SHA256SUMS.txt)"

          {
            echo "apk_path=${OUT_APK}"
            echo "apk_filename=${APK_FILENAME}"
            echo "apk_size=${APK_SIZE}"
            echo "apk_sha256=${APK_SHA256}"
            echo "build_variant=${BUILD_VARIANT}"
          } >> "${GITHUB_OUTPUT}"

          echo "Built artifact: ${OUT_APK} (${APK_SIZE})"
          echo "SHA256: ${APK_SHA256}"

      - name: Upload APK and SHA256 checksums as workflow artifacts
        uses: actions/upload-artifact@v4
        with:
          name: ${{ env.ARTIFACT_PREFIX }}-${{ steps.meta.outputs.version_name }}-apk
          path: |
            dist/*.apk
            dist/SHA256SUMS.txt
          if-no-files-found: error
          retention-days: 30

      - name: Generate bilingual release notes (Arabic + English)
        shell: bash
        env:
          VERSION_NAME: ${{ steps.meta.outputs.version_name }}
          VERSION_CODE: ${{ steps.meta.outputs.version_code }}
          RELEASE_TAG: ${{ steps.meta.outputs.release_tag }}
          APK_FILENAME: ${{ steps.build.outputs.apk_filename }}
          APK_SIZE: ${{ steps.build.outputs.apk_size }}
          APK_SHA256: ${{ steps.build.outputs.apk_sha256 }}
          BUILD_VARIANT: ${{ steps.build.outputs.build_variant }}
          SIGNING_MODE: ${{ steps.signing.outputs.mode }}
          FIREBASE_CONFIGURED: ${{ steps.firebase.outputs.configured }}
          REPO: ${{ github.repository }}
          SHA: ${{ github.sha }}
        run: |
          set -euo pipefail
          BUILD_DATE="$(date -u '+%Y-%m-%d %H:%M UTC')"
          PREV_TAG="$(git describe --tags --abbrev=0 "${RELEASE_TAG}^" 2>/dev/null || git tag --sort=-creatordate | grep -v "^${RELEASE_TAG}$" | head -n 1 || true)"

          if [[ -n "${PREV_TAG}" ]]; then
            CHANGELOG="$(git log --pretty=format:'- %s (`%h`)' "${PREV_TAG}..HEAD" | head -n 30)"
          else
            CHANGELOG="$(git log --pretty=format:'- %s (`%h`)' -n 20)"
          fi
          if [[ -z "${CHANGELOG}" ]]; then
            CHANGELOG="- Automated release build for ${RELEASE_TAG}"
          fi

          if [[ "${SIGNING_MODE}" == "production" ]]; then
            SIGNING_EN="Signed with production release keystore (GitHub Secrets)"
            SIGNING_AR="موقّع بمفتاح الإصدار الرسمي (GitHub Secrets)"
          else
            SIGNING_EN="Signed with an ephemeral CI self-signed keystore (configure secret keys for seamless future in-place upgrades)"
            SIGNING_AR="موقّع بمفتاح مؤقت ذاتي التوقيع من CI (أضف أسرار التوقيع الرسمية لضمان التحديث المباشر فوق الإصدارات السابقة)"
          fi

          cat <<EOF > "${RUNNER_TEMP}/release-notes.md"
          <div align="center">
            <img src="https://i.postimg.cc/mgF69RnC/yr-00.png" alt="GLOCK YOUSIVAR" width="120" />
            <h2>${APP_DISPLAY_NAME} — v${VERSION_NAME}</h2>
            <p><strong>Tag:</strong> <code>${RELEASE_TAG}</code> • <strong>Build:</strong> <code>#${VERSION_CODE}</code> • <strong>Variant:</strong> <code>${BUILD_VARIANT}</code></p>
          </div>

          ---

          ### 📦 Build & Verification Details | تفاصيل البناء والتحقق

          | Field | Value |
          | --- | --- |
          | **APK Asset** | \`${APK_FILENAME}\` |
          | **Size** | ${APK_SIZE} |
          | **Build Date** | ${BUILD_DATE} |
          | **Commit** | \`${SHA}\` |
          | **Signing (EN)** | ${SIGNING_EN} |
          | **التوقيع (AR)** | ${SIGNING_AR} |
          | **Firebase Config** | \`${FIREBASE_CONFIGURED}\` |
          | **SHA-256** | \`${APK_SHA256}\` |

          Verify integrity / التحقق من سلامة الملف:
          \`\`\`bash
          sha256sum -c SHA256SUMS.txt
          \`\`\`

          ---

          ### 🇺🇸 Installation Instructions (English)
          1. Download **\`${APK_FILENAME}\`** from the **Assets** section below.
          2. Open the downloaded file on your Android device (Android 7.0 / API 24 or higher).
          3. If prompted, allow **Install unknown apps** for your browser or file manager.
          4. Tap **Install**, then launch **Glock Yousivar** to experience the welcome video, cloud Gemini AI, Ollama/OpenAI connectors, Hybrid RAG, and Admin Panel.
          5. *(Optional)* Configure local Ollama/Open WebUI HTTP endpoints or external API keys directly inside **Admin → Models**.

          ### 🇸🇦 تعليمات التثبيت (العربية)
          1. قم بتحميل ملف **\`${APK_FILENAME}\`** من قسم **Assets** أسفل هذه الصفحة.
          2. افتح الملف المحمّل على جهاز Android (يعمل على Android 7.0 / API 24 فأحدث).
          3. عند ظهور رسالة الأمان، اسمح بخيار **تثبيت التطبيقات من مصادر غير معروفة** للمتصفح أو مدير الملفات.
          4. اضغط **تثبيت** ثم افتح تطبيق **Glock Yousivar** للاستمتاع بالفيديو الترحيبي، والذكاء الاصطناعي السحابي، وخوادم Ollama وOpenAI، وقواعد المعرفة الهجينة، ولوحة تحكم المسؤول.
          5. *(اختياري)* يمكنك إدخال عناوين خوادم Ollama / Open WebUI المحلية ومفاتيح الواجهات الخارجية مباشرة من داخل **لوحة المسؤول ← النماذج**.

          ---

          ### 📝 Changelog | سجل التغييرات
          ${CHANGELOG}

          ---

          **Developer / المطوّر:** Yousef Shaheen  
          **Direct Download:** https://github.com/${REPO}/releases/download/${RELEASE_TAG}/${APK_FILENAME}
          EOF

      - name: Publish GitHub Release
        uses: softprops/action-gh-release@v2
        with:
          tag_name: ${{ steps.meta.outputs.release_tag }}
          name: '${{ env.APP_DISPLAY_NAME }} v${{ steps.meta.outputs.version_name }}'
          body_path: ${{ runner.temp }}/release-notes.md
          prerelease: ${{ steps.meta.outputs.is_prerelease }}
          make_latest: ${{ steps.meta.outputs.is_latest }}
          draft: false
          fail_on_unmatched_files: true
          files: |
            dist/${{ steps.build.outputs.apk_filename }}
            dist/SHA256SUMS.txt

      - name: Clean up temporary keystore
        if: always()
        shell: bash
        run: |
          rm -f "${RUNNER_TEMP}/release.keystore"
EOF_WORKFLOW

cat << 'EOF_GRADLEW' > gradlew
#!/bin/sh

##############################################################################
# Gradle start up script for POSIX generated by Gradle.
##############################################################################

app_path=$0

while
    APP_HOME=${app_path%"${app_path##*/}"}
    [ -h "$app_path" ]
do
    ls=$( ls -ld "$app_path" )
    link=${ls#*' -> '}
    case $link in
      /*)   app_path=$link ;;
      *)    app_path=$APP_HOME$link ;;
    esac
done

APP_BASE_NAME=${0##*/}
APP_HOME=$( cd -P "${APP_HOME:-./}" > /dev/null && printf '%s\n' "$PWD" ) || exit

MAX_FD=maximum

warn () {
    echo "$*"
} >&2

die () {
    echo
    echo "$*"
    echo
    exit 1
} >&2

cygwin=false
msys=false
darwin=false
nonstop=false
case "$( uname )" in
  CYGWIN* )         cygwin=true  ;;
  Darwin* )         darwin=true  ;;
  MSYS* | MINGW* )  msys=true    ;;
  NONSTOP* )        nonstop=true ;;
esac

if [ -n "$JAVA_HOME" ] ; then
    if [ -x "$JAVA_HOME/jre/sh/java" ] ; then
        JAVACMD=$JAVA_HOME/jre/sh/java
    else
        JAVACMD=$JAVA_HOME/bin/java
    fi
    if [ ! -x "$JAVACMD" ] ; then
        die "ERROR: JAVA_HOME is set to an invalid directory: $JAVA_HOME"
    fi
else
    JAVACMD=java
    if ! command -v java >/dev/null 2>&1
    then
        die "ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH."
    fi
fi

if ! "$cygwin" && ! "$darwin" && ! "$nonstop" ; then
    case $MAX_FD in
      max*)
        MAX_FD=$( ulimit -H -n ) ||
            warn "Could not query maximum file descriptor limit"
    esac
    case $MAX_FD in
      '' | soft) :;;
      *)
        ulimit -n "$MAX_FD" ||
            warn "Could not set maximum file descriptor limit to $MAX_FD"
    esac
fi

if "$cygwin" || "$msys" ; then
    APP_HOME=$( cygpath --path --mixed "$APP_HOME" )
    JAVACMD=$( cygpath --unix "$JAVACMD" )
    for arg do
        if
            case $arg in
              -*)   false ;;
              /?*)  t=${arg#/} t=/${t%%/*}
                    [ -e "$t" ] ;;
              *)    false ;;
            esac
        then
            arg=$( cygpath --path --ignore --mixed "$arg" )
        fi
        shift
        set -- "$@" "$arg"
    done
fi

DEFAULT_JVM_OPTS='"-Xmx64m" "-Xms64m"'

set -- \
        "-Dorg.gradle.appname=$APP_BASE_NAME" \
        -jar "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" \
        "$@"

if ! command -v xargs >/dev/null 2>&1
then
    die "xargs is not available"
fi

eval "set -- $(
        printf '%s\n' "$DEFAULT_JVM_OPTS $JAVA_OPTS $GRADLE_OPTS" |
        xargs -n1 |
        sed ' s~[^-[:alnum:]+,./:=@_]~\\&~g; ' |
        tr '\n' ' '
    )" '"$@"'

exec "$JAVACMD" "$@"
EOF_GRADLEW

cat << 'EOF_GRADLEW_BAT' > gradlew.bat
@if "%DEBUG%"=="" @echo off
@rem Gradle startup script for Windows

if "%OS%"=="Windows_NT" setlocal

set DIRNAME=%~dp0
if "%DIRNAME%"=="" set DIRNAME=.
set APP_BASE_NAME=%~n0
set APP_HOME=%DIRNAME%

for %%i in ("%APP_HOME%") do set APP_HOME=%%~fi

set DEFAULT_JVM_OPTS="-Xmx64m" "-Xms64m"

if defined JAVA_HOME goto findJavaFromJavaHome

set JAVA_EXE=java.exe
%JAVA_EXE% -version >NUL 2>&1
if %ERRORLEVEL% equ 0 goto execute

echo ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH. 1>&2
goto fail

:findJavaFromJavaHome
set JAVA_HOME=%JAVA_HOME:"=%
set JAVA_EXE=%JAVA_HOME%/bin/java.exe

if exist "%JAVA_EXE%" goto execute

echo ERROR: JAVA_HOME is set to an invalid directory: %JAVA_HOME% 1>&2
goto fail

:execute
"%JAVA_EXE%" %DEFAULT_JVM_OPTS% %JAVA_OPTS% %GRADLE_OPTS% "-Dorg.gradle.appname=%APP_BASE_NAME%" -jar "%APP_HOME%\gradle\wrapper\gradle-wrapper.jar" %*

:end
if %ERRORLEVEL% equ 0 goto mainEnd

:fail
set EXIT_CODE=%ERRORLEVEL%
if %EXIT_CODE% equ 0 set EXIT_CODE=1
if not ""=="%GRADLE_EXIT_CONSOLE%" exit %EXIT_CODE%
exit /b %EXIT_CODE%

:mainEnd
if "%OS%"=="Windows_NT" endlocal

:omega
EOF_GRADLEW_BAT

cat << 'EOF_WRAPPER_PROPS' > gradle/wrapper/gradle-wrapper.properties
distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=https\://services.gradle.org/distributions/gradle-9.3.1-bin.zip
networkTimeout=10000
validateDistributionUrl=true
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists
EOF_WRAPPER_PROPS

cat << 'EOF_GITIGNORE' > .gitignore
# Android & Gradle build outputs
*.iml
*.apk
*.aab
*.ap_
.gradle
.gradle/
.kotlin
build/
/build
app/build/
/captures
.externalNativeBuild
.cxx

# Signing keys & local secrets (NEVER commit)
*.jks
*.keystore
debug.keystore
release.keystore
my-upload-key.jks
local.properties
/local.properties
.env
app/google-services.json

# IDE & OS files
/.idea/caches
/.idea/libraries
/.idea/modules.xml
/.idea/workspace.xml
/.idea/navEditor.xml
/.idea/assetWizardSettings.xml
.DS_Store
.android-preview/

# CI output staging
dist/

# Firebase emulator debug logs
*-debug.log

# Explicitly keep Gradle wrapper files committed
!gradlew
!gradlew.bat
!gradle/
!gradle/wrapper/
!gradle/wrapper/gradle-wrapper.jar
!gradle/wrapper/gradle-wrapper.properties
EOF_GITIGNORE

cat << 'EOF_SETTINGS' > settings.gradle.kts
pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
  }
}

rootProject.name = "Glock Yousivar"

include(":app")
EOF_SETTINGS

cat << 'EOF_ROOT_BUILD' > build.gradle.kts
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
  alias(libs.plugins.secrets) apply false
  alias(libs.plugins.google.services) apply false
}
EOF_ROOT_BUILD

cat << 'EOF_APP_BUILD' > app/build.gradle.kts
import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  defaultConfig {
    val resolvedVersionCode =
      (project.findProperty("versionCode") as String?)?.toIntOrNull()
        ?: System.getenv("VERSION_CODE")?.toIntOrNull()
        ?: 1
    val resolvedVersionName =
      (project.findProperty("versionName") as String?)?.takeIf { it.isNotBlank() }
        ?: System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() }
        ?: "1.0.0"

    applicationId = "com.aistudio.glockyousivar.qkmpzr"
    minSdk = 24
    targetSdk = 37
    versionCode = resolvedVersionCode
    versionName = resolvedVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
EOF_APP_BUILD

cat << 'EOF_PROGUARD' > app/proguard-rules.pro
# ==============================================================================
# 𝐆𝑳𝐎𝐂𝐊 𝐘𝐎𝐔𝐒𝐈𝐕𝐀𝐑 — ProGuard / R8 Release Optimization Rules
# ==============================================================================

-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault
-keep class kotlin.Metadata { *; }

-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-keep class com.example.data.model.** { *; }
-keepclassmembers class com.example.data.model.** { *; }

-dontwarn com.google.firebase.**
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName <fields>;
    @com.google.firebase.firestore.PropertyName <methods>;
    @com.google.firebase.firestore.DocumentId <fields>;
    @com.google.firebase.firestore.ServerTimestamp <fields>;
    @com.google.firebase.firestore.Exclude *;
}
-dontwarn com.google.android.gms.**

-dontwarn androidx.credentials.**
-dontwarn com.google.android.libraries.identity.googleid.**
-dontwarn com.google.android.recaptcha.**

-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.example.data.local.** { *; }
-dontwarn androidx.room.paging.**

-keep class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite { *; }
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}
-dontwarn androidx.datastore.**

-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**

-keepattributes Signature,RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn retrofit2.**
-if interface * { @retrofit2.http.* <methods>; }
-keep,allowobfuscation interface <1>

-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
-keep class com.squareup.moshi.** { *; }
-dontwarn com.squareup.moshi.**

-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**

-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}
-dontwarn kotlinx.serialization.**

-dontwarn androidx.compose.**
-dontwarn coil.**
-keep class coil.util.** { *; }

-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}
EOF_PROGUARD

cat << 'EOF_NETSEC' > app/src/main/res/xml/network_security_config.xml
<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <base-config cleartextTrafficPermitted="true">
        <trust-anchors>
            <certificates src="system" />
        </trust-anchors>
    </base-config>

    <domain-config cleartextTrafficPermitted="true">
        <domain includeSubdomains="true">localhost</domain>
        <domain includeSubdomains="true">127.0.0.1</domain>
        <domain includeSubdomains="true">10.0.2.2</domain>
    </domain-config>

    <debug-overrides>
        <trust-anchors>
            <certificates src="system" />
            <certificates src="user" />
        </trust-anchors>
    </debug-overrides>
</network-security-config>
EOF_NETSEC

cat << 'EOF_MANIFEST' > app/src/main/AndroidManifest.xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
    <uses-permission android:name="android.permission.RECORD_AUDIO" />

    <queries>
        <package android:name="com.google.android.aicore" />
        <intent>
            <action android:name="android.intent.action.SENDTO" />
            <data android:scheme="mailto" />
        </intent>
        <intent>
            <action android:name="android.intent.action.VIEW" />
            <data android:scheme="https" />
        </intent>
        <intent>
            <action android:name="android.speech.RecognitionService" />
        </intent>
        <intent>
            <action android:name="android.intent.action.TTS_SERVICE" />
        </intent>
    </queries>

    <application
        android:allowBackup="true"
        android:dataExtractionRules="@xml/data_extraction_rules"
        android:fullBackupContent="@xml/backup_rules"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:supportsRtl="true"
        android:theme="@style/Theme.MyApplication"
        android:networkSecurityConfig="@xml/network_security_config"
        android:usesCleartextTraffic="true">
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:label="@string/app_name"
            android:theme="@style/Theme.MyApplication"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />

                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>

</manifest>
EOF_MANIFEST

cat << 'EOF_FB_CFG' > app/src/main/res/values/firebase_applet_config.xml
<?xml version="1.0" encoding="utf-8" standalone="no"?>
<resources>
    <string name="firestore_database_id" translatable="false">ai-studio-android-glockyou-b2ce5627-6a2c-4339-9188-8621d26f9b99</string>
    <string name="recaptcha_site_key" translatable="false">6Le4204uAAAAAMdcVBrnOPpUJ-1NMd_WivSdh93e</string>
</resources>
EOF_FB_CFG

sed -i 's/\r$//' gradlew
chmod +x gradlew

if ! curl -fsSL "https://raw.githubusercontent.com/gradle/gradle/v9.3.1/gradle/wrapper/gradle-wrapper.jar" -o gradle/wrapper/gradle-wrapper.jar; then
  rm -f gradle/wrapper/gradle-wrapper.jar
fi

if [ -f gradle/wrapper/gradle-wrapper.jar ] && ! unzip -t gradle/wrapper/gradle-wrapper.jar >/dev/null 2>&1; then
  rm -f gradle/wrapper/gradle-wrapper.jar
fi

if [ ! -f gradle/wrapper/gradle-wrapper.jar ]; then
  if command -v gradle >/dev/null 2>&1; then
    gradle wrapper --gradle-version 9.3.1 --no-daemon || true
    sed -i 's/\r$//' gradlew
    chmod +x gradlew
  else
    echo "Warning: Could not obtain valid gradle-wrapper.jar; GitHub Actions will auto-bootstrap Gradle 9.3.1."
  fi
fi

git add .
git update-index --chmod=+x gradlew 2>/dev/null || true

if ! git diff --cached --quiet; then
  git commit -m "ci(android): fix gradlew, workflow, and R8 rules"
else
  echo "No staged changes to commit."
fi

git push
