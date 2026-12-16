package vn.bsc.automation.unit;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.config.ConfigReader;
import vn.bsc.automation.data.SubAccount;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Broker (Môi giới) profile: broker.* keys win, broker credentials never fall back to the customer's. */
public class BrokerProfileTest {

    private static final String[] KEYS = {"bsc.username", "bsc.password", "broker.username", "broker.password",
        "broker.order.pin", "bsc.order.pin", "subaccount.coso", "broker.subaccount.coso", "credentials.disabled"};

    @AfterMethod(alwaysRun = true)
    public void reset() {
        ConfigReader.setProfile(null);
        for (String k : KEYS) {
            System.clearProperty(k);
        }
    }

    @Test(groups = "unit")
    public void brokerKeysOverrideCommonKeys() {
        System.setProperty("subaccount.coso", "Thường");
        System.setProperty("broker.subaccount.coso", "Thường_KH");
        assertThat(SubAccount.CO_SO.accountName()).isEqualTo("Thường");
        ConfigReader.setProfile(AppConfig.PROFILE_BROKER);
        assertThat(AppConfig.isBroker()).isTrue();
        assertThat(SubAccount.CO_SO.accountName()).isEqualTo("Thường_KH");
        System.clearProperty("broker.subaccount.coso");
        assertThat(SubAccount.CO_SO.accountName()).as("falls back to the common key").isEqualTo("Thường");
    }

    @Test(groups = "unit")
    public void brokerUsesItsOwnCredentials() {
        System.setProperty("credentials.disabled", "false");
        System.setProperty("bsc.username", "002C000001");
        System.setProperty("bsc.password", "kh");
        System.setProperty("bsc.order.pin", "111111");
        System.setProperty("broker.username", "MG0001");
        System.setProperty("broker.password", "mg");
        System.setProperty("broker.order.pin", "222222");

        assertThat(AppConfig.username()).isEqualTo("002C000001");
        ConfigReader.setProfile(AppConfig.PROFILE_BROKER);
        assertThat(AppConfig.username()).isEqualTo("MG0001");
        assertThat(AppConfig.password()).isEqualTo("mg");
        assertThat(AppConfig.orderPin()).isEqualTo("222222");
    }

    @Test(groups = "unit")
    public void brokerNeverFallsBackToCustomerAccount() {
        System.setProperty("credentials.disabled", "false");
        System.setProperty("bsc.username", "002C000001");
        System.setProperty("bsc.password", "kh");
        System.setProperty("bsc.order.pin", "111111");
        ConfigReader.setProfile(AppConfig.PROFILE_BROKER);

        assertThat(AppConfig.hasCredentials()).as("no broker account -> tester types it").isFalse();
        assertThat(AppConfig.orderPin()).as("no broker PIN -> tester types it").isNull();
        assertThatThrownBy(AppConfig::username).hasMessageContaining("broker.username");
    }

    @Test(groups = "unit")
    public void brokerRealOrdersAreOffByDefault() {
        ConfigReader.setProfile(AppConfig.PROFILE_BROKER);
        if (System.getProperty("broker.order.submit.enabled") == null) {
            assertThat(AppConfig.orderSubmitEnabled()).isFalse();
        }
        assertThat(AppConfig.retryMaxCount()).isZero();
    }
}
