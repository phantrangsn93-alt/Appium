package vn.bsc.automation.flows;

import io.qameta.allure.Step;
import org.openqa.selenium.By;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.ManualInput;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.screens.LoginScreen;
import vn.bsc.automation.screens.MarketScreen;
import vn.bsc.automation.screens.MenuScreen;
import vn.bsc.automation.screens.components.AlertDialog;
import vn.bsc.automation.screens.components.AppHeader;
import vn.bsc.automation.screens.components.BottomNavBar;

import java.time.Duration;
import org.openqa.selenium.WebDriverException;
import vn.bsc.automation.core.driver.DeviceActions;

/**
 * Business flows around authentication. Keeps tests independent of the app's current state.
 * <p>
 * App states:
 * <ul>
 *   <li>LOGGED_IN  - bottom nav + header "&lt;Name&gt; - &lt;custody code&gt;"</li>
 *   <li>GUEST      - bottom nav + header "BIDV Securities" (e.g. after the server session expired);
 *                    trading features show "Quý khách vui lòng đăng nhập..." prompt</li>
 *   <li>LOGGED_OUT - login screen</li>
 * </ul>
 */
public class LoginFlow {

    private static final Logger LOG = LoggerFactory.getLogger(LoginFlow.class);
    private static final By GUEST_HEADER = Locators.a11y("BIDV Securities");
    private static final String BTN_LOGIN_PROMPT = "Đăng nhập";

    public enum AppState { LOGGED_IN, GUEST, LOGGED_OUT, UNKNOWN }

    private final LoginScreen loginScreen = new LoginScreen();
    private final BottomNavBar bottomNav = new BottomNavBar();
    private final AlertDialog dialog = new AlertDialog();
    private final MenuScreen menu = new MenuScreen();

    /** Waits (up to app-launch timeout) until a known state is reached. */
    public AppState detectState() {
        AppState[] state = {AppState.UNKNOWN};
        int[] misses = {0};
        WaitUtils.condition(() -> {
            if (loginScreen.isDisplayed(Duration.ofMillis(300))) {
                state[0] = AppState.LOGGED_OUT;
                return true;
            }
            if (bottomNav.isDisplayed(Duration.ofMillis(300))) {
                state[0] = WaitUtils.isVisible(GUEST_HEADER, Duration.ofMillis(300)) ? AppState.GUEST : AppState.LOGGED_IN;
                return true;
            }
            // Full-screen menu left open (e.g. a previous test failed inside it): Back does not close it.
            if (menu.isDisplayed(Duration.ofMillis(300))) {
                LOG.info("Menu is open - closing it");
                menu.close();
                return false;
            }
            if (dialog.isShown(Duration.ofMillis(300))) {
                dismissDialogIfAny();
                return false;
            }
            hideKeyboardSilently();
            // Still nothing known after a few polls: the app is on a sub-screen (form, history...) left by a
            // previous test -> go back one level. Only while our app is in front (never Back out of another app).
            if (++misses[0] % 3 == 0 && isOurAppInFront()) {
                LOG.info("Unknown screen - pressing Back");
                DeviceActions.back(); // iOS: app "<" / edge swipe (no system Back)
            }
            return false;
        }, AppConfig.appLaunchTimeout());
        LOG.info("Detected app state: {}", state[0]);
        return state[0];
    }

    /**
     * Logs in if needed. With BSC_USERNAME/BSC_PASSWORD in .env the login is automatic; otherwise the
     * test pauses and the user types the credentials on the device ({@link #loginManually()}).
     */
    @Step("Đảm bảo đã đăng nhập")
    public MarketScreen ensureLoggedIn() {
        AppState s = detectState();
        if (s == AppState.LOGGED_IN) {
            if (!isWrongAccount()) {
                return new MarketScreen();
            }
            // another business area's account is logged in (CCQ / cơ sở / phái sinh accounts differ): switch
            LOG.info("Đang đăng nhập tài khoản khác với tài khoản của profile '{}' - đăng xuất và đăng nhập lại",
                    vn.bsc.automation.core.config.ConfigReader.profile());
            logout();
            s = detectState();
        }
        if (!AppConfig.hasCredentials()) {
            return loginManually();
        }
        if (s == AppState.GUEST) {
            openLoginFromGuest();
        }
        return loginWithValidAccount();
    }

    /**
     * True when the header shows an account other than the active profile's (only checked when that account is
     * configured; an unknown expected account is never treated as wrong).
     */
    public boolean isWrongAccount() {
        if (!AppConfig.hasCredentials()) {
            return false;
        }
        try {
            // broker: the header shows the selected CUSTOMER ("Tên KH - 002C..."), never the broker username
            String expected = AppConfig.isBroker() ? AppConfig.brokerCustomerAccount() : AppConfig.username();
            return expected != null && !expected.isBlank() && !new AppHeader().showsAccount(expected);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Excel steps 2-3: Menu -> "Đăng nhập" (guest mode). */
    @Step("Mở màn đăng nhập qua Menu")
    public LoginScreen openLoginViaMenu() {
        AppState s = detectState();
        if (s == AppState.LOGGED_OUT) {
            return loginScreen;
        }
        if (s == AppState.LOGGED_IN) {
            throw new IllegalStateException("Already logged in - log out first");
        }
        new AppHeader().openMenu().tapLogin();
        return loginScreen.waitUntilLoaded();
    }

    /**
     * Excel TC 1 with manual credentials: Menu -> Đăng nhập -> Đăng nhập tài khoản khác -> clear username
     * -> USER types username + password on the phone -> Đăng nhập.
     * The framework taps "Đăng nhập" once both fields are filled and the keyboard is closed; if the user
     * taps it themselves (or completes an OTP step) that is accepted too.
     */
    /**
     * Excel No.1 exactly: Menu -> Đăng nhập -> Đăng nhập tài khoản khác -> clear username -> username/password
     * "trong file cài đặt" (.env) -> Đăng nhập. Without credentials in .env the tester types them ({@link #loginManually()}).
     */
    @Step("Đăng nhập qua Menu bằng tài khoản khác")
    public MarketScreen loginViaMenuWithOtherAccount() {
        return loginViaMenuWithOtherAccount(() -> false);
    }

    /**
     * Same as {@link #loginViaMenuWithOtherAccount()}; {@code landedElsewhere} accepts another first screen after
     * login (broker: the customer list "Thông tin và số lưu ký" instead of the main screen).
     */
    public MarketScreen loginViaMenuWithOtherAccount(java.util.function.BooleanSupplier landedElsewhere) {
        if (!AppConfig.hasCredentials()) {
            return loginManually();
        }
        refuseKnownBadCredentials(AppConfig.username());
        openLoginViaMenu();
        loginScreen.useFullForm();
        loginScreen.clearUsername();
        loginScreen.enterUsername(AppConfig.username());
        loginScreen.enterPassword(AppConfig.password());
        loginScreen.tapLogin();
        boolean ok = WaitUtils.condition(() -> {
            if (isLoggedInNow() || landedElsewhere.getAsBoolean()) {
                return true;
            }
            if (dialog.isShown(Duration.ofMillis(300))) {
                String msg = dialog.getMessage();
                dismissDialogIfAny();
                if (loginScreen.isDisplayed(Duration.ofSeconds(1))) {
                    if (WRONG_CREDENTIALS.matcher(msg).find() && AppConfig.hasCredentials()) {
                        BAD_CREDENTIALS.add(AppConfig.username());
                    }
                    throw new AssertionError("Đăng nhập thất bại: " + msg);
                }
            }
            return false;
        }, AppConfig.appLaunchTimeout());
        if (!ok) {
            throw new AssertionError("Login did not reach the main screen");
        }
        return new MarketScreen();
    }

    @Step("Đăng nhập (người dùng tự nhập username/password trên điện thoại)")
    public MarketScreen loginManually() {
        openLoginViaMenu();
        loginScreen.useFullForm();
        loginScreen.clearUsername();
        ManualInput.waitForUser(
                "Nhập USERNAME và PASSWORD trên điện thoại, rồi ẨN BÀN PHÍM (hoặc tự bấm Đăng nhập).",
                () -> isLoggedInNow() || loginScreen.isFormFilledByUser());
        // The tester may tap "Đăng nhập" at the same moment: only tap if still there, and tolerate the
        // button disappearing mid-tap (screen transition) - the wait below decides the outcome.
        if (!isLoggedInNow() && loginScreen.isDisplayed(Duration.ofSeconds(1))) {
            try {
                loginScreen.tapLogin();
            } catch (WebDriverException e) {
                LOG.info("Login button vanished before the tap (tester already tapped it) - continuing");
            }
        }
        boolean ok = WaitUtils.condition(() -> {
            if (isLoggedInNow()) {
                return true;
            }
            if (dialog.isShown(Duration.ofMillis(300))) {
                // A modal hides the page below: close it first, then see where we are.
                String msg = dialog.getMessage();
                dismissDialogIfAny();
                if (loginScreen.isDisplayed(Duration.ofSeconds(1))) {
                    if (WRONG_CREDENTIALS.matcher(msg).find() && AppConfig.hasCredentials()) {
                        BAD_CREDENTIALS.add(AppConfig.username());
                    }
                    throw new AssertionError("Đăng nhập thất bại: " + msg);
                }
            }
            return false;
        }, ManualInput.timeout()); // allows time for an OTP step typed by the user
        if (!ok) {
            throw new AssertionError("Login did not reach the main screen");
        }
        return new MarketScreen();
    }

    public boolean isLoggedInNow() {
        return bottomNav.isDisplayed(Duration.ofMillis(300)) && !WaitUtils.isVisible(GUEST_HEADER, Duration.ofMillis(200));
    }

    @Step("Từ chế độ khách mở màn hình đăng nhập")
    public LoginScreen openLoginFromGuest() {
        hideKeyboardSilently();
        bottomNav.open(BottomNavBar.Item.TRADING);   // guest -> "Quý khách vui lòng đăng nhập..." prompt
        dialog.waitUntilLoaded();
        dialog.tapButton(BTN_LOGIN_PROMPT);
        return loginScreen.waitUntilLoaded();
    }

    @Step("Đăng nhập bằng tài khoản hợp lệ (.env)")
    public MarketScreen loginWithValidAccount() {
        String user = AppConfig.username();
        refuseKnownBadCredentials(user);
        loginScreen.waitUntilLoaded();
        loginScreen.loginAs(user, AppConfig.password());
        String[] refused = {null};
        boolean ok = WaitUtils.condition(() -> {
            if (bottomNav.isDisplayed(Duration.ofMillis(500)) && !WaitUtils.isVisible(GUEST_HEADER, Duration.ofMillis(200))) {
                return true;
            }
            if (dialog.isShown(Duration.ofMillis(300)) && WRONG_CREDENTIALS.matcher(dialog.getMessage()).find()) {
                refused[0] = dialog.getMessage();
                dismissDialogIfAny();
                return true; // stop at once: never retry a wrong password
            }
            dismissDialogIfAny(); // e.g. "enable biometric login?" or promo popup after login
            return false;
        }, AppConfig.appLaunchTimeout());
        if (refused[0] != null) {
            BAD_CREDENTIALS.add(user);
            throw new AssertionError("Đăng nhập " + user + " bị từ chối: " + refused[0].replace("\n", " ")
                    + " - KHÔNG thử lại tài khoản này trong lần chạy (tránh khoá tài khoản). Kiểm tra mật khẩu trong .env");
        }
        if (!ok) {
            throw new AssertionError("Login with valid account did not reach the main screen");
        }
        return new MarketScreen();
    }

    /** Wrong username / password answers of the app. */
    private static final java.util.regex.Pattern WRONG_CREDENTIALS = java.util.regex.Pattern.compile(
            "(?i)(mật khẩu không đúng|sai mật khẩu|tài khoản.*(bị khoá|bị khóa|tạm khoá|tạm khóa))");
    /** Accounts refused in this run: no second attempt (each wrong attempt counts towards locking the account). */
    private static final java.util.Set<String> BAD_CREDENTIALS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static void refuseKnownBadCredentials(String user) {
        if (BAD_CREDENTIALS.contains(user)) {
            throw new org.testng.SkipException("Tài khoản " + user + " đã bị từ chối đăng nhập trong lần chạy này - "
                    + "không thử lại (tránh khoá). Sửa mật khẩu trong .env rồi chạy lại");
        }
    }

    @Step("Đảm bảo đang ở màn hình đăng nhập")
    public LoginScreen ensureLoggedOut() {
        AppState s = detectState();
        if (s == AppState.LOGGED_IN) {
            logout();
        }
        if (detectState() == AppState.GUEST) {
            openLoginFromGuest();
        }
        return loginScreen.waitUntilLoaded();
    }

    /** Logs out; the app then shows either the login screen or the guest home. */
    @Step("Đăng xuất")
    public void logout() {
        AlertDialog confirm = new AppHeader().openMenu().tapLogout();
        confirm.tapButton(AlertDialog.BTN_YES);
        WaitUtils.condition(() -> loginScreen.isDisplayed(Duration.ofMillis(300))
                || WaitUtils.isVisible(GUEST_HEADER, Duration.ofMillis(300)), Duration.ofSeconds(20));
    }

    /** Closes informational popups using the least destructive button available. */
    private void dismissDialogIfAny() {
        if (!dialog.isShown(Duration.ofMillis(300))) {
            return;
        }
        for (String btn : new String[]{AlertDialog.BTN_CLOSE, AlertDialog.BTN_NO, "Để sau", "Bỏ qua"}) {
            if (dialog.hasButton(btn)) {
                LOG.info("Dismissing popup '{}' with button '{}'", dialog.getMessage(), btn);
                dialog.tapButton(btn);
                return;
            }
        }
    }

    private boolean isOurAppInFront() {
        try {
            return DeviceActions.isAppInForeground();
        } catch (Exception e) {
            return false;
        }
    }

    private void hideKeyboardSilently() {
        try {
            DeviceActions.hideKeyboard();
        } catch (Exception ignored) {
        }
    }
}
