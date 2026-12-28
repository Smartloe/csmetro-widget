package com.chenxiray.csmetrowidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UpdaterTest {

    @Test
    public void parsesLatestReleaseLocation() {
        Updater.ReleaseInfo info = Updater.parseLatestLocation(
                "https://github.com/Smartloe/csmetro-widget/releases/tag/v1.0.12");
        assertEquals(1012, info.versionCode);
        assertEquals("1.0.12", info.versionName);
        assertEquals("https://github.com/Smartloe/csmetro-widget/releases/download/v1.0.12/csmetro-widget-v1.0.12.apk",
                info.apkUrl);
    }

    @Test
    public void rejectsIncompleteReleaseLocation() {
        assertNull(Updater.parseLatestLocation(null));
        assertNull(Updater.parseLatestLocation("https://github.com/Smartloe/csmetro-widget/releases/latest"));
        assertNull(Updater.parseLatestLocation("https://github.com/Smartloe/csmetro-widget/releases/tag/nightly"));
        assertNull(Updater.parseLatestLocation("not a url"));
    }

    @Test
    public void latestReleaseUrlUsesRepoConstant() {
        assertEquals("https://github.com/Smartloe/csmetro-widget/releases/latest",
                Updater.LATEST_RELEASE_URL);
    }
}
