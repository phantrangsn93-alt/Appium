package vn.bsc.automation.listeners;

import io.qameta.allure.listener.TestLifecycleListener;
import io.qameta.allure.model.Status;
import io.qameta.allure.model.TestResult;
import vn.bsc.automation.core.config.ConfigReader;
import vn.bsc.automation.core.utils.AllureUtils;

/**
 * Evidence (screenshot, page source, video) attached while Allure still holds the test result OPEN.
 * The TestNG listener runs after Allure has written the result, so its attachments were dropped ("Could not add
 * attachment: no test is running" - 0 of 85 results of 06/12/2026 had them) while every test still paid for them.
 * Registered in META-INF/services/io.qameta.allure.listener.TestLifecycleListener.
 */
public class AllureEvidenceListener implements TestLifecycleListener {

    @Override
    public void beforeTestStop(TestResult result) {
        Status status = result.getStatus();
        if (status == Status.FAILED || status == Status.BROKEN) {
            AllureUtils.attachScreenshot("Screenshot - failure");
            AllureUtils.attachPageSource("Page source - failure");
            AllureUtils.stopRecording(ConfigReader.getBool("video.on.failure", true), "Video - failure");
            return;
        }
        if (status == Status.PASSED && ConfigReader.getBool("screenshot.on.pass", false)) {
            AllureUtils.attachScreenshot("Screenshot - pass");
        } else if (status == Status.SKIPPED) {
            AllureUtils.attachScreenshot("Screenshot - skip");
        }
        AllureUtils.stopRecording(false, null); // discard the recording of a passed / skipped test
    }
}
