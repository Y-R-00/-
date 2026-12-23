#!/usr/bin/env bash
set -euo pipefail

OUT_FILE="${1:?output file required}"
PREV_TAG="${2:-}"
CURRENT_TAG="${3:-v1.0.0}"
VERSION_NAME="${4:-1.0.0}"
REPO="${5:-Y-R-00/-}"
APK_NAME="${6:-GLOCK_YOUSIVAR.apk}"
APK_SIZE="${7:-N/A}"
APK_SHA="${8:-N/A}"
SIGNING_MODE="${9:-temporary}"
BUILD_VARIANT="${10:-release}"

if [[ -n "${PREV_TAG}" ]]; then
  RANGE="${PREV_TAG}..HEAD"
  SINCE_LINE="\`${PREV_TAG}\`"
  COMMIT_COUNT="$(git rev-list --count "${RANGE}" 2>/dev/null || echo 0)"
else
  RANGE="HEAD"
  SINCE_LINE="initial commits"
  COMMIT_COUNT="$(git rev-list --count HEAD 2>/dev/null || echo 0)"
fi

emoji_for() {
  local s="$1"
  case "$s" in
    feat*|*" feat"*) echo "✨" ;;
    fix*|*" fix"*) echo "🐛" ;;
    style*|*" style"*) echo "💄" ;;
    perf*|*" perf"*) echo "⚡" ;;
    refactor*|*" refactor"*) echo "♻️" ;;
    test*|*" test"*) echo "✅" ;;
    ci*|*" ci"*) echo "👷" ;;
    docs*|*" docs"*) echo "📝" ;;
    build*|*" build"*) echo "📦" ;;
    chore*|*" chore"*) echo "🔧" ;;
    revert*|*" revert"*) echo "⏪" ;;
    *) echo "📊" ;;
  esac
}

COMMITS_FILE="$(mktemp)"
git log -n 40 --pretty=format:'%h|%s|%an' ${RANGE} 2>/dev/null | while IFS='|' read -r h s a; do
  [[ -z "${h:-}" ]] && continue
  em="$(emoji_for "$s")"
  printf -- '- `%s` %s %s (%s)\n' "$h" "$em" "$s" "$a" >> "${COMMITS_FILE}"
done

if [[ ! -s "${COMMITS_FILE}" ]]; then
  printf -- '- `initial` ✨ feat(core): initial GLOCK YOUSIVAR build (Y-R-00)\n' > "${COMMITS_FILE}"
fi

if [[ "${SIGNING_MODE}" == "production" ]]; then
  SIGN_AR="موقّع بمفتاح الإصدار الرسمي (GitHub Secrets)"
else
  SIGN_AR="موقّع بمفتاح مؤقت من CI (أضف أسرار التوقيع الرسمي للتحديث المباشر)"
fi

BUILD_DATE="$(date -u '+%Y-%m-%d %H:%M UTC')"

cat > "${OUT_FILE}" <<EOF_NOTES
<div align="center">
  <img src="https://i.postimg.cc/mgF69RnC/yr-00.png" alt="GLOCK YOUSIVAR" width="110" />
  <h2>𝙶𝙻𝙾𝙲𝙺 𝚈𝙾𝚄𝚂𝙸𝚅𝙰𝚁 — v${VERSION_NAME}</h2>
  <p><strong>Tag:</strong> <code>${CURRENT_TAG}</code> • <strong>Build:</strong> <code>${BUILD_VARIANT}</code></p>
</div>

---

### 🐣 Release Build — v${VERSION_NAME}

> Automated Android build from \`main\` branch.

#### 📌 Commit Information

- Based on changes since ${SINCE_LINE}
- Commit count: ${COMMIT_COUNT}

$(cat "${COMMITS_FILE}")

#### ⚠️ Important Notes

- هذا الإصدار مبني تلقائياً عبر GitHub Actions.
- تم التوقيع: ${SIGN_AR}
- يُنصح بعمل نسخة احتياطية من بياناتك قبل التحديث.
- ${BUILD_DATE}

#### 📦 Installation | التثبيت

| Platform | File |
| :--- | :--- |
| Android (APK) | \`${APK_NAME}\` (${APK_SIZE}) |
| Checksums | \`SHA256SUMS.txt\` |

- **SHA-256:** \`${APK_SHA}\`
- **Direct Download:** https://github.com/${REPO}/releases/download/${CURRENT_TAG}/${APK_NAME}

Verify integrity / التحقق من السلامة:
\`\`\`bash
sha256sum -c SHA256SUMS.txt
\`\`\`

---

### 📥 Installation Steps | خطوات التثبيت
1. حمّل ملف \`${APK_NAME}\` من قسم Assets.
2. افتح الملف على أندرويد (Android 7.0+).
3. اسمح بـ "تثبيت التطبيقات من مصادر غير معروفة" إن طُلب.
4. ثبّت التطبيق وافتحه.

**Developer:** Yousef Shaheen (Y-R-00)
EOF_NOTES

rm -f "${COMMITS_FILE}"
echo "Generated release notes at ${OUT_FILE}"
