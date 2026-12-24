package vn.bsc.automation.screens.fund;

import io.qameta.allure.Step;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.interactions.Actions;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.data.FundOrderCase.Payment;
import vn.bsc.automation.data.FundOrderCase.Side;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * CCQ order form (surveyed 16/12/2026), tabs Mua | Bán | Chuyển đổi:
 * <pre>
 * MUA        &lt;fund card&gt; (or "Chọn mã Chứng chỉ quỹ")
 *            Chương trình định kỳ [switch] on -> Chu kỳ (Hàng tuần / 2 tuần 1 lần / Hàng tháng / Hàng quý) + Lặp vào
 *                (weekly: Thứ 3 / Thứ 5 = the fund's trading days; monthly: Ngày N; quarterly: [Tháng thứ 1..3] [Ngày N])
 *            Ngày giao dịch (normal only), Phương thức thanh toán (locked to TKCK when periodic),
 *            Tiểu khoản thanh toán + Sức mua (TKCK), Số tiền "Tối thiểu 100,000 VND", Mã người giới thiệu
 *            "Đặt lệnh - Mua 8.01 DFVN-FIX" / "Đặt lệnh - Mua định kỳ 8.01 DFVN-FIX"
 * BÁN        "Chọn mã Chứng chỉ quỹ" (held funds only, else "Không tìm thấy mã CCQ"), SL bán tối thiểu, SL khả dụng,
 *            [Giá trị | SL] "Nhập số lượng" 25% 50% 75% 100%, Đặt lệnh
 * CHUYỂN ĐỔI "Chọn mã bán chuyển đổi", "Chọn mã mua chuyển đổi", SL chuyển đổi tối thiểu, SL khả dụng,
 *            [Giá trị | SL] "Nhập số lượng" %, Mã người giới thiệu, Đặt lệnh
 * </pre>
 * Text entry: coordinate tap on the field + keyboard key events. XCUITest element sendKeys typed into the OTHER text
 * field of this Flutter form ("Mã người giới thiệu" got the amount, 16/12/2026).
 */
public class FundOrderScreen extends FundScreen {

    public static final String PERIODIC = "Chương trình định kỳ";
    public static final String CYCLE = "Chu kỳ";
    public static final String REPEAT_ON = "Lặp vào";
    public static final String PAYMENT = "Phương thức thanh toán";
    public static final String SUB_ACCOUNT = "Tiểu khoản thanh toán";
    public static final String TRADE_DATE = "Ngày giao dịch";
    public static final String AMOUNT = "Số tiền";
    public static final String SUBMIT = "Đặt lệnh";
    public static final String PICK_FUND = "Chọn mã Chứng chỉ quỹ";
    public static final String PICK_SWITCH_FROM = "Chọn mã bán chuyển đổi";
    public static final String PICK_SWITCH_TO = "Chọn mã mua chuyển đổi";
    public static final String NO_FUND = "Không tìm thấy mã CCQ";

    private static final String AMOUNT_PLACEHOLDER = "Nhập số tiền";
    private static final String QTY_PLACEHOLDER = "Nhập số lượng";
    private static final String REFERRAL_PLACEHOLDER = "Nhập mã";

    @Override
    protected By anchor() {
        return Locators.descStartsWith("Chuyển đổi"); // tab label, or the selected tab's form container
    }

    // ------------------------------------------------------------------ tabs

    /** Selected tab: the form container's first line ("Mua\nMã người giới thiệu\nĐặt lệnh", "Bán\nĐặt lệnh"...). */
    public Side side() {
        return nodes().stream().filter(n -> lines(n).contains(SUBMIT) && n.width() > pt(380)).map(FundScreen::firstLine)
                .flatMap(f -> java.util.Arrays.stream(Side.values()).filter(s -> s.label.equals(f)))
                .findFirst().orElse(Side.BUY);
    }

    @Step("Tab {side}")
    public FundOrderScreen selectSide(Side side) {
        // a keyboard / picker overlay left by the previous case swallows the first tap (16/12/2026): hide it, tap again
        for (int attempt = 0; attempt < 2 && side() != side; attempt++) {
            DeviceActions.hideKeyboard();
            tapNode(waitNode(n -> firstLine(n).equals(side.label) && lines(n).size() == 1 && n.y() < pt(180), LOAD,
                    "tab " + side.label));
            WaitUtils.condition(() -> side() == side, Duration.ofSeconds(5));
        }
        if (side() != side) {
            evidence("Không chuyển được sang tab " + side.label);
            throw new AssertionError("Không chuyển được sang tab " + side.label);
        }
        return this;
    }

    // ------------------------------------------------------------------ fund

    /** Fund code of the card ("DFVN-FIX\nQuỹ trái phiếu\n12,489.97 ₫\n..."), empty when none selected yet. */
    public String fundCode() {
        return node(n -> lines(n).size() >= 3 && lines(n).stream().anyMatch(l -> l.startsWith("Quỹ ")) && n.y() < pt(260))
                .map(FundScreen::firstLine).orElse("");
    }

    /**
     * Picker "Chọn mã ..." -> search list -> the fund. Returns false (picker closed) when the list has no such fund,
     * e.g. selling a fund that is not held ("Không tìm thấy mã CCQ").
     */
    @Step("{picker} = {code}")
    public boolean pickFund(String picker, String code) {
        Optional<UiNode> opener = nodeByFirstLine(picker);
        if (opener.isEmpty()) { // already picked: the picker shows the fund card instead
            return nodes().stream().anyMatch(n -> firstLine(n).equals(code));
        }
        tapNode(opener.get());
        UiNode[] row = {null};
        boolean[] empty = {false};
        WaitUtils.condition(() -> {
            List<UiNode> all = nodes();
            empty[0] = all.stream().anyMatch(n -> lines(n).contains(NO_FUND));
            row[0] = all.stream().filter(n -> firstLine(n).equals(code) && lines(n).size() > 2).findFirst().orElse(null);
            return row[0] != null || empty[0];
        }, LOAD);
        if (row[0] == null) {
            evidence("Danh sách " + picker + " không có " + code);
            DeviceActions.back(); // close the picker
            return false;
        }
        tapNode(row[0]);
        WaitUtils.condition(() -> nodeByFirstLine(picker).isEmpty(), LOAD);
        return true;
    }

    /** "Chọn mã Chứng chỉ quỹ" -> the fund (periodic setup opened from the order book / CCQ "Đặt lệnh" tab). */
    public FundOrderScreen selectFund(String code) {
        if (!code.equals(fundCode()) && !pickFund(PICK_FUND, code)) {
            throw new AssertionError("Danh sách chọn mã không có " + code);
        }
        return this;
    }

    // ------------------------------------------------------------------ periodic program

    /** iOS: switch value "1"; Android: android.widget.Switch checked="true" (not in the UiNode snapshot). */
    public boolean isPeriodic() {
        if (vn.bsc.automation.core.config.Platform.android()) {
            List<org.openqa.selenium.WebElement> sw = driver().findElements(By.className("android.widget.Switch"));
            return !sw.isEmpty() && "true".equals(sw.get(0).getAttribute("checked"));
        }
        return switchNode().map(n -> "1".equals(n.text())).orElse(false);
    }

    /** Turns "Chương trình định kỳ" on/off (the switch reports enabled=false on iOS but responds to taps). */
    @Step("Chương trình định kỳ = {on}")
    public FundOrderScreen setPeriodic(boolean on) {
        WaitUtils.condition(() -> switchNode().isPresent(), LOAD);
        // the first tap is swallowed while the form is still loading (Android 18/12/2026): tap again once
        for (int attempt = 0; attempt < 2 && isPeriodic() != on; attempt++) {
            tapNode(switchNode().orElseThrow(() -> new AssertionError("Không thấy công tắc " + PERIODIC)));
            WaitUtils.condition(() -> isPeriodic() == on, Duration.ofSeconds(4));
        }
        if (isPeriodic() != on || nodeStartingWith(CYCLE).isPresent() != on) {
            if (!WaitUtils.condition(() -> isPeriodic() == on && nodeStartingWith(CYCLE).isPresent() == on, LOAD)) {
                evidence(PERIODIC + " không đổi trạng thái");
                throw new AssertionError(PERIODIC + " không chuyển sang " + (on ? "bật" : "tắt"));
            }
        }
        return this;
    }

    private Optional<UiNode> switchNode() {
        return node(n -> n.className().endsWith("Switch"));
    }

    /** Options of a "Label\nValue" dropdown row (opened, read, closed by picking the current value again). */
    public List<String> options(String field) {
        String current = rowValue(field).orElse(null);
        return readOptions(waitFirstLine(field, LOAD), current);
    }

    /** Picks {@code option} in the dropdown {@code field} (Chu kỳ / Lặp vào / Phương thức thanh toán / Tiểu khoản). */
    @Step("{field} = {option}")
    public FundOrderScreen select(String field, String option) {
        String want = Locators.nfc(option);
        if (rowValue(field).map(v -> v.startsWith(want)).orElse(false)) {
            return this;
        }
        UiNode row = waitFirstLine(field, LOAD);
        pickOption(row, want);
        if (!WaitUtils.condition(() -> rowValue(field).map(v -> v.startsWith(want)).orElse(false), Duration.ofSeconds(8))) {
            evidence(field + " chưa đổi");
            throw new AssertionError(field + " không đổi sang \"" + option + "\"");
        }
        return this;
    }

    // ---- quarterly: "Lặp vào" has two dropdowns of its own: [Tháng thứ N] [Ngày N]

    /** The two dropdowns of the quarterly "Lặp vào" row (month first). */
    private List<UiNode> quarterDropdowns() {
        UiNode label = waitNode(n -> firstLine(n).equals(REPEAT_ON) && lines(n).size() == 1, LOAD, "Lặp vào (hàng quý)");
        int mid = label.y() + label.height() / 2;
        return nodes().stream().filter(n -> lines(n).size() == 1 && n.x() > label.x() + label.width()
                        && Math.abs(n.y() + n.height() / 2 - mid) <= pt(15))
                .sorted(Comparator.comparingInt(UiNode::x)).toList();
    }

    /** Quarterly: [month options, day options]. */
    public List<List<String>> quarterOptions() {
        List<UiNode> dd = quarterDropdowns();
        if (dd.size() < 2) {
            throw new AssertionError("Hàng quý: không thấy 2 ô Tháng thứ / Ngày ở Lặp vào");
        }
        List<String> months = readOptions(dd.get(0), firstLine(dd.get(0)));
        List<String> days = readOptions(quarterDropdowns().get(1), firstLine(quarterDropdowns().get(1)));
        return List.of(months, days);
    }

    @Step("Hàng quý: {month} - {day}")
    public FundOrderScreen selectQuarter(String month, String day) {
        if (month != null) {
            pickOption(quarterDropdowns().get(0), Locators.nfc(month));
        }
        if (day != null) {
            pickOption(quarterDropdowns().get(1), Locators.nfc(day));
        }
        List<String> now = quarterDropdowns().stream().map(FundScreen::firstLine).toList();
        if (month != null && !now.get(0).equals(month) || day != null && !now.get(1).equals(day)) {
            evidence("Hàng quý chưa đổi");
            throw new AssertionError("Lặp vào (hàng quý) đang là " + now + ", cần [" + month + ", " + day + "]");
        }
        return this;
    }

    /** Taps a dropdown, picks the option starting with {@code want} (one more tap when the first one was swallowed). */
    private void pickOption(UiNode dropdown, String want) {
        java.util.function.Predicate<UiNode> option = n -> firstLine(n).startsWith(want) && lines(n).size() == 1
                && n.y() > dropdown.y() && n.x() >= dropdown.x() - pt(2) && n.height() >= pt(30) && n.height() <= pt(50)
                && !(n.x() == dropdown.x() && n.y() == dropdown.y());
        DeviceActions.hideKeyboard();
        tapNode(dropdown);
        if (!WaitUtils.condition(() -> node(option).isPresent(), Duration.ofSeconds(4))) {
            tapNode(dropdown); // first tap swallowed (keyboard / notification banner / overlay)
        }
        tapNode(waitNode(option, Duration.ofSeconds(6), "lựa chọn \"" + want + "\""));
        WaitUtils.pause(Duration.ofMillis(800));
    }

    /** Opens a dropdown, reads its option labels, closes it by picking {@code current} (or the first option). */
    private List<String> readOptions(UiNode dropdown, String current) {
        tapNode(dropdown);
        WaitUtils.pause(Duration.ofSeconds(1));
        List<UiNode> opts = nodes().stream()
                .filter(n -> lines(n).size() == 1 && n.x() >= dropdown.x() - pt(2) && n.y() > dropdown.y() + pt(10)
                        && n.width() < pt(260) && n.height() >= pt(30) && n.height() <= pt(50)
                        && (dropdown.x() > pt(100) || n.x() > dropdown.x() + pt(100)))
                .sorted(Comparator.comparingInt(UiNode::y)).toList();
        List<String> labels = opts.stream().map(FundScreen::firstLine).toList();
        opts.stream().filter(n -> firstLine(n).equals(current)).findFirst().or(() -> opts.stream().findFirst())
                .ifPresent(this::tapNode);
        WaitUtils.pause(Duration.ofMillis(800));
        return labels;
    }

    // ------------------------------------------------------------------ payment

    public String payment() {
        return rowValue(PAYMENT).orElse("");
    }

    /** True when the payment row is a dropdown (an image row); periodic orders lock it to a plain text. */
    public boolean paymentSelectable() {
        return nodeByFirstLine(PAYMENT).map(n -> n.className().endsWith("ImageView")).orElse(false);
    }

    public FundOrderScreen selectPayment(Payment p) {
        WaitUtils.condition(() -> !payment().isEmpty(), LOAD); // the value appears once the form has loaded
        if (!payment().equals(p.label) && !paymentSelectable()) {
            throw new AssertionError("Phương thức thanh toán bị khoá ở \"" + payment() + "\", không chọn được " + p.label);
        }
        return select(PAYMENT, p.label);
    }

    public Optional<String> subAccount() {
        return rowValue(SUB_ACCOUNT);
    }

    /** "Sức mua: 1,040,336" (TKCK only). */
    public Optional<Long> buyingPower() {
        return nodeStartingWith("Sức mua").map(n -> amountOf(firstLine(n)));
    }

    public Optional<String> tradeDate() {
        return nodeByFirstLine(TRADE_DATE).flatMap(k -> nodes().stream()
                .filter(n -> n.x() > k.x() + k.width() && Math.abs(n.y() - k.y()) <= pt(6)).findFirst())
                .map(FundScreen::firstLine);
    }

    // ------------------------------------------------------------------ amount (Mua)

    /** "Tối thiểu 100,000 VND" -> 100000 (empty while no fund is selected: "Tối thiểu -"). */
    public Optional<Long> minimumAmount() {
        return nodeStartingWith("Tối thiểu").map(FundScreen::firstLine).filter(l -> l.matches(".*\\d.*"))
                .map(FundScreen::amountOf);
    }

    @Step("Số tiền = {amount}")
    public FundOrderScreen enterAmount(long amount) {
        typeInto(fieldInRow(AMOUNT), String.valueOf(amount));
        if (!WaitUtils.condition(() -> amount() == amount, Duration.ofSeconds(5))) {
            evidence("Số tiền nhập sai");
            throw new AssertionError("Ô Số tiền hiển thị " + amountText() + ", cần " + amount);
        }
        return this;
    }

    public String amountText() {
        return fieldValue(fieldInRow(AMOUNT), AMOUNT_PLACEHOLDER);
    }

    /** Amount in the field (0 when empty / placeholder). */
    public long amount() {
        String t = amountText().replaceAll("[^0-9]", "");
        return t.isEmpty() ? 0 : Long.parseLong(t);
    }

    // ------------------------------------------------------------------ quantity (Bán / Chuyển đổi)

    /** "SL bán tối thiểu: 10" / "SL chuyển đổi tối thiểu: 10" ("-" before a fund is picked). */
    public Optional<Double> minimumQuantity() {
        return nodeStartingWith("SL ").filter(n -> firstLine(n).contains("tối thiểu"))
                .map(FundScreen::firstLine).flatMap(FundOrderScreen::number);
    }

    /** "SL khả dụng: 12.34". */
    public Optional<Double> availableQuantity() {
        return nodeStartingWith("SL khả dụng").map(FundScreen::firstLine).flatMap(FundOrderScreen::number);
    }

    /** Quantity: a number of CCQ, MIN (= SL tối thiểu) or ALL (= the "100%" button). Switches the input to "SL". */
    @Step("Số lượng = {quantity}")
    public FundOrderScreen enterQuantity(String quantity) {
        nodeByFirstLine("SL").filter(n -> n.y() < pt(500)).ifPresent(this::tapNode); // [Giá trị | SL] toggle
        if ("ALL".equalsIgnoreCase(quantity)) {
            tapNode(waitFirstLine("100%", LOAD));
        } else {
            String q = "MIN".equalsIgnoreCase(quantity)
                    ? minimumQuantity().map(FundOrderScreen::plain).orElseThrow(() -> new AssertionError("Không có SL tối thiểu"))
                    : quantity;
            typeInto(quantityField(), q);
        }
        if (quantity().isEmpty()) {
            evidence("Số lượng chưa nhập được");
            throw new AssertionError("Ô số lượng trống sau khi nhập " + quantity);
        }
        return this;
    }

    public String quantity() {
        return fieldValue(quantityField(), QTY_PLACEHOLDER);
    }

    private UiNode quantityField() {
        return node(n -> n.className().endsWith("EditText") && n.y() < pt(600)
                        && (firstLine(n).isEmpty() || !firstLine(n).equals(REFERRAL_PLACEHOLDER))
                        && n.x() > pt(150) && n.width() < pt(200))
                .orElseThrow(() -> new AssertionError("Không thấy ô Nhập số lượng"));
    }

    // ------------------------------------------------------------------ referral

    /** Mã người giới thiệu ("" when empty): the lowest text field of the form. */
    public String referralCode() {
        return referralField().map(f -> fieldValue(f, REFERRAL_PLACEHOLDER)).orElse("");
    }

    private Optional<UiNode> referralField() {
        return nodes().stream().filter(n -> n.className().endsWith("EditText") && n.y() > pt(600))
                .max(Comparator.comparingInt(UiNode::y));
    }

    @Step("Mã người giới thiệu = {code}")
    public FundOrderScreen enterReferral(String code) {
        UiNode f = referralField().orElseThrow(() -> new AssertionError("Form không có ô Mã người giới thiệu"));
        typeInto(f, code);
        if (!WaitUtils.condition(() -> code.equals(referralCode()), Duration.ofSeconds(5))) {
            evidence("Mã người giới thiệu nhập sai");
            throw new AssertionError("Mã người giới thiệu hiển thị \"" + referralCode() + "\", cần \"" + code + "\"");
        }
        return this;
    }

    // ------------------------------------------------------------------ typing helpers

    private UiNode fieldInRow(String label) {
        UiNode key = waitFirstLine(label, LOAD);
        int mid = key.y() + key.height() / 2;
        return node(n -> n.className().endsWith("EditText") && Math.abs(n.y() + n.height() / 2 - mid) <= pt(15))
                .orElseThrow(() -> new AssertionError("Không thấy ô nhập của \"" + label + "\""));
    }

    /** Value of a text field node ("" while it shows its placeholder). */
    private String fieldValue(UiNode field, String placeholder) {
        String v = Locators.nfc(field.text() == null || field.text().isBlank() ? field.desc() : field.text()).trim();
        return v.equals(placeholder) ? "" : v;
    }

    /** Coordinate tap + delete the old content + key events, then a tap on a neutral label (focus loss). */
    private void typeInto(UiNode field, String text) {
        GestureUtils.tap(field);
        WaitUtils.condition(DeviceActions::isKeyboardShown, Duration.ofSeconds(3));
        String old = field.text() == null ? "" : field.text();
        Actions keys = new Actions(driver());
        for (int i = 0; i < old.length() + 2; i++) {
            keys.sendKeys(Keys.BACK_SPACE);
        }
        keys.sendKeys(text).perform();
        // neutral static label of the form: "Số tiền" (Mua) / "SL khả dụng: x" (Bán, Chuyển đổi)
        DeviceActions.hideKeyboard();
        nodeByFirstLine(AMOUNT).or(() -> nodeStartingWith("SL khả dụng")).ifPresent(GestureUtils::tap);
        WaitUtils.condition(() -> !DeviceActions.isKeyboardShown(), Duration.ofSeconds(3));
    }

    private static Optional<Double> number(String line) {
        String n = line.replaceAll(".*?([0-9][0-9,]*(?:\\.[0-9]+)?).*", "$1");
        return n.equals(line) || !n.matches("[0-9,.]+") ? Optional.empty() : Optional.of(Double.parseDouble(n.replace(",", "")));
    }

    private static String plain(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    // ------------------------------------------------------------------ submit

    /** "Đặt lệnh - Mua 8.01 DFVN-FIX" / "Đặt lệnh - Mua định kỳ ..." / plain "Đặt lệnh" (nothing entered yet). */
    public String submitLabel() {
        WaitUtils.condition(() -> nodeStartingWith(SUBMIT + " -").isPresent(), Duration.ofSeconds(5));
        return nodeStartingWith(SUBMIT + " -").map(FundScreen::firstLine).orElse(SUBMIT);
    }

    /** Taps the order button and returns the confirmation sheet. Nothing is sent before its confirm button. */
    @Step("Bấm Đặt lệnh")
    public FundConfirmDialog tapSubmit() {
        int h = DeviceActions.windowSize().getHeight();
        tapNode(waitNode(n -> firstLine(n).startsWith(SUBMIT) && lines(n).size() == 1 && n.y() < h * 0.88
                && n.width() > pt(300), LOAD, "nút \"Đặt lệnh\""));
        return new FundConfirmDialog().waitUntilLoaded();
    }
}
