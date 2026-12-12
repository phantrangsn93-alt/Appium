#!/usr/bin/env bash
# Re-signs WebDriverAgent for the iPhone ONLY when its provisioning profile is about to expire.
# A free Apple ID (Personal Team) profile lasts 7 days; a paid Apple Developer team lasts 1 year.
# No Xcode window is needed: the Apple ID only has to stay signed in under Xcode > Settings > Accounts.
#
# Usage: tools/ios/rebuild-wda.sh [--force] [--days N] [udid]
#   --force   rebuild even if the profile is still valid
#   --days N  rebuild when fewer than N days are left (default 2)
#   udid      iPhone UDID (default: ios.udid in config.properties)
# Team ID: IOS_XCODE_ORG_ID in .env. Build folder: ~/.cache/bsc-wda-dd (used with -Dios.use.prebuilt.wda=true).
# Exit codes: 0 = valid / rebuilt, 1 = build failed, 2 = setup problem (no team id, no device, no WDA project).
set -euo pipefail
cd "$(dirname "$0")/../.."

FORCE=0; MIN_DAYS=2; UDID=""
while [ $# -gt 0 ]; do
  case "$1" in
    --force) FORCE=1 ;;
    --days) MIN_DAYS="$2"; shift ;;
    *) UDID="$1" ;;
  esac
  shift
done

DD="$HOME/.cache/bsc-wda-dd"
WDA_PROJECT="$HOME/.appium/node_modules/appium-xcuitest-driver/node_modules/appium-webdriveragent"
BUNDLE_ID="$(grep -E '^ios\.wda\.bundle\.id=' src/main/resources/config/config.properties | cut -d= -f2)"
BUNDLE_ID="${BUNDLE_ID:-vn.bsc.qa.WebDriverAgentRunner}"
[ -n "$UDID" ] || UDID="$(grep -E '^ios\.udid=' src/main/resources/config/config.properties | cut -d= -f2)"
TEAM="$(grep -E '^IOS_XCODE_ORG_ID=' .env 2>/dev/null | cut -d= -f2 | tr -d '[:space:]' || true)"

[ -n "$TEAM" ] || { echo "✘ Thiếu IOS_XCODE_ORG_ID (Apple Team ID) trong .env"; exit 2; }
[ -n "$UDID" ] || { echo "✘ Thiếu UDID iPhone (ios.udid trong config.properties hoặc tham số)"; exit 2; }
[ -d "$WDA_PROJECT" ] || { echo "✘ Không thấy dự án WebDriverAgent: $WDA_PROJECT (cài appium-xcuitest-driver)"; exit 2; }

# ------------------------------------------------------------------ current expiry
expiry_epoch() {
  local profile
  profile="$(find "$DD/Build/Products" -path '*WebDriverAgentRunner-Runner.app/embedded.mobileprovision' 2>/dev/null | head -1)"
  [ -n "$profile" ] || return 1
  local iso
  iso="$(security cms -D -i "$profile" 2>/dev/null | plutil -extract ExpirationDate raw - 2>/dev/null)" || return 1
  date -j -u -f '%Y-%m-%dT%H:%M:%SZ' "$iso" +%s
}

now="$(date +%s)"
if exp="$(expiry_epoch)"; then
  left_h=$(( (exp - now) / 3600 ))
  echo "WebDriverAgent hết hạn: $(date -r "$exp" '+%d/%m/%Y %H:%M') (còn ${left_h} giờ)"
  if [ "$FORCE" -eq 0 ] && [ "$left_h" -ge $(( MIN_DAYS * 24 )) ]; then
    echo "✔ Còn hạn hơn ${MIN_DAYS} ngày - không cần build lại"
    exit 0
  fi
else
  echo "Chưa có bản WebDriverAgent build sẵn trong $DD"
fi

# ------------------------------------------------------------------ device must be wired (WDA install over Wi-Fi is unreliable)
transport="$(xcrun devicectl device info details --device "$UDID" 2>/dev/null | awk -F': ' '/transportType/ {print $2}' | head -1 || true)"
if [ -z "$transport" ]; then
  # devicectl knows the device by its CoreDevice id; fall back to the hardware UDID list
  xcrun xctrace list devices 2>/dev/null | sed -n '/== Devices ==/,/== /p' | grep -q "$UDID" \
    || { echo "✘ iPhone $UDID chưa kết nối (cắm cáp, mở khoá máy)"; exit 2; }
elif [ "$transport" != "wired" ]; then
  echo "✘ iPhone đang kết nối qua $transport - hãy cắm cáp USB rồi chạy lại"; exit 2
fi

# ------------------------------------------------------------------ rebuild + re-sign
echo "→ Build lại WebDriverAgent (team $TEAM, iPhone $UDID) ..."
LOG="$(mktemp -t wda-build)"
if (cd "$WDA_PROJECT" && xcodebuild build-for-testing -project WebDriverAgent.xcodeproj -scheme WebDriverAgentRunner \
      -destination "id=$UDID" -allowProvisioningUpdates \
      DEVELOPMENT_TEAM="$TEAM" PRODUCT_BUNDLE_IDENTIFIER="$BUNDLE_ID" \
      -derivedDataPath "$DD") > "$LOG" 2>&1; then
  exp="$(expiry_epoch)"
  echo "✔ Build xong - hạn mới: $(date -r "$exp" '+%d/%m/%Y %H:%M')"
  echo "  Nếu iPhone báo \"Developer App Certificate is not trusted\": Cài đặt > Cài đặt chung >"
  echo "  Quản lý VPN & thiết bị > chọn chứng chỉ Apple ID > Tin cậy."
  rm -f "$LOG"
else
  echo "✘ Build thất bại - 20 dòng cuối (log đầy đủ: $LOG):"
  grep -vE 'SWIFT_DEBUG_INFORMATION' "$LOG" | tail -20
  echo "  Thường gặp: Apple ID chưa đăng nhập trong Xcode > Settings > Accounts, hoặc iPhone chưa mở khoá."
  exit 1
fi
