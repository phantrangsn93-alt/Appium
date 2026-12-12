package vn.bsc.automation.unit;

import org.testng.annotations.Test;
import vn.bsc.automation.listeners.RetryTransformer;

import static org.assertj.core.api.Assertions.assertThat;

/** Tests that place real orders / move money / wait for a PIN must never be retried (a retry would act twice). */
public class RetryPolicyTest {

    @Test(groups = "unit")
    public void realActionsAreNotRetried() {
        assertThat(RetryTransformer.actsForReal(new String[]{"excel", "order", "real-order", "manual-input"})).isTrue();
        assertThat(RetryTransformer.actsForReal(new String[]{"menu", "real-transaction"})).isTrue();
        assertThat(RetryTransformer.actsForReal(new String[]{"excel", "manual-input"})).isTrue();
        assertThat(RetryTransformer.actsForReal(new String[]{"real-transaction"})).isTrue();
    }

    @Test(groups = "unit")
    public void readOnlyTestsAreRetried() {
        assertThat(RetryTransformer.actsForReal(new String[]{"real-transaction", "readonly"})).isFalse();
        assertThat(RetryTransformer.actsForReal(new String[]{"regression", "readonly"})).isFalse();
        assertThat(RetryTransformer.actsForReal(new String[]{"smoke", "regression"})).isFalse();
        assertThat(RetryTransformer.actsForReal(null)).isFalse();
    }
}
