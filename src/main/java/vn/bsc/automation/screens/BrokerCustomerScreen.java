package vn.bsc.automation.screens;

import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.config.ConfigReader;
import vn.bsc.automation.core.utils.Locators;

import java.time.Duration;

/**
 * Môi giới (broker): list of the broker's customers, searched by account number, one row per customer.
 * <p>
 * PROVISIONAL (16/12/2026): written before any broker account was available - the labels below are assumptions to be
 * replaced from the UI survey. They can be overridden without code changes:
 * <pre>
 *   broker.customer.open.label    label of the control that opens the list (empty = tap the header "Tên - Mã TK")
 *   broker.customer.search.label  label/placeholder of the search field (empty = first text field on screen)
 * </pre>
 */
public class BrokerCustomerScreen extends BaseScreen {

    @Override
    protected By anchor() {
        return searchField();
    }

    /** Opener configured by label, or null when the header block opens the list. */
    public static By opener() {
        String label = ConfigReader.get("broker.customer.open.label");
        return label == null ? null : Locators.descContains(label);
    }

    private static By searchField() {
        String label = ConfigReader.get("broker.customer.search.label");
        return label == null ? Locators.textField() : Locators.field(label);
    }

    public void tapOpener(By opener) {
        tap(opener);
    }

    /** Types the account number into the search field. */
    public BrokerCustomerScreen search(String account) {
        type(searchField(), account);
        hideKeyboard();
        return this;
    }

    /** Taps the result row of the account (the search field holds the same text: take the row below it). */
    public void pick(String account) {
        By row = Locators.descContains(account);
        if (!isVisible(row, Duration.ofSeconds(10))) {
            evidence("Không thấy khách hàng " + account + " trong danh sách");
            throw new AssertionError("Danh sách khách hàng không có tài khoản " + account);
        }
        tap(row);
    }
}
