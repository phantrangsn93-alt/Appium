#!/usr/bin/env bash
# Chạy lệnh tự động từ file dữ liệu (import Excel / CSV) - lệnh cơ sở (stock) hoặc Chứng chỉ quỹ (fund).
#
#   tools/run-orders.sh fund  [dữ_liệu.xlsx|.csv] [tuỳ chọn]   Mua / Bán / Chuyển đổi / Chương trình định kỳ CCQ
#   tools/run-orders.sh stock [dữ_liệu.xlsx|.csv] [tuỳ chọn]   Lệnh cơ sở (LO, ATO, ATC, MTL, điều kiện...) + sửa/huỷ
#   tools/run-orders.sh template fund|stock <mẫu.xlsx>          Tạo file Excel mẫu (dữ liệu hiện tại + sheet hướng dẫn)
#   tools/run-orders.sh check    fund|stock <dữ_liệu>           Chỉ kiểm tra file dữ liệu, không chạy
#
# Không truyền file: dùng dữ liệu mặc định trong src/test/resources/testdata/.
# Tuỳ chọn:
#   --submit            GỬI LỆNH THẬT (mặc định: chỉ kiểm tra form, không gửi gì)
#   --periodic          fund: cho phép đăng ký Chương trình định kỳ thật (cần thêm --submit)
#   --include REGEX     chỉ chạy các dòng có id khớp, ví dụ 'CCQ1[0-3].*'
#   --referral MÃ       fund: Mã người giới thiệu cho các dòng để trống cột referral
#   --actions FILE      stock: file sửa/huỷ (order_actions) - xlsx/csv
#   --sheet TÊN         sheet Excel cần đọc (mặc định sheet đầu tiên)
#   --android           chạy trên Android (mặc định iOS)
#   --env ENV           prod (mặc định) | uat | sit
# Kết quả: target/<kind>-<thời gian>/ (allure-results, surefire-reports) + log target/<kind>-<thời gian>.log
set -euo pipefail
cd "$(dirname "$0")/.."

PY=tools/orders/import_orders.py
KIND="${1:-}"; shift || true
case "$KIND" in
  template|check)
    [ $# -eq 2 ] || { echo "Dùng: $0 $KIND fund|stock <file>"; exit 2; }
    if [ "$KIND" = check ] && [[ "$2" == *.xls* ]]; then
      tmp="target/import/check-$(basename "${2%.*}").csv"; python3 "$PY" convert "$2" "$tmp"; set -- "$1" "$tmp"
    fi
    exec python3 "$PY" "$KIND" "$1" "$2" ;;
  fund|stock) ;;
  *) sed -n '2,24p' "$0"; exit 2 ;;
esac

DATA=""; ACTIONS=""; SUBMIT=false; PERIODIC=false; INCLUDE=""; REFERRAL=""; SHEET=""; PLATFORM=iOS; ENVN=prod
while [ $# -gt 0 ]; do
  case "$1" in
    --submit) SUBMIT=true ;;
    --periodic) PERIODIC=true ;;
    --include) INCLUDE="$2"; shift ;;
    --referral) REFERRAL="$2"; shift ;;
    --actions) ACTIONS="$2"; shift ;;
    --sheet) SHEET="$2"; shift ;;
    --android) PLATFORM=Android ;;
    --env) ENVN="$2"; shift ;;
    -*) echo "✘ Tuỳ chọn không hỗ trợ: $1"; exit 2 ;;
    *) DATA="$1" ;;
  esac
  shift
done

STAMP="$(date +%Y%m%d_%H%M%S)"
mkdir -p target/import

# Excel / CSV -> CSV UTF-8 under target/import, then validate
import_file() { # <kind> <file> -> prints the CSV path
  local kind="$1" src="$2" out
  [ -f "$src" ] || { echo "✘ Không thấy file $src" >&2; exit 2; }
  out="$PWD/target/import/${kind}-${STAMP}-$(basename "${src%.*}").csv"
  python3 "$PY" convert "$src" "$out" ${SHEET:+"$SHEET"} >&2
  echo "$out"
}

PROPS=()
if [ -n "$DATA" ]; then
  CSV="$(import_file "$KIND" "$DATA")"
  python3 "$PY" check "$KIND" "$CSV"
  [ "$KIND" = fund ] && PROPS+=("-Dfund.orders.file=$CSV") || PROPS+=("-Dorders.file=$CSV")
fi
if [ -n "$ACTIONS" ]; then
  [ "$KIND" = stock ] || { echo "✘ --actions chỉ dùng cho stock"; exit 2; }
  PROPS+=("-Dorder.actions.file=$(import_file stock-actions "$ACTIONS")")
fi

if [ "$KIND" = fund ]; then
  SUITE=testng-fund.xml
  PROPS+=("-Dfund.order.submit.enabled=$SUBMIT" "-Dfund.periodic.submit.enabled=$([ "$SUBMIT" = true ] && echo "$PERIODIC" || echo false)")
  [ -n "$INCLUDE" ] && PROPS+=("-Dfund.orders.include=$INCLUDE")
  [ -n "$REFERRAL" ] && PROPS+=("-Dfund.referral.code=$REFERRAL")
else
  SUITE=testng-orders.xml
  # explicit: config-prod enables real stock orders by default - this script only sends them with --submit
  PROPS+=("-Dorder.submit.enabled=$SUBMIT")
  [ -n "$INCLUDE" ] && PROPS+=("-Dorders.include=$INCLUDE")
fi

if [ "$SUBMIT" = true ]; then
  echo "⚠  GỬI LỆNH THẬT ($KIND, env=$ENVN, $PLATFORM). Lệnh do test tạo sẽ được huỷ ngay sau khi kiểm tra."
  read -r -p "   Gõ YES để tiếp tục: " ok
  [ "$ok" = YES ] || { echo "Đã huỷ."; exit 1; }
fi

# toolchain (non-interactive shells lack it)
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/java/jdk-17.0.20+8/Contents/Home}"
export PATH="$HOME/.local/apache-maven-3.9.9/bin:$HOME/.local/node-v20.20.2/bin:$PATH"
IOS=()
if [ "$PLATFORM" = iOS ]; then
  tools/ios/rebuild-wda.sh || { echo "✘ WebDriverAgent chưa sẵn sàng (xem tools/ios/rebuild-wda.sh)"; exit 2; }
  IOS=(-Dios.use.prebuilt.wda=true "-Dios.derived.data.path=$HOME/.cache/bsc-wda-dd")
fi

OUT="target/${KIND}-${STAMP}"
LOG="${OUT}.log"
echo "▶ mvn test -Dsuite=$SUITE (${PLATFORM}, env=$ENVN) -> $LOG"
set +e
mvn test -Dsuite="$SUITE" -Dplatform.name="$PLATFORM" -Denv="$ENVN" -Dretry.max.count=0 \
  -Dresults.dir="$OUT" ${IOS[@]+"${IOS[@]}"} "${PROPS[@]}" > "$LOG" 2>&1
CODE=$?
set -e
grep -E "✔ PASS|✘ FAIL|↷ SKIP" "$LOG" | sed -E 's/^.*TestListener - //' || true
grep -h 'Tests run:.*Skipped: [0-9]*$' "$LOG" | tail -1 || true
grep -E "CẦN HUỶ TAY|cần huỷ tay|KHÔNG huỷ được" "$LOG" && echo "⚠  CÓ LỆNH CẦN KIỂM TRA / HUỶ TAY (xem log)" || true
echo "Kết quả: $OUT  |  báo cáo: mvn allure:serve -Dresults.dir=$OUT"
exit $CODE
