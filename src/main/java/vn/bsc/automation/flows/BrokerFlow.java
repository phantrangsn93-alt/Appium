package vn.bsc.automation.flows;

import io.qameta.allure.Allure;
import io.qameta.allure.Step;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.config.ConfigReader;
import vn.bsc.automation.core.utils.ManualInput;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.flows.LoginFlow.AppState;
import vn.bsc.automation.screens.BrokerCustomerScreen;
import vn.bsc.automation.screens.components.AppHeader;

import java.time.Duration;

/**
 * Môi giới (broker): log in with the broker account, then pick the customer account to trade for.
 * Orders / modify / cancel afterwards are the customer flows ({@link OrderFlow}) unchanged - the active profile
 * makes them use the broker PIN and the broker.* sub-account settings.
 * <pre>
 *   .env  BROKER_USERNAME, BROKER_PASSWORD, BROKER_ORDER_PIN  - broker login / order PIN
 *         BROKER_CUSTOMER_ACCOUNT                            - customer account to trade for, e.g. 002C123456
 *         BROKER_SUBACCOUNT_COSO / _MARGIN / _PHAISINH       - that customer's sub-account names (optional)
 * </pre>
 */
public class BrokerFlow {

    private static final Logger LOG = LoggerFactory.getLogger(BrokerFlow.class);

    /** True once this run logged in with the broker account (an app left logged in as a customer is not reused). */
    private static volatile boolean brokerSession;
    /** Set when a broker login failed in this run: later tests skip instead of logging in again and again. */
    private static volatile String loginFailure;

    private final LoginFlow loginFlow = new LoginFlow();
    private final AppHeader header = new AppHeader();

    /** Activates the broker profile for the rest of the run (credentials, PIN, broker.* overrides). */
    public static void activateProfile() {
        ConfigReader.setProfile(AppConfig.PROFILE_BROKER);
    }

    /**
     * Logs out whatever account is open, then logs in with the broker account (MG01). After the login the app opens
     * the customer list "Thông tin và số lưu ký" (no main screen until a customer is picked).
     */
    @Step("Đăng nhập tài khoản Môi giới")
    public void loginAsBroker() {
        requireProfile();
        if (loginFailure != null) {
            throw new org.testng.SkipException("Đăng nhập MG đã thất bại trong lần chạy này, không thử lại: " + loginFailure);
        }
        if (loginFlow.detectState() == AppState.LOGGED_IN) {
            loginFlow.logout();
        }
        brokerSession = false;
        try {
            loginFlow.loginViaMenuWithOtherAccount(BrokerCustomerScreen::isShown);
        } catch (AssertionError e) {
            if (e.getMessage() != null && e.getMessage().startsWith("Đăng nhập thất bại")) {
                loginFailure = e.getMessage();
                throw e; // the app refused the login: never retry it in this run
            }
            LOG.warn("Sau đăng nhập MG chưa thấy danh sách KH / màn hình chính: {}", e.getMessage());
            ManualInput.waitForUser("Đăng nhập Môi giới chưa tới danh sách khách hàng. Hoàn tất các bước còn lại "
                    + "trên điện thoại (OTP...).", () -> BrokerCustomerScreen.isShown() || loginFlow.isLoggedInNow());
        }
        brokerSession = true;
    }

    /** True right after the broker login: the customer list is on screen. */
    public boolean onCustomerList() {
        return BrokerCustomerScreen.isShown();
    }

    /** True when this run logged in as broker and the header shows the configured customer. */
    public boolean isReady() {
        return brokerSession && loginFlow.isLoggedInNow() && showsCustomer();
    }

    /** Logs in as broker (if this run has not yet) and selects the configured customer. */
    @Step("Đảm bảo đăng nhập Môi giới và đã chọn khách hàng")
    public void ensureReady() {
        if (isReady()) {
            return;
        }
        if (!brokerSession || !(loginFlow.isLoggedInNow() || onCustomerList())) {
            loginAsBroker();
        }
        selectCustomer();
    }

    /**
     * MG02: picks the customer {@code BROKER_CUSTOMER_ACCOUNT}: on the customer list (right after login, or opened by
     * Menu > customer card) search the custody code and tap its row. The main screen must then show the account in
     * the header. The tester picks by hand only when the automatic path fails.
     */
    @Step("Chọn tài khoản khách hàng để giao dịch")
    public void selectCustomer() {
        requireProfile();
        String account = AppConfig.brokerCustomerAccount();
        Allure.parameter("Tài khoản KH", account);
        if (showsCustomer()) {
            LOG.info("Đang giao dịch cho KH {} - không cần chọn lại", account);
            return;
        }
        try {
            BrokerCustomerScreen list = new BrokerCustomerScreen();
            if (!BrokerCustomerScreen.isShown()) {
                list.openFromMenu(BrokerCustomerScreen.custodyIn(safeHeader()));
            }
            list.waitUntilLoaded();
            list.search(account);
            list.pick(account);
        } catch (RuntimeException | AssertionError e) {
            LOG.warn("Chọn KH tự động chưa được ({}) - chuyển sang chọn tay", e.getMessage());
            Allure.addAttachment("Chọn KH tự động chưa được", String.valueOf(e.getMessage()));
            ManualInput.waitForUser("Chọn khách hàng " + account + " trên điện thoại (header phải hiện tài khoản này).",
                    this::showsCustomer);
        }
        boolean ok = WaitUtils.condition(this::showsCustomer, Duration.ofSeconds(15));
        if (!ok) {
            throw new AssertionError("Header không hiển thị tài khoản KH " + account + " sau khi chọn: "
                    + safeHeader());
        }
        LOG.info("Đã chọn KH: {}", safeHeader());
    }

    /** Main screen (bottom bar) with the configured customer in the header - the customer list also shows it. */
    public boolean showsCustomer() {
        try {
            return loginFlow.isLoggedInNow() && header.showsAccount(AppConfig.brokerCustomerAccount());
        } catch (RuntimeException e) {
            return false;
        }
    }

    public String safeHeader() {
        try {
            return header.getAccountText();
        } catch (RuntimeException e) {
            return "(không đọc được header)";
        }
    }

    private static void requireProfile() {
        if (!AppConfig.isBroker()) {
            throw new IllegalStateException("Profile Môi giới chưa bật (BrokerFlow.activateProfile / -Daccount.profile=broker)");
        }
    }
}
