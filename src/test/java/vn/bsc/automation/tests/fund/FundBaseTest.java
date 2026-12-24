package vn.bsc.automation.tests.fund;

import org.testng.annotations.AfterTest;
import org.testng.annotations.BeforeClass;
import vn.bsc.automation.base.LoggedInBaseTest;
import vn.bsc.automation.flows.FundOrderFlow;
import vn.bsc.automation.screens.FundCertificateScreen;

/**
 * Base of the CCQ test classes: the app enters "Chứng chỉ quỹ" ONCE (first test that needs it, through Menu) and
 * stays inside the module for every CCQ test of the {@code <test>} - all classes - then leaves to the app's main
 * screen once at the end ({@link #leaveFundModule}). Each test returns to the module home itself
 * ({@link FundOrderFlow#openModule}: "&lt;" from sub-pages, tab Trang chủ).
 */
public abstract class FundBaseTest extends LoggedInBaseTest {

    @Override
    protected String accountProfile() {
        return vn.bsc.automation.core.config.AppConfig.PROFILE_FUND;
    }

    protected final FundOrderFlow flow = new FundOrderFlow();

    /**
     * Already inside the module (previous CCQ class): logged in by definition - the parent's state detection would
     * press Back on this unknown screen and leave the module.
     */
    @Override
    @BeforeClass(alwaysRun = true)
    public void login() {
        if (!FundCertificateScreen.inModule()) {
            super.login();
        }
    }

    @Override
    protected boolean keepScreenBetweenTests() {
        return true;
    }

    /** Session lost / app pushed out: the parent logs in again from the main screen. */
    @Override
    protected void goToMainScreen() {
        FundCertificateScreen.exitModule();
        super.goToMainScreen();
    }

    /** After ALL CCQ classes of the {@code <test>}: back to the app's main screen, once. */
    @AfterTest(alwaysRun = true)
    public void leaveFundModule() {
        try {
            flow.openModule();
            FundCertificateScreen.exitModule();
        } catch (RuntimeException | AssertionError ignored) {
            // the next suite's goToMainScreen recovers
        }
    }
}
