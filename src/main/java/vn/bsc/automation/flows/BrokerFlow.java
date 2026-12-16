package vn.bsc.automation.flows;

import io.qameta.allure.Allure;
import io.qameta.allure.Step;
import org.openqa.selenium.By;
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

    private final LoginFlow loginFlow = new LoginFlow();
    private final AppHeader header = new AppHeader();

    /** Activates the broker profile for the rest of the run (credentials, PIN, broker.* overrides). */
    public static void activateProfile() {
        ConfigReader.setProfile(AppConfig.PROFILE_BROKER);
    }

    /** Logs out whatever account is open, then logs in with the broker account (MG01). */
    @Step("Đăng nhập tài khoản Môi giới")
    public void loginAsBroker() {
        requireProfile();
        if (loginFlow.detectState() == AppState.LOGGED_IN) {
            loginFlow.logout();
        }
        brokerSession = false;
        try {
            loginFlow.loginViaMenuWithOtherAccount(); // BROKER_USERNAME / BROKER_PASSWORD, else typed by the tester
        } catch (AssertionError e) {
            if (e.getMessage() != null && e.getMessage().startsWith("Đăng nhập thất bại")) {
                throw e; // the app refused the credentials
            }
            // the broker home may differ from the customer one (e.g. opens on the customer list): let the tester
            // bring the app to the main screen; the survey will replace this wait with the real screen.
            LOG.warn("Sau đăng nhập MG chưa thấy màn hình chính: {}", e.getMessage());
            ManualInput.waitForUser("Đăng nhập Môi giới chưa về màn hình chính. Hoàn tất các bước còn lại trên điện "
                    + "thoại (OTP, chọn khách hàng...) cho tới màn hình chính.", loginFlow::isLoggedInNow);
        }
        brokerSession = true;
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
        if (!brokerSession || !loginFlow.isLoggedInNow()) {
            loginAsBroker();
        }
        selectCustomer();
    }

    /**
     * MG02: picks the customer {@code BROKER_CUSTOMER_ACCOUNT}. Tries the automatic path (open list -> search the
     * account -> tap the row); when the provisional locators do not fit the real screen, the tester picks the
     * customer on the phone. Either way the header must end up showing the account.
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
            By opener = BrokerCustomerScreen.opener();
            if (opener == null) {
                header.tapAccount();
            } else {
                new BrokerCustomerScreen().tapOpener(opener);
            }
            BrokerCustomerScreen list = new BrokerCustomerScreen().waitUntilLoaded();
            list.search(account).pick(account);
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

    public boolean showsCustomer() {
        try {
            return header.showsAccount(AppConfig.brokerCustomerAccount());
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
