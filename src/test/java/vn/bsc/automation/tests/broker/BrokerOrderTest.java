package vn.bsc.automation.tests.broker;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import vn.bsc.automation.core.config.ConfigReader;
import vn.bsc.automation.flows.BrokerFlow;
import vn.bsc.automation.tests.excel.ExcelOrderTest;

/**
 * Môi giới: đặt / sửa / huỷ / huỷ tất cả lệnh cho tài khoản KH đã chọn - same scenarios, data
 * ({@code orders.csv}, {@code order_actions.csv}) and checks as {@link ExcelOrderTest}, run as the broker:
 * <ul>
 *   <li>before the class: broker login (if not done in this run) + customer BROKER_CUSTOMER_ACCOUNT selected;</li>
 *   <li>before each test: back to the main screen and, if the session was lost, broker login + customer again;</li>
 *   <li>order PIN = BROKER_ORDER_PIN; sub-accounts = broker.subaccount.* / broker.order.subaccount.* when set;</li>
 *   <li>after the class: every order created by the run is cancelled (safety net), then the broker logs out so a
 *       later customer suite never reuses the broker session.</li>
 * </ul>
 * Conditional orders: the broker has no permission - the expected result is the refusal (see {@link #deniedByRole}).
 * REAL ORDERS on the customer's account: only with {@code -Dbroker.order.submit.enabled=true} (off by default,
 * independent of the customer's order.submit.enabled).
 */
@Epic("Môi giới")
@Feature("Môi giới - Đặt/Sửa/Huỷ lệnh cho KH")
@Test(singleThreaded = true)
public class BrokerOrderTest extends ExcelOrderTest {

    @Override
    protected String accountProfile() {
        return vn.bsc.automation.core.config.AppConfig.PROFILE_BROKER;
    }

    private static final Logger LOG = LoggerFactory.getLogger(BrokerOrderTest.class);

    static {
        BrokerFlow.activateProfile();
    }

    private final BrokerFlow broker = new BrokerFlow();

    /**
     * BA 18/12/2026: Môi giới may only place normal cơ sở / margin orders (and use the lookup screens); every other
     * transaction is refused with "Tài khoản không có quyền thực hiện giao dịch này". Conditional orders (Stop Limit,
     * Trailing Stop, OCO, TP/SL, LO-GTC) therefore PASS when refused for lack of permission.
     */
    @Override
    protected boolean deniedByRole(vn.bsc.automation.data.OrderCase c) {
        return c.inConditionalBook() || c.isConditional();
    }

    /** Replaces the customer login: broker login + customer selection. */
    @Override
    @BeforeClass(alwaysRun = true)
    public void login() {
        broker.ensureReady();
    }

    /** Session lost -> the parent logs in again (broker credentials via the profile); re-select the customer. */
    @Override
    protected void goToMainScreen() {
        super.goToMainScreen();
        broker.ensureReady();
    }

    @Override
    @AfterClass(alwaysRun = true)
    public void cancelLeftoverTestOrders() {
        try {
            super.cancelLeftoverTestOrders(); // still as the broker, on the customer's account
        } finally {
            if (ConfigReader.getBool("broker.logout.after", true)) {
                try {
                    loginFlow.logout();
                } catch (RuntimeException | AssertionError e) {
                    LOG.warn("Không đăng xuất được tài khoản MG sau khi chạy: {}", e.getMessage());
                }
            }
        }
    }
}
