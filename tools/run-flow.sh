#!/usr/bin/env bash
# Chạy theo LUỒNG chức năng.
#
#   tools/run-flow.sh kh-giao-dich [--submit]   KH: đăng nhập, lệnh cơ sở, giao dịch tiền/CK, tra cứu (sao kê, lịch sử,
#                                               thông tin TK), Sổ lệnh/Danh mục/Tài sản, Chứng chỉ quỹ
#   tools/run-flow.sh thi-truong                Thị trường, Bảng giá, Tìm kiếm, Chi tiết mã (chỉ xem, tài khoản KH)
#   tools/run-flow.sh mg-giao-dich [--submit]   Môi giới: đăng nhập MG, chọn KH, đặt/sửa/huỷ lệnh cho KH
#   tools/run-flow.sh tat-ca [--submit]         cả 3 luồng lần lượt (thi-truong -> kh-giao-dich -> mg-giao-dich)
#
# Tuỳ chọn:
#   --submit        GIAO DỊCH THẬT (hỏi xác nhận YES). Không có cờ này: lệnh / giao dịch tiền bị Bỏ qua, chỉ kiểm tra màn hình.
#   --periodic      kh-giao-dich: cho phép đăng ký Chương trình định kỳ CCQ thật (cần --submit)
#   --android       chạy Android (mặc định iOS)
#   --env ENV       prod (mặc định) | uat | sit
#   -D...           tham số Maven thêm, ví dụ -Dorders.include='EX02_LO' -Dfund.orders.include='CCQ0.*'
# Kết quả: runs/<luồng>-<thời gian>/ + log runs/<luồng>-<thời gian>.log;  báo cáo: mvn allure:serve -Dresults.dir=<thư mục>
set -euo pipefail
cd "$(dirname "$0")/.."

FLOW="${1:-}"; shift || true
case "$FLOW" in
  kh-giao-dich|thi-truong|mg-giao-dich|tat-ca) ;;
  *) sed -n '2,17p' "$0"; exit 2 ;;
esac

SUBMIT=false; PERIODIC=false; PLATFORM=iOS; ENVN=prod; EXTRA=()
while [ $# -gt 0 ]; do
  case "$1" in
    --submit) SUBMIT=true ;;
    --periodic) PERIODIC=true ;;
    --android) PLATFORM=Android ;;
    --env) ENVN="$2"; shift ;;
    -D*) EXTRA+=("$1") ;;
    *) echo "✘ Tuỳ chọn không hỗ trợ: $1"; exit 2 ;;
  esac
  shift
done
[ "$FLOW" = thi-truong ] && [ "$SUBMIT" = true ] && { echo "✘ Luồng thi-truong chỉ xem, không có --submit"; exit 2; }

if [ "$SUBMIT" = true ]; then
  echo "⚠  GIAO DỊCH THẬT - luồng $FLOW, env=$ENVN, $PLATFORM. Lệnh / giao dịch do test tạo được huỷ ngay sau khi kiểm tra."
  read -r -p "   Gõ YES để tiếp tục: " ok
  [ "$ok" = YES ] || { echo "Đã huỷ."; exit 1; }
fi

export JAVA_HOME="${JAVA_HOME:-$HOME/.local/java/jdk-17.0.20+8/Contents/Home}"
export PATH="$HOME/.local/apache-maven-3.9.9/bin:$HOME/.local/node-v20.20.2/bin:$PATH"
IOS=()
if [ "$PLATFORM" = iOS ]; then
  tools/ios/rebuild-wda.sh || { echo "✘ WebDriverAgent chưa sẵn sàng (xem tools/ios/rebuild-wda.sh)"; exit 2; }
  IOS=(-Dios.use.prebuilt.wda=true "-Dios.derived.data.path=$HOME/.cache/bsc-wda-dd")
fi

run_one() { # <flow>
  local flow="$1" suite props=() out log code
  case "$flow" in
    kh-giao-dich)
      suite=kh-giao-dich.xml
      # explicit both ways: config-prod enables real orders by default - only --submit sends anything
      props=("-Dorder.submit.enabled=$SUBMIT" "-Dfund.order.submit.enabled=$SUBMIT"
             "-Dfund.periodic.submit.enabled=$([ "$SUBMIT" = true ] && echo "$PERIODIC" || echo false)"
             -Dretry.max.count=0) ;;
    thi-truong)
      suite=thi-truong.xml
      props=(-Dorder.submit.enabled=false -Dfund.order.submit.enabled=false) ;;   # read-only: retries allowed
    mg-giao-dich)
      suite=mg-giao-dich.xml
      props=("-Dbroker.order.submit.enabled=$SUBMIT" -Dretry.max.count=0) ;;
  esac
  out="runs/${flow}-$(date +%Y%m%d_%H%M%S)"; log="${out}.log"
  echo "▶ [$flow] mvn test -Dsuite=$suite ($PLATFORM, env=$ENVN, submit=$SUBMIT) -> $log"
  set +e
  mvn test -Dsuite="$suite" -Dplatform.name="$PLATFORM" -Denv="$ENVN" -Dresults.dir="$out" \
    ${IOS[@]+"${IOS[@]}"} "${props[@]}" ${EXTRA[@]+"${EXTRA[@]}"} > "$log" 2>&1
  code=$?
  set -e
  grep -E "✔ PASS|✘ FAIL|↷ SKIP" "$log" | sed -E 's/^.*TestListener - /   /' || true
  grep -h 'Tests run:.*Skipped: [0-9]*$' "$log" | tail -1 | sed "s/^/   [$flow] /" || true
  grep -qE "CẦN HUỶ TAY|cần huỷ tay|KHÔNG huỷ được|DỪNG AN TOÀN" "$log" && echo "   ⚠  CÓ LỆNH CẦN KIỂM TRA / HUỶ TAY - xem $log" || true
  echo "   Kết quả: $out"
  return $code
}

if [ "$FLOW" = tat-ca ]; then
  rc=0
  for f in thi-truong kh-giao-dich mg-giao-dich; do run_one "$f" || rc=1; done
  exit $rc
fi
run_one "$FLOW"
