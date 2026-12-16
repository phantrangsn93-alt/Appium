package vn.bsc.automation.tests.fund;

import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.assertj.core.api.SoftAssertions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.SkipException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import vn.bsc.automation.core.config.ConfigReader;
import vn.bsc.automation.core.utils.ManualInput;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.data.FundOrderCase;
import vn.bsc.automation.data.FundOrderCase.Payment;
import vn.bsc.automation.data.FundOrderCase.Side;
import vn.bsc.automation.screens.FundCertificateScreen;
import vn.bsc.automation.screens.fund.FundConfirmDialog;
import vn.bsc.automation.screens.fund.FundOrderBookScreen;
import vn.bsc.automation.screens.fund.FundOrderResult;
import vn.bsc.automation.screens.fund.FundOrderScreen;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chứng chỉ quỹ (CCQ) orders, data-driven: {@code testdata/fund_orders.csv} or an imported file
 * ({@code -Dfund.orders.file=/path/file.csv}, see tools/run-orders.sh). UI surveyed on iPhone 16/12/2026.
 * <ul>
 *   <li>REAL orders only with {@code -Dfund.order.submit.enabled=true} (Mua / Bán / Chuyển đổi) and
 *       {@code -Dfund.periodic.submit.enabled=true} (Chương trình định kỳ); both off by default. Without them only
 *       the form checks run (nothing is sent).</li>
 *   <li>Every order placed is cancelled in the same test; leftovers are cancelled at the end of the class.
 *       Only orders created by this run are ever cancelled (matched by Số hiệu lệnh).</li>
 *   <li>Bán / Chuyển đổi need a held fund: not held -> Bỏ qua (SKIP). Their confirmation / result / cancel screens
 *       were not surveyed (nothing held on 16/12/2026): matched loosely, review the first real run.</li>
 * </ul>
 */
@Epic("BSC Mobile Trading")
@Feature("Chứng chỉ quỹ - Đặt / Huỷ lệnh")
@Test(singleThreaded = true)
public class FundOrderTest extends FundBaseTest {

    private static final Logger LOG = LoggerFactory.getLogger(FundOrderTest.class);
    private static final Duration BOOK = Duration.ofSeconds(30);
    private static final String PROCESSING = "Đang xử lý";
    private static final String CANCELLED = "Đã hủy";

    /** Set when a real order was placed but not found in the book: no further real order is sent in this run. */
    private static volatile String unidentified;
    /** Số hiệu lệnh placed by this run and not yet confirmed cancelled. */
    private final List<String> pending = new CopyOnWriteArrayList<>();

    // ------------------------------------------------------------------ data

    /** Data file: imported (-Dfund.orders.file) or the default test data. */
    public static String dataFile() {
        return ConfigReader.get("fund.orders.file", "testdata/fund_orders.csv");
    }

    private static Object[][] cases(Predicate<FundOrderCase> p) {
        Pattern include = Pattern.compile(ConfigReader.get("fund.orders.include", ".*"));
        return FundOrderCase.load(dataFile()).stream()
                .filter(FundOrderCase::enabled).filter(p).filter(c -> include.matcher(c.id()).matches())
                .map(c -> new Object[]{c}).toArray(Object[][]::new);
    }

    @DataProvider(name = "buy")
    public Object[][] buy() {
        return cases(c -> c.side() == Side.BUY && !c.periodic());
    }

    @DataProvider(name = "periodic")
    public Object[][] periodic() {
        return cases(FundOrderCase::periodic);
    }

    @DataProvider(name = "sellSwitch")
    public Object[][] sellSwitch() {
        return cases(c -> c.side() != Side.BUY);
    }

    /** The CCQ module has its own "&lt;" navigation: leave it before the parent returns to the main screen. */
    // ------------------------------------------------------------------ Mua - lệnh thường

    @Test(dataProvider = "buy", priority = 1, groups = {"fund", "real-order", "manual-input"})
    @Severity(SeverityLevel.BLOCKER)
    @Description("""
            Mua CCQ lệnh thường rồi huỷ (side=BUY, mode=NORMAL)
            1. Menu > Chứng chỉ quỹ > chọn mã quỹ > Mua
            2. Phương thức thanh toán (Tài khoản chứng khoán / Chuyển khoản thủ công), Số tiền (>= tối thiểu),
               Mã người giới thiệu (nếu có)
            3. Đặt lệnh > XÁC NHẬN LỆNH MUA > Xác nhận lệnh mua
            Expected: "Đặt lệnh mua thành công"; TKCK: "đã được tiếp nhận", Đang xử lý;
                      CK thủ công: thông tin chuyển tiền + QR code; Sổ lệnh > Lệnh thường: lệnh mới "Đang xử lý"
            4. Bấm vào lệnh > Hủy lệnh > Xác nhận hủy lệnh
            Expected: "Hủy lệnh <mã> thành công."; Lịch sử lệnh: Đã hủy; Lệnh đang mở trở về như trước""")
    public void buyAndCancel(FundOrderCase c) {
        requireRealOrders("fund.order.submit.enabled");
        int openBefore = flow.openModule().orderBook(false).openCount();
        Allure.parameter("Lệnh đang mở trước", openBefore);

        FundOrderScreen form = flow.fill(c);
        long amount = form.amount();
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(form.fundCode()).as("[%s] Mã quỹ trên form", c.id()).isEqualTo(c.fund());
        soft.assertThat(form.payment()).as("[%s] Phương thức thanh toán", c.id()).isEqualTo(c.payment().label);
        if (c.payment() == Payment.TKCK) {
            soft.assertThat(form.subAccount()).as("[%s] TKCK: có Tiểu khoản thanh toán", c.id()).isPresent();
            soft.assertThat(form.buyingPower()).as("[%s] TKCK: có Sức mua", c.id()).isPresent();
            form.buyingPower().ifPresent(b -> Allure.parameter("Sức mua trước", b));
        } else {
            soft.assertThat(form.subAccount()).as("[%s] CK thủ công: không có Tiểu khoản thanh toán", c.id()).isEmpty();
        }
        soft.assertThat(form.referralCode()).as("[%s] Mã người giới thiệu", c.id()).isEqualTo(c.effectiveReferral());
        soft.assertThat(form.submitLabel()).as("[%s] Nút đặt lệnh", c.id())
                .matches("Đặt lệnh - Mua [0-9.,]+ " + Pattern.quote(c.fund()));
        soft.assertAll();

        FundConfirmDialog confirm = form.tapSubmit();
        soft = new SoftAssertions();
        soft.assertThat(confirm.title()).as("[%s] Tiêu đề xác nhận", c.id()).isEqualTo("XÁC NHẬN LỆNH MUA");
        soft.assertThat(confirm.amount().map(FundOrderScreen::amountOf)).as("[%s] Số tiền đầu tư", c.id()).contains(amount);
        soft.assertThat(confirm.payment()).as("[%s] PT thanh toán", c.id()).contains(c.payment().label);
        soft.assertThat(confirm.account().orElse("")).as("[%s] Tài khoản (Tên - Mã TK)", c.id())
                .matches(".+ - [0-9]{3}C[0-9A-Z]+");
        soft.assertAll();

        LocalDateTime placedFrom = LocalDateTime.now().minusSeconds(5);
        FundOrderResult result = confirm.confirm();
        assertThat(result.success()).as("[%s] Đặt lệnh mua CCQ. App trả: '%s' %s", c.id(), result.title(), result.message())
                .isTrue();
        soft = new SoftAssertions();
        soft.assertThat(result.title()).as("[%s] Thông báo", c.id()).isEqualTo("Đặt lệnh mua thành công");
        if (c.payment() == Payment.TKCK) {
            soft.assertThat(result.message()).as("[%s] Nội dung", c.id()).contains("đã được tiếp nhận");
            soft.assertThat(result.status()).as("[%s] Trạng thái", c.id()).contains(PROCESSING);
            soft.assertThat(result.requestId()).as("[%s] Số hiệu lệnh", c.id()).isPresent();
        } else {
            soft.assertThat(result.message()).as("[%s] Hướng dẫn chuyển tiền", c.id())
                    .matches("Quý khách vui lòng chuyển tiền .*trước .*");
            soft.assertThat(result.missingTransferInfo()).as("[%s] Thông tin chuyển khoản thiếu", c.id()).isEmpty();
            soft.assertThat(result.value("Số tiền thanh toán").map(FundOrderScreen::amountOf))
                    .as("[%s] Số tiền thanh toán", c.id()).contains(amount);
            soft.assertThat(result.hasQrCode()).as("[%s] Có QR code", c.id()).isTrue();
        }
        FundOrderBookScreen book = result.openOrderBook(false);
        Optional<Map<String, String>> order = waitOpenOrder(
                b -> b.findOpen(c.fund(), amount, c.payment().label, placedFrom));
        verifyInBook(soft, c, order, book.openCount(), openBefore);
        soft.assertAll();
        cancelAndVerify(c, order.get().get("Số hiệu lệnh"), openBefore);
    }

    // ------------------------------------------------------------------ Mua - chương trình định kỳ

    @Test(dataProvider = "periodic", priority = 2, groups = {"fund", "readonly"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("""
            Form Chương trình định kỳ theo chu kỳ (không gửi lệnh)
            1. Menu > Chứng chỉ quỹ > chọn mã > Mua > bật Chương trình định kỳ
            Expected: Chu kỳ = Hàng tuần / 2 tuần 1 lần / Hàng tháng / Hàng quý; PT thanh toán khoá TKCK;
                      không còn Ngày giao dịch
            2. Chọn Chu kỳ của dòng dữ liệu
            Expected Lặp vào: Hàng tuần, 2 tuần 1 lần -> các thứ giao dịch của quỹ ("Thứ N");
                              Hàng tháng -> "Ngày N"; Hàng quý -> [Tháng thứ 1/2/3] + [Ngày N]
            3. Chọn Lặp vào, nhập Số tiền, Mã người giới thiệu (nếu có)
            Expected: nút "Đặt lệnh - Mua định kỳ <SL> <mã>"
            4. Tắt Chương trình định kỳ
            Expected: Chu kỳ / Lặp vào ẩn, chọn lại được Phương thức thanh toán""")
    public void periodicForm(FundOrderCase c) {
        FundOrderScreen form = flow.buyForm(c.fund()).setPeriodic(true); // same fund as the previous cycle: same form
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(form.options(FundOrderScreen.CYCLE)).as("[%s] Lựa chọn Chu kỳ", c.id())
                .isEqualTo(FundOrderCase.CYCLES);
        soft.assertThat(form.payment()).as("[%s] Định kỳ: PT thanh toán", c.id()).isEqualTo(Payment.TKCK.label);
        soft.assertThat(form.paymentSelectable()).as("[%s] Định kỳ: PT thanh toán bị khoá", c.id()).isFalse();
        soft.assertThat(form.tradeDate()).as("[%s] Định kỳ: không có Ngày giao dịch", c.id()).isEmpty();

        form.select(FundOrderScreen.CYCLE, c.cycle());
        if (FundOrderCase.QUARTERLY.equals(c.cycle())) {
            List<List<String>> q = form.quarterOptions();
            Allure.addAttachment("Lặp vào (Hàng quý)", q.toString());
            soft.assertThat(q.get(0)).as("[%s] Hàng quý: tháng", c.id()).containsExactly("Tháng thứ 1", "Tháng thứ 2", "Tháng thứ 3");
            soft.assertThat(q.get(1)).as("[%s] Hàng quý: ngày", c.id()).isNotEmpty().allMatch(d -> d.matches("Ngày \\d+"));
            form.selectQuarter(c.repeatOn(), c.repeatDay());
        } else {
            List<String> repeat = form.options(FundOrderScreen.REPEAT_ON);
            Allure.addAttachment("Lặp vào (" + c.cycle() + ")", repeat.toString());
            String pattern = "Hàng tháng".equals(c.cycle()) ? "Ngày \\d+" : "Thứ [2-7]";
            soft.assertThat(repeat).as("[%s] %s: Lặp vào", c.id(), c.cycle()).isNotEmpty().allMatch(o -> o.matches(pattern));
            if (c.repeatOn() != null) {
                form.select(FundOrderScreen.REPEAT_ON, c.repeatOn());
            }
        }
        long min = form.minimumAmount().orElse(0L);
        form.enterAmount(c.usesMinimum() ? min : c.amount());
        if (!c.effectiveReferral().isEmpty()) {
            form.enterReferral(c.effectiveReferral());
        }
        soft.assertThat(form.submitLabel()).as("[%s] Nút đặt lệnh định kỳ", c.id())
                .matches("Đặt lệnh - Mua định kỳ [0-9.,]+ " + Pattern.quote(c.fund()));
        form.setPeriodic(false);
        soft.assertThat(form.paymentSelectable()).as("[%s] Tắt định kỳ: chọn lại được PT thanh toán", c.id()).isTrue();
        soft.assertAll();
    }

    /**
     * PROVISIONAL: the confirmation, the order book row and the cancel of a periodic program were not surveyed
     * (no program registered yet). Confirmation / success are matched loosely; the cancel is done by the tester.
     */
    @Test(dataProvider = "periodic", priority = 3, groups = {"fund", "real-order", "manual-input"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("""
            Đăng ký Chương trình định kỳ rồi huỷ (mode=PERIODIC, mỗi chu kỳ một dòng)
            1. Điền form định kỳ (Chu kỳ, Lặp vào, Số tiền) > Đặt lệnh > Xác nhận
            Expected: thông báo thành công; Sổ lệnh > Chương trình định kỳ (n) tăng 1
            2. Huỷ chương trình vừa tạo (TẠM: người kiểm thử huỷ trên điện thoại)
            Expected: Chương trình định kỳ (n) trở về như trước""")
    public void periodicRegisterAndCancel(FundOrderCase c) {
        requireRealOrders("fund.periodic.submit.enabled");
        int before = flow.openModule().orderBook(true).openCount();
        FundOrderScreen form = flow.fill(c);
        long amount = form.amount();
        FundConfirmDialog confirm = form.tapSubmit();
        assertThat(confirm.amount().map(FundOrderScreen::amountOf)).as("[%s] Số tiền trên màn xác nhận", c.id())
                .contains(amount);
        FundOrderResult result = confirm.confirm();
        assertThat(result.success()).as("[%s] Đăng ký định kỳ. App trả: '%s' %s", c.id(), result.title(), result.message())
                .isTrue();
        FundCertificateScreen home = flow.openModule();
        int[] after = {0};
        WaitUtils.condition(() -> (after[0] = home.orderBook(true).openCount()) > before, BOOK);
        assertThat(after[0]).as("[%s] Chương trình định kỳ tăng 1", c.id()).isEqualTo(before + 1);

        ManualInput.waitForUser("Huỷ chương trình định kỳ " + c.fund() + " " + String.format("%,d", amount) + " ("
                        + c.cycle() + ") vừa tạo (Sổ lệnh > Chương trình định kỳ) - bước huỷ chưa được khảo sát.",
                () -> new FundOrderBookScreen(true).openCount() == before);
    }

    // ------------------------------------------------------------------ Bán / Chuyển đổi

    @Test(dataProvider = "sellSwitch", priority = 4, groups = {"fund", "readonly"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("""
            Form Bán / Chuyển đổi (không gửi lệnh)
            1. Chứng chỉ quỹ > Đặt lệnh > tab Bán / Chuyển đổi
            Expected: Bán: Chọn mã Chứng chỉ quỹ, SL bán tối thiểu, SL khả dụng, Giá trị | SL, 25% 50% 75% 100%;
                      Chuyển đổi: Chọn mã bán chuyển đổi, Chọn mã mua chuyển đổi, SL chuyển đổi tối thiểu, SL khả dụng,
                      Mã người giới thiệu
            2. Mở danh sách chọn mã (bán)
            Expected: chỉ có quỹ đang nắm giữ; không nắm giữ quỹ nào (Tài sản "Chưa có tài sản") -> "Không tìm thấy mã CCQ\"""")
    public void sellSwitchForm(FundOrderCase c) {
        FundCertificateScreen home = flow.openModule();
        boolean noAssets = home.assets().has("Chưa có tài sản");
        Allure.parameter("Tài sản trống", noAssets);
        FundOrderScreen form = flow.openModule().orderForm().selectSide(c.side());
        SoftAssertions soft = new SoftAssertions();
        String picker = c.side() == Side.SELL ? FundOrderScreen.PICK_FUND : FundOrderScreen.PICK_SWITCH_FROM;
        soft.assertThat(form.screenLines()).as("[%s] Form %s", c.id(), c.side().label).contains(picker, "25%", "50%", "75%", "100%");
        soft.assertThat(form.screenLines().stream().anyMatch(l -> l.startsWith("SL khả dụng")))
                .as("[%s] Có SL khả dụng", c.id()).isTrue();
        soft.assertThat(form.screenLines().stream().anyMatch(l -> l.matches("SL .*tối thiểu.*")))
                .as("[%s] Có SL tối thiểu", c.id()).isTrue();
        if (c.side() == Side.SWITCH) {
            soft.assertThat(form.screenLines()).as("[%s] Có Chọn mã mua chuyển đổi", c.id()).contains(FundOrderScreen.PICK_SWITCH_TO);
        }
        boolean held = form.pickFund(picker, c.fund());
        Allure.parameter("Đang nắm giữ " + c.fund(), held);
        if (noAssets) {
            soft.assertThat(held).as("[%s] Tài sản trống: danh sách bán không được có %s", c.id(), c.fund()).isFalse();
        }
        soft.assertAll();
    }

    /** PROVISIONAL (not surveyed: nothing held on 16/12/2026). */
    @Test(dataProvider = "sellSwitch", priority = 5, groups = {"fund", "real-order", "manual-input"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("""
            Đặt lệnh Bán / Chuyển đổi rồi huỷ (cần đang nắm giữ mã, không có thì Bỏ qua)
            1. Đặt lệnh > Bán / Chuyển đổi > chọn mã > Số lượng (MIN / ALL / số) > Đặt lệnh > Xác nhận
            Expected: thông báo thành công; Sổ lệnh > Lệnh thường có lệnh mới "Đang xử lý"
            2. Hủy lệnh > Xác nhận hủy lệnh
            Expected: Lịch sử lệnh: Đã hủy; Lệnh đang mở trở về như trước""")
    public void sellSwitchAndCancel(FundOrderCase c) {
        requireRealOrders("fund.order.submit.enabled");
        int openBefore = flow.openModule().orderBook(false).openCount();
        FundOrderScreen form = flow.fill(c); // SKIP when the fund is not held
        FundConfirmDialog confirm = form.tapSubmit();
        assertThat(confirm.title()).as("[%s] Màn xác nhận", c.id()).startsWith("XÁC NHẬN");
        LocalDateTime placedFrom = LocalDateTime.now().minusSeconds(5);
        FundOrderResult result = confirm.confirm();
        assertThat(result.success()).as("[%s] %s CCQ. App trả: '%s' %s", c.id(), c.side().label, result.title(),
                result.message()).isTrue();
        FundCertificateScreen home = flow.openModule();
        FundOrderBookScreen book = home.orderBook(false);
        String side = c.side() == Side.SELL ? "Bán" : null;
        Optional<Map<String, String>> order = waitOpenOrder(b -> b.findNewest(c.fund(), side, placedFrom));
        SoftAssertions soft = new SoftAssertions();
        verifyInBook(soft, c, order, book.openCount(), openBefore);
        soft.assertAll();
        cancelAndVerify(c, order.get().get("Số hiệu lệnh"), openBefore);
    }

    // ------------------------------------------------------------------ shared checks

    private Optional<Map<String, String>> waitOpenOrder(
            java.util.function.Function<FundOrderBookScreen, Optional<Map<String, String>>> find) {
        AtomicReference<Optional<Map<String, String>>> found = new AtomicReference<>(Optional.empty());
        WaitUtils.condition(() -> {
            found.set(find.apply(new FundOrderBookScreen(false)));
            return found.get().isPresent();
        }, BOOK);
        found.get().ifPresent(o -> {
            pending.add(o.get("Số hiệu lệnh"));
            Allure.parameter("Số hiệu lệnh", o.get("Số hiệu lệnh"));
        });
        return found.get();
    }

    private void verifyInBook(SoftAssertions soft, FundOrderCase c, Optional<Map<String, String>> order, int openNow,
                              int openBefore) {
        if (order.isEmpty()) {
            unidentified = c.id() + " " + c.fund();
            LOG.error("[{}] Lệnh CCQ {} đặt thành công nhưng không xác định được trong Sổ lệnh - CẦN HUỶ TAY. "
                    + "Dừng các lệnh thật còn lại.", c.id(), c.fund());
        }
        soft.assertThat(order).as("[%s] Sổ lệnh > Lệnh đang mở có lệnh mới %s", c.id(), c.fund()).isPresent();
        soft.assertThat(order.map(o -> o.get("Trạng thái"))).as("[%s] Trạng thái lệnh", c.id()).contains(PROCESSING);
        soft.assertThat(openNow).as("[%s] Lệnh đang mở tăng 1", c.id()).isEqualTo(openBefore + 1);
    }

    private void cancelAndVerify(FundOrderCase c, String orderNo, int openBefore) {
        FundOrderBookScreen book = new FundOrderBookScreen(false).waitUntilLoaded();
        String toast = book.cancel(orderNo);
        Optional<String> status = book.historyStatus(orderNo);
        if (CANCELLED.equals(status.orElse(""))) {
            pending.remove(orderNo);
        }
        int openAfter = book.backToOpenOrders().openCount();
        SoftAssertions soft = new SoftAssertions();
        if (toast.isEmpty()) {
            Allure.addAttachment("Thông báo huỷ", "KHÔNG XÁC ĐỊNH: toast hiển thị quá nhanh - xác nhận qua Lịch sử lệnh");
        } else {
            soft.assertThat(toast).as("[%s] Thông báo huỷ", c.id()).isEqualTo("Hủy lệnh " + c.fund() + " thành công.");
        }
        soft.assertThat(status).as("[%s] Lịch sử lệnh: lệnh %s", c.id(), orderNo).contains(CANCELLED);
        soft.assertThat(openAfter).as("[%s] Lệnh đang mở trở về %d", c.id(), openBefore).isEqualTo(openBefore);
        soft.assertAll();
    }

    private static void requireRealOrders(String flag) {
        if (!ConfigReader.getBool(flag, false)) {
            throw new SkipException("Đặt lệnh CCQ THẬT đang khoá. Chạy với: -D" + flag + "=true");
        }
        if (unidentified != null) {
            throw new SkipException("DỪNG AN TOÀN: lệnh " + unidentified + " đã đặt nhưng chưa xác định / huỷ được - "
                    + "không gửi thêm lệnh thật. Kiểm tra Sổ lệnh CCQ.");
        }
    }

    /** Cancels any order of this run still open (by Số hiệu lệnh only). The module is left once, after all CCQ classes. */
    @AfterClass(alwaysRun = true)
    public void cancelLeftoverFundOrders() {
        cancelLeftovers();
    }

    private void cancelLeftovers() {
        if (pending.isEmpty()) {
            return;
        }
        LOG.warn("Safety net: huỷ {} lệnh CCQ còn mở do test tạo: {}", pending.size(), pending);
        for (String no : List.copyOf(pending)) {
            try {
                FundOrderBookScreen book = flow.openModule().orderBook(false);
                book.cancel(no);
                if (CANCELLED.equals(book.historyStatus(no).orElse(""))) {
                    pending.remove(no);
                    continue;
                }
                LOG.error("KHÔNG xác nhận được lệnh CCQ {} đã huỷ - cần kiểm tra tay", no);
            } catch (RuntimeException | AssertionError e) {
                LOG.error("KHÔNG huỷ được lệnh CCQ {} - cần huỷ tay: {}", no, e.getMessage());
            }
        }
    }
}
