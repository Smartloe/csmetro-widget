package com.chenxiray.csmetrowidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UpdaterTest {

    private static final String SAMPLE = "{\"tag_name\":\"v1.0.12\",\"body\":\"versionCode=1012\\n自动构建\","
            + "\"assets\":[{\"name\":\"checksums.txt\",\"browser_download_url\":\"https://x/c.txt\"},"
            + "{\"name\":\"csmetro-widget-v1.0.12.apk\",\"browser_download_url\":\"https://x/app.apk\"}]}";

    @Test
    public void parsesLatestRelease() {
        Updater.ReleaseInfo info = Updater.parseLatest(SAMPLE);
        assertEquals(1012, info.versionCode);
        assertEquals("1.0.12", info.versionName);
        assertEquals("https://x/app.apk", info.apkUrl);
    }

    @Test
    public void rejectsIncompleteRelease() {
        assertNull(Updater.parseLatest("{\"message\":\"API rate limit exceeded\"}"));
        assertNull(Updater.parseLatest("{\"tag_name\":\"v1.0.3\",\"assets\":[]}"));
        assertNull(Updater.parseLatest("not json"));
    }

    @Test
    public void latestReleaseUrlUsesRepoConstant() {
        assertTrue(Updater.LATEST_RELEASE_URL.endsWith("/Smartloe/csmetro-widget/releases/latest"));
    }
}
