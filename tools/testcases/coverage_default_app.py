#!/usr/bin/env python3
"""Coverage of "Testcase mặc định APP.xlsx" by the automation (review 17/12/2026).

  python3 tools/testcases/coverage_default_app.py
  -> docs/testcases/Testcase mặc định APP - Độ phủ auto.xlsx  (sheet "Độ phủ auto" + "Tổng hợp"; the source file is untouched)

Update COVERAGE when tests are added. Status values:
  ĐỦ | MỘT PHẦN | THIẾU - làm được | CẦN QUYẾT ĐỊNH | KHÔNG TỰ ĐỘNG ĐƯỢC | KHÔNG ÁP DỤNG | TẠM HOÃN
"""
import os
from collections import Counter

from openpyxl import Workbook, load_workbook
from openpyxl.styles import Alignment, Font, PatternFill
from openpyxl.utils import get_column_letter

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SRC = os.path.join(ROOT, "docs/testcases/Testcase mặc định APP.xlsx")
OUT = os.path.join(ROOT, "docs/testcases/Testcase mặc định APP - Độ phủ auto.xlsx")

D, P, M, Q, N, X = "ĐỦ", "MỘT PHẦN", "THIẾU - làm được", "CẦN QUYẾT ĐỊNH", "KHÔNG TỰ ĐỘNG ĐƯỢC", "KHÔNG ÁP DỤNG"
H = "TẠM HOÃN"
# User decision 17/12/2026: "chưa cần làm" - password change / forgot password, account lock after N failures,
# 2 devices at once, session timeout, Smart OTP, changing the authentication method
POSTPONED = {3, 5, 6, 8, 13, 14, 15, 16, 118, 121}
MG_NOTE = "MG: chưa có tài khoản Môi giới để chạy."

# No -> (status, automated test(s), note / what is missing)
COVERAGE = {
    1: (P, "LoginTest.loginWithValidAccount, ExcelLoginTest.excel01, BrokerLoginTest.mg01", "KH đủ. " + MG_NOTE),
    2: (P, "LoginTest.loginWithInvalidData (TC_LOGIN_02..04), BrokerLoginTest.mg00_invalidLogin", "KH đủ. " + MG_NOTE),
    3: (Q, "", "Đổi mật khẩu thật (quy tắc: không lưu thay đổi nhạy cảm)."),
    4: (D, "LoginTest.logoutCancelKeepsSession, logoutConfirmReturnsToLogin", ""),
    5: (N, "", "Cần tài khoản mới chưa đổi mật khẩu lần đầu."),
    6: (Q, "", "Đổi mật khẩu thật."),
    7: (D, "LoginTest.loginWithInvalidData (TC_LOGIN_02, 03)", ""),
    8: (Q, "", "Khoá tài khoản thật - chỉ chạy trên UAT với tài khoản test riêng."),
    9: (D, "LoginTest.passwordVisibilityToggle", "Icon con mắt trên bàn phím (Android; vị trí: login.password.eye.ratio)."),
    10: (N, "", "Face ID/vân tay không giả lập được trên iPhone thật."),
    11: (N, "", "Sinh trắc học - như trên."),
    12: (N, "", "Cần cài lại app / thiết bị chưa xác minh."),
    13: (Q, "", "Cần chạy song song 2 thiết bị (có Android + iPhone) - cần thống nhất chính sách phiên."),
    14: (Q, "", "Cần giá trị timeout phiên từ BA (chờ quá timeout rồi mở lại app)."),
    15: (M, "", "Quên mật khẩu nhập sai thông tin (không đổi gì) - cần khảo sát."),
    16: (M, "", "Đổi mật khẩu - chỉ kiểm tra lỗi validate, không lưu - cần khảo sát."),
    17: (P, "ExcelLoginTest.excel01 (đăng nhập tài khoản khác)", "Chuyển qua lại nhiều tài khoản đã lưu cần ≥ 2 tài khoản."),
    18: (D, "LoginTest.backAfterLogoutStaysOnLogin", ""),
    19: (N, "", "eKYC cần chụp CCCD + khuôn mặt."),
    20: (N, "", "Cần đăng nhập từ thiết bị/trình duyệt mới + link email/thông báo."),
    21: (D, "SearchTest.searchStockAndNews, searchFunctionOpensIt", ""),
    22: (D, "SearchTest.searchEdgeCases", "Không kết quả / ký tự đặc biệt / chữ thường - đạt trên UAT 17/12."),
    23: (P, "MarketDataTest, PriceBoardTest, StockDetailTest (dữ liệu + ảnh chụp)", "Font/layout cần người xem ảnh chụp trong báo cáo."),
    24: (D, "PriceBoardTest.everyBoardListHasData, indexCardsHaveValidFormat", "Realtime: chỉ kiểm tra có dữ liệu."),
    25: (D, "MarketCheckTest.watchlistAddDuplicateDelete", "Tạo danh mục AUTOTEST_* rồi xoá."),
    26: (P, "StockDetailTest (TC_STOCK_01..05)", "Thiếu: đổi mã/khung thời gian/chỉ báo trên Đồ thị, xoay ngang, tab KL khớp/Dữ liệu thị trường."),
    27: (N, "", "Màu sắc không có trong accessibility - cần so màu ảnh chụp."),
    28: (D, "MarketCheckTest.refreshAndForeground", ""),
    29: (X, "PriceBoardTest.sortOptionsAndNewsVisible", "Không đánh dấu KH/MG. Có kiểm tra nút sắp xếp, chưa kiểm tra thứ tự."),
    30: (P, "MarketDataTest.everyMarketTabHasData", "Có dữ liệu; chưa đối chiếu với Web."),
    31: (D, "MarketCheckTest.overviewNav", "UAT 17/12: NAV '------------', bottom sheet trống -> lỗi tiềm năng."),
    32: (D, "MarketFeatureTest.quickActionOpensTarget", ""),
    33: (N, "", "Banner là ảnh cấu hình, không có accessibility."),
    34: (P, "MarketFeatureTest.marketIndexSettingsListsIndices", "Thiếu thêm/xoá chỉ số và giữ sau khi mở lại app."),
    35: (P, "MarketDataTest (Giao dịch NĐTNN)", "Thiếu tooltip cột biểu đồ."),
    36: (P, "MarketFeatureTest.heatmapHasData", "Thiếu chọn Mua/Bán, tooltip ô mã."),
    37: (P, "MarketFeatureTest.overviewListTabHasData", "Thiếu chia sẻ."),
    38: (D, "MarketDataTest.everyMarketTabHasData (Cổ phiếu)", ""),
    39: (D, "MarketDataTest.everyMarketTabHasData (Phái sinh)", ""),
    40: (D, "MarketDataTest.everyMarketTabHasData (Chứng quyền)", ""),
    41: (D, "MarketDataTest.everyMarketTabHasData (ETFs)", ""),
    42: (P, "ExcelOrderTest.placeOrder (EX02_LO, ODD_HOSE, SELL_LO)", "Chỉ HOSE đang bật; HNX/UPCOM/chứng quyền có dòng dữ liệu nhưng tắt (bật trong orders.csv). " + MG_NOTE),
    43: (Q, "", "Mua bằng tiền hold @BIDV - cần tiểu khoản @ và quy tắc BA."),
    44: (D, "ExcelOrderTest.orderAction (EX06_MODIFY, MOD_PRICE, MOD_ODD, SELL_MODIFY)", "Sửa nhiều lần: thêm dòng order_actions."),
    45: (P, "ExcelOrderTest.orderAction (CANCEL, CANCEL_ALL)", "Thiếu 'Chọn lệnh Huỷ' (huỷ nhiều lệnh)."),
    46: (P, "ExcelOrderTest (TPSL_AAA trên MARGIN)", "MARGIN_LO đang tắt."),
    47: (P, "", "Sửa lệnh margin - bật MARGIN_LO + thêm dòng order_actions."),
    48: (P, "", "Huỷ lệnh margin - như trên."),
    49: (P, "ExcelOrderTest (ATO/MTL/ATC HOSE, quy tắc phiên)", "MOK/MAK/PLO/MP (HNX/UPCOM) đang tắt; thiếu 'chỉ hiển thị loại hợp lệ theo sàn'."),
    50: (D, "OrderFormCheckTest.percentButtonsFollowMaxQuantity", "KL = floor(KL tối đa x % / 100) x 100; MUA = KL x giá."),
    51: (P, "OrderFormScreen.tapSubmitExpectingValidation (KL = 0)", "Thiếu giá ngoài trần/sàn, sai bước giá, sai lô (không gửi lệnh)."),
    52: (Q, "", "Bấm liên tục có thể gửi trùng lệnh thật."),
    53: (D, "ExcelOrderTest + MarketOrderSessionRules (ngoài phiên)", ""),
    54: (P, "ExcelOrderTest.orderAction (sửa vượt sức mua)", "Thiếu sửa/huỷ lệnh đã huỷ/đã khớp."),
    55: (D, "OrderFormCheckTest.noSymbolIsRefused", ""),
    56: (P, "ExcelOrderTest (EX09_LO_GTC, *_GTC)", "Thiếu: Market không được chọn Nhiều ngày (lỗi đã thấy trong video)."),
    57: (P, "ExcelOrderTest (popup xác nhận, PIN)", "Thiếu OTP sai/hết hạn (CẦN QUYẾT ĐỊNH: có thể khoá Smart OTP)."),
    58: (D, "OrderFormCheckTest.subAccountSwitchAndOrderTypeInfo", ""),
    59: (P, "TradingInfoTest.portfolioShowsSummary", "Thiếu Xem biểu đồ, Mua/Bán từ danh mục, tiểu khoản trống."),
    60: (P, "TradingInfoTest.assetShowsNavAndBreakdown, MenuOtherItemsTest.assetTabShowsFigures", "Thiếu hiệu suất 1M..YTD, Tiền tại @BIDV, đối chiếu Web."),
    61: (D, "OrderFormCheckTest.depositSheetFromTradingHeader", ""),
    62: (D, "TradingInfoTest.orderBookShowsSummaryAndFilters", ""),
    63: (P, "ExcelOrderTest (PS_LO, PS_ATO...)", "Phái sinh có dữ liệu nhưng tắt - cần tiểu khoản phái sinh có tiền."),
    64: (P, "ExcelOrderTest.orderAction (PS_MODIFY)", "Như trên."),
    65: (P, "ExcelOrderTest.orderAction (PS_CANCEL)", "Như trên."),
    66: (X, "", "Không đánh dấu KH/MG; kiểm tra bảng iplog phía server."),
    67: (D, "ExcelOrderTest.placeConditionalOrder (Stop Limit, Trailing Stop, OCO, LO-GTC)", ""),
    68: (D, "OrderFormCheckTest.conditionalFormHints", "Quy tắc ngày gợi ý cần BA (UAT: +35 ngày)."),
    69: (Q, "", "Kích hoạt khi chạm giá phụ thuộc thị trường."),
    70: (P, "ExcelOrderTest.orderAction / safety net huỷ lệnh điều kiện", ""),
    71: (D, "ExcelOrderTest (trạng thái Chờ kích hoạt)", ""),
    72: (P, "ExcelOrderTest (Sổ lệnh tab Điều kiện)", "Chưa kiểm tra đủ cột: thời gian kích hoạt, giá KH, giá đặt."),
    73: (D, "ExcelOrderTest (TPSL_AAA)", "Cần mã đang nắm giữ."),
    74: (P, "", "Lệnh điều kiện phái sinh - cần tiểu khoản phái sinh."),
    75: (P, "", "Như trên."),
    76: (Q, "", "Kích hoạt khi chạm giá."),
    77: (P, "", "Như 74."),
    78: (P, "", "Như 74."),
    79: (P, "", "Như 74."),
    80: (P, "OrderFormCheckTest.conditionalTriggerIsValidated", "Có: Stop Limit giá kích hoạt sai. Thiếu: Trailing Stop, OCO, ngày quá hạn."),
    81: (Q, "", "Đổi phương thức kích hoạt là thay đổi cài đặt tài khoản."),
    82: (D, "MenuTransactionTest TX01 + PostTransactionCheckTest TC_POST_03/04", ""),
    83: (D, "MenuTransactionTest TX02", ""),
    84: (M, "", "Validate chuyển tiền (rỗng/0/vượt tối đa/tiểu khoản trùng) - không tạo giao dịch."),
    85: (P, "MenuTransactionTest TX02", "Chưa kiểm tra danh sách chỉ gồm ngân hàng đã đăng ký."),
    86: (D, "MenuTransactionTest TX07", ""),
    87: (D, "MenuTransactionTest TX08", ""),
    88: (M, "", "Validate phong toả/giải toả vượt số dư, số tiền 0."),
    89: (X, "MenuScreenCheckTest TX09", "Không đánh dấu KH/MG."),
    90: (X, "", "Không đánh dấu KH/MG."),
    91: (Q, "", "Chuyển tiền cho vay thật."),
    92: (M, "", "Validate cho vay (không Tiếp tục)."),
    93: (Q, "", "Đăng ký HĐ khung thật."),
    94: (P, "MarketFeatureTest (lối tắt Nộp tiền)", "Thiếu kiểm tra TK BIDV theo từng tiểu khoản, nút copy, QR."),
    95: (X, "", "Không đánh dấu KH/MG."),
    96: (X, "", "Không đánh dấu KH/MG."),
    97: (D, "OrderFormCheckTest.depositSheetFromTradingHeader", "Copy, QR, Lưu ảnh, Chia sẻ."),
    98: (D, "MenuTransactionTest TX03", ""),
    99: (D, "MenuTransactionTest TX04", ""),
    100: (D, "MenuTransactionTest TX05/TX06", ""),
    101: (P, "MenuTransactionRules (CCP tối thiểu)", "Thiếu rút PS vượt tối đa, phí trong/phí ngoài."),
    102: (D, "MenuTransactionTest TX10 + TC_POST_07", "Cần chứng khoán ở tiểu khoản chuyển."),
    103: (M, "", "Validate chuyển CK (KL 0 / vượt / tiểu khoản trùng)."),
    104: (P, "MenuScreenCheckTest TX11 (màn hình)", "Đăng ký thật cần quyền mua đang có."),
    105: (P, "", "Validate quyền mua - cần quyền mua đang có."),
    106: (P, "MenuScreenCheckTest TX12 (màn hình)", "Đăng ký thật cần đợt IPO."),
    107: (P, "MenuScreenCheckTest TX13", ""),
    108: (Q, "", "Đăng ký voucher thật."),
    109: (P, "MenuScreenCheckTest TX14 (màn hình)", MG_NOTE),
    110: (D, "MenuCheckTest.onlineConfirmationFilters", ""),
    111: (D, "AccountInfoTest TC_UTIL_01", ""),
    112: (D, "MenuCheckTest.marginListExceptions", "UAT 17/12: để trống không hiện danh mục -> test báo lỗi theo kịch bản."),
    113: (P, "AccountInfoTest TC_UTIL_03 (màn hình)", "Thêm/sửa/xoá cảnh báo test: làm được (ít rủi ro); push khi chạm ngưỡng: KHÔNG TỰ ĐỘNG ĐƯỢC."),
    114: (P, "AccountInfoTest TC_UTIL_02 (màn hình)", "Thực hiện nhiệm vụ/nhận quà phụ thuộc chương trình."),
    115: (D, "AccountInfoTest TC_ACC_01..07, StatementTest, PostTransactionCheckTest", ""),
    116: (P, "StatementTest (khoảng ngày, tiểu khoản)", "Thiếu lọc trạng thái Lịch sử lệnh điều kiện, dòng tổng cộng các báo cáo khác."),
    117: (P, "AccountInfoTest TC_SET_01 (chỉ xem)", "Cập nhật thật: CẦN QUYẾT ĐỊNH."),
    118: (M, "", "Mở Cài đặt xác thực 2 yếu tố, xem phương thức hiện tại, (i) - không đổi."),
    119: (D, "MenuCheckTest.personalInfoValidation", "Email trống / sai định dạng, không lưu."),
    120: (P, "AccountInfoTest TC_SET_03 (màn hình)", "Thêm/xoá ngân hàng thật: CẦN QUYẾT ĐỊNH."),
    121: (Q, "", "Kích hoạt Smart OTP / sai PIN nhiều lần có thể khoá."),
    122: (P, "AccountInfoTest TC_SET_04/05 (màn hình)", "Đổi rồi trả lại giao diện/ngôn ngữ: CẦN QUYẾT ĐỊNH."),
    123: (N, "", "Bật sinh trắc học cần Face ID thật."),
    124: (D, "MenuCheckTest.verifiedDevices", "Chỉ xem, không xoá."),
    125: (P, "AccountInfoTest TC_SET_02 (màn hình)", "Bật/tắt dịch vụ thật: CẦN QUYẾT ĐỊNH."),
    126: (P, "AccountInfoTest TC_SET_02", "Như trên; nhận SMS: KHÔNG TỰ ĐỘNG ĐƯỢC."),
    127: (P, "AccountInfoTest TC_SET_02", "Như trên; nhận email: KHÔNG TỰ ĐỘNG ĐƯỢC."),
    128: (P, "AccountInfoTest TC_SET_02", "Như trên."),
    129: (P, "AccountInfoTest TC_SET_06 (màn hình)", "Đổi cỡ chữ rồi trả lại: CẦN QUYẾT ĐỊNH."),
    130: (D, "MenuOtherItemsTest.hotlineListShown", "Không bấm số (bấm là gọi thật)."),
    131: (D, "MenuOtherItemsTest.externalEntryOpensWebPage (TC_HELP_02)", ""),
    132: (D, "MenuOtherItemsTest.externalEntryOpensWebPage (TC_HELP_03/04)", ""),
    133: (P, "MenuOtherItemsTest.networkOpens", "Thiếu nhánh cho phép vị trí + chỉ đường."),
    134: (D, "NavigationTest.menuShowsProfileAndAllItems", "Bổ sung 17/12: đủ 11 nhóm (thêm Chứng chỉ quỹ)."),
    135: (P, "MenuOtherItemsTest (TC_FEEDBACK_01 mở form)", "Gửi form thật: CẦN QUYẾT ĐỊNH."),
    136: (D, "MenuOtherItemsTest.softwareVersionShown", ""),
    137: (D, "MenuOtherItemsTest (TC_MTRADER_01)", ""),
    138: (Q, "", "Khảo sát KVRR thay đổi hồ sơ rủi ro."),
    139: (D, "FundTabsTest, MenuOtherItemsTest.fundCertificatesOpen", ""),
    140: (D, "FundTabsTest.home, searchAndFilter", "Thiếu icon lọc, công ty QLQ, hiệu suất theo kỳ."),
    141: (P, "FundOrderTest.buyAndCancel", "Thiếu: số tiền < tối thiểu bị chặn, quỹ không phù hợp KVRR, làm mới Sức mua."),
    142: (P, "FundOrderTest.periodicForm (4 chu kỳ)", "Đăng ký thật: CẦN QUYẾT ĐỊNH (bước huỷ chưa khảo sát)."),
    143: (P, "FundOrderTest.sellSwitchForm, sellSwitchAndCancel", "Tài khoản chưa có CCQ -> Bỏ qua phần đặt thật."),
    144: (D, "FundTabsTest.orderBook, utilities, assets + FundOrderTest (huỷ lệnh)", ""),
    145: (D, "MenuTransactionTest (OTP người kiểm thử nhập / Đã xác thực)", ""),
    146: (Q, "", "OTP sai/hết hạn có thể khoá Smart OTP."),
    147: (N, "", "Push khi app nền/đã tắt cần nguồn sự kiện thật."),
    148: (P, "NavigationTest.notificationTabsSwitchCorrectly", "Thiếu đánh dấu đã đọc, badge, xem thêm."),
}

FILL = {D: "C6EFCE", P: "FFF2CC", M: "F8CBAD", Q: "DDEBF7", N: "E7E6E6", X: "FFFFFF", H: "D9D2E9"}


def main():
    src = load_workbook(SRC, data_only=True).worksheets[0]
    rows, section = [], ""
    for r in src.iter_rows(min_row=3, values_only=True):
        c = ["" if v is None else str(v).strip() for v in r[:7]]
        if not any(c):
            continue
        if c[1]:
            section = c[1]
        if not c[0].isdigit():
            continue
        no = int(c[0])
        who = "/".join(w for w, f in (("KH", c[5]), ("MG", c[6])) if f)
        st, tests, note = COVERAGE.get(no, (M, "", "CHƯA PHÂN LOẠI"))
        if no in POSTPONED:
            st, note = H, "Tạm hoãn theo yêu cầu 17/12/2026 (chưa cần làm). " + note
        rows.append([no, section, c[2], c[3], c[4], who, st, tests, note])

    wb = Workbook()
    ws = wb.active
    ws.title = "Độ phủ auto"
    head = ["No", "Nhóm", "Mô tả", "Các bước", "Kết quả mong đợi", "Áp dụng", "Trạng thái auto", "Test tự động", "Ghi chú / còn thiếu"]
    ws.append(head)
    for cell in ws[1]:
        cell.font = Font(bold=True, color="FFFFFF")
        cell.fill = PatternFill("solid", fgColor="1F6F43")
    for r in rows:
        ws.append(r)
        ws.cell(ws.max_row, 7).fill = PatternFill("solid", fgColor=FILL[r[6]])
    for i, w in enumerate([5, 22, 24, 50, 40, 8, 18, 45, 50], start=1):
        ws.column_dimensions[get_column_letter(i)].width = w
    for row in ws.iter_rows(min_row=2):
        for cell in row:
            cell.alignment = Alignment(wrap_text=True, vertical="top")
    ws.freeze_panes = "A2"
    ws.auto_filter.ref = ws.dimensions

    sm = wb.create_sheet("Tổng hợp")
    sm.append(["Trạng thái", "Số case", "Ý nghĩa"])
    meaning = {D: "Đã tự động hoá đủ ý chính", P: "Có test nhưng chưa đủ (xem ghi chú)",
               M: "Chưa có, tự động được (chỉ xem / validate, không giao dịch)",
               H: "Tạm hoãn theo yêu cầu 17/12/2026 (chưa cần làm)",
               Q: "Có giao dịch thật / đổi cài đặt / rủi ro khoá tài khoản - cần anh/chị duyệt",
               N: "Cần sinh trắc, camera, 2 thiết bị, SMS/email, dữ liệu server", X: "File không đánh dấu KH/MG"}
    cnt = Counter(r[6] for r in rows)
    for s in (D, P, M, Q, H, N, X):
        sm.append([s, cnt.get(s, 0), meaning[s]])
        sm.cell(sm.max_row, 1).fill = PatternFill("solid", fgColor=FILL[s])
    sm.append(["Tổng", len(rows), ""])
    sm.column_dimensions["A"].width = 22
    sm.column_dimensions["C"].width = 80
    wb.save(OUT)
    print(f"✔ {OUT}: {len(rows)} case", dict(cnt))


if __name__ == "__main__":
    main()
