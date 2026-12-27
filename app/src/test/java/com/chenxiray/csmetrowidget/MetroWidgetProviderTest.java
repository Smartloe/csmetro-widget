package com.chenxiray.csmetrowidget;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MetroWidgetProviderTest {

    @Test
    public void invalidRequestedIdTargetsAllLiveWidgets() {
        int[] live = {7, 8};
        assertArrayEquals(live, MetroWidgetProvider.resolveTargets(
                android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID, live));
    }

    @Test
    public void liveRequestedIdTargetsOnlyItself() {
        assertArrayEquals(new int[]{8}, MetroWidgetProvider.resolveTargets(8, new int[]{7, 8}));
    }

    @Test
    public void staleRequestedIdTargetsNothing() {
        assertEquals(0, MetroWidgetProvider.resolveTargets(9, new int[]{7, 8}).length);
    }

    @Test
    public void noLiveWidgetsTargetsNothing() {
        assertEquals(0, MetroWidgetProvider.resolveTargets(
                android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID, new int[]{}).length);
        assertEquals(0, MetroWidgetProvider.resolveTargets(7, null).length);
    }
}
