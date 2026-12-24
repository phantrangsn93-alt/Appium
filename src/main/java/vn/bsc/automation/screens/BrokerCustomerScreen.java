package vn.bsc.automation.screens;

import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.WaitUtils;

import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Môi giới (broker): customer list "Thông tin và số lưu ký" (surveyed 18/12/2026, Android UAT):
 * <pre>
 *   [&lt;]  Thông tin và số lưu ký
 *   Số lưu ký     [ Bạn đang tìm kiếm gì ]        (text field, filters the list as you type)
 *   Danh sách tài khoản
 *   [icon] Đặng Thị Chang / 002C115589   [☆] [&gt;]   (one row per customer: "Tên\nSố lưu ký")
 * </pre>
 * <ul>
 *   <li>Opens by itself right after the broker logs in (instead of the main screen).</li>
 *   <li>Tapping a row selects the customer and opens the main screen; the header then shows
 *       "TÊN KH - 002C...\nTiểu khoản - số".</li>
 *   <li>Switch customer later: Menu > tap the customer card "Tên\nSố lưu ký" at the top of the menu.</li>
 * </ul>
 */
public class BrokerCustomerScreen extends BaseScreen {

    public static final String TITLE = "Thông tin và số lưu ký";
    private static final Pattern CUSTODY = Pattern.compile("\\b\\d{3}C[0-9A-Z]{6}\\b");

    @Override
    protected By anchor() {
        return Locators.a11y(TITLE);
    }

    /** True when the customer list is on screen. */
    public static boolean isShown() {
        return WaitUtils.isVisible(Locators.a11y(TITLE), Duration.ofMillis(500));
    }

    /** Custody code ("002C058736") in a header / menu text, or null. */
    public static String custodyIn(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = CUSTODY.matcher(text);
        return m.find() ? m.group() : null;
    }

    /** Menu > customer card -> customer list (switching customer from the main screen). */
    public BrokerCustomerScreen openFromMenu(String currentCustody) {
        if (currentCustody == null) {
            throw new IllegalStateException("Header không có số lưu ký KH - không mở được danh sách KH từ Menu");
        }
        new vn.bsc.automation.screens.components.AppHeader().openMenu();
        tap(Locators.descContains(currentCustody)); // menu card "Tên\nSố lưu ký"
        waitUntilLoaded();
        return this;
    }

    /** Types the custody code into the search field (the list filters as you type). */
    public BrokerCustomerScreen search(String account) {
        type(Locators.textField(), account);
        hideKeyboard();
        return this;
    }

    /** Taps the row "Tên\n&lt;account&gt;" (the search field holds the account as text, not as a description). */
    public void pick(String account) {
        By row = Locators.descContains(account);
        if (!isVisible(row, Duration.ofSeconds(10))) {
            evidence("Không thấy khách hàng " + account + " trong danh sách");
            throw new AssertionError("Danh sách khách hàng không có tài khoản " + account);
        }
        tap(row);
    }
}
