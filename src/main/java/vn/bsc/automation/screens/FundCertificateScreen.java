package vn.bsc.automation.screens;

import io.qameta.allure.Step;
import org.openqa.selenium.By;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.screens.fund.FundInfoScreen;
import vn.bsc.automation.screens.fund.FundOrderBookScreen;
import vn.bsc.automation.screens.fund.FundOrderScreen;
import vn.bsc.automation.screens.fund.FundScreen;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Menu > "Chứng chỉ quỹ" (CCQ module, surveyed 25/11/2026 and 16/12/2026): "Gợi ý cho bạn", "Khẩu vị: ...",
 * "Danh sách Chứng chỉ quỹ  N quỹ", fund-type chips (Quỹ cổ phiếu / trái phiếu / cân bằng) and its own bottom bar
 * (Trang chủ / Sổ lệnh / Đặt lệnh / Tiện ích / Tài sản). Header: "&lt;" (exit) + "Tên - Mã TK / CCQ mở - Mã TK" + home.
 */
public class FundCertificateScreen extends FundScreen {

    /** One fund-type list: the "Danh sách Chứng chỉ quỹ  N quỹ" line and whether it shows the empty message. */
    public record FundList(String countLine, boolean empty) {
    }

    /** Bottom bar of the CCQ module. */
    public enum Tab {
        HOME("Trang chủ"), ORDER_BOOK("Sổ lệnh"), ORDER("Đặt lệnh"), UTILITIES("Tiện ích"), ASSETS("Tài sản");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    @Override
    protected By anchor() {
        return Locators.descStartsWith("Gợi ý cho bạn");
    }

    /** True while any CCQ screen is shown (header line 2 "CCQ mở - &lt;account&gt;"). */
    public static boolean inModule() {
        return WaitUtils.isVisible(Locators.descContains("CCQ mở"), Duration.ofMillis(500));
    }

    /** Opens a fund-type chip and reads its list (waits for the list to load). */
    @Step("Chứng chỉ quỹ - {type}")
    public FundList openFundType(String type) {
        UiNode.snapshot(driver().getPageSource()).stream().filter(n -> n.desc().startsWith(type)).findFirst()
                .ifPresent(GestureUtils::tap);
        WaitUtils.pause(Duration.ofSeconds(3)); // list loads
        String count = screenLines().stream().filter(l -> l.startsWith("Danh sách Chứng chỉ quỹ")).findFirst().orElse("");
        boolean empty = screenLines().stream().anyMatch(l -> l.startsWith("Không tìm thấy chứng chỉ quỹ"));
        return new FundList(count, empty);
    }

    /** Taps a tab of the module's bottom bar (lowest node with that exact label). */
    @Step("CCQ - tab {tab}")
    public void openTab(Tab tab) {
        int h = DeviceActions.windowSize().getHeight();
        String f = Locators.nfc(tab.label);
        UiNode n = waitNode(x -> firstLine(x).equals(f) && x.y() > h * 0.8, LOAD, "tab " + tab.label);
        tapNode(n);
    }

    // ------------------------------------------------------------------ Trang chủ

    /** One fund of "Danh sách Chứng chỉ quỹ": code, type line ("Quỹ trái phiếu"), all lines. */
    public record FundRow(String code, String type, List<String> lines) {
    }

    /** N of "Danh sách Chứng chỉ quỹ  N quỹ". */
    public int listedCount() {
        return screenLines().stream().filter(l -> l.startsWith("Danh sách Chứng chỉ quỹ")).findFirst()
                .map(l -> Integer.parseInt(l.replaceAll("[^0-9]", ""))).orElse(-1);
    }

    /** Fund rows of the list currently rendered (scrolling the page renders more). */
    public List<FundRow> fundRows() {
        return nodes().stream().filter(n -> lines(n).stream().anyMatch(l -> l.startsWith("NAV/CCQ")))
                .sorted(Comparator.comparingInt(UiNode::y))
                .map(n -> new FundRow(firstLine(n), lines(n).stream().filter(l -> l.startsWith("Quỹ ")).findFirst()
                        .orElse(""), lines(n)))
                .toList();
    }

    /**
     * All fund rows: scrolls down only until "N quỹ" rows were read (9 funds = about 2 swipes), then back up by the
     * same number of swipes.
     */
    public List<FundRow> allFundRows() {
        int target = listedCount();
        java.util.Map<String, FundRow> all = new java.util.LinkedHashMap<>();
        fundRows().forEach(r -> all.putIfAbsent(r.code(), r));
        int idle = 0;
        // UAT lists 33 funds (Android rows ~242 px): keep swiping until N rows were read or 2 swipes add nothing
        for (int swipes = 0; all.size() < target && idle < 2 && swipes < 12; swipes++) {
            int before = all.size();
            GestureUtils.scrollBy(0.6);
            WaitUtils.pause(Duration.ofMillis(500));
            fundRows().forEach(r -> all.putIfAbsent(r.code(), r));
            idle = all.size() == before ? idle + 1 : 0;
        }
        scrollToTop();
        return List.copyOf(all.values());
    }

    /** Back to the top of the module home: until "Gợi ý cho bạn" (above the list) is on screen again. */
    public FundCertificateScreen scrollToTop() {
        for (int i = 0; i < 12 && nodeByFirstLine("Gợi ý cho bạn").isEmpty(); i++) {
            GestureUtils.scrollBy(-0.6);
            WaitUtils.pause(Duration.ofMillis(400));
        }
        return this;
    }

    public boolean showsEmptyList() {
        return screenLines().stream().anyMatch(l -> l.startsWith("Không tìm thấy chứng chỉ quỹ"));
    }

    /** Types in "Tìm mã, tên quỹ..." (coordinate tap + key events) and waits for the list to refresh. */
    @Step("CCQ - tìm \"{text}\"")
    public FundCertificateScreen search(String text) {
        UiNode field = waitNode(n -> n.className().endsWith("EditText") && n.y() < pt(400), LOAD, "ô Tìm mã, tên quỹ");
        GestureUtils.tap(field);
        WaitUtils.condition(DeviceActions::isKeyboardShown, Duration.ofSeconds(3));
        String old = field.text() == null || field.text().startsWith("Tìm mã") ? "" : field.text();
        org.openqa.selenium.interactions.Actions keys = new org.openqa.selenium.interactions.Actions(driver());
        for (int i = 0; i < old.length(); i++) {
            keys.sendKeys(org.openqa.selenium.Keys.BACK_SPACE);
        }
        keys.sendKeys(text).perform();
        DeviceActions.hideKeyboard();
        // static line only: "Gợi ý cho bạn" is a link (opens the suggestions page)
        nodeStartingWith("Danh sách Chứng chỉ quỹ").ifPresent(GestureUtils::tap);
        WaitUtils.condition(() -> !DeviceActions.isKeyboardShown(), Duration.ofSeconds(3));
        WaitUtils.pause(Duration.ofSeconds(2));
        return this;
    }

    /** Toggles a filter chip ("Đang nắm giữ", "Quỹ cổ phiếu", "Quỹ trái phiếu", "Quỹ cân bằng"). */
    @Step("CCQ - chip {chip}")
    public FundCertificateScreen toggleChip(String chip) {
        tapNode(waitNode(n -> firstLine(n).equals(chip) && lines(n).size() == 1 && n.y() < pt(450), LOAD, "chip " + chip));
        WaitUtils.pause(Duration.ofSeconds(2));
        return this;
    }

    /** "Khẩu vị: Thận trọng" -> "Thận trọng". */
    public String riskAppetite() {
        return screenLines().stream().filter(l -> l.startsWith("Khẩu vị:")).findFirst()
                .map(l -> l.substring("Khẩu vị:".length()).trim()).orElse("");
    }

    /**
     * "Gợi ý cho bạn" (link) -> suggestions page: title "Gợi ý cho bạn", the risk appetite badge, fund cards
     * ("Phù hợp khẩu vị rủi ro", NAV/CCQ). Returns [badge, card lines...]; the page is left with "&lt;".
     */
    @Step("CCQ - Gợi ý cho bạn")
    public List<List<String>> suggestions() {
        // "Gợi ý cho bạn" sits ABOVE the fund list: after reading the list the page may not be back at the top
        // (Android scroll distances differ from iOS - 18/12/2026)
        for (int i = 0; i < 5 && nodeByFirstLine("Gợi ý cho bạn").isEmpty(); i++) {
            GestureUtils.scrollBy(-0.6);
            WaitUtils.pause(Duration.ofMillis(600));
        }
        tapNode(waitFirstLine("Gợi ý cho bạn", LOAD));
        waitNode(n -> firstLine(n).equals("Gợi ý cho bạn") && n.y() < pt(120), LOAD, "trang Gợi ý cho bạn");
        WaitUtils.pause(Duration.ofSeconds(2));
        List<UiNode> all = nodes();
        String badge = all.stream().filter(n -> n.y() < pt(120) && n.x() > pt(250) && lines(n).size() == 1)
                .map(FundScreen::firstLine).findFirst().orElse("");
        List<List<String>> out = new java.util.ArrayList<>();
        out.add(List.of(badge));
        all.stream().filter(n -> lines(n).stream().anyMatch(l -> l.startsWith("NAV/CCQ")))
                .sorted(Comparator.comparingInt(UiNode::y)).forEach(n -> out.add(lines(n)));
        DeviceActions.back();
        waitUntilLoaded();
        return out;
    }

    // ------------------------------------------------------------------ Đặt lệnh / Tiện ích / Tài sản

    /** Bottom tab "Đặt lệnh": the order form with "Chọn mã ..." (keeps the last selected Mua/Bán/Chuyển đổi tab). */
    public FundOrderScreen orderForm() {
        openTab(Tab.ORDER);
        return new FundOrderScreen().waitUntilLoaded();
    }

    /** Items of a bottom sheet opened by a tab (Sổ lệnh / Tiện ích), read then closed with the "&lt;" area tap. */
    public List<String> sheetItems(Tab tab) {
        openTab(tab);
        UiNode title = waitNode(n -> firstLine(n).equals(tab.label) && n.y() < DeviceActions.windowSize().getHeight() * 0.8,
                LOAD, "tiêu đề " + tab.label);
        WaitUtils.pause(Duration.ofMillis(600));
        List<String> items = nodes().stream().filter(n -> n.y() > title.y() + title.height() && n.height() >= pt(60)
                        && n.height() <= pt(80) && lines(n).size() == 1)
                .sorted(Comparator.comparingInt(UiNode::y)).map(n -> firstLine(n)).toList();
        GestureUtils.tap(DeviceActions.windowSize().getWidth() / 2, pt(200)); // tap the dimmed area -> close
        WaitUtils.pause(Duration.ofMillis(800));
        return items;
    }

    /** Tiện ích > item (Sao kê chứng chỉ quỹ / Lãi lỗ đã thực hiện / Xác nhận lệnh). */
    @Step("CCQ - Tiện ích > {item}")
    public FundInfoScreen utility(String item) {
        openTab(Tab.UTILITIES);
        tapNode(waitFirstLine(item, LOAD));
        // the sheet item has the same label as the page title: wait for the TITLE (top of the page), then the content
        waitNode(n -> firstLine(n).equals(item) && n.y() < pt(120), LOAD, "trang " + item);
        WaitUtils.condition(() -> nodes().stream().anyMatch(n -> firstLine(n).matches("\\d{2}/\\d{2}/\\d{4}")), LOAD);
        return new FundInfoScreen(item);
    }

    @Step("CCQ - Tài sản")
    public FundInfoScreen assets() {
        openTab(Tab.ASSETS);
        return new FundInfoScreen("Tổng giá trị hiện tại").waitUntilLoaded();
    }

    /** Back to the module home ("Trang chủ" tab), with an empty search box (a previous buy may have searched). */
    public FundCertificateScreen home() {
        openTab(Tab.HOME);
        waitUntilLoaded();
        if (!searchText().isEmpty()) {
            search("");
        }
        return this;
    }

    /** Text in "Tìm mã, tên quỹ..." ("" when it shows the placeholder). */
    public String searchText() {
        return nodes().stream().filter(n -> n.className().endsWith("EditText") && n.y() < pt(400)).findFirst()
                .map(n -> Locators.nfc(n.text() == null ? "" : n.text()).trim())
                .filter(t -> !t.startsWith("Tìm mã")).orElse("");
    }

    /**
     * Fund list row "&lt;code&gt; ... NAV/CCQ ..." (not the "Gợi ý cho bạn" card): scrolls down until found, opens the
     * fund detail, then "Mua" -> buy form.
     */
    @Step("CCQ - chọn mã {code} -> Mua")
    public FundOrderScreen buy(String code) {
        // a row not on screen is found through the search box - no scrolling through the list
        UiNode row = fundRow(code).orElse(null);
        if (row == null) {
            search(code);
            row = fundRow(code).orElse(null);
        }
        if (row == null) {
            evidence("Không thấy quỹ " + code);
            throw new AssertionError("Danh sách Chứng chỉ quỹ không có mã " + code);
        }
        tapNode(row);
        // fund detail: "Mua | Bán | Chuyển đổi" at the bottom
        int h = DeviceActions.windowSize().getHeight();
        tapNode(waitNode(n -> firstLine(n).equals("Mua") && n.y() > h * 0.8, LOAD, "nút Mua (chi tiết quỹ)"));
        return new FundOrderScreen().waitUntilLoaded();
    }

    private Optional<UiNode> fundRow(String code) {
        return nodes().stream()
                .filter(n -> firstLine(n).equals(code) && lines(n).stream().anyMatch(l -> l.startsWith("NAV/CCQ")))
                .filter(n -> n.y() < DeviceActions.windowSize().getHeight() * 0.85)
                .min(Comparator.comparingInt(UiNode::y));
    }

    /** CCQ bottom bar "Sổ lệnh" -> "Lệnh thường" / "Chương trình định kỳ". */
    @Step("CCQ - Sổ lệnh ({periodic})")
    public FundOrderBookScreen orderBook(boolean periodic) {
        openTab(Tab.ORDER_BOOK);
        tapNode(waitFirstLine(periodic ? "Chương trình định kỳ" : "Lệnh thường", LOAD));
        return new FundOrderBookScreen(periodic).waitUntilLoaded();
    }

    /** Leaves the module with the header "&lt;" (top-left, unlabelled) until the app's own bottom bar shows. */
    public static void exitModule() {
        for (int i = 0; i < 4 && inModule(); i++) {
            DeviceActions.back();
            WaitUtils.pause(Duration.ofSeconds(1));
        }
    }
}
