package vn.bsc.automation.tests.order;

import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.assertj.core.api.SoftAssertions;
import org.testng.SkipException;
import org.testng.annotations.Test;
import vn.bsc.automation.base.LoggedInBaseTest;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.config.ConfigReader;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.screens.LabelScreen;
import vn.bsc.automation.screens.OrderFormScreen;
import vn.bsc.automation.screens.OrderFormScreen.CondField;
import vn.bsc.automation.screens.OrderFormScreen.ConditionalType;
import vn.bsc.automation.screens.OrderFormScreen.OrderType;
import vn.bsc.automation.screens.components.ExternalBrowser;
import vn.bsc.automation.screens.components.OrderConfirmDialog;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Order form checks of "Testcase mặc định APP" that never send an order (surveyed on Android UAT 17/12/2026):
 * No.55 no symbol, No.50 % buttons, No.58 sub-account / (i), No.68 conditional hints, No.80 conditional validation,
 * No.61 / No.97 deposit sheet from the trading header. If an order confirmation ever opens, it is dismissed and the
 * test fails.
 */
@Epic("BSC Mobile Trading")
@Feature("Đặt lệnh - kiểm tra form (không gửi lệnh)")
public class OrderFormCheckTest extends LoggedInBaseTest {

    private static final Pattern MUA_VALUE = Pattern.compile("MUA\\s*:\\s*([0-9,]+)");
    private static final Pattern ACCOUNT = Pattern.compile("BSC\\d{10}");

    @Override
    protected String accountProfile() {
        return AppConfig.PROFILE_STOCK;
    }

    private static String symbol() {
        return ConfigReader.get("order.check.symbol", "AAA");
    }

    /**
     * Order form on the CƠ SỞ sub-account (config subaccount.coso): the app keeps the last sub-account used, and on
     * "Phaisinh" the symbol box only finds derivative contracts (18/12/2026: AAA never showed up).
     */
    private OrderFormScreen form() {
        OrderFormScreen f = navigator.openTrading().openOrderForm();
        f.selectSubAccount(vn.bsc.automation.data.SubAccount.CO_SO.accountName());
        f.selectBuy();
        return f;
    }

    /** "MUA" / "MUA : 116,390,000" button node. */
    private static Optional<UiNode> buyButton(LabelScreen s) {
        return s.all().stream().filter(n -> LabelScreen.linesOf(n).size() == 1
                && LabelScreen.linesOf(n).get(0).startsWith("MUA")).findFirst();
    }

    /** A confirmation that opened although the form was invalid: close it (nothing is sent) and fail. */
    private static void failIfConfirmOpened(String what) {
        OrderConfirmDialog confirm = new OrderConfirmDialog();
        if (confirm.isDisplayed(Duration.ofSeconds(2))) {
            confirm.dismiss();
            throw new AssertionError(what + ": app mở màn xác nhận lệnh thay vì chặn (đã đóng, KHÔNG gửi lệnh)");
        }
    }

    // ------------------------------------------------------------------ No.55

    @Test(priority = 1, groups = {"order-form", "readonly"})
    @Severity(SeverityLevel.NORMAL)
    @Description("""
            No.55 - Đặt lệnh khi chưa chọn mã
            1. Giao dịch > Đặt lệnh, ô mã chứng khoán trống
            2. Bấm MUA
            Expected: thông báo "Chưa nhập mã chứng khoán", không gửi lệnh""")
    public void noSymbolIsRefused() {
        form();
        LabelScreen s = new LabelScreen("Lệnh mua");
        clearSymbol(s);
        vn.bsc.automation.core.driver.DeviceActions.hideKeyboard();
        s.tap(scrollToBuy(s)); // the button may sit under the bottom bar (keyboard / longer form)
        Optional<String> msg = LabelScreen.dialogMessage(Duration.ofSeconds(5));
        failIfConfirmOpened("Chưa nhập mã");
        assertThat(msg).as("Thông báo khi chưa nhập mã").contains("Chưa nhập mã chứng khoán");
    }

    /** Empty symbol field: the selected-stock card is tapped to turn it back into the search field, then emptied. */
    private static void clearSymbol(LabelScreen s) {
        Optional<UiNode> field = s.all().stream().filter(n -> n.className().endsWith("EditText") && n.y() < 800).findFirst();
        if (field.isPresent() && (field.get().text() == null || field.get().text().isBlank())) {
            return;
        }
        s.all().stream().filter(n -> LabelScreen.linesOf(n).stream().anyMatch(l -> l.matches("HOSE|HNX|UPCOM")) && n.y() < 800)
                .findFirst().ifPresent(s::tap);
        UiNode edit = s.all().stream().filter(n -> n.className().endsWith("EditText") && n.y() < 800).findFirst()
                .orElseThrow(() -> new AssertionError("Không xoá được mã chứng khoán trên form"));
        s.typeInto(edit, "");
    }

    // ------------------------------------------------------------------ No.50

    @Test(priority = 2, groups = {"order-form", "readonly"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("""
            No.50 - Nút % khối lượng (lệnh mua)
            1. Chọn mã, giá tham chiếu; bấm 25% / 50% / 75% / 100%
            Expected: KL = làm tròn xuống theo lô 100 của (KL tối đa x %); nút MUA hiển thị KL x giá""")
    public void percentButtonsFollowMaxQuantity() {
        OrderFormScreen f = form().selectSymbol(symbol());
        WaitUtils.pause(Duration.ofSeconds(1)); // the form re-renders after the symbol / sub-account change
        BigDecimal price = retry(f::getPrice);
        if (price.signum() == 0) {
            // some accounts do not pre-fill the price (18/12/2026): use the reference price
            List<BigDecimal> crf = retry(f::getCeilingRefFloor);
            price = crf.get(1);
            f.enterPrice(price.toPlainString());
            WaitUtils.pause(Duration.ofSeconds(1));
        }
        long max = retry(f::getMaxQuantity);
        Allure.parameter("KL tối đa", max);
        Allure.parameter("Giá (x1000)", price);
        if (max < 100) {
            throw new SkipException("KL tối đa " + max + " < 1 lô - không kiểm tra được nút %");
        }
        LabelScreen s = new LabelScreen("Lệnh mua");
        SoftAssertions soft = new SoftAssertions();
        for (int pct : new int[]{25, 50, 75, 100}) {
            s.tapLabel(pct + "%");
            long expected = max * pct / 100 / 100 * 100;
            WaitUtils.condition(() -> f.getQuantity() == expected, Duration.ofSeconds(3));
            long qty = retry(f::getQuantity);
            soft.assertThat(qty).as("%d%%: KL = floor(%d x %d%% / 100) x 100", pct, max, pct).isEqualTo(expected);
            long value = buyButton(s).map(n -> MUA_VALUE.matcher(LabelScreen.linesOf(n).get(0)))
                    .filter(Matcher::find).map(m -> Long.parseLong(m.group(1).replace(",", ""))).orElse(-1L);
            long expectedValue = price.multiply(BigDecimal.valueOf(1000L * qty)).setScale(0, RoundingMode.HALF_UP).longValue();
            soft.assertThat(value).as("%d%%: nút MUA = KL x giá (%d x %s x 1000)", pct, qty, price).isEqualTo(expectedValue);
        }
        f.resetQuantity();
        soft.assertAll();
    }

    // ------------------------------------------------------------------ No.58

    @Test(priority = 3, groups = {"order-form", "readonly"})
    @Severity(SeverityLevel.NORMAL)
    @Description("""
            No.58 - Đổi tiểu khoản / mô tả loại lệnh
            1. Đổi tiểu khoản ở đầu màn rồi đổi lại
            Expected: Sức mua cập nhật theo tiểu khoản, đổi lại thì về như cũ
            2. Bấm icon (i) cạnh Loại lệnh
            Expected: mở trang giải thích các loại lệnh""")
    public void subAccountSwitchAndOrderTypeInfo() {
        OrderFormScreen f = form();
        String start = retry(f::getSubAccount);
        long power = retry(f::getBuyingPower);
        LabelScreen s = new LabelScreen("Lệnh mua");
        // other sub-account from the header dropdown
        s.tapLabel(start);
        WaitUtils.pause(Duration.ofSeconds(1));
        List<UiNode> options = s.all().stream().filter(n -> LabelScreen.linesOf(n).size() == 1
                && LabelScreen.linesOf(n).get(0).matches(".+ - \\d{10}") && n.y() > 800).toList();
        Optional<UiNode> other = options.stream().filter(n -> !LabelScreen.linesOf(n).get(0).equals(start)).findFirst();
        SoftAssertions soft = new SoftAssertions();
        if (other.isPresent()) {
            String otherName = LabelScreen.linesOf(other.get()).get(0);
            s.tap(other.get());
            WaitUtils.condition(() -> subAccountNow(f).equals(otherName), Duration.ofSeconds(10));
            long otherPower = retry(f::getBuyingPower);
            Allure.parameter("Sức mua " + start, power);
            Allure.parameter("Sức mua " + otherName, otherPower);
            soft.assertThat(retry(f::getSubAccount)).as("Đổi sang tiểu khoản %s", otherName).isEqualTo(otherName);
            f.selectSubAccount(start.replaceAll(" - \\d{10}$", ""));
            WaitUtils.condition(() -> subAccountNow(f).equals(start) && retry(f::getBuyingPower) == power, Duration.ofSeconds(10));
            soft.assertThat(retry(f::getBuyingPower)).as("Đổi lại %s: sức mua như ban đầu", start).isEqualTo(power);
        } else {
            DeviceActions.back();
            Allure.addAttachment("Tiểu khoản", "Tài khoản chỉ có 1 tiểu khoản - không kiểm tra đổi tiểu khoản");
        }
        // (i) next to "Loại lệnh": unlabelled icon left of the Limit chip, same row
        UiNode limit = s.await("Limit", Duration.ofSeconds(10));
        s.tapXY((int) (limit.x() * 0.66), limit.centerY());
        ExternalBrowser.Page page = ExternalBrowser.awaitPage("Mô tả loại lệnh");
        Allure.addAttachment("Trang mô tả loại lệnh", page.toString());
        soft.assertThat(page.leftApp() || page.inBrowser()).as("(i) mở trang giải thích loại lệnh").isTrue();
        ExternalBrowser.backToApp();
        soft.assertAll();
    }

    // ------------------------------------------------------------------ No.68 / No.80

    @Test(priority = 4, groups = {"order-form", "readonly"})
    @Severity(SeverityLevel.NORMAL)
    @Description("""
            No.68 - Giá gợi ý / ngày gợi ý trên form lệnh điều kiện (Stop Limit mua)
            Expected: "Giá kích hoạt > <giá hiện tại>" trong biên Sàn-Trần; "Khối lượng ≤ <KL tối đa>";
                      Hiệu lực Nhiều ngày có "Đến ngày" là một ngày trong tương lai""")
    public void conditionalFormHints() {
        OrderFormScreen f = form().selectSymbol(symbol());
        long max = f.getMaxQuantity();
        List<BigDecimal> crf = f.getCeilingRefFloor(); // ceiling, reference, floor
        f.selectOrderType(OrderType.CONDITIONAL).selectConditionalType(ConditionalType.STOP_LIMIT);
        BigDecimal trigger = f.hint("Giá kích hoạt", 0);
        BigDecimal qty = f.hint("Khối lượng", 0);
        LabelScreen s = new LabelScreen("Lệnh mua");
        vn.bsc.automation.core.utils.GestureUtils.scrollBy(0.35); // "Đến ngày" sits under the quantity rows
        WaitUtils.pause(Duration.ofSeconds(1));
        String toDate = s.allLines().stream().filter(l -> l.matches("\\d{2}/\\d{2}/\\d{4}")).reduce((a, b) -> b).orElse("");
        vn.bsc.automation.core.utils.GestureUtils.scrollBy(-0.35);
        AllureUtils.attachScreenshot("Form lệnh điều kiện");
        Allure.parameter("Giá kích hoạt gợi ý", trigger);
        Allure.parameter("KL gợi ý", qty);
        Allure.parameter("Đến ngày", toDate);
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(trigger).as("Có giá kích hoạt gợi ý").isNotNull();
        if (trigger != null && crf.size() == 3) {
            soft.assertThat(trigger).as("Giá kích hoạt gợi ý trong biên Sàn %s - Trần %s", crf.get(2), crf.get(0))
                    .isBetween(crf.get(2), crf.get(0));
        }
        soft.assertThat(qty).as("KL gợi ý = KL tối đa %d", max).isNotNull();
        if (qty != null) {
            soft.assertThat(qty.longValue()).as("KL gợi ý = KL tối đa").isEqualTo(max);
        }
        soft.assertThat(toDate).as("Có Đến ngày gợi ý").matches("\\d{2}/\\d{2}/\\d{4}");
        if (toDate.matches("\\d{2}/\\d{2}/\\d{4}")) {
            soft.assertThat(LocalDate.parse(toDate, DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                    .as("Đến ngày gợi ý ở tương lai").isAfter(LocalDate.now());
        }
        f.selectOrderType(OrderType.LIMIT);
        soft.assertAll();
    }

    @Test(priority = 5, groups = {"order-form", "readonly"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("""
            No.80 - Lệnh điều kiện: giá kích hoạt sai điều kiện
            1. Stop Limit mua: Giá kích hoạt < giá gợi ý (> X), Giá đặt hợp lệ, KL 25% > MUA
            Expected: "Yêu cầu: Giá kích hoạt > X", không mở màn xác nhận, không gửi lệnh""")
    public void conditionalTriggerIsValidated() {
        OrderFormScreen f = form().selectSymbol(symbol());
        f.selectOrderType(OrderType.CONDITIONAL).selectConditionalType(ConditionalType.STOP_LIMIT);
        BigDecimal min = f.hint("Giá kích hoạt", 0);
        if (min == null) {
            throw new SkipException("Form không có giá kích hoạt gợi ý");
        }
        String wrong = min.multiply(new BigDecimal("0.8")).setScale(2, RoundingMode.DOWN).toPlainString();
        f.enterConditional(CondField.TRIGGER, wrong);
        f.enterConditional(CondField.ORDER_PRICE, wrong);
        LabelScreen s = new LabelScreen("Lệnh mua");
        s.tapLabel("25%");
        s.tap(scrollToBuy(s));
        Optional<String> msg = LabelScreen.dialogMessage(Duration.ofSeconds(5));
        failIfConfirmOpened("Giá kích hoạt " + wrong + " < " + min);
        f.selectOrderType(OrderType.LIMIT);
        assertThat(msg).as("Giá kích hoạt %s (yêu cầu > %s) bị chặn", wrong, min)
                .hasValueSatisfying(m -> assertThat(m).contains("Giá kích hoạt").contains(min.setScale(2, RoundingMode.UNNECESSARY).toPlainString()));
    }

    // ------------------------------------------------------------------ No.61 / No.97

    @Test(priority = 6, groups = {"order-form", "readonly"})
    @Severity(SeverityLevel.NORMAL)
    @Description("""
            No.61 / No.97 - Nộp tiền từ header màn Giao dịch
            1. Bấm icon Nộp tiền (ví) ở header màn Giao dịch
            Expected: bottom sheet "Nộp tiền vào TKCK": tài khoản BIDV BSC + 10 số theo tiểu khoản
            2. Bấm copy
            Expected: clipboard = số tài khoản
            3. Bấm QR > Lưu ảnh; Chia sẻ ảnh
            Expected: màn "Thông tin nộp tiền"; lưu ảnh thành công; chia sẻ mở bảng chia sẻ của hệ điều hành""")
    public void depositSheetFromTradingHeader() {
        form();
        LabelScreen s = new LabelScreen("Lệnh mua");
        UiNode menu = s.await("Mở menu di chuyển", Duration.ofSeconds(10));
        double k = DeviceActions.windowSize().getWidth() / 1080.0;
        s.tapXY((int) (menu.x() - 38 * k), menu.centerY()); // wallet icon left of the menu button (unlabelled)
        UiNode title = s.await("Nộp tiền vào TKCK", Duration.ofSeconds(10));
        UiNode account = s.all().stream().filter(n -> LabelScreen.linesOf(n).size() == 1
                && ACCOUNT.matcher(LabelScreen.linesOf(n).get(0)).matches() && n.y() > title.y()).findFirst()
                .orElseThrow(() -> new AssertionError("Bottom sheet không có tài khoản BSC + 10 số"));
        String number = LabelScreen.linesOf(account).get(0);
        AllureUtils.attachScreenshot("Nộp tiền vào TKCK");
        SoftAssertions soft = new SoftAssertions();
        // copy icon right after the number
        s.tapXY(account.x() + account.width() + (int) (40 * k), account.centerY());
        WaitUtils.pause(Duration.ofSeconds(1));
        String clip = ((io.appium.java_client.clipboard.HasClipboard) vn.bsc.automation.core.driver.DriverManager.getDriver())
                .getClipboardText();
        soft.assertThat(clip).as("Copy số tài khoản").isEqualTo(number);
        // QR at the right end of the row
        s.tapXY(DeviceActions.windowSize().getWidth() - (int) (85 * k), account.centerY() + account.height() / 2);
        s.await("Thông tin nộp tiền", Duration.ofSeconds(10));
        WaitUtils.condition(() -> s.allLines().stream().anyMatch(l -> l.contains(" - ") && l.contains("BSC")), Duration.ofSeconds(8));
        Allure.addAttachment("Thông tin nộp tiền", String.join("\n", s.allLines()));
        soft.assertThat(s.allLines().stream().anyMatch(l -> l.contains(" - ") && l.contains("BSC")))
                .as("Màn Thông tin nộp tiền: tài khoản - tiểu khoản").isTrue();
        s.tapLabel("Lưu ảnh");
        Optional<String> saved = LabelScreen.dialogMessage(Duration.ofSeconds(8));
        soft.assertThat(saved).as("Lưu ảnh QR").hasValueSatisfying(m -> assertThat(m).containsAnyOf("thành công", "quyền"));
        s.tapLabel("Chia sẻ ảnh");
        boolean shareSheet = WaitUtils.condition(() -> !DeviceActions.isAppInForeground(), Duration.ofSeconds(8));
        soft.assertThat(shareSheet).as("Chia sẻ ảnh mở bảng chia sẻ của hệ điều hành").isTrue();
        DeviceActions.back();
        WaitUtils.condition(DeviceActions::isAppInForeground, Duration.ofSeconds(5));
        DeviceActions.back(); // leave Thông tin nộp tiền
        soft.assertAll();
    }

    /** Reads a value again when the form re-rendered under the read (stale element right after a switch). */
    private static <T> T retry(java.util.function.Supplier<T> read) {
        RuntimeException last = null;
        for (int i = 0; i < 3; i++) {
            try {
                return read.get();
            } catch (org.openqa.selenium.StaleElementReferenceException | org.openqa.selenium.NoSuchElementException e) {
                last = e;
                WaitUtils.pause(Duration.ofMillis(700));
            }
        }
        throw last;
    }

    /** Header sub-account, "" while the header re-renders after a switch (no value readable for a moment). */
    private static String subAccountNow(OrderFormScreen f) {
        try {
            return f.getSubAccount();
        } catch (AssertionError | RuntimeException e) {
            return "";
        }
    }

    /** The MUA button, scrolling down when the filled form pushed it under the bottom bar. */
    private static UiNode scrollToBuy(LabelScreen s) {
        int h = DeviceActions.windowSize().getHeight();
        for (int i = 0; i < 3; i++) {
            Optional<UiNode> b = buyButton(s).filter(n -> n.y() < h * 0.85);
            if (b.isPresent()) {
                return b.get();
            }
            vn.bsc.automation.core.utils.GestureUtils.scrollBy(0.3);
            WaitUtils.pause(Duration.ofMillis(800));
        }
        throw new AssertionError("Không thấy nút MUA");
    }
}
