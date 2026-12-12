package vn.bsc.automation.listeners;

import org.testng.IAnnotationTransformer;
import org.testng.annotations.ITestAnnotation;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

/**
 * Applies {@link RetryAnalyzer} to every test without annotating each method - EXCEPT tests that act for real:
 * a retry after a failed check could place a second real order or move money twice (06/12/2026: "Retrying
 * placeOrder" on production). Never retried: groups {@code real-order}, {@code manual-input}, and
 * {@code real-transaction} unless the test is also {@code readonly}.
 */
public class RetryTransformer implements IAnnotationTransformer {

    @Override
    @SuppressWarnings("rawtypes")
    public void transform(ITestAnnotation annotation, Class testClass, Constructor testConstructor, Method testMethod) {
        if (!actsForReal(annotation.getGroups())) {
            annotation.setRetryAnalyzer(RetryAnalyzer.class);
        }
    }

    public static boolean actsForReal(String[] groups) {
        List<String> g = groups == null ? List.of() : Arrays.asList(groups);
        return g.contains("real-order") || g.contains("manual-input")
                || (g.contains("real-transaction") && !g.contains("readonly"));
    }
}
