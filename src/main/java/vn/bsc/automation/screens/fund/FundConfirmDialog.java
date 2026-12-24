package vn.bsc.automation.screens.fund;

import io.qameta.allure.Step;
import org.openqa.selenium.By;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.ManualInput;
import vn.bsc.automation.core.utils.WaitUtils;

import java.time.Duration;
import java.util.Optional;

/**
 * Confirmation sheet of a CCQ order (16/12/2026): "XÁC NHẬN LỆNH MUA" - Tài khoản, Ngày giao dịch, Số tiền đầu tư,
 * SL mua dự kiến, Phí mua dự kiến, PT thanh toán, "Đã xác thực" (Smart OTP already verified), "Xác nhận lệnh mua".
 * The order is sent only by {@link #confirm()}.
 */
public class FundConfirmDialog extends FundScreen {

    @Override
    protected By anchor() {
        return Locators.descStartsWith("XÁC NHẬN");
    }

    public String title() {
        return nodeStartingWith("XÁC NHẬN").map(FundScreen::firstLine).orElse("");
    }

    public Optional<String> value(String label) {
        return columnValue(label);
    }

    public Optional<String> account() {
        return value("Tài khoản");
    }

    public Optional<String> amount() {
        return value("Số tiền đầu tư");
    }

    public Optional<String> payment() {
        return value("PT thanh toán");
    }

    public Optional<String> estimatedUnits() {
        return value("SL mua dự kiến");
    }

    public boolean verified() {
        return nodeByFirstLine("Đã xác thực").isPresent();
    }

    /** Taps the confirm button ("Xác nhận lệnh mua" / "Xác nhận ..."). Smart OTP not verified: the tester types it. */
    @Step("Xác nhận lệnh")
    public FundOrderResult confirm() {
        if (!verified()) {
            ManualInput.waitForUser("Nhập Smart OTP trên điện thoại cho lệnh CCQ (đến khi hiện \"Đã xác thực\")",
                    this::verified);
        }
        tapNode(waitNode(n -> firstLine(n).startsWith("Xác nhận") && n.y() > pt(500), LOAD, "nút Xác nhận"));
        return new FundOrderResult().waitForOutcome();
    }

    /** Closes the sheet WITHOUT sending (tap the dimmed area above it). */
    public void dismiss() {
        nodeStartingWith("XÁC NHẬN").ifPresent(t -> vn.bsc.automation.core.utils.GestureUtils.tap(t.centerX(), pt(150)));
        WaitUtils.condition(() -> !isDisplayed(Duration.ofMillis(300)), Duration.ofSeconds(5));
    }
}
