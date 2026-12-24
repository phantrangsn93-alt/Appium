package vn.bsc.automation.tests.excel;

import vn.bsc.automation.data.OrderSpec;
import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.SkipException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import vn.bsc.automation.base.LoggedInBaseTest;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.market.TradingSession;
import vn.bsc.automation.data.OrderActionCase;
import vn.bsc.automation.data.MarketOrderSessionRules;
import vn.bsc.automation.data.OrderCase;
import vn.bsc.automation.data.OrderRegistry;
import vn.bsc.automation.data.OrderRegistry.PlacedOrder;
import vn.bsc.automation.flows.OrderFlow;
import vn.bsc.automation.flows.OrderResultReader;
import vn.bsc.automation.flows.OrderFlow.Outcome;
import vn.bsc.automation.screens.OrderBookScreen;
import vn.bsc.automation.screens.OrderFormScreen;
import vn.bsc.automation.screens.PortfolioScreen;
import vn.bsc.automation.screens.components.OrderConfirmDialog;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.WaitUtils;

import org.assertj.core.api.SoftAssertions;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.regex.Pattern;
import vn.bsc.automation.core.config.ConfigReader;

/**
 * Excel "Kiểm tra Lệnh" No.2-8 - DATA-DRIVEN:
 * <ul>
 *   <li>{@code testdata/orders.csv}        one row per order (exchange, sub-account, side, order type, price, qty, session)</li>
 *   <li>{@code testdata/order_actions.csv} modify / cancel / cancel-all on those orders</li>
 * </ul>
 * Expected result per row: inside its session -> "Đặt lệnh thành công"; outside -> the system rejects it
 * (PASS, message recorded) unless the row says outOfSession=ACCEPT/ANY.
 * <p>
 * REAL ORDERS: only with {@code -Dorder.submit.enabled=true}. The tester types the PIN on the phone.
 * Every order placed by the run is cancelled at the end (safety net) if still pending.
 * Runs single-threaded (one account / one order book).
 */
@Epic("Kịch bản Excel - sau khi update App")
@Feature("Kiểm tra Lệnh")
@Test(singleThreaded = true)
public class ExcelOrderTest extends LoggedInBaseTest {

    @Override
    protected String accountProfile() {
        return vn.bsc.automation.core.config.AppConfig.PROFILE_STOCK;
    }

    private static final Logger LOG = LoggerFactory.getLogger(ExcelOrderTest.class);
    private final OrderFlow orderFlow = new OrderFlow();

    @BeforeClass(alwaysRun = true)
    public void requireRealOrderOptIn() {
        if (!AppConfig.orderSubmitEnabled()) {
            throw new SkipException("Đặt lệnh THẬT đang khoá. Chạy với: -Dorder.submit.enabled=true");
        }
    }

    @DataProvider(name = "orders")
    public Object[][] orders() {
        // -Dorders.include=<regex on id>, e.g. "EX1[0-5].*" = conditional orders only
        Pattern include = Pattern.compile(
                ConfigReader.get("orders.include", ".*"));
        return OrderCase.load(ConfigReader.get("orders.file", "testdata/orders.csv")).stream()
                .filter(OrderCase::enabled).filter(c -> include.matcher(c.id()).matches())
                .filter(c -> !c.inConditionalBook()) // LO-GTC goes with the conditional orders (tab Điều kiện)
                .filter(this::accepts)
                .map(c -> new Object[]{c}).toArray(Object[][]::new);
    }

    /** Conditional-book orders (Stop Limit / Trailing Stop / OCO / TP/SL / LO-GTC) - run AFTER the normal orders' modify/cancel. */
    @DataProvider(name = "conditionalOrders")
    public Object[][] conditionalOrders() {
        Pattern include = Pattern.compile(
                ConfigReader.get("orders.include", ".*"));
        return OrderCase.load(ConfigReader.get("orders.file", "testdata/orders.csv")).stream()
                .filter(OrderCase::enabled).filter(c -> include.matcher(c.id()).matches())
                .filter(OrderCase::inConditionalBook) // Stop Limit / Trailing Stop / OCO / TP/SL / LO-GTC
                .filter(this::accepts)
                .map(c -> new Object[]{c}).toArray(Object[][]::new);
    }

    @DataProvider(name = "actions")
    public Object[][] actions() {
        // -Dactions.include=<regex on id>; "none" skips modify/cancel (e.g. when running a subset of orders)
        Pattern include = Pattern.compile(
                ConfigReader.get("actions.include", ".*"));
        return OrderActionCase.load(ConfigReader.get("order.actions.file", "testdata/order_actions.csv")).stream()
                .filter(OrderActionCase::enabled).filter(a -> include.matcher(a.id()).matches())
                .filter(this::acceptsAction)
                // all MODIFY cases first (they need live orders), then CANCEL, CANCEL_ALL last; stable within a group
                .sorted(Comparator.comparingInt(a -> a.action().ordinal()))
                .map(a -> new Object[]{a}).toArray(Object[][]::new);
    }

    /** Derivative orders use their own account when DERIVATIVE_USERNAME is set (DerivativeOrderTest). */
    protected static boolean separateDerivativeAccount() {
        return ConfigReader.getOwn("derivative.username") != null;
    }

    /**
     * True when the account's role may NOT place this order: the expected result is the app's refusal
     * "Tài khoản không có quyền thực hiện giao dịch này" (e.g. Môi giới: only normal cơ sở / margin orders).
     */
    protected boolean deniedByRole(OrderCase c) {
        return false;
    }

    /** Rows of this class: all, or all but the derivative ones when they have their own account. */
    protected boolean accepts(OrderCase c) {
        return !(separateDerivativeAccount() && "DERIVATIVE".equals(c.exchange()));
    }

    /** An action belongs to the class of its target order (an action with no target, e.g. CANCEL_ALL, to every class). */
    protected boolean acceptsAction(OrderActionCase a) {
        if (a.targetId() == null || a.targetId().isBlank()) {
            return true;
        }
        return OrderCase.load(ConfigReader.get("orders.file", "testdata/orders.csv")).stream()
                .filter(c -> c.id().equals(a.targetId())).findFirst().map(this::accepts).orElse(true);
    }

    // ------------------------------------------------------------------ Excel No.2-5 (+ HNX/UPCOM/lô lẻ/phái sinh)

    @Test(dataProvider = "orders", priority = 1, groups = {"excel", "order", "real-order", "manual-input"})
    @Severity(SeverityLevel.BLOCKER)
    @Description("Đặt lệnh thường theo testdata/orders.csv: Giao dịch -> tiểu khoản -> mã CK -> giá -> KL -> Mua/Bán -> PIN -> Xác nhận")
    public void placeOrder(OrderCase c) {
        runOrder(c);
    }

    /** Priority 3: after placing (1) and modifying / cancelling (2) the normal orders. */
    @Test(dataProvider = "conditionalOrders", priority = 3, groups = {"excel", "order", "real-order", "manual-input"})
    @Severity(SeverityLevel.BLOCKER)
    @Description("Đặt lệnh điều kiện (Stop Limit / Trailing Stop / OCO / LO-GTC) và TP/SL: thông báo thành công, Sổ lệnh tab Điều kiện "
            + "có lệnh trạng thái \"Chờ kích hoạt\"")
    public void placeConditionalOrder(OrderCase c) {
        if (conditionalDenied != null && !deniedByRole(c)) {
            throw new org.testng.SkipException("Tài khoản không có quyền đặt lệnh điều kiện (đã thử ở case trước): "
                    + conditionalDenied);
        }
        runOrder(c);
    }

    /** "Tài khoản không có quyền thực hiện giao dịch này" (18/12/2026 MG on UAT: conditional orders not granted). */
    private static final java.util.regex.Pattern NO_PERMISSION =
            java.util.regex.Pattern.compile("(?i)không có quyền thực hiện");
    /** Refusal message once a conditional order was refused for lack of permission: the other ones are skipped. */
    private static volatile String conditionalDenied;

    /** Available quantity in Danh mục before a sell order (null when not checked / not a sell). */
    private Long sellAvailableBefore;

    /** Normal (not conditional) sell orders of stocks are checked against Danh mục. */
    /** Balance before a conditional order, read on the reference form (null = not read). */
    private Long conditionalBalanceBefore;

    private static boolean sellChecksPortfolio(OrderCase c) {
        return c.side() == OrderCase.Side.SELL && !c.inConditionalBook() && !"DERIVATIVE".equals(c.exchange());
    }

    /**
     * Danh mục of the order's OWN sub-account (12/12/2026: it was read on whatever sub-account was selected - MR90_BSC,
     * empty - while the sell order goes to order.subaccount.sell, e.g. Thường_BSC holding BSI).
     */
    /** Refusal of a modify / order for lack of buying power ("OMS-Không đủ sức mua tiền mặt!"). */
    private static final java.util.regex.Pattern INSUFFICIENT_BUYING_POWER =
            java.util.regex.Pattern.compile("(?i)không đủ sức mua|vượt (?:quá )?sức mua|sức mua không đủ");

    /**
     * The configured sell symbol when it is held with enough available quantity, otherwise the first holding of the
     * sub-account that has (BA 12/12/2026: "dùng mã CK bất kỳ trong danh mục"). Unchanged when nothing fits.
     */
    private OrderCase withHeldSymbol(OrderCase c) {
        PortfolioScreen p = portfolioOf(c);
        List<String> held = p.holdings();
        if (held.contains(c.symbol()) && p.availableQuantity(c.symbol()) >= c.quantity()) {
            return c;
        }
        for (String s : held) {
            if (!s.endsWith("_WFT") && p.availableQuantity(s) >= c.quantity()) {
                LOG.info("[{}] Bán mã đang nắm giữ {} (không đủ {} trong danh mục {})", c.id(), s, c.symbol(), c.subAccountName());
                Allure.parameter("Mã bán (theo danh mục)", s);
                return c.withTarget(s, c.quantity());
            }
        }
        return c;
    }

    private PortfolioScreen portfolioOf(OrderCase c) {
        PortfolioScreen p = navigator.openTrading().openPortfolio();
        OrderFormScreen header = new OrderFormScreen(); // the sub-account selector is the trading screens' shared header
        if (!Locators.nfc(header.getSubAccount()).startsWith(Locators.nfc(c.subAccountName()) + " - ")) {
            header.selectSubAccount(c.subAccountName());
            WaitUtils.pause(Duration.ofSeconds(2)); // the list still shows the previous sub-account for a moment
            p = new PortfolioScreen().waitUntilLoaded();
        }
        return p;
    }

    private void runOrder(OrderCase c) {
        boolean inSession = TradingSession.isOpenNow(c.exchange(), c.sessions());
        Allure.parameter("Phiên hiện tại hợp lệ", inSession);
        Allure.parameter("Thời điểm", ZonedDateTime.now(TradingSession.VN).toString());

        // rows of this order already in the book (same symbol/side/qty/type) - to detect the new one afterwards
        OrderSpec probe = probeSpec(c);
        // sell: available quantity of the symbol in Danh mục before the order (checked again after it)
        if (sellChecksPortfolio(c)) {
            c = withHeldSymbol(c); // BA 12/12/2026: any symbol held on the sell sub-account will do
        }
        sellAvailableBefore = sellChecksPortfolio(c) ? portfolioOf(c).availableQuantity(c.symbol()) : null;
        if (sellAvailableBefore != null) {
            Allure.parameter("Danh mục - KL khả dụng trước", sellAvailableBefore);
            if (sellAvailableBefore < 0) {
                throw new SkipException(String.format("Danh mục tiểu khoản %s không có mã %s - không kiểm tra được lệnh bán",
                        c.subAccountName(), c.symbol()));
            }
            if (sellAvailableBefore < c.quantity()) {
                throw new SkipException(String.format("Danh mục tiểu khoản %s chỉ có %,d %s khả dụng (< %,d) - không đủ để kiểm tra lệnh bán",
                        c.subAccountName(), sellAvailableBefore, c.symbol(), c.quantity()));
            }
        }
        // conditional: balance before on the SAME reference form state as after (see OrderFlow.readBalanceNow)
        conditionalBalanceBefore = null;
        if (c.inConditionalBook() && !c.isTpSl()) {
            try {
                conditionalBalanceBefore = orderFlow.readBalanceNow(c);
            } catch (AssertionError e) {
                Allure.addAttachment("Không đọc được số dư trước khi đặt (form tham chiếu)", e.getMessage());
            }
        }
        int rowsBefore = navigator.openTrading().openOrderBook().count(probe, OrderBookScreen.placedStatus(probe));

        Outcome out;
        try {
            out = c.isTpSl() ? orderFlow.placeTpSl(c) : orderFlow.place(c);
        } catch (RuntimeException | AssertionError e) {
            // an error AFTER "Xác nhận" can still leave a live order: register any new row so the safety net cancels it
            registerIfInBook(c, probe, rowsBefore, null, "Lỗi khi đặt lệnh: " + e.getMessage());
            throw e;
        }
        if (c.isTpSl() && orderFlow.lastTpSlTarget() != null) {
            c = orderFlow.lastTpSlTarget(); // verify / cancel the holding actually picked (may differ from the CSV symbol)
            Allure.parameter("Mã TP/SL thực tế", c.symbol() + " x" + c.quantity());
        }
        boolean messageCaptured = !out.message().isBlank();
        boolean registered = false;
        if (!out.success()) {
            // the order book is the source of truth: a new row means the order IS live, whatever the message said
            int rowsAfter = rowsInBook(probe);
            Allure.addAttachment("Sổ lệnh trước / sau", rowsBefore + " -> " + rowsAfter + " dòng " + probe);
            if (rowsAfter > rowsBefore) {
                if (!messageCaptured) {
                    out = new Outcome(true, "", out.price(), out.balanceBefore());
                } else {
                    LOG.error("[{}] App báo '{}' nhưng Sổ lệnh có lệnh mới {} - ghi nhận để tự huỷ", c.id(), out.message(), probe);
                    registerPlaced(c, out.price(), "Sổ lệnh có lệnh mới dù app báo: " + out.message());
                    registered = true;
                }
            }
        }
        PlacedOrder placed = null;
        if (out.success() && !registered) {
            // ATO/ATC/MTL have no price on the form: take it from "Đặt mua AAA KL 100 giá 7,460.00 thành công!"
            BigDecimal price = out.price() != null ? out.price() : OrderResultReader.priceFromMessage(out.message());
            placed = new PlacedOrder(c, c.subAccountName(), price, c.quantity(), LocalDateTime.now(), out.message());
            OrderRegistry.register(placed);
        }
        LOG.info("[{}] inSession={} success={} message='{}'", c.id(), inSession, out.success(), out.message());
        if (deniedByRole(c)) {
            // the account's role may not place this order type: the app must refuse it ("không có quyền")
            Allure.parameter("Kỳ vọng", "Từ chối - không có quyền (phân quyền tài khoản)");
            assertThat(out.success()).as("[%s] Tài khoản không có quyền đặt lệnh %s nhưng đặt được: %s - lệnh sẽ được huỷ",
                    c.id(), c.orderType(), out.message()).isFalse();
            assertThat(NO_PERMISSION.matcher(out.message()).find())
                    .as("[%s] Thông báo \"Tài khoản không có quyền thực hiện giao dịch này\". Hệ thống trả: '%s'",
                            c.id(), out.message()).isTrue();
            Allure.addAttachment("Kết luận", "Đúng phân quyền: " + out.message());
            return;
        }
        if (!out.success() && NO_PERMISSION.matcher(out.message()).find()) {
            if (c.inConditionalBook()) {
                conditionalDenied = out.message();
            }
            throw new AssertionError("[" + c.id() + "] Tài khoản không được phép đặt lệnh " + c.orderType()
                    + " (phân quyền). Hệ thống trả: " + out.message());
        }

        // System errors are always FAIL (never counted as the expected out-of-session rejection)
        assertThat(OrderResultReader.isSystemError(out.message()))
                .as("[%s] Lỗi hệ thống khi đặt lệnh: %s", c.id(), out.message()).isFalse();

        // market order types follow the session rules (ATO / ATC / MTL / MOK / MAK / PLO)
        TradingSession.Phase phase = TradingSession.phaseNow(c.exchange());
        Optional<MarketOrderSessionRules.Expected> rule = MarketOrderSessionRules.expected(c.orderType(), phase);
        if (rule.isPresent()) {
            Allure.parameter("Phiên hiện tại", phase);
            Allure.parameter("Kỳ vọng", rule.get());
            switch (rule.get()) {
                case INVALID_SESSION -> {
                    assertThat(out.success()).as("[%s] %s trong phiên %s: phải báo phiên không hợp lệ, nhưng đặt được: %s",
                            c.id(), c.orderType(), phase, out.message()).isFalse();
                    // after the close the system may still be in its end-of-day batch: that refusal is right too
                    // "Phiên không hợp lệ" or a locked "Xác nhận" (BA 12/12/2026: MTL outside the session = PASS)
                    boolean expectedRefusal = MarketOrderSessionRules.isSessionRefusal(out.message())
                            || phase == TradingSession.Phase.CLOSED && MarketOrderSessionRules.isBatchMessage(out.message());
                    assertThat(expectedRefusal)
                            .as("[%s] %s trong phiên %s: báo \"Phiên không hợp lệ\" hoặc khoá nút Xác nhận. Hệ thống trả: '%s'",
                                    c.id(), c.orderType(), phase, out.message()).isTrue();
                }
                case QUEUED_IF_SYSTEM_OPEN -> {
                    if (out.success()) {
                        verifyPlacedOrder(c, out, placed, false); // system reopened after the batch: "Chờ gửi"
                    } else {
                        assertThat(MarketOrderSessionRules.isBatchMessage(out.message()))
                                .as("[%s] %s sau giờ đóng cửa: đặt được (Chờ gửi) khi hệ thống đã mở cửa, hoặc báo đang "
                                        + "xử lý cuối ngày khi chưa. Hệ thống trả: '%s'", c.id(), c.orderType(), out.message())
                                .isTrue();
                        Allure.addAttachment("Kết luận", "Hệ thống chưa mở cửa sau batch cuối ngày - chưa đặt được (đúng)");
                    }
                }
                case SENT, QUEUED -> {
                    assertThat(out.success()).as("[%s] %s trong phiên %s: phải đặt thành công. Hệ thống trả: %s",
                            c.id(), c.orderType(), phase, out.message()).isTrue();
                    verifyPlacedOrder(c, out, placed, rule.get() == MarketOrderSessionRules.Expected.SENT);
                }
            }
            return;
        }
        if (inSession) {
            assertThat(out.success()).as("[%s] Trong phiên: phải đặt lệnh thành công. Hệ thống trả: %s", c.id(), out.message())
                    .isTrue();
            verifyPlacedOrder(c, out, placed, true);
            return;
        }
        if (placed != null && c.outOfSession() != OrderCase.OutOfSession.REJECT) {
            verifyPlacedOrder(c, out, placed, false); // accepted outside the session: queued "Chờ gửi"
        }
        // Out of session (e.g. ATO/ATC/MTL placed in the wrong session)
        switch (c.outOfSession()) {
            case REJECT -> {
                assertThat(out.success()).as("[%s] Ngoài phiên: hệ thống phải từ chối lệnh, nhưng lại báo: %s", c.id(), out.message())
                        .isFalse();
                assertThat(out.message()).as("[%s] Ngoài phiên: phải có thông báo lỗi", c.id()).isNotBlank();
            }
            case ACCEPT -> assertThat(out.success()).as("[%s] Ngoài phiên: kỳ vọng hệ thống nhận lệnh. Trả: %s",
                    c.id(), out.message()).isTrue();
            case ANY -> assertThat(out.message()).as("[%s] phải có phản hồi từ hệ thống", c.id()).isNotBlank();
        }
    }

    // ------------------------------------------------------------------ Excel No.6-8

    @Test(dataProvider = "actions", priority = 2, groups = {"excel", "order", "real-order", "manual-input"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("Sửa / Huỷ / Huỷ tất cả theo testdata/order_actions.csv (chỉ trên lệnh do test tạo)")
    public void orderAction(OrderActionCase a) {
        OrderBookScreen book = navigator.openTrading().openOrderBook();
        switch (a.action()) {
            case MODIFY -> {
                PlacedOrder o = target(a);
                OrderSpec oldSpec = OrderSpec.of(o);
                OrderBookScreen.Modified m = book.modify(o, a.priceSteps(), a.newQuantity(), new OrderFormScreen());
                Outcome out = orderFlow.readResult(o.price());
                if (!out.success() && INSUFFICIENT_BUYING_POWER.matcher(Locators.nfc(out.message())).find()) {
                    // BA 12/12/2026: a modify needing more than the buying power is refused - expected. The sheet stays
                    // open under the error: close it, then the ORIGINAL order must be untouched (still live, same qty).
                    new OrderConfirmDialog().dismiss();
                    Allure.addAttachment("Kết luận", "Sửa lệnh vượt sức mua -> hệ thống từ chối (đúng): " + out.message());
                    assertThat(navigator.openTrading().openOrderBook()
                            .waitFor(oldSpec, OrderBookScreen.placedStatus(oldSpec), BOOK_TIMEOUT))
                            .as("[%s] Sửa vượt sức mua bị từ chối: lệnh gốc %s vẫn còn hiệu lực, không đổi", a.id(), oldSpec)
                            .isPresent();
                    return;
                }
                // old order -> "Đã sửa"; a new order with the updated price / quantity -> "Đã gửi"/"Chờ gửi".
                // The registry follows the BOOK (not the message) BEFORE any assert, so later cancels and the safety
                // net always target the order that is really live.
                OrderSpec newSpec = oldSpec.withPriceAndQty(m.price(), m.quantity());
                OrderBookScreen after = navigator.openTrading().openOrderBook();
                Optional<UiNode> newRow = after.waitFor(newSpec, OrderBookScreen.STATUS_PLACED, BOOK_TIMEOUT);
                if (newRow.isPresent()) {
                    OrderRegistry.markModified(o.source().id()); // the original row is "Đã sửa" in the order history
                    OrderRegistry.updateQuantity(o.source().id(), m.quantity());
                    if (m.price() != null) {
                        OrderRegistry.updatePrice(o.source().id(), m.price());
                    }
                }
                assertThat(OrderResultReader.isSystemError(out.message())).as("[%s] Lỗi hệ thống khi sửa lệnh: %s", a.id(), out.message()).isFalse();
                SoftAssertions soft = new SoftAssertions();
                soft.assertThat(out.success() || (out.message().isBlank() && newRow.isPresent()))
                        .as("[%s] Sửa lệnh thành công. Hệ thống trả: %s", a.id(), out.message()).isTrue();
                soft.assertThat(after.waitFor(oldSpec, OrderBookScreen.STATUS_MODIFIED, BOOK_TIMEOUT))
                        .as("[%s] Lệnh cũ %s chuyển trạng thái Đã sửa", a.id(), oldSpec).isPresent();
                soft.assertThat(newRow).as("[%s] Sinh lệnh mới %s (Đã gửi/Chờ gửi)", a.id(), newSpec).isPresent();
                soft.assertAll();
            }
            case CANCEL -> {
                PlacedOrder o = target(a);
                int live = book.activeCount(o);
                book.cancel(o);
                Outcome out = orderFlow.readResult(o.price());
                boolean cancelled = confirmCancelled(o, live);
                assertThat(OrderResultReader.isSystemError(out.message())).as("[%s] Lỗi hệ thống khi huỷ lệnh: %s", a.id(), out.message()).isFalse();
                assertThat(out.success()).as("[%s] Huỷ lệnh thành công. Hệ thống trả: %s", a.id(), out.message()).isTrue();
                assertThat(cancelled).as("[%s] Lệnh %s chuyển trạng thái Đã huỷ", a.id(), OrderSpec.of(o)).isTrue();
            }
            case CANCEL_ALL -> {
                List<PlacedOrder> pending = OrderRegistry.pending();
                if (pending.isEmpty()) {
                    throw new SkipException("Không có lệnh nào do test tạo đang chờ");
                }
                java.util.Map<String, Integer> live = new java.util.HashMap<>();
                for (PlacedOrder o : pending) {
                    live.put(o.source().id(), book.activeCount(o));
                }
                book.cancelAllOnlyTestOrders(pending);
                Outcome out = orderFlow.readResult(null);
                SoftAssertions soft = new SoftAssertions();
                for (PlacedOrder o : pending) { // each order is closed only when the book shows it cancelled
                    soft.assertThat(confirmCancelled(o, live.get(o.source().id())))
                            .as("[%s] Lệnh %s (%s) chuyển trạng thái Đã huỷ", a.id(), o.source().id(), OrderSpec.of(o)).isTrue();
                }
                assertThat(OrderResultReader.isSystemError(out.message())).as("[%s] Lỗi hệ thống khi huỷ tất cả: %s", a.id(), out.message()).isFalse();
                soft.assertThat(out.success()).as("[%s] Huỷ tất cả thành công. Hệ thống trả: %s", a.id(), out.message()).isTrue();
                soft.assertAll();
            }
        }
    }

    /** True (and the order is closed in the registry) only when the book shows it "Đã huỷ". */
    /**
     * The order is cancelled when its LIVE rows dropped below {@code liveBefore} (counted right before the cancel).
     * A "Đã huỷ" row alone proves nothing: older cancelled orders of the same symbol / side / quantity show it too
     * (12/12/2026: EX12 was logged as cancelled and was still live at the end of the run).
     */
    private boolean confirmCancelled(PlacedOrder o, int liveBefore) {
        OrderSpec spec = OrderSpec.of(o);
        boolean cancelled = WaitUtils.condition(
                () -> navigator.openTrading().openOrderBook().activeCount(o) < liveBefore, BOOK_TIMEOUT);
        if (cancelled) {
            OrderRegistry.markClosed(o.source().id());
        } else {
            LOG.error("Lệnh {} ({}) CHƯA thấy trạng thái Đã huỷ trong Sổ lệnh - vẫn coi là còn chờ", o.source().id(), spec);
        }
        return cancelled;
    }

    // ------------------------------------------------------------------ post-conditions

    private static final Duration BOOK_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration BALANCE_TIMEOUT = Duration.ofSeconds(20);

    /**
     * An accepted order must:
     * (1) show the "mua / bán thành công" message of its side,
     * (2) appear in Sổ lệnh with the same symbol, side, price and quantity, status "Đã gửi"/"Chờ gửi"
     *     (normal order) or "Chờ kích hoạt" (conditional order, listed under the "Điều kiện" filter),
     * (3) NORMAL orders only: reduce Sức mua (buy) / the available stock balance = KL tối đa (sell).
     */
    private void verifyPlacedOrder(OrderCase c, Outcome out, PlacedOrder placed, boolean inSession) {
        SoftAssertions soft = new SoftAssertions();
        String side = c.side() == OrderCase.Side.BUY ? "mua" : "bán";

        if (out.message().isBlank()) {
            // order confirmed via the book; the app's success notice was too short-lived to be read
            Allure.addAttachment("(1) Thông báo thành công", "KHÔNG XÁC ĐỊNH: không bắt được thông báo (hiển thị quá nhanh); "
                    + "lệnh đã được xác nhận qua Sổ lệnh. Xem ảnh 'Sau khi Xác nhận +n'.");
        } else {
            soft.assertThat(OrderResultReader.isSideSuccessMessage(c.side(), out.message()))
                    .as("[%s] (1) Thông báo đặt lệnh %s thành công. Hệ thống trả: '%s'", c.id(), side, out.message()).isTrue();
        }

        OrderSpec spec = OrderSpec.of(placed);
        // conditional / TP/SL / LO-GTC: "Chờ kích hoạt"; normal: "Đã gửi" in session, "Chờ gửi" out of session
        Pattern status = c.inConditionalBook() ? OrderBookScreen.STATUS_CONDITIONAL_PLACED
                : inSession ? OrderBookScreen.STATUS_SENT : OrderBookScreen.STATUS_QUEUED;
        String expected = c.inConditionalBook() ? "Chờ kích hoạt" : inSession ? "Đã gửi" : "Chờ gửi";
        Optional<UiNode> row = navigator.openTrading().openOrderBook().waitFor(spec, status, BOOK_TIMEOUT);
        row.ifPresent(r -> Allure.addAttachment("Dòng lệnh trong Sổ lệnh", OrderSpec.text(r)));
        soft.assertThat(row).as("[%s] (2) Sổ lệnh có lệnh %s với trạng thái %s", c.id(), spec, expected).isPresent();

        // (3) business rule: normal BUY -> Sức mua decreases; normal SELL -> KL khả dụng decreases by the quantity;
        //     conditional orders (incl. LO-GTC) -> balance UNCHANGED (nothing is held until activation)
        if (c.inConditionalBook() && conditionalBalanceBefore != null) {
            long before = conditionalBalanceBefore; // read on the reference form, like the value after
            long after = orderFlow.readBalanceAfter(c, before, Duration.ofSeconds(6)); // no change expected
            String what = c.side() == OrderCase.Side.BUY ? "Sức mua" : "KL khả dụng";
            Allure.addAttachment(what + " trước / sau (lệnh điều kiện)", before + " -> " + after);
            soft.assertThat(after).as("[%s] (3) Lệnh điều kiện: %s không đổi (trước %,d)", c.id(), what, before)
                    .isEqualTo(before);
        }
        if (sellAvailableBefore != null && sellAvailableBefore >= 0) {
            // (4) sell: Giao dịch > Danh mục - available quantity of the symbol drops by the quantity sold
            long after = portfolioOf(c).availableQuantity(c.symbol());
            Allure.addAttachment("Danh mục - KL khả dụng " + c.symbol() + " trước / sau", sellAvailableBefore + " -> " + after);
            soft.assertThat(after).as("[%s] (4) Danh mục: KL khả dụng %s giảm %,d (trước %,d)", c.id(), c.symbol(),
                    c.quantity(), sellAvailableBefore).isEqualTo(sellAvailableBefore - c.quantity());
        }
        boolean checkBalance = !c.inConditionalBook();
        if (checkBalance && out.balanceBefore() != null) {
            long before = out.balanceBefore();
            long after = orderFlow.readBalanceAfter(c, before, BALANCE_TIMEOUT);
            Allure.addAttachment((c.side() == OrderCase.Side.BUY ? "Sức mua" : "KL khả dụng") + " trước / sau",
                    before + " -> " + after);
            if (c.side() == OrderCase.Side.BUY) {
                soft.assertThat(after).as("[%s] (3) Sức mua phải giảm sau lệnh mua (trước %,d)", c.id(), before).isLessThan(before);
            } else {
                soft.assertThat(after).as("[%s] (3) Số dư CK khả dụng phải giảm %,d sau lệnh bán (trước %,d)",
                        c.id(), c.quantity(), before).isEqualTo(before - c.quantity());
            }
        } else if (checkBalance) {
            soft.fail("[%s] (3) Không đọc được số dư trước khi đặt lệnh", c.id());
        }
        soft.assertAll();
    }

    private int rowsInBook(OrderSpec probe) {
        return navigator.openTrading().openOrderBook().count(probe, OrderBookScreen.placedStatus(probe));
    }

    private void registerPlaced(OrderCase c, BigDecimal price, String note) {
        OrderRegistry.register(new PlacedOrder(c, c.subAccountName(), price, c.quantity(), LocalDateTime.now(), note));
    }

    /** After a failed / interrupted placement: registers the order when a new row of it is in the book. */
    private void registerIfInBook(OrderCase c, OrderSpec probe, int rowsBefore, BigDecimal price, String note) {
        try {
            OrderCase target = c.isTpSl() && orderFlow.lastTpSlTarget() != null ? orderFlow.lastTpSlTarget() : c;
            if (rowsInBook(probe) > rowsBefore) {
                LOG.error("[{}] {} - Sổ lệnh có lệnh mới {}: ghi nhận để tự huỷ", c.id(), note, probe);
                registerPlaced(target, price, note);
            }
        } catch (RuntimeException | AssertionError check) {
            LOG.error("[{}] Không kiểm tra được Sổ lệnh sau lỗi đặt lệnh ({}) - CẦN KIỂM TRA TAY", c.id(), check.getMessage());
        }
    }

    /** Book identity of a row BEFORE the price is known (normal orders: any price). */
    private static OrderSpec probeSpec(OrderCase c) {
        boolean buy = c.side() == OrderCase.Side.BUY;
        if (c.inConditionalBook()) {
            return new OrderSpec(c.symbol(), buy, c.quantity(), null,
                    OrderSpec.conditionalLabel(c.orderType()), true);
        }
        return new OrderSpec(c.symbol(), buy, c.quantity(), null, c.isMarketType() ? c.orderType() : null, false);
    }

    private PlacedOrder target(OrderActionCase a) {
        return OrderRegistry.get(a.targetId())
                .filter(o -> OrderRegistry.pending().contains(o))
                .orElseThrow(() -> new SkipException("Lệnh gốc " + a.targetId()
                        + " chưa được đặt thành công / đã huỷ (vd. đặt ngoài phiên) - bỏ qua " + a.id()));
    }

    // ------------------------------------------------------------------ safety net

    /** Cancels every order of this run that is still pending (each cancel asks the tester for the PIN). */
    @AfterClass(alwaysRun = true)
    public void cancelLeftoverTestOrders() {
        List<PlacedOrder> left = OrderRegistry.pending();
        if (left.isEmpty() || !AppConfig.orderSubmitEnabled()) {
            return;
        }
        LOG.warn("Safety net: huỷ {} lệnh còn chờ do test tạo: {}", left.size(), left.stream().map(o -> o.source().id()).toList());
        for (PlacedOrder o : left) {
            try {
                OrderBookScreen book = navigator.openTrading().openOrderBook();
                OrderFormScreen header = new OrderFormScreen(); // the book lists the header's sub-account only
                if (o.subAccount() != null
                        && !Locators.nfc(header.getSubAccount()).startsWith(Locators.nfc(o.subAccount()) + " - ")) {
                    header.selectSubAccount(o.subAccount());
                    WaitUtils.pause(Duration.ofSeconds(2));
                    book = new OrderBookScreen().waitUntilLoaded();
                }
                int live = book.activeCount(o);
                if (live == 0) {
                    // nothing live any more (cancelled by an earlier step, e.g. "Huỷ tất cả", or matched)
                    LOG.info("Lệnh {} không còn chờ trong Sổ lệnh ({}) - không cần huỷ", o.source().id(), o.subAccount());
                    OrderRegistry.markClosed(o.source().id());
                    continue;
                }
                book.cancel(o);
                orderFlow.readResult(o.price());
                if (!confirmCancelled(o, live)) {
                    LOG.error("KHÔNG xác nhận được lệnh {} đã huỷ - cần kiểm tra / huỷ tay trong Sổ lệnh", o.source().id());
                }
            } catch (Exception | AssertionError e) {
                LOG.error("KHÔNG huỷ được lệnh {} - cần huỷ tay trong Sổ lệnh: {}", o.source().id(), e.getMessage());
            }
        }
    }
}
