package vn.bsc.automation.tests.broker;

import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.testng.annotations.Test;
import vn.bsc.automation.base.BaseTest;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.flows.BrokerFlow;
import vn.bsc.automation.screens.LoginScreen;
import vn.bsc.automation.screens.components.BottomNavBar;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Môi giới: đăng nhập tài khoản MG (giống Excel No.1 của KH) và chọn tài khoản KH để giao dịch.
 * Account / password / PIN: BROKER_USERNAME / BROKER_PASSWORD / BROKER_ORDER_PIN, customer: BROKER_CUSTOMER_ACCOUNT.
 */
@Epic("Môi giới")
@Feature("Đăng nhập Môi giới - chọn khách hàng")
public class BrokerLoginTest extends BaseTest {

    @Override
    protected String accountProfile() {
        return vn.bsc.automation.core.config.AppConfig.PROFILE_BROKER;
    }

    static {
        BrokerFlow.activateProfile();
    }

    private final BrokerFlow broker = new BrokerFlow();

    @Test(priority = 0, groups = {"broker"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("""
            MG00 (Testcase mặc định APP No.2) - Đăng nhập Môi giới sai thông tin
            1. Đăng xuất nếu đang đăng nhập; Menu > Đăng nhập > Đăng nhập bằng tài khoản khác
            2. Nhập tài khoản KHÔNG tồn tại (broker.invalid.username) + mật khẩu sai > Đăng nhập
            Expected: thông báo lỗi; vẫn ở màn đăng nhập (dùng tài khoản không tồn tại để không khoá tài khoản thật)""")
    public void mg00_invalidLogin() {
        LoginScreen screen = loginFlow.ensureLoggedOut();
        String user = vn.bsc.automation.core.config.ConfigReader.get("broker.invalid.username", "MG000000");
        screen.useFullForm().clearUsername();
        screen.enterUsername(user).enterPassword("Wrong@12345").tapLogin();
        vn.bsc.automation.screens.components.AlertDialog dialog = new vn.bsc.automation.screens.components.AlertDialog();
        assertThat(dialog.isShown(Duration.ofSeconds(15))).as("Phải hiển thị thông báo lỗi").isTrue();
        assertThat(dialog.getMessage()).as("Nội dung thông báo lỗi").isNotBlank();
        dialog.close();
        assertThat(screen.isDisplayed(Duration.ofSeconds(5))).as("Vẫn ở màn đăng nhập").isTrue();
        assertThat(new BottomNavBar().isDisplayed(Duration.ofSeconds(2))).as("Không vào màn hình chính").isFalse();
    }

    @Test(priority = 1, groups = {"broker", "manual-input"})
    @Severity(SeverityLevel.BLOCKER)
    @Description("""
            MG01 - Đăng nhập tài khoản Môi giới
            1. Mở app BSC Smart Invest (đang đăng nhập tài khoản khác thì đăng xuất)
            2. Menu -> Đăng nhập -> Đăng nhập bằng tài khoản khác
            3. Nhập username/password Môi giới (BROKER_USERNAME/BROKER_PASSWORD; trống = người kiểm thử nhập tay)
            4. Chạm Đăng nhập
            Expected: Đăng nhập thành công, mở màn "Thông tin và số lưu ký" (danh sách tài khoản KH của MG),
            không còn ở màn đăng nhập""")
    public void mg01_loginBroker() {
        broker.loginAsBroker();

        assertThat(broker.onCustomerList() || loginFlow.isLoggedInNow())
                .as("Sau đăng nhập MG mở danh sách KH \"Thông tin và số lưu ký\"").isTrue();
        assertThat(new LoginScreen().isDisplayed(Duration.ofSeconds(1))).as("Không còn ở màn đăng nhập").isFalse();
    }

    @Test(priority = 2, dependsOnMethods = "mg01_loginBroker", groups = {"broker", "manual-input"})
    @Severity(SeverityLevel.BLOCKER)
    @Description("""
            MG02 - Chọn tài khoản khách hàng để giao dịch
            1. Màn "Thông tin và số lưu ký" (sau đăng nhập MG, hoặc Menu > chạm thẻ KH)
            2. Nhập số lưu ký KH (BROKER_CUSTOMER_ACCOUNT) vào ô tìm kiếm
            3. Chạm dòng KH trong danh sách
            Expected: về màn hình chính, header hiển thị "Tên KH - Số lưu ký" của khách hàng đã chọn""")
    public void mg02_selectCustomer() {
        broker.selectCustomer();

        assertThat(broker.showsCustomer())
                .as("Header hiển thị tài khoản KH %s (đang hiện: %s)", AppConfig.brokerCustomerAccount(), broker.safeHeader())
                .isTrue();
        assertThat(broker.safeHeader()).as("Header dạng \"Tên - Mã TK\"").matches("(?s).+ - [0-9]{3}C[0-9A-Z]+.*");
    }
}
