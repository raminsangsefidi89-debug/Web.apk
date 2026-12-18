#!/bin/sh
# Arena Web — wrapper سبک: از gradle سیستمی استفاده می‌کند (CI هم همین کار را می‌کند).
# اگر gradle نصب نیست، راهنما چاپ می‌شود.
if command -v gradle >/dev/null 2>&1; then
  exec gradle "$@"
else
  echo "gradle not found. Install Gradle 8.7+ or use GitHub Actions (build.yml) to build the APK."
  echo "  brew install gradle  /  sdk install gradle 8.7"
  exit 1
fi
