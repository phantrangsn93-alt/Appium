package vn.bsc.automation.screens;

import io.qameta.allure.Step;
import org.openqa.selenium.By;
import vn.bsc.automation.core.base.BaseScreen;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.WaitUtils;

import java.time.Duration;

/**
 * Menu > "Chứng chỉ quỹ" (CCQ module, surveyed 25/11/2026): "Gợi ý cho bạn", "Khẩu vị: ...", "Danh sách Chứng chỉ
 * quỹ  N quỹ", fund-type chips (Quỹ cổ phiếu / trái phiếu / cân bằng) and its own bottom bar.
 */
public class FundCertificateScreen extends BaseScreen {

    /** One fund-type list: the "Danh sách Chứng chỉ quỹ  N quỹ" line and whether it shows the empty message. */
    public record FundList(String countLine, boolean empty) {
    }

    @Override
    protected By anchor() {
        return Locators.descStartsWith("Gợi ý cho bạn");
    }

    /** Opens a fund-type chip and reads its list (waits for the list to load). */
    @Step("Chứng chỉ quỹ - {type}")
    public FundList openFundType(String type) {
        UiNode.snapshot(driver().getPageSource()).stream().filter(n -> n.desc().startsWith(type)).findFirst()
                .ifPresent(GestureUtils::tap);
        WaitUtils.pause(Duration.ofSeconds(3)); // list loads
        String count = screenLines().stream().filter(l -> l.startsWith("Danh sách Chứng chỉ quỹ")).findFirst().orElse("");
        boolean empty = screenLines().stream().anyMatch(l -> l.startsWith("Không tìm thấy chứng chỉ quỹ"));
        return new FundList(count, empty);
    }
}
