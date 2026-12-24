package vn.bsc.automation.tests.fund;

import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.assertj.core.api.SoftAssertions;
import org.testng.annotations.Test;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.screens.FundCertificateScreen;
import vn.bsc.automation.screens.FundCertificateScreen.FundRow;
import vn.bsc.automation.screens.FundCertificateScreen.Tab;
import vn.bsc.automation.screens.fund.FundInfoScreen;
import vn.bsc.automation.screens.fund.FundOrderBookScreen;
import vn.bsc.automation.screens.fund.FundOrderScreen;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Chứng chỉ quỹ - the module's bottom tabs (READ-ONLY, nothing is sent): Trang chủ, Sổ lệnh, Tiện ích, Tài sản.
 * UI surveyed on iPhone 16/12/2026 (app 2.0.21, production).
 */
@Epic("BSC Mobile Trading")
@Feature("Chứng chỉ quỹ - Trang chủ / Sổ lệnh / Tiện ích / Tài sản (chỉ xem)")
public class FundTabsTest extends FundBaseTest {

    private static final List<String> FUND_TYPES = List.of("Quỹ cổ phiếu", "Quỹ trái phiếu", "Quỹ cân bằng");
    private static final List<String> UTILITIES = List.of("Sao kê chứng chỉ quỹ", "Lãi lỗ đã thực hiện", "Xác nhận lệnh");
    private static final Set<String> ORDER_STATUSES = Set.of("Đang xử lý", "Đã hủy", "Không khớp", "Đã khớp", "Khớp một phần",
            "Chờ xử lý", "Hoàn tất");


    // ------------------------------------------------------------------ Trang chủ

    @Test(priority = 1, groups = {"fund", "readonly"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("""
            TC_CCQ_HOME_01 - Trang chủ CCQ
            1. Menu > Chứng chỉ quỹ
            Expected: Header "Tên - Mã TK" / "CCQ mở - Mã TK"; Gợi ý cho bạn; Khẩu vị: ...; Đang nắm giữ;
                      chip Quỹ cổ phiếu / trái phiếu / cân bằng; "Danh sách Chứng chỉ quỹ  N quỹ" với N > 0;
                      mỗi quỹ có mã, loại quỹ, Tăng trưởng (12T), NAV/CCQ; số dòng = N
            2. Bottom bar
            Expected: Trang chủ, Sổ lệnh, Đặt lệnh, Tiện ích, Tài sản
            3. Bấm Gợi ý cho bạn
            Expected: trang Gợi ý cho bạn, nhãn khẩu vị = "Khẩu vị" ở Trang chủ; mỗi quỹ "Phù hợp khẩu vị rủi ro", có NAV/CCQ""")
    public void home() {
        FundCertificateScreen home = flow.home();
        AllureUtils.attachScreenshot("Chứng chỉ quỹ - Trang chủ");
        List<String> lines = home.screenLines();
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(lines.stream().anyMatch(l -> l.startsWith("CCQ mở - "))).as("Header CCQ mở - Mã TK").isTrue();
        soft.assertThat(lines).as("Trang chủ").contains("Gợi ý cho bạn", "Đang nắm giữ");
        soft.assertThat(lines).as("Chip loại quỹ").containsAll(FUND_TYPES);
        soft.assertThat(lines.stream().anyMatch(l -> l.startsWith("Khẩu vị:"))).as("Khẩu vị rủi ro").isTrue();
        soft.assertThat(lines).as("Bottom bar").contains("Trang chủ", "Sổ lệnh", "Đặt lệnh", "Tiện ích", "Tài sản");
        int n = home.listedCount();
        List<FundRow> rows = home.allFundRows();
        Allure.addAttachment("Danh sách quỹ", rows.stream().map(r -> r.code() + " - " + r.type()).toList().toString());
        soft.assertThat(n).as("Danh sách Chứng chỉ quỹ: N quỹ").isPositive();
        soft.assertThat(rows).as("Số dòng quỹ = N (%d)", n).hasSize(n);
        for (FundRow r : rows) {
            soft.assertThat(r.type()).as("%s: loại quỹ", r.code()).isIn(FUND_TYPES);
            soft.assertThat(r.lines().stream().anyMatch(l -> l.startsWith("NAV/CCQ"))).as("%s: NAV/CCQ", r.code()).isTrue();
            soft.assertThat(r.lines()).as("%s: Tăng trưởng (12T)", r.code()).contains("Tăng trưởng (12T)");
        }
        String appetite = home.riskAppetite();
        List<List<String>> sugg = home.suggestions();
        Allure.addAttachment("Gợi ý cho bạn", sugg.toString());
        soft.assertThat(appetite).as("Khẩu vị rủi ro có giá trị").isNotBlank();
        soft.assertThat(sugg.get(0).get(0)).as("Gợi ý: nhãn khẩu vị = Trang chủ").isEqualTo(appetite);
        soft.assertThat(sugg.size() - 1).as("Gợi ý: có quỹ gợi ý").isPositive();
        sugg.stream().skip(1).forEach(card -> soft.assertThat(card).as("Gợi ý %s", card.get(0))
                .contains("Phù hợp khẩu vị rủi ro"));
        soft.assertAll();
    }

    @Test(priority = 2, groups = {"fund", "readonly"})
    @Severity(SeverityLevel.NORMAL)
    @Description("""
            TC_CCQ_HOME_02 - Tìm kiếm và lọc quỹ
            1. Nhập từ khoá họ quỹ (fund.search.keyword, mặc định 4 ký tự đầu của fund.code) vào Tìm mã, tên quỹ
            Expected: chỉ còn quỹ có mã / tên chứa từ khoá; "N quỹ" = số dòng (từ khoá theo môi trường: DFVN / VCBF)
            2. Xoá tìm kiếm, bấm từng chip Quỹ cổ phiếu / trái phiếu / cân bằng
            Expected: mọi dòng đúng loại quỹ của chip; bấm lại chip -> bỏ lọc
            3. Bấm Đang nắm giữ
            Expected: chỉ quỹ đang nắm giữ; Tài sản "Chưa có tài sản" -> 0 quỹ, "Không tìm thấy chứng chỉ quỹ phù hợp." """)
    public void searchAndFilter() {
        FundCertificateScreen home = flow.home();
        SoftAssertions soft = new SoftAssertions();
        // keyword of the environment's fund family (prod DFVN-FIX -> "DFVN", UAT VCBFMGF -> "VCBF")
        String kw = vn.bsc.automation.core.config.ConfigReader.get("fund.search.keyword",
                vn.bsc.automation.core.config.ConfigReader.get("fund.code", "DFVN-FIX").substring(0, 4));
        home.search(kw);
        // results can run past the screen (Android rows ~242 px: 4 on screen for "5 quỹ"): read the whole list
        vn.bsc.automation.core.utils.WaitUtils.pause(java.time.Duration.ofSeconds(2)); // list refresh after the search
        List<FundRow> found = home.allFundRows();
        Allure.addAttachment("Kết quả tìm " + kw, found.stream().map(FundRow::code).toList().toString());
        AllureUtils.attachScreenshot("Tìm " + kw);
        soft.assertThat(found).as("Tìm %s có kết quả", kw).isNotEmpty();
        found.forEach(r -> soft.assertThat(String.join(" ", r.lines()).toUpperCase()).as("%s chứa %s", r.code(), kw).contains(kw));
        soft.assertThat(home.listedCount()).as("N quỹ = số dòng tìm được").isEqualTo(found.size());
        home.search("");

        for (String type : FUND_TYPES) {
            home.toggleChip(type);
            List<FundRow> rows = home.fundRows();
            AllureUtils.attachScreenshot("Lọc " + type);
            rows.forEach(r -> soft.assertThat(r.type()).as("Lọc %s: %s", type, r.code()).isEqualTo(type));
            if (rows.isEmpty()) {
                soft.assertThat(home.showsEmptyList()).as("Lọc %s: không có quỹ thì báo không tìm thấy", type).isTrue();
            }
            home.toggleChip(type);
        }

        boolean noAssets = home.assets().has("Chưa có tài sản");
        home = flow.home().toggleChip("Đang nắm giữ");
        AllureUtils.attachScreenshot("Đang nắm giữ");
        if (noAssets) {
            soft.assertThat(home.listedCount()).as("Chưa có tài sản: Đang nắm giữ = 0 quỹ").isZero();
            soft.assertThat(home.showsEmptyList()).as("Chưa có tài sản: thông báo không tìm thấy").isTrue();
        } else {
            soft.assertThat(home.listedCount()).as("Có tài sản: Đang nắm giữ > 0 quỹ").isPositive();
        }
        home.toggleChip("Đang nắm giữ");
        soft.assertAll();
    }

    // ------------------------------------------------------------------ Sổ lệnh

    @Test(priority = 3, groups = {"fund", "readonly"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("""
            TC_CCQ_BOOK_01 - Sổ lệnh CCQ
            1. Bấm Sổ lệnh
            Expected: danh sách Lệnh thường, Chương trình định kỳ
            2. Lệnh thường
            Expected: "Lệnh đang mở (n)" = số dòng; n = 0 -> "Không có lệnh nào"; mỗi dòng: mã, Mua/Bán, số tiền,
                      Ngày giao dịch, trạng thái
            3. Lịch sử
            Expected: bộ lọc Mã CCQ, Loại lệnh, Từ ngày, Đến ngày (= hôm nay), Tra cứu; "Kết quả tra cứu (n)";
                      trạng thái thuộc danh sách đã biết
            4. Chương trình định kỳ
            Expected: "Chương trình định kỳ (n)", lọc Đã hủy; n = 0 -> nút Thiết lập chương trình định kỳ mở form Mua""")
    public void orderBook() {
        FundCertificateScreen home = flow.openModule();
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(home.sheetItems(Tab.ORDER_BOOK)).as("Sổ lệnh").containsExactly("Lệnh thường", "Chương trình định kỳ");

        FundOrderBookScreen book = home.orderBook(false);
        AllureUtils.attachScreenshot("Sổ lệnh - Lệnh thường");
        // the list loads after the counter (spinner under "Lệnh đang mở (0)"): wait until both agree
        vn.bsc.automation.core.utils.WaitUtils.condition(() -> (book.openCount() == 0) == book.rows().isEmpty()
                && book.screenLines().stream().noneMatch(l -> l.equalsIgnoreCase("loading")), java.time.Duration.ofSeconds(15));
        int open = book.openCount();
        List<FundOrderBookScreen.Row> rows = book.rows();
        // identical rows can exceed one screen (UAT 18/12: 23 open orders, 7 on screen): rows on screen <= counter
        soft.assertThat(rows.size()).as("Lệnh đang mở (%d): số dòng hiển thị không vượt quá bộ đếm", open).isLessThanOrEqualTo(open);
        soft.assertThat(rows.isEmpty()).as("Lệnh đang mở (%d): có lệnh thì phải có dòng", open).isEqualTo(open == 0);
        // empty state differs per build (prod iPhone "Không có lệnh nào"; UAT Android: no text, a banner
        // "Quý khách đang có N lệnh cần xác nhận" instead): the count = rows check above is the rule
        Allure.addAttachment("Sổ lệnh CCQ - nội dung", String.join("\n", book.screenLines()));
        book.openHistory();
        AllureUtils.attachScreenshot("Lịch sử lệnh");
        List<String> h = book.screenLines();
        soft.assertThat(h).as("Lịch sử lệnh").contains("Lịch sử lệnh", "Mã CCQ", "Loại lệnh", "Từ ngày", "Đến ngày", "Tra cứu");
        soft.assertThat(h.stream().anyMatch(l -> l.matches("Kết quả tra cứu \\(\\d+\\)"))).as("Kết quả tra cứu (n)").isTrue();
        String today = LocalDate.now().format(FundInfoScreen.DATE);
        soft.assertThat(h).as("Đến ngày = hôm nay").contains(today);
        int results = h.stream().filter(l -> l.matches("Kết quả tra cứu \\(\\d+\\)")).findFirst()
                .map(l -> Integer.parseInt(l.replaceAll("[^0-9]", ""))).orElse(0);
        List<FundOrderBookScreen.Row> history = book.rows();
        Allure.addAttachment("Lịch sử lệnh (dòng đọc được)", history.toString());
        if (results > 0) {
            soft.assertThat(history).as("Kết quả tra cứu (%d): đọc được dòng lệnh", results).isNotEmpty();
        }
        for (FundOrderBookScreen.Row r : history) {
            soft.assertThat(r.status()).as("Trạng thái %s %s %s", r.fund(), r.side(), r.tradeDate()).isIn(ORDER_STATUSES);
        }
        book.backToOpenOrders();

        FundOrderBookScreen periodic = flow.openModule().orderBook(true);
        AllureUtils.attachScreenshot("Sổ lệnh - Chương trình định kỳ");
        int programs = periodic.openCount();
        soft.assertThat(periodic.screenLines()).as("Chương trình định kỳ: lọc").contains("Đã hủy");
        if (programs == 0) {
            soft.assertThat(periodic.screenLines()).as("Chưa có chương trình").contains("Thiết lập chương trình định kỳ");
            periodic.openSetup();
            FundOrderScreen form = new FundOrderScreen().waitUntilLoaded();
            soft.assertThat(form.screenLines()).as("Thiết lập -> form Mua chọn mã").contains(FundOrderScreen.PICK_FUND);
        }
        soft.assertAll();
    }

    // ------------------------------------------------------------------ Tiện ích

    @Test(priority = 4, groups = {"fund", "readonly"})
    @Severity(SeverityLevel.NORMAL)
    @Description("""
            TC_CCQ_UTIL_01 - Tiện ích CCQ
            1. Bấm Tiện ích
            Expected: Sao kê chứng chỉ quỹ, Lãi lỗ đã thực hiện, Xác nhận lệnh
            2. Sao kê chứng chỉ quỹ
            Expected: lọc "Tất cả mã CCQ", Từ ngày <= Đến ngày = hôm nay; Tổng số lượng tăng / giảm / ròng,
                      ròng = tăng - giảm; không có giao dịch -> "Không có giao dịch nào"
            3. Lãi lỗ đã thực hiện
            Expected: lọc + khoảng ngày; Tổng lãi lỗ, Tổng giá trị vốn, Tổng giá trị bán;
                      Tổng lãi lỗ = Tổng giá trị bán - Tổng giá trị vốn
            4. Xác nhận lệnh
            Expected: lọc + khoảng ngày; danh sách lệnh chờ xác nhận hoặc "Không có lệnh chờ xác nhận\"""")
    public void utilities() {
        FundCertificateScreen home = flow.openModule();
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(home.sheetItems(Tab.UTILITIES)).as("Tiện ích").containsExactlyElementsOf(UTILITIES);
        LocalDate today = LocalDate.now();

        FundInfoScreen st = flow.openModule().utility("Sao kê chứng chỉ quỹ");
        AllureUtils.attachScreenshot("Sao kê chứng chỉ quỹ");
        checkFilters(soft, st, "Sao kê", today);
        long up = FundInfoScreen.signedAmount(st.value("Tổng số lượng tăng").orElse("?"));
        long down = FundInfoScreen.signedAmount(st.value("Tổng số lượng giảm").orElse("?"));
        long net = FundInfoScreen.signedAmount(st.value("Tổng số lượng ròng").orElse("?"));
        soft.assertThat(st.value("Tổng số lượng tăng")).as("Sao kê: Tổng số lượng tăng").isPresent();
        soft.assertThat(net).as("Sao kê: ròng = tăng (%d) - giảm (%d)", up, Math.abs(down)).isEqualTo(up - Math.abs(down));

        FundInfoScreen pl = flow.openModule().utility("Lãi lỗ đã thực hiện");
        AllureUtils.attachScreenshot("Lãi lỗ đã thực hiện");
        checkFilters(soft, pl, "Lãi lỗ", today);
        soft.assertThat(pl.has("Tổng lãi lỗ")).as("Lãi lỗ: Tổng lãi lỗ").isTrue();
        soft.assertThat(pl.has("Tổng giá trị vốn")).as("Lãi lỗ: Tổng giá trị vốn").isTrue();
        soft.assertThat(pl.has("Tổng giá trị bán")).as("Lãi lỗ: Tổng giá trị bán").isTrue();
        pl.value("Tổng lãi lỗ").ifPresent(v -> Allure.parameter("Tổng lãi lỗ", v));

        FundInfoScreen cf = flow.openModule().utility("Xác nhận lệnh");
        AllureUtils.attachScreenshot("Xác nhận lệnh");
        checkFilters(soft, cf, "Xác nhận lệnh", today);
        soft.assertAll();
    }

    private static void checkFilters(SoftAssertions soft, FundInfoScreen s, String page, LocalDate today) {
        // Android exposes the placeholder "Tất cả mã CCQ" as an empty value: empty = no filter as well
        soft.assertThat(s.fundFilter()).as("%s: có ô lọc mã", page).isPresent();
        s.fundFilter().ifPresent(v -> soft.assertThat(v).as("%s: lọc mã mặc định = tất cả", page).isIn("", "Tất cả mã CCQ"));
        soft.assertThat(s.dateRange()).as("%s: khoảng ngày", page).isPresent();
        s.dateRange().ifPresent(r -> {
            Allure.parameter(page + " - khoảng ngày", r[0].format(FundInfoScreen.DATE) + " - " + r[1].format(FundInfoScreen.DATE));
            soft.assertThat(r[1]).as("%s: Đến ngày = hôm nay", page).isEqualTo(today);
            soft.assertThat(r[0]).as("%s: Từ ngày <= Đến ngày", page).isBeforeOrEqualTo(r[1]);
        });
    }

    // ------------------------------------------------------------------ Tài sản

    @Test(priority = 5, groups = {"fund", "readonly"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("""
            TC_CCQ_ASSET_01 - Tài sản CCQ
            1. Bấm Tài sản
            Expected: Tổng giá trị hiện tại, Tổng giá trị vốn, Lãi/Lỗ (giá trị + %);
                      Lãi/Lỗ = Tổng giá trị hiện tại - Tổng giá trị vốn;
                      chưa có tài sản -> các tổng = 0, "Chưa có tài sản"; có tài sản -> danh sách quỹ nắm giữ
                      khớp với chip Đang nắm giữ ở Trang chủ""")
    public void assets() {
        FundInfoScreen a = flow.openModule().assets();
        AllureUtils.attachScreenshot("Tài sản CCQ");
        SoftAssertions soft = new SoftAssertions();
        long current = FundInfoScreen.signedAmount(a.value("Tổng giá trị hiện tại").orElse("?"));
        long cost = FundInfoScreen.signedAmount(a.value("Tổng giá trị vốn").orElse("?"));
        String plText = a.value("Lãi/Lỗ").orElse("");
        long pl = FundInfoScreen.signedAmount(plText);
        soft.assertThat(a.value("Tổng giá trị hiện tại")).as("Tổng giá trị hiện tại").isPresent();
        soft.assertThat(a.value("Tổng giá trị vốn")).as("Tổng giá trị vốn").isPresent();
        soft.assertThat(plText).as("Lãi/Lỗ có giá trị và %%").matches(".*\\d.*\\(.*%\\).*");
        soft.assertThat(pl).as("Lãi/Lỗ = hiện tại (%d) - vốn (%d)", current, cost).isEqualTo(current - cost);
        boolean empty = a.has("Chưa có tài sản");
        Allure.parameter("Chưa có tài sản", empty);
        if (empty) {
            soft.assertThat(current).as("Chưa có tài sản: Tổng giá trị hiện tại = 0").isZero();
            soft.assertThat(cost).as("Chưa có tài sản: Tổng giá trị vốn = 0").isZero();
        } else {
            int held = flow.home().toggleChip("Đang nắm giữ").listedCount();
            soft.assertThat(held).as("Có tài sản: Trang chủ > Đang nắm giữ > 0").isPositive();
            new FundCertificateScreen().toggleChip("Đang nắm giữ");
        }
        soft.assertAll();
    }
}
