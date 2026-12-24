package vn.bsc.automation.screens;

import io.qameta.allure.Step;
import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.NumberUtils;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.data.SelectedStock;
import vn.bsc.automation.screens.components.AlertDialog;
import vn.bsc.automation.screens.components.NumericKeypad;
import vn.bsc.automation.screens.components.OrderConfirmDialog;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.ArrayList;
import java.util.OptionalInt;
import java.util.function.Supplier;
import org.openqa.selenium.Rectangle;
import org.openqa.selenium.WebElement;
import vn.bsc.automation.core.config.ConfigReader;
import vn.bsc.automation.core.config.Platform;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.AllureUtils;

/**
 * "Đặt lệnh" form.
 * <p>
 * SAFETY: this is a production trading app. The ONLY method that taps MUA/BÁN is
 * {@link #submitRealOrder(boolean)} (a REAL order); it is called solely by {@code OrderFlow.place}, after the
 * order.submit.enabled guard and {@code OrderFlow.verifyFormBeforeSubmit} (side, sub-account, symbol, quantity,
 * price checked against the test data).
 */
public class OrderFormScreen extends BaseScreen {

    public enum Side { BUY, SELL }

    public enum OrderType {
        LIMIT("Limit"), MARKET("Market"), CONDITIONAL("Điều kiện");

        private final String label;

        OrderType(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private static final Pattern DECIMAL_2 = Pattern.compile("^\\d+(,\\d{3})*\\.\\d{2}$");

    private final By buyTab = Locators.a11y("Lệnh mua");
    private final By sellTab = Locators.a11y("Lệnh bán");
    private final By symbolInput = Locators.editText(0);
    // Label becomes "MUA : 757,000" (order value) once a quantity is entered -> prefix match
    private final By buyButton = Locators.descStartsWith("MUA");
    // Rendered by the app in NFD form ("A" + U+0301); Locators.a11y matches NFC and NFD.
    private final By sellButton = Locators.descStartsWith("BÁN");
    private final By limitType = Locators.a11y(OrderType.LIMIT.label());
    private final By validityRadios = Locators.byClass("android.widget.RadioButton");

    /**
     * Price & quantity rows have no semantics labels: [ - ] [value] [ + ].
     * They are located geometrically (works in Limit and Market mode, any screen size):
     * the QUANTITY row is the stepper row right above the "25%" button, the PRICE row (Limit) the one above it.
     */
    private enum Row { PRICE, QUANTITY }

    private static final Pattern VALUE = Pattern.compile("^[0-9][0-9,]*(\\.[0-9]+)?$");

    /** The 3 nodes [minus, value, plus] of a stepper row, from one page-source snapshot. */
    private List<UiNode> stepperRow(Row row) {
        return stepperRowFromBottom(row == Row.QUANTITY ? 0 : 1,
                row == Row.PRICE ? "Price stepper not shown (Market order type?)" : "Quantity stepper not found");
    }

    /**
     * Stepper rows [minus, value, plus] counted from the bottom (0 = quantity, the row right above "25%").
     * Conditional forms have more rows (OCO: 4) and push "25%" below the fold -> scrolls down until it is visible.
     */
    private List<UiNode> stepperRowFromBottom(int idx, String notFound) {
        // small scrolls (15% of the window): a big scroll pushes the top rows (OCO: Giá đặt LO) out of view
        for (int attempt = 0; attempt < 6; attempt++) {
            List<UiNode> nodes = UiNode.snapshot(driver().getPageSource());
            OptionalInt pct = nodes.stream().filter(n -> "25%".equals(n.desc())).mapToInt(UiNode::y).findFirst();
            if (pct.isEmpty()) {
                GestureUtils.scrollBy(0.15);
                continue;
            }
            int pctTop = pct.getAsInt();
            // stepper rows = value nodes above "25%" that have a description-less [-] and [+] on the same line
            List<List<UiNode>> rows = nodes.stream()
                    .filter(n -> n.clickable() && n.y() < pctTop && VALUE.matcher(n.desc()).matches())
                    .sorted(Comparator.comparingInt(UiNode::y).reversed())
                    .map(v -> rowAround(nodes, v))
                    .filter(r -> r != null)
                    .collect(Collectors.toList());
            if (rows.size() > idx) {
                return rows.get(idx);
            }
            GestureUtils.scrollBy(-0.1); // the top rows scrolled out of view: back up a little ("25%" stays visible)
        }
        throw new AssertionError(notFound + " (or '25%' button not visible)");
    }

    /** [minus, value, plus] when the value has +/- buttons on its line, else null. */
    private static List<UiNode> rowAround(List<UiNode> nodes, UiNode value) {
        int cy = value.y() + value.height() / 2;
        List<UiNode> sameRow = nodes.stream()
                .filter(n -> n.clickable() && n.desc().isEmpty() && n.y() < cy && n.y() + n.height() > cy)
                .collect(Collectors.toList());
        UiNode minus = sameRow.stream().filter(n -> n.x() + n.width() <= value.x() + 5)
                .max(Comparator.comparingInt(UiNode::x)).orElse(null);
        UiNode plus = sameRow.stream().filter(n -> n.x() >= value.x() + value.width() - 5)
                .min(Comparator.comparingInt(UiNode::x)).orElse(null);
        if (minus != null && plus != null) {
            return List.of(minus, value, plus);
        }
        // iOS: the "-" / "+" icons are not accessibility elements. A stepper value is the WIDE numeric field
        // (≈ half the screen; the price chips 7.29 / 6.82 / 6.35 are narrow): synthesize the icons right beside it.
        if (Platform.ios() && value.width() > 120) {
            int w = Math.max(24, value.height());
            UiNode m = new UiNode(value.className(), "", "", true, value.x() - w - 2, value.y(), w, value.height());
            UiNode p = new UiNode(value.className(), "", "", true, value.x() + value.width() + 2, value.y(), w, value.height());
            return List.of(m, value, p);
        }
        return null;
    }

    /** Evaluates a form check, treating a transient overlay (AssertionError: row not found) as "not yet". */
    private static boolean safe(Supplier<Boolean> check) {
        try {
            return check.get();
        } catch (AssertionError e) {
            return false;
        }
    }

    private static void tapNode(UiNode n) {
        GestureUtils.tap(n);
    }

    @Override
    protected By anchor() {
        return buyTab;
    }

    // ------------------------------------------------------------------ side

    @Step("Chọn Lệnh mua")
    public OrderFormScreen selectBuy() {
        tap(buyTab);
        if (!sideShown(Side.BUY, buyButton)) {
            throw new AssertionError("Đã bấm Lệnh mua nhưng form không chuyển sang MUA");
        }
        return this;
    }

    @Step("Chọn Lệnh bán")
    public OrderFormScreen selectSell() {
        tap(sellTab);
        if (!sideShown(Side.SELL, sellButton)) {
            throw new AssertionError("Đã bấm Lệnh bán nhưng form không chuyển sang BÁN");
        }
        return this;
    }

    /**
     * The submit button shows {@code side}. A tall form (conditional / OCO left from the previous order) pushes the
     * button below the fold: scroll down to read it, then back to the top (06/12/2026 iOS: EX14/EX15 OCO and later
     * orders failed with "form không chuyển sang MUA" although the Mua tab was selected).
     */
    private boolean sideShown(Side side, By button) {
        if (WaitUtils.isVisible(button, Duration.ofSeconds(3)) || submitSideOnScreen().orElse(null) == side) {
            return true;
        }
        boolean shown;
        try {
            shown = currentSide() == side;
        } catch (AssertionError notFound) {
            shown = false;
        }
        scrollToTop();
        return shown;
    }

    /**
     * Side of the submit button visible on screen ("MUA : 682,000" / "BÁN : ..."), read from ONE page source without
     * scrolling; empty when the button is off screen.
     */
    public Optional<Side> submitSideOnScreen() {
        for (UiNode n : UiNode.snapshot(driver().getPageSource())) {
            String d = Locators.nfc(n.desc());
            if (d.matches("(?s)MUA(\\s.*|:.*)?")) {
                return Optional.of(Side.BUY);
            }
            if (d.matches("(?s)BÁN(\\s.*|:.*)?")) {
                return Optional.of(Side.SELL);
            }
        }
        return Optional.empty();
    }

    /**
     * Side of the submit button. Reads the screen once; when the button is below the fold, scrolls DOWN in small
     * steps (max 3) until MUA or BÁN shows - never searches for the other side's button through the whole form.
     * The form stays where the button is (the caller taps it next).
     */
    public Side currentSide() {
        hideKeyboard();
        Optional<Side> side = submitSideOnScreen();
        for (int i = 0; i < 3 && side.isEmpty(); i++) {
            GestureUtils.scrollBy(0.4);
            side = submitSideOnScreen();
        }
        return side.orElseThrow(() -> new AssertionError("Neither MUA nor BÁN button is visible"));
    }

    /** Scrolls back until the Mua/Bán tabs are visible. */
    public OrderFormScreen scrollToTop() {
        for (int i = 0; i < 4 && !isVisible(buyTab, Duration.ofMillis(800)); i++) {
            GestureUtils.scrollUp();
        }
        return this;
    }

    // ------------------------------------------------------------------ symbol

    private static By suggestion(String symbol) {
        return Locators.xpath("//android.view.View[starts-with(@content-desc,'" + symbol + "\n') and contains(@content-desc,' | ')]");
    }

    /**
     * Selected-symbol card = first multi-line node below the "Lệnh mua/Lệnh bán" tabs. Formats:
     * stock "AAA\n | \nHOSE\n7.08\n<name>\n<change>", derivative "41I1GB000\n1,867.40\nVN30F2611\n<change>".
     */
    private UiNode selectedCardNode() {
        List<UiNode> nodes = UiNode.snapshot(driver().getPageSource());
        if (nodes.stream().noneMatch(n -> "Lệnh mua".equals(n.desc()))) {
            // the form was left scrolled down (tall conditional / OCO form) - 06/12/2026 EX14_OCO_DAY
            scrollToTop();
            nodes = UiNode.snapshot(driver().getPageSource());
        }
        int tabsBottom = nodes.stream().filter(n -> "Lệnh mua".equals(n.desc()))
                .mapToInt(n -> n.y() + n.height()).findFirst().orElseThrow(() -> new AssertionError("Mua/Bán tabs not visible"));
        Optional<UiNode> card = nodes.stream()
                .filter(n -> n.clickable() && n.y() >= tabsBottom && n.desc().contains("\n")
                        && n.desc().split("\n")[0].trim().matches("[A-Z0-9]{3,12}"))
                .min(Comparator.comparingInt(UiNode::y));
        if (card.isPresent()) {
            return card.get();
        }
        // Production 2.0.20 merges the card into the form container ("AAA\n\n\nHOSE\n6.98\n<name>...\nKL khớp lệnh...").
        // Use that label and the card's area right below the Mua/Bán tabs.
        return nodes.stream()
                .filter(n -> n.y() < tabsBottom && n.height() > 600 && n.desc().contains("\n")
                        && n.desc().split("\n")[0].trim().matches("[A-Z0-9]{3,12}"))
                .findFirst()
                // tap target = the symbol name at the left of the card (the right side holds prices)
                .map(n -> new UiNode(n.className(), n.desc(), n.text(), true, n.x(), tabsBottom + 10, n.width() / 3, 120))
                .orElseThrow(() -> new AssertionError("No symbol selected on the order form"));
    }

    @Step("Nhập mã chứng khoán: {symbol}")
    public OrderFormScreen typeSymbol(String symbol) {
        if (!isVisible(symbolInput, Duration.ofSeconds(2))) {
            // the form may still be scrolled down by a previous order (e.g. conditional section): back to the top
            scrollToTop();
        }
        if (!isVisible(symbolInput, Duration.ofSeconds(2))) {
            // A symbol is already selected: tapping its card re-opens the search input.
            tapNode(selectedCardNode());
        }
        type(symbolInput, symbol);
        if (!isVisible(suggestion(symbol), Duration.ofSeconds(3))
                && driver() instanceof io.appium.java_client.android.AndroidDriver android) {
            // set-text input does not always fire the Flutter field's onChanged on Android (18/12/2026: "AAA" in the
            // field, no suggestion list): delete and type it again as key events, like the keyboard does
            WebElement field = find(symbolInput);
            DeviceActions.tap(field);
            for (int i = 0; i < symbol.length() + 3; i++) {
                android.pressKey(new io.appium.java_client.android.nativekey.KeyEvent(
                        io.appium.java_client.android.nativekey.AndroidKey.DEL));
            }
            new org.openqa.selenium.interactions.Actions(android).sendKeys(symbol).perform();
        }
        return this;
    }

    @Step("Chọn mã gợi ý: {symbol}")
    public OrderFormScreen chooseSuggestion(String symbol) {
        tap(suggestion(symbol));
        hideKeyboard();
        failOnAppError("chọn mã " + symbol);
        if (!WaitUtils.condition(() -> safe(() -> getSelectedStock().symbol().equals(symbol)), Duration.ofSeconds(10))) {
            throw new AssertionError("Không chọn được mã " + symbol + " trên form đặt lệnh");
        }
        return this;
    }

    /**
     * The form stays in "modify" mode ("SỬA MUA : ..." + "Huỷ") when a modification was left unfinished (e.g. the
     * order got cancelled meanwhile). "Huỷ" under it only leaves modify mode - it does not cancel any order.
     */
    public OrderFormScreen exitModifyMode() {
        By modify = Locators.descRegex("(?:" + Locators.anyForm("SỬA ") + "|" + Locators.anyForm("Sửa ") + ")"
                + "(?:MUA|BÁN|mua|bán|" + Locators.anyForm("BÁN") + "|" + Locators.anyForm("bán") + ").*");
        if (isVisible(modify, Duration.ofSeconds(1))) {
            Rectangle r = find(modify).getRect();
            List<UiNode> nodes = UiNode.snapshot(driver().getPageSource());
            nodes.stream().filter(n -> "Huỷ".equals(n.desc()) || "Hủy".equals(n.desc()))
                    .filter(n -> n.y() >= r.getY() + r.getHeight() - 5)
                    .min(Comparator.comparingInt(UiNode::y))
                    .ifPresent(n -> {
                        log.warn("Form đặt lệnh đang ở chế độ sửa - bấm Huỷ để thoát");
                        tapNode(n);
                    });
            WaitUtils.waitInvisible(modify, Duration.ofSeconds(5));
        }
        return this;
    }

    public OrderFormScreen selectSymbol(String symbol) {
        if (!isVisible(symbolInput, Duration.ofSeconds(1))
                && Boolean.TRUE.equals(safe(() -> getSelectedStock().symbol().equals(symbol)))) {
            log.info("Mã {} đã được chọn sẵn trên form - không nhập lại", symbol);
            return this;
        }
        return typeSymbol(symbol).chooseSuggestion(symbol);
    }

    public SelectedStock getSelectedStock() {
        return SelectedStock.parse(selectedCardNode().desc());
    }

    // ------------------------------------------------------------------ market info

    /**
     * Ceiling / reference / floor prices shown under the stock card: the first three "x.xx" values
     * located above the order-type row.
     */
    public List<BigDecimal> getCeilingRefFloor() {
        scrollToTop();
        List<List<BigDecimal>> holder = new ArrayList<>();
        boolean loaded = WaitUtils.condition(() -> safe(() -> {
            List<BigDecimal> v = readCeilingRefFloor();
            holder.clear();
            holder.add(v);
            return v.get(1).signum() > 0; // 0.00 = market data not loaded yet
        }), Duration.ofSeconds(15));
        if (!loaded) {
            throw new AssertionError("Không lấy được giá Trần/TC/Sàn (vẫn 0.00) cho mã đang chọn");
        }
        return holder.get(0);
    }

    private List<BigDecimal> readCeilingRefFloor() {
        find(limitType);
        // Prices refresh in real time -> read one consistent page-source snapshot instead of live
        // elements (avoids StaleElementReference while iterating).
        List<UiNode> nodes = UiNode.snapshot(driver().getPageSource());
        int limitTop = nodes.stream().filter(n -> OrderType.LIMIT.label().equals(n.desc()))
                .findFirst().orElseThrow(() -> new AssertionError("'Limit' not found")).y();
        List<BigDecimal> prices = nodes.stream()
                .filter(n -> n.clickable() && n.y() < limitTop)
                .filter(n -> DECIMAL_2.matcher(n.desc()).matches())
                .sorted(Comparator.comparingInt(UiNode::y).thenComparingInt(UiNode::x))
                .map(n -> NumberUtils.parse(n.desc()))
                .collect(Collectors.toList());
        if (prices.size() < 3) {
            throw new AssertionError("Expected ceiling/ref/floor prices, found: " + prices);
        }
        return prices.subList(0, 3);
    }

    /** Value following a label inside the info container, e.g. "Sức mua:" -> "3,108,400". */
    private String infoValue(String label) {
        // one snapshot, label OR value of each node: on iOS the info container's text can sit in "value"
        for (int attempt = 0; attempt < 10; attempt++) {
            for (UiNode n : UiNode.snapshot(driver().getPageSource())) {
                List<String> lines = Arrays.asList((n.desc() + "\n" + (n.text() == null ? "" : n.text())).split("\n"));
                List<String> trimmed = lines.stream().map(String::trim).toList();
                int i = trimmed.indexOf(label);
                // next line is the value unless it is the next label ("KL Tối đa:" may be empty)
                if (i >= 0 && i + 1 < trimmed.size() && !trimmed.get(i + 1).isEmpty() && !trimmed.get(i + 1).endsWith(":")) {
                    return trimmed.get(i + 1);
                }
            }
            WaitUtils.pause(Duration.ofMillis(500));
        }
        throw new AssertionError("Label '" + label + "' not found in order info");
    }

    public long getBuyingPower() {
        return NumberUtils.parseLong(infoValue("Sức mua:"));
    }

    /**
     * "KL Tối đa" = maximum quantity for the current side. On the SELL side it is the available stock
     * balance of the symbol in the sub-account. Its value is a separate node (not inside the info container):
     * the integer just right of the label, on the line under the ceiling/ref/floor prices.
     */
    public long getMaxQuantity() {
        scrollToTop();
        List<UiNode> nodes = UiNode.snapshot(driver().getPageSource());
        int limitTop = nodes.stream().filter(n -> OrderType.LIMIT.label().equals(n.desc()))
                .mapToInt(UiNode::y).findFirst().orElseThrow(() -> new AssertionError("Order type row not found"));
        int crfBottom = nodes.stream().filter(n -> n.y() < limitTop && DECIMAL_2.matcher(n.desc()).matches())
                .mapToInt(n -> n.y() + n.height()).max().orElse(0);
        int halfWidth = DeviceActions.windowSize().width / 2;
        return nodes.stream()
                .filter(n -> n.y() >= crfBottom && n.y() < limitTop && n.x() < halfWidth)
                .filter(n -> n.desc().matches("^[0-9][0-9,]*$"))
                .min(Comparator.comparingInt(UiNode::y))
                .map(n -> NumberUtils.parseLong(n.desc()))
                .orElseThrow(() -> new AssertionError("'KL Tối đa' value not found"));
    }

    /** Balance that an order of this side consumes: BUY -> Sức mua (VND), SELL -> KL Tối đa (shares). */
    public long getAvailableBalance(Side side) {
        return side == Side.BUY ? getBuyingPower() : getMaxQuantity();
    }

    // ------------------------------------------------------------------ order type / validity

    @Step("Chọn loại lệnh: {type}")
    public OrderFormScreen selectOrderType(OrderType type) {
        tap(Locators.a11y(type.label()));
        return this;
    }

    /**
     * "Điều kiện" order types (dropdown "Kiểu lệnh", bottom sheet of Buttons + "Đóng"). Fields per type
     * (surveyed 06/11/2026, hints are for BUY / SELL, x = reference price):
     * <pre>
     * STOP_LIMIT     Giá kích hoạt (&gt; x / &lt; x), Giá đặt, Khối lượng
     * TRAILING_STOP  Biên độ (≤ ...), Bước giá, Khối lượng
     * OCO            LO: Giá đặt (≤ x / ≥ x) + Stop Limit: Giá kích hoạt (&gt; x / &lt; x), Giá đặt; Khối lượng
     * </pre>
     * All types: Hiệu lực Trong ngày / Nhiều ngày + "Đến ngày".
     */
    public enum ConditionalType {
        STOP_LIMIT("Stop Limit"), TRAILING_STOP("Trailing Stop"), OCO("OCO");

        private final String label;

        ConditionalType(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private static final By CONDITIONAL_TYPE = Locators.descMatchesAny("Stop Limit", "Trailing Stop", "OCO");

    @Step("Chọn lệnh điều kiện: {type}")
    public OrderFormScreen selectConditionalType(ConditionalType type) {
        selectOrderType(OrderType.CONDITIONAL);
        if (!type.label().equals(getConditionalType())) {
            tap(CONDITIONAL_TYPE);
            By option = Locators.classWithDesc("android.widget.Button", type.label());
            tap(option);
            WaitUtils.waitInvisible(option, Duration.ofSeconds(5));
            if (!WaitUtils.condition(() -> type.label().equals(getConditionalType()), Duration.ofSeconds(5))) {
                throw new AssertionError("Không chọn được kiểu lệnh điều kiện " + type.label());
            }
        }
        return this;
    }

    /** Current "Kiểu lệnh" of a conditional order (Stop Limit / Trailing Stop / OCO). */
    public String getConditionalType() {
        return getDesc(CONDITIONAL_TYPE);
    }

    /**
     * Value fields of a conditional order. Each is a stepper row [- value +] without its own label; position
     * counted from the bottom of the stepper block (0 = Khối lượng), surveyed 06/11/2026:
     * <pre>
     * STOP_LIMIT     2 Giá kích hoạt   1 Giá đặt (auto-filled by the app after the trigger, e.g. 8.03 -&gt; 8.13)
     * TRAILING_STOP  2 Biên độ         1 Bước giá
     * OCO            3 Giá đặt (LO)    2 Giá kích hoạt   1 Giá đặt (Stop Limit)
     * </pre>
     */
    public enum CondField {
        TRIGGER, ORDER_PRICE, AMPLITUDE, PRICE_STEP, LO_PRICE;

        int rowFromBottom(ConditionalType type) {
            return switch (type) {
                case STOP_LIMIT -> switch (this) {
                    case TRIGGER -> 2;
                    case ORDER_PRICE -> 1;
                    default -> throw new IllegalArgumentException(this + " not in Stop Limit");
                };
                case TRAILING_STOP -> switch (this) {
                    case AMPLITUDE -> 2;
                    case PRICE_STEP -> 1;
                    default -> throw new IllegalArgumentException(this + " not in Trailing Stop");
                };
                case OCO -> switch (this) {
                    case LO_PRICE -> 3;
                    case TRIGGER -> 2;
                    case ORDER_PRICE -> 1;
                    default -> throw new IllegalArgumentException(this + " not in OCO");
                };
            };
        }
    }

    private ConditionalType currentConditionalType() {
        String label = getConditionalType();
        return Arrays.stream(ConditionalType.values()).filter(t -> t.label().equals(label)).findFirst()
                .orElseThrow(() -> new AssertionError("Not a conditional order: " + label));
    }

    public BigDecimal getConditional(CondField field) {
        int row = field.rowFromBottom(currentConditionalType());
        return NumberUtils.parse(stepperRowFromBottom(row, field + " row not found").get(1).desc());
    }

    /** Types a value (x1000, e.g. "8.03") into a conditional-order field with the app keypad. */
    @Step("Lệnh điều kiện - nhập {field}: {value}")
    public OrderFormScreen enterConditional(CondField field, String value) {
        int row = field.rowFromBottom(currentConditionalType());
        UiNode cell = stepperRowFromBottom(row, field + " row not found").get(1);
        tapNode(cell);
        NumericKeypad keypad = new NumericKeypad().waitUntilLoaded();
        keypad.enter(value, clearTaps(cell.desc())); // clear only what the field holds (was 12 backspaces)
        BigDecimal want = new BigDecimal(value);
        if (!WaitUtils.condition(() -> safe(() -> getConditional(field).compareTo(want) == 0), Duration.ofSeconds(5))) {
            throw new AssertionError(field + " trên form khác giá trị đã nhập " + value);
        }
        return this;
    }

    /**
     * Suggested value shown under a field label in the form, e.g. hint("Giá kích hoạt", 0) -&gt; 7.53 for "&gt; 7.53".
     * {@code occurrence} distinguishes repeated labels (OCO: "Giá đặt" #0 = LO leg, #1 = Stop Limit leg).
     * Returns null when the label has no numeric hint.
     */
    public BigDecimal hint(String label, int occurrence) {
        String want = Locators.nfc(label);
        String container = UiNode.snapshot(driver().getPageSource()).stream()
                .map(UiNode::desc).filter(d -> d.contains("Hiệu lực") && d.contains("Khối lượng"))
                .findFirst().orElseThrow(() -> new AssertionError("Order form container not found"));
        String[] lines = container.split("\n");
        int seen = 0;
        for (int i = 0; i < lines.length - 1; i++) {
            if (lines[i].trim().equals(want) && seen++ == occurrence) {
                String h = lines[i + 1].replaceAll("[^0-9.,]", "");
                return h.isEmpty() ? null : NumberUtils.parse(h);
            }
        }
        throw new AssertionError("Label not on the form: " + label + " #" + occurrence);
    }

    @Step("Chọn hiệu lực index {index}")
    public OrderFormScreen selectValidity(int index) {
        if (Platform.ios()) {
            // iOS: no radio element type to rely on (the "Button" role matched another control and reopened the
            // keypad). Tap the radio circle drawn right of its label "Trong ngày" / "Nhiều ngày".
            // Survey 14/11/2026: the labels are NOT exposed; only the two radio circles are (small Buttons on the row
            // below the 25%/50%/75%/100% chips, selected one has value "1").
            List<UiNode> nodes = UiNode.snapshot(driver().getPageSource());
            Optional<UiNode> pct = nodes.stream().filter(n -> "100%".equals(n.desc())).max(Comparator.comparingInt(UiNode::y));
            if (pct.isEmpty()) {
                if (index == 0) {
                    return this; // default validity is "Trong ngày"
                }
                throw new AssertionError("Không thấy hàng hiệu lực (Nhiều ngày)");
            }
            int y0 = pct.get().y();
            List<UiNode> radios = nodes.stream()
                    .filter(n -> n.clickable() && n.width() < 60 && n.y() > y0 + 15 && n.y() < y0 + 90)
                    .sorted(Comparator.comparingInt(UiNode::x)).toList();
            if (radios.size() < 2) {
                if (index == 0) {
                    return this;
                }
                throw new AssertionError("Không thấy nút chọn hiệu lực: " + radios);
            }
            UiNode r = radios.get(index);
            if (!"1".equals(r.text() == null ? "" : r.text().trim())) {
                GestureUtils.tap(r);
                int rx = r.x();
                boolean selected = WaitUtils.condition(() -> UiNode.snapshot(driver().getPageSource()).stream()
                        .anyMatch(n -> Math.abs(n.x() - rx) < 5 && n.y() > y0 + 15 && n.y() < y0 + 90
                                && "1".equals(n.text() == null ? "" : n.text().trim())), Duration.ofSeconds(3));
                if (!selected) {
                    throw new AssertionError("Không chọn được hiệu lực " + (index == 0 ? "Trong ngày" : "Nhiều ngày"));
                }
            }
            return this;
        }
        WebElement radio = validityRadio(index);
        if (!Boolean.parseBoolean(radio.getAttribute(Platform.checkedAttr()))) {
            DeviceActions.tap(radio);
            if (!WaitUtils.condition(() -> Boolean.parseBoolean(validityRadio(index).getAttribute(Platform.checkedAttr())), Duration.ofSeconds(3))) {
                throw new AssertionError("Không chọn được hiệu lực index " + index);
            }
        }
        return this;
    }

    /** The radios sit below the fold on conditional forms -> scroll them into view first. */
    private WebElement validityRadio(int index) {
        for (int i = 0; i < 4 && findAll(validityRadios).size() <= index; i++) {
            GestureUtils.scrollBy(0.2);
        }
        List<WebElement> radios = findAll(validityRadios);
        if (radios.size() <= index) {
            throw new AssertionError("Hiệu lực radio #" + index + " not found");
        }
        return radios.get(index);
    }

    // ------------------------------------------------------------------ price / quantity

    public BigDecimal getPrice() {
        return NumberUtils.parse(stepperRow(Row.PRICE).get(1).desc());
    }

    public long getQuantity() {
        return NumberUtils.parseLong(stepperRow(Row.QUANTITY).get(1).desc());
    }

    @Step("Tăng giá 1 bước")
    public OrderFormScreen increasePrice() {
        BigDecimal before = getPrice();
        tapNode(stepperRow(Row.PRICE).get(2));
        WaitUtils.condition(() -> safe(() -> getPrice().compareTo(before) != 0), Duration.ofSeconds(3));
        return this;
    }

    @Step("Giảm giá 1 bước")
    public OrderFormScreen decreasePrice() {
        BigDecimal before = getPrice();
        tapNode(stepperRow(Row.PRICE).get(0));
        WaitUtils.condition(() -> safe(() -> getPrice().compareTo(before) != 0), Duration.ofSeconds(3));
        return this;
    }

    @Step("Tăng khối lượng 1 bước")
    public OrderFormScreen increaseQuantity() {
        long before = getQuantity();
        tapNode(stepperRow(Row.QUANTITY).get(2));
        WaitUtils.condition(() -> safe(() -> getQuantity() != before), Duration.ofSeconds(3));
        return this;
    }

    @Step("Giảm khối lượng 1 bước")
    public OrderFormScreen decreaseQuantity() {
        long before = getQuantity();
        tapNode(stepperRow(Row.QUANTITY).get(0));
        WaitUtils.condition(() -> safe(() -> getQuantity() != before), Duration.ofSeconds(3));
        return this;
    }

    /** Types a price (x1000) with the app keypad, e.g. "7.08". */
    @Step("Nhập giá: {price}")
    public OrderFormScreen enterPrice(String price) {
        UiNode field = stepperRow(Row.PRICE).get(1); // ONE read: current value (length to clear) + tap target
        tapNode(field);
        NumericKeypad keypad = new NumericKeypad();
        keypad.waitUntilLoaded();
        keypad.enter(price, clearTaps(field.desc()));
        if (!WaitUtils.condition(() -> safe(() -> getPrice().compareTo(new BigDecimal(price)) == 0), Duration.ofSeconds(5))) {
            throw new AssertionError("Giá trên form khác giá đã nhập " + price);
        }
        return this;
    }

    /**
     * Backspaces needed to clear a field: its current length + 1 (the keypad may show one more digit, e.g. "6.2"
     * vs "6.20"). 12 (the old blind count) when the value cannot be read.
     */
    private static int clearTaps(String current) {
        String v = current == null ? "" : current.replace(",", "").trim();
        return v.isEmpty() || v.length() > 11 ? 12 : v.length() + 1;
    }

    /** Types a quantity with the app keypad (supports odd lots, e.g. 10). */
    @Step("Nhập khối lượng: {qty}")
    public OrderFormScreen enterQuantity(long qty) {
        UiNode field = stepperRow(Row.QUANTITY).get(1); // ONE read: current value + tap target
        tapNode(field);
        NumericKeypad keypad = new NumericKeypad();
        if (keypad.isDisplayed(Duration.ofSeconds(3))) {
            keypad.enter(String.valueOf(qty), clearTaps(field.desc()));
        } else if (qty % 100 == 0) {           // fallback: lot steps with "+"
            resetQuantity();
            for (long i = 0; i < qty / 100; i++) {
                increaseQuantity();
            }
        } else {
            throw new AssertionError("Quantity keypad not shown - cannot enter odd lot " + qty);
        }
        if (!WaitUtils.condition(() -> safe(() -> getQuantity() == qty), Duration.ofSeconds(5))) {
            throw new AssertionError("Khối lượng trên form khác KL đã nhập " + qty);
        }
        return this;
    }

    /**
     * If the app shows an error dialog (e.g. "Lỗi :ACCOUNTID_NOT_EXIT" while the back-end is in batch),
     * capture it and fail with the app's message instead of continuing blindly.
     */
    private void failOnAppError(String step) {
        AlertDialog d = new AlertDialog();
        if (d.isShown(Duration.ofSeconds(1))) {
            String msg = d.getMessage();
            AllureUtils.attachScreenshot("Lỗi hệ thống khi " + step);
            if (d.hasButton(AlertDialog.BTN_CLOSE)) {
                d.close();
            }
            throw new AssertionError("Hệ thống báo lỗi khi " + step + ": " + msg);
        }
    }

    // ------------------------------------------------------------------ sub-account / market price type

    // sub-account numbers are 10 DIGITS; the custody code "002C191910" (separate node on iOS) must not match
    private static final Pattern SUB_ACCOUNT = Pattern.compile("^.+ - [0-9]{10}$");

    /** Current sub-account label in the header, e.g. "Thường_BSC - 0001000005". */
    public String getSubAccount() {
        return UiNode.snapshot(driver().getPageSource()).stream()
                .filter(n -> n.clickable() && SUB_ACCOUNT.matcher(n.desc()).matches())
                .min(Comparator.comparingInt(UiNode::y))
                .map(UiNode::desc).orElseThrow(() -> new AssertionError("Sub-account selector not found"));
    }

    /** Excel steps "Chạm vào drop down list tiểu khoản" + "Chọn tiểu khoản ...". {@code name} = prefix, e.g. "Thường_BSC". */
    @Step("Chọn tiểu khoản: {name}")
    public OrderFormScreen selectSubAccount(String name) {
        String current = getSubAccount();
        if (current.startsWith(Locators.nfc(name) + " - ")) {
            return this;
        }
        tap(Locators.a11y(current));
        // pick the option in the opened sheet from a snapshot: labels may carry zero-width characters (iOS) and the
        // form's own sub-account field (behind the sheet) starts with the same text -> take the LOWEST match
        String want = Locators.nfc(name) + " - ";
        UiNode[] option = new UiNode[1];
        WaitUtils.condition(() -> {
            option[0] = UiNode.snapshot(driver().getPageSource()).stream()
                    .filter(n -> n.desc().startsWith(want))
                    .max(Comparator.comparingInt(UiNode::y)).orElse(null);
            return option[0] != null && option[0].y() > 300;
        }, Duration.ofSeconds(8));
        if (option[0] == null) {
            throw new AssertionError("Không thấy tiểu khoản " + name + " trong danh sách");
        }
        tapNode(option[0]);
        // the picker sheet ("Tiểu khoản" + its own "Đóng" button) slides out for a moment: that "Đóng" is not an error
        // dialog (18/12/2026 MG: header text was reported as "Hệ thống báo lỗi khi chọn tiểu khoản")
        WaitUtils.waitInvisible(Locators.a11y("Tiểu khoản"), Duration.ofSeconds(3));
        failOnAppError("chọn tiểu khoản " + name);
        if (!WaitUtils.condition(() -> getSubAccount().startsWith(Locators.nfc(name) + " - "), Duration.ofSeconds(10))) {
            throw new AssertionError("Không chọn được tiểu khoản " + name);
        }
        return this;
    }

    /**
     * Market order: taps "Market" then picks the price type from the dropdown (HOSE: ATO/ATC/MTL,
     * HNX: ATC/MTL/MOK/MAK/PLO). {@code type} "MARKET" = Market tab only (UPCOM: price = ceiling, no dropdown).
     */
    @Step("Chọn lệnh thị trường: {type}")
    public OrderFormScreen selectMarketPriceType(String type) {
        selectOrderType(OrderType.MARKET);
        if ("MARKET".equals(type)) {
            return this;
        }
        By current = Locators.descMatchesAny("ATO", "ATC", "MTL", "MOK", "MAK", "PLO");
        boolean hasValue = isVisible(current, Duration.ofSeconds(2));
        if (!hasValue || !type.equals(getDesc(current))) {
            if (hasValue) {
                tap(current);
            } else {
                // Seen on device: after switching Limit -> Market the dropdown can be EMPTY (no default type)
                log.warn("Market price-type dropdown is empty - opening it by position");
                tapMarketDropdownArea();
            }
            By option = Locators.classWithDesc("android.widget.Button", type);
            if (!isVisible(option, Duration.ofSeconds(5))) {
                throw new AssertionError("Loại lệnh " + type + " không có cho mã này (dropdown không có lựa chọn)");
            }
            tap(option);
            WaitUtils.waitInvisible(option, Duration.ofSeconds(5)); // dropdown closed
            if (!WaitUtils.condition(() -> type.equals(getDesc(current)), Duration.ofSeconds(5))) {
                throw new AssertionError("Không chọn được loại lệnh " + type);
            }
        }
        return this;
    }

    /** Taps the (empty) price-type dropdown: the line between the order-type row and the quantity row. */
    private void tapMarketDropdownArea() {
        List<UiNode> nodes = UiNode.snapshot(driver().getPageSource());
        UiNode market = nodes.stream().filter(n -> OrderType.MARKET.label().equals(n.desc())).findFirst()
                .orElseThrow(() -> new AssertionError("Market tab not found"));
        UiNode conditional = nodes.stream().filter(n -> OrderType.CONDITIONAL.label().equals(n.desc())).findFirst()
                .orElse(market);
        UiNode qtyMinus = stepperRow(Row.QUANTITY).get(0);
        int y = (market.y() + market.height() + qtyMinus.y()) / 2;
        int x = (market.x() + conditional.x() + conditional.width()) / 2;
        GestureUtils.tap(x, y);
    }

    @Step("Đưa khối lượng về 0")
    public OrderFormScreen resetQuantity() {
        for (int i = 0; i < 200 && getQuantity() > 0; i++) {
            decreaseQuantity();
        }
        return this;
    }

    // ------------------------------------------------------------------ submit (validation only)

    /** @param conditional the order is a conditional one (known from the test data): longer wait for the sheet */
    public OrderConfirmDialog submitRealOrder(boolean conditional) {
        if (!AppConfig.orderSubmitEnabled()) {
            throw new IllegalStateException("SAFETY GUARD: real orders are disabled. Run with -Dorder.submit.enabled=true");
        }
        By submit = currentSide() == Side.BUY ? buyButton : sellButton; // leaves the button on screen
        tap(submit);
        if (conditional) {
            WaitUtils.pause(Duration.ofMillis(800));
            AllureUtils.attachScreenshot("Ngay sau khi bấm MUA/BÁN (lệnh điều kiện)");
        }
        OrderConfirmDialog confirm = new OrderConfirmDialog();
        AlertDialog error = new AlertDialog();
        // conditional orders take longer on production before the sheet opens (validation round-trip)
        // Conditional orders (production): the FIRST tap after typing a price on the keypad only takes the focus
        // away from the field; the sheet opens on the second tap. Short wait, re-tap, then the long wait.
        // 06/12/2026 iOS prod: the first tap never opened the sheet of a conditional order and the re-tap opened it
        // within 1 s (8/8 orders) - the old 10 s first wait cost ~9 s per conditional order.
        Duration open = conditional ? CONDITIONAL_FIRST_WAIT : Duration.ofSeconds(15);
        boolean[] errorShown = {false};
        java.util.function.Supplier<Boolean> openedCheck = () -> {
            if (confirm.isDisplayed(Duration.ofMillis(300))) {
                return true;
            }
            errorShown[0] = error.isShown(Duration.ofMillis(300));
            return errorShown[0];
        };
        boolean opened = WaitUtils.condition(openedCheck, open);
        if (!opened && conditional && !openedCheck.get()) { // checked again right before re-tapping: never tap twice
            open = Duration.ofSeconds(ConfigReader_conditionalWait());
            log.warn("Lệnh điều kiện: chưa mở xác nhận sau {}s - bấm {} lần nữa (chờ tối đa {}s)",
                    CONDITIONAL_FIRST_WAIT.getSeconds(), submit, open.getSeconds());
            scrollTo(submit);
            tap(submit);
            WaitUtils.condition(openedCheck, open);
        }
        // Seen on UAT: the "Xác nhận đặt lệnh" sheet opens and an error dialog (e.g. E_SYSTEM_ERROR) pops up ON TOP
        // of it. The modal hides the sheet's semantics, so close the error first, then look for the sheet again.
        // (kept even when the sheet was seen first: the error can pop up a moment later)
        String shown = null;
        if (errorShown[0] || error.isShown(Duration.ofMillis(500))) {
            try {
                shown = error.getMessage();
            } catch (RuntimeException e) { // the dialog re-rendered while reading it
                shown = "";
            }
        }
        if (shown != null && Locators.nfc(shown).contains("Chọn kênh nhận mã")) {
            // Not an error: the OTP channel picker (first order of the session). Leave it open - the confirm
            // dialog waits for the tester to pick a channel and type the OTP.
            log.info("Màn xác nhận yêu cầu OTP (Chọn kênh nhận mã) - chờ người dùng nhập OTP");
            lastPreConfirmError = null;
            return confirm; // the sheet is open behind the picker (its title is hidden while the picker shows)
        } else if (shown != null && !shown.isBlank()) {
            String msg = shown;
            AllureUtils.attachScreenshot("Lỗi khi mở xác nhận lệnh: " + msg);
            AllureUtils.attachText("Lỗi hiển thị trên màn xác nhận lệnh", msg);
            log.warn("Error dialog over the order confirmation: {}", msg);
            lastPreConfirmError = msg;
            if (error.hasButton(AlertDialog.BTN_CLOSE)) {
                error.close();
            }
        } else {
            lastPreConfirmError = null;
        }
        return confirm.isDisplayed(Duration.ofSeconds(3)) ? confirm : null;
    }

    private String lastPreConfirmError;

    /** First wait for the confirmation sheet of a conditional order before tapping MUA/BÁN once more. */
    private static final Duration CONDITIONAL_FIRST_WAIT = Duration.ofSeconds(4);

    /** order.conditional.confirm.wait (seconds) - wait for the confirmation sheet of a conditional order. */
    private static long ConfigReader_conditionalWait() {
        return ConfigReader.getInt("order.conditional.confirm.wait", 60);
    }

    /** Error that popped up over the confirmation sheet during the last {@link #submitRealOrder(boolean)} (null = none). */
    public String lastPreConfirmError() {
        return lastPreConfirmError;
    }

}
