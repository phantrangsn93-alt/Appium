package vn.bsc.automation.core.config;

import io.github.cdimascio.dotenv.Dotenv;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Central configuration access.
 * <p>
 * Resolution order (highest priority first):
 * <ol>
 *     <li>JVM system property: {@code -Ddevice.udid=xxx}</li>
 *     <li>OS environment variable or {@code .env} file: {@code DEVICE_UDID=xxx}</li>
 *     <li>{@code config/config-<env>.properties}</li>
 *     <li>{@code config/config.properties}</li>
 * </ol>
 * Secrets (password, token...) must only live in .env / CI secret store - never in properties files.
 */
public final class ConfigReader {

    private static final Properties PROPS = new Properties();
    private static final Dotenv DOTENV = Dotenv.configure().ignoreIfMissing().ignoreIfMalformed().load();

    static {
        load("config/config.properties", true);
        String env = get("env", "sit");
        load("config/config-" + env + ".properties", false);
    }

    private ConfigReader() {
    }

    private static void load(String resource, boolean required) {
        try (InputStream in = ConfigReader.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                if (required) {
                    throw new IllegalStateException("Missing config resource: " + resource);
                }
                return;
            }
            Properties p = new Properties();
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            PROPS.putAll(p);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + resource, e);
        }
    }

    /** device.udid -> DEVICE_UDID */
    private static String envKey(String key) {
        return key.toUpperCase().replace('.', '_').replace('-', '_');
    }

    /**
     * Active account profile (e.g. {@code broker}) or null. With a profile, every key is first looked up as
     * {@code <profile>.<key>} (env {@code BROKER_SUBACCOUNT_COSO}...), then as the plain key.
     * Set for the whole run: {@code -Daccount.profile=broker}, or by a test class via {@link #setProfile}.
     */
    private static volatile String profile = resolve("account.profile");
    /** Profile given for the whole run (-Daccount.profile), restored for test classes that declare none. */
    private static final String RUN_PROFILE = profile;

    public static String runProfile() {
        return RUN_PROFILE;
    }

    public static void setProfile(String name) {
        profile = isBlank(name) ? null : name.trim();
    }

    public static String profile() {
        return profile;
    }

    public static String get(String key, String defaultValue) {
        String p = profile;
        if (p != null && !key.startsWith(p + ".")) {
            String v = resolve(p + "." + key);
            if (v != null) {
                return v;
            }
        }
        String v = resolve(key);
        return v == null ? defaultValue : v;
    }

    /** Exact key, without the profile overlay (null when blank). */
    public static String getOwn(String key) {
        return resolve(key);
    }

    /** -D property > env / .env > properties; null when blank everywhere. */
    private static String resolve(String key) {
        String v = System.getProperty(key);
        if (isBlank(v)) {
            v = DOTENV.get(envKey(key), null); // Dotenv also falls back to System.getenv
        }
        if (isBlank(v)) {
            v = PROPS.getProperty(key);
        }
        return isBlank(v) ? null : v.trim();
    }

    public static String get(String key) {
        return get(key, null);
    }

    public static String getRequired(String key) {
        String v = get(key);
        if (isBlank(v)) {
            String hint = profile == null || key.startsWith(profile + ".") ? ""
                    : " (or " + envKey(profile + "." + key) + " for profile '" + profile + "')";
            throw new IllegalStateException("Required config '" + key + "' (env: " + envKey(key)
                    + ")" + hint + " is not set. Fill it in .env or pass -D" + key + "=...");
        }
        return v;
    }

    public static int getInt(String key, int defaultValue) {
        String v = get(key);
        return isBlank(v) ? defaultValue : Integer.parseInt(v);
    }

    public static boolean getBool(String key, boolean defaultValue) {
        String v = get(key);
        return isBlank(v) ? defaultValue : Boolean.parseBoolean(v);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
