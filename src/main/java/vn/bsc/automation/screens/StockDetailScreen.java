package vn.bsc.automation.screens;

import io.qameta.allure.Step;
import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.screens.components.ContentInspector;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.NumberUtils;
import vn.bsc.automation.core.utils.UiNode;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Stock detail ("chi tiết mã"), opened by tapping a stock row (Thị trường > Cổ phiếu, Bảng giá, Tìm kiếm).
 * Surveyed on UAT.1-master-UAT5 (06/11/2026):
 * <pre>
 * Header ImageView   "TLD\n|\nHOSE\n&lt;tên công ty&gt;"          price View "7.90\n0.00 (0.00%)"
 * Tabs               Tổng quan | Lịch sử | Tin tức | Phân tích | Lịch sự kiện   (Locators.tab)
 * Price table        label View + value View: Trần, Tham chiếu, Sàn, Cao nhất, Thấp nhất, Room NN,
 *                    Tổng GT (Tỷ), Tổng KL, NN Mua, NN Bán, EPS, Book Value, P/E, P/B
 * Buttons            "Mua" / "Bán" (Button) -> Giao dịch > Đặt lệnh with the symbol pre-selected
 * Order book         Dư mua / Dư bán %, rows KL mua | Giá mua | Giá bán | KL bán (3 levels)
 * Sub tabs           "Khối lượng khớp" | "Lịch sử khớp lệnh"
 * </pre>
 * NOTE (06/11/2026): "Mua" switched the order form to another sub-account (MR90 BSC ĐB) and the form showed a
 * different ceiling/ref/floor (8.66/8.10/7.54) than this screen (8.45/7.90/7.35) - reported to BA. Tests that
 * place orders from here must select the sub-account explicitly and must not assume both screens agree.
 */
public class StockDetailScreen extends BaseScreen {

    public static final String[] TABS = {"Tổng quan", "Lịch sử", "Tin tức", "Phân tích", "Lịch sự kiện"};

    private final By buyButton = Locators.classWithDesc("android.widget.Button", "Mua");
    private final By sellButton = Locators.classWithDesc("android.widget.Button", "Bán");

    @Override
    protected By anchor() {
        return Locators.tab("Phân tích");
    }

    /** Header text, e.g. "TLD\n|\nHOSE\nCông ty Cổ phần ...". */
    public String getHeader() {
        return getDesc(Locators.xpath("(//android.widget.ImageView[contains(@content-desc,'|')])[1]"));
    }

    public BigDecimal ceiling() {
        return price("Trần");
    }

    public BigDecimal reference() {
        return price("Tham chiếu");
    }

    public BigDecimal floor() {
        return price("Sàn");
    }

    /** Value of a label in the price table (value = next node with a desc after the label node). */
    public String value(String label) {
        List<UiNode> nodes = UiNode.snapshot(driver().getPageSource());
        String want = Locators.nfc(label);
        for (int i = 0; i < nodes.size() - 1; i++) {
            if (want.equals(nodes.get(i).desc())) {
                for (int j = i + 1; j < nodes.size(); j++) {
                    if (!nodes.get(j).desc().isBlank()) {
                        return nodes.get(j).desc();
                    }
                }
            }
        }
        throw new AssertionError("Label not found on stock detail: " + label);
    }

    private BigDecimal price(String label) {
        return NumberUtils.parse(value(label));
    }

    public void openTab(String name) {
        tapTab(Locators.tab(name));
    }

    @Step("Chi tiết mã: bấm Mua")
    public OrderFormScreen tapBuy() {
        tap(buyButton);
        return new OrderFormScreen().waitUntilLoaded();
    }

    @Step("Chi tiết mã: bấm Bán")
    public OrderFormScreen tapSell() {
        tap(sellButton);
        return new OrderFormScreen().waitUntilLoaded();
    }

    // ---------------------------------------------------------------- surveyed 29/11/2026 (iOS, BSI)

    /** Price line under the header: "25.20\n+0.20 (+0.80%)". */
    public String priceLine() {
        return screenLines().stream().filter(l -> l.matches("[0-9.,]+")).findFirst().orElse("");
    }

    /** Coloured share of the intraday chart at the top of Tổng quan (blank chart ~0). */
    public double intradayChartRatio() {
        return new ContentInspector().colouredRatioOfWindow(0.17, 0.36);
    }

    /**
     * Opens the full-screen technical chart: the expand icon at the top-right of the intraday chart is an
     * unlabelled tappable square (~40x40 pt) between the price line and the price table.
     */
    @Step("Chi tiết mã: mở đồ thị kỹ thuật")
    public TechnicalChartScreen openTechnicalChart() {
        List<UiNode> nodes = UiNode.snapshot(driver().getPageSource());
        int w = driver().manage().window().getSize().getWidth();
        int top = nodes.stream().filter(n -> n.desc().matches("(?s)[0-9.,]+\\n[+-].*")).mapToInt(n -> n.y() + n.height())
                .findFirst().orElse(0);
        int bottom = nodes.stream().filter(n -> "Trần".equals(n.desc())).mapToInt(UiNode::y).findFirst().orElse(Integer.MAX_VALUE);
        UiNode expand = nodes.stream()
                .filter(n -> n.clickable() && n.desc().isBlank() && n.x() > w * 0.75 && n.y() >= top && n.y() < bottom
                        && n.width() >= 24 && n.width() <= 64 && Math.abs(n.width() - n.height()) <= 8)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Chi tiết mã: không thấy biểu tượng phóng to đồ thị"));
        GestureUtils.tap(expand);
        return new TechnicalChartScreen();
    }

    /**
     * Opens "Chi tiết mã chứng khoán" (bsc.com.vn) with the (i) after "SYMBOL | SÀN". The icon has no accessibility
     * node: it is tapped at its place inside the header element (end of the first line, surveyed 29/11/2026).
     */
    @Step("Chi tiết mã: mở trang thông tin doanh nghiệp (i)")
    public CompanyWebPage openCompanyPage(String title) {
        UiNode header = UiNode.snapshot(driver().getPageSource()).stream()
                .filter(n -> n.desc().matches("(?s)[A-Z0-9]+\\n\\|\\n.*")).findFirst()
                .orElseThrow(() -> new AssertionError("Chi tiết mã: không thấy tiêu đề mã"));
        GestureUtils.tap(header.x() + (int) (header.width() * 0.578), header.y() + (int) (header.height() * 0.21));
        return new CompanyWebPage(title);
    }

    /** Opens a tab and returns its multi-line rows (dates / news / events); "Không có dữ liệu" gives none. */
    public List<String> tabRows(String tab) {
        openTab(tab);
        WaitUtils.pause(Duration.ofSeconds(2)); // list loads
        return UiNode.snapshot(driver().getPageSource()).stream()
                .map(UiNode::label)
                .filter(d -> d.contains("\n") && !d.contains("trong tổng số") && !d.matches("(?s)[A-Z0-9]+\\n\\|\\n.*")
                        && !d.matches("(?s)[0-9.,]+\\n[+-].*"))
                .toList();
    }

    /**
     * Labels of Tổng quan below the price table (order book, "Khối lượng khớp" / "Lịch sử khớp lệnh", sections
     * "Tin tức / Phân tích / Lịch sự kiện" with "Xem thêm"). Flutter only exposes what is near the viewport, so it
     * scrolls down {@code screens} times collecting the raw node labels, then scrolls back to the top.
     */
    @Step("Chi tiết mã: đọc phần dưới Tổng quan")
    public Set<String> labelsBelowFold(int screens) {
        Set<String> out = new LinkedHashSet<>();
        for (int i = 0; i < screens; i++) {
            GestureUtils.scrollDown();
            UiNode.snapshot(driver().getPageSource()).forEach(n -> out.add(n.label()));
        }
        for (int i = 0; i < screens; i++) {
            GestureUtils.scrollUp();
        }
        return out;
    }

    /** True when a section header of Tổng quan with its "Xem thêm" link is among {@code labels}. */
    public static boolean hasSection(Set<String> labels, String section) {
        String want = Locators.nfc(section) + "\nXem thêm";
        return labels.stream().anyMatch(l -> l.startsWith(want));
    }

    /** True when a line of one of {@code labels} equals {@code text} (labels are multi-line). */
    public static boolean hasLine(Set<String> labels, String text) {
        String want = Locators.nfc(text);
        return labels.stream().flatMap(l -> List.of(l.split("\n")).stream()).anyMatch(l -> l.trim().equals(want));
    }

    /** True when the screen shows the "Không có dữ liệu" message. */
    public boolean showsNoData() {
        return screenLines().contains("Không có dữ liệu");
    }
}
