package vn.bsc.automation.tests.search;

import com.fasterxml.jackson.databind.JsonNode;
import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.assertj.core.api.SoftAssertions;
import org.testng.annotations.Test;
import vn.bsc.automation.base.LoggedInBaseTest;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.data.TestDataReader;
import vn.bsc.automation.screens.CompanyWebPage;
import vn.bsc.automation.screens.OrderFormScreen;
import vn.bsc.automation.screens.StockDetailScreen;
import vn.bsc.automation.screens.TechnicalChartScreen;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chi tiết mã (surveyed on iPhone, production, 29/11/2026 - BSI), opened from Tìm kiếm. READ-ONLY: "Mua" only opens
 * the order form, nothing is submitted. Expectations: testdata/stock_detail.json.
 */
@Epic("BSC Mobile Trading")
@Feature("Chi tiết mã")
public class StockDetailTest extends LoggedInBaseTest {

    /** Non-CCQ areas run on the cơ sở account (STOCK_*); the CCQ account is used by the CCQ tests only. */
    @Override
    protected String accountProfile() {
        return vn.bsc.automation.core.config.AppConfig.PROFILE_STOCK;
    }

    private static final Duration LOAD = Duration.ofSeconds(15);
    private static final double MIN_CHART_RATIO = 0.003;
    private static final int BELOW_FOLD_SCREENS = 3;

    private static JsonNode data() {
        return TestDataReader.read("stock_detail.json");
    }

    private static List<String> strings(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asText()));
        return out;
    }

    /** The tests run in order on ONE detail screen (no search per test); only TC_STOCK_05 leaves it (order form). */
    @Override
    protected boolean keepScreenBetweenTests() {
        return true;
    }

    /** The detail screen of the symbol, on Tổng quan: reused when it is still shown, else searched from a main screen. */
    private StockDetailScreen open() {
        String symbol = data().get("symbol").asText();
        StockDetailScreen shown = new StockDetailScreen();
        if (shown.isDisplayed(Duration.ofSeconds(2)) && shownSymbol(shown).equals(symbol)) {
            shown.openTab(StockDetailScreen.TABS[0]); // TC_STOCK_03 leaves the last tab selected
            return shown;
        }
        goToMainScreen();
        return navigator.openSearch().openCategory("Chứng khoán").searchFresh(symbol).openStock(symbol);
    }

    private static String shownSymbol(StockDetailScreen s) {
        try {
            return s.getHeader().split("\n")[0].trim();
        } catch (RuntimeException | AssertionError e) {
            return "";
        }
    }

    @Test(groups = {"regression", "stock"}, priority = 1)
    @Severity(SeverityLevel.CRITICAL)
    @Description("TC_STOCK_01 - Chi tiết mã > Tổng quan: tiêu đề, giá, đồ thị trong ngày, bảng giá 14 chỉ tiêu (Trần > TC > Sàn, "
            + "Cao ≥ Thấp), nút Mua/Bán, sổ lệnh 3 bước giá, Khối lượng khớp / Lịch sử khớp lệnh, mục Tin tức / Phân tích / Lịch sự kiện")
    public void overviewShowsFullInformation() {
        JsonNode d = data();
        StockDetailScreen detail = open();
        String symbol = d.get("symbol").asText();
        AllureUtils.attachScreenshot("Chi tiết " + symbol + " - Tổng quan");
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(detail.getHeader()).as("[TC_STOCK_01] Tiêu đề: mã | sàn | tên công ty")
                .startsWith(symbol + "\n").contains(d.get("exchange").asText()).contains(d.get("companyContains").asText());
        soft.assertThat(detail.priceLine()).as("[TC_STOCK_01] Giá hiện tại").matches("[0-9.,]+");
        double chart = detail.intradayChartRatio();
        soft.assertThat(chart).as("[TC_STOCK_01] Đồ thị giá trong ngày có dữ liệu (%.2f%%)", chart * 100)
                .isGreaterThanOrEqualTo(MIN_CHART_RATIO);
        for (String tab : strings(d.get("tabs"))) {
            soft.assertThat(detail.hasLine(tab)).as("[TC_STOCK_01] Tab %s", tab).isTrue();
        }
        for (String label : strings(d.get("priceLabels"))) {
            soft.assertThat(detail.value(label)).as("[TC_STOCK_01] %s có giá trị", label).matches(".*[0-9].*");
        }
        soft.assertThat(detail.ceiling()).as("[TC_STOCK_01] Trần > Tham chiếu").isGreaterThan(detail.reference());
        soft.assertThat(detail.reference()).as("[TC_STOCK_01] Tham chiếu > Sàn").isGreaterThan(detail.floor());
        for (String label : List.of("Mua", "Bán")) {
            soft.assertThat(detail.hasLine(label)).as("[TC_STOCK_01] Nút %s", label).isTrue();
        }
        Set<String> below = detail.labelsBelowFold(BELOW_FOLD_SCREENS);
        for (String label : strings(d.get("orderBook"))) {
            soft.assertThat(StockDetailScreen.hasLine(below, label)).as("[TC_STOCK_01] Sổ lệnh: %s", label).isTrue();
        }
        for (String label : strings(d.get("matchTabs"))) {
            soft.assertThat(StockDetailScreen.hasLine(below, label)).as("[TC_STOCK_01] %s", label).isTrue();
        }
        for (String section : strings(d.get("overviewSections"))) {
            soft.assertThat(StockDetailScreen.hasSection(below, section)).as("[TC_STOCK_01] Mục %s (Xem thêm)", section).isTrue();
        }
        soft.assertAll();
    }

    @Test(groups = {"regression", "stock"}, priority = 2)
    @Severity(SeverityLevel.CRITICAL)
    @Description("TC_STOCK_02 - Chi tiết mã: biểu tượng phóng to mở đồ thị kỹ thuật (nến + Volume, khung 1D, mã và sàn), quay lại được")
    public void technicalChartOpens() {
        JsonNode d = data();
        StockDetailScreen detail = open();
        TechnicalChartScreen chart = detail.openTechnicalChart();
        boolean opened = chart.isDisplayed(LOAD);
        double candles = opened ? chart.candlesRatio() : 0;
        AllureUtils.attachScreenshot("Đồ thị kỹ thuật " + d.get("symbol").asText() + String.format(" (%.2f%%)", candles * 100));
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(opened).as("[TC_STOCK_02] Mở đồ thị kỹ thuật toàn màn hình").isTrue();
        soft.assertThat(chart.hasLine(d.get("symbol").asText())).as("[TC_STOCK_02] Đồ thị đúng mã").isTrue();
        for (String label : strings(d.get("technicalChart"))) {
            soft.assertThat(chart.hasLine(label)).as("[TC_STOCK_02] Đồ thị có \"%s\"", label).isTrue();
        }
        soft.assertThat(candles).as("[TC_STOCK_02] Đồ thị nến có dữ liệu").isGreaterThanOrEqualTo(MIN_CHART_RATIO);
        chart.close();
        soft.assertThat(detail.isDisplayed(LOAD)).as("[TC_STOCK_02] Quay lại màn Chi tiết mã").isTrue();
        soft.assertAll();
    }

    @Test(groups = {"regression", "stock"}, priority = 3)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_STOCK_03 - Chi tiết mã: tab Lịch sử / Tin tức / Lịch sự kiện có dữ liệu; Phân tích có dữ liệu hoặc báo \"Không có dữ liệu\"")
    public void tabsHaveData() {
        JsonNode d = data();
        StockDetailScreen detail = open();
        List<String> emptyAllowed = strings(d.get("emptyAllowedTabs"));
        SoftAssertions soft = new SoftAssertions();
        for (String tab : strings(d.get("tabs")).subList(1, d.get("tabs").size())) {
            List<String> rows = detail.tabRows(tab);
            AllureUtils.attachScreenshot("Chi tiết mã - tab " + tab + " (" + rows.size() + " dòng)");
            if (emptyAllowed.contains(tab) && rows.isEmpty()) {
                soft.assertThat(detail.showsNoData()).as("[TC_STOCK_03] %s trống phải báo \"Không có dữ liệu\"", tab).isTrue();
            } else {
                soft.assertThat(rows).as("[TC_STOCK_03] Tab %s có dữ liệu", tab).isNotEmpty();
            }
        }
        soft.assertAll();
    }

    @Test(groups = {"regression", "stock"}, priority = 4)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_STOCK_04 - Chi tiết mã: biểu tượng (i) mở trang Chi tiết mã chứng khoán (bsc.com.vn) đủ các mục: tổng quan, tài "
            + "chính, kỹ thuật, biểu đồ giá, phân tích kỹ thuật, cơ cấu cổ đông, lịch sử giao dịch, cổ phiếu cùng ngành")
    public void companyPageShowsFullInformation() {
        JsonNode page = data().get("companyPage");
        StockDetailScreen detail = open();
        CompanyWebPage web = detail.openCompanyPage(page.get("title").asText());
        boolean loaded = web.awaitLoaded(LOAD);
        AllureUtils.attachScreenshot("Chi tiết mã chứng khoán (bsc.com.vn)");
        assertThat(loaded).as("[TC_STOCK_04] Mở trang \"%s\"", page.get("title").asText()).isTrue();
        Set<String> lines = web.collectLines(8);
        Allure.addAttachment("Nội dung trang", String.join("\n", lines));
        SoftAssertions soft = new SoftAssertions();
        for (String section : strings(page.get("sections"))) {
            soft.assertThat(lines).as("[TC_STOCK_04] Mục %s", section).anyMatch(l -> l.startsWith(section));
        }
        for (String field : strings(page.get("fields"))) {
            soft.assertThat(lines).as("[TC_STOCK_04] Trường %s", field).anyMatch(l -> l.startsWith(field));
        }
        for (String level : strings(page.get("technicalGauge"))) {
            soft.assertThat(lines).as("[TC_STOCK_04] Phân tích kỹ thuật: mức %s", level).contains(level);
        }
        web.close();
        soft.assertThat(detail.isDisplayed(LOAD)).as("[TC_STOCK_04] Quay lại màn Chi tiết mã").isTrue();
        soft.assertAll();
    }

    @Test(groups = {"regression", "stock"}, priority = 5)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_STOCK_05 - Chi tiết mã: nút Mua mở form Đặt lệnh với mã đã chọn (không gửi lệnh)")
    public void buyOpensOrderFormWithSymbol() {
        String symbol = data().get("symbol").asText();
        OrderFormScreen form = open().tapBuy();
        assertThat(form.getSelectedStock().symbol()).as("[TC_STOCK_05] Form Đặt lệnh chọn sẵn %s", symbol).isEqualTo(symbol);
    }
}
