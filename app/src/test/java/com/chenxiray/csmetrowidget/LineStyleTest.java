package com.chenxiray.csmetrowidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LineStyleTest {

    @Test
    public void useDarkTextForLightLines() {
        assertTrue(LineStyle.useDarkText("03"));
        assertTrue(LineStyle.useDarkText("05"));
        assertTrue(LineStyle.useDarkText("60"));
        assertFalse(LineStyle.useDarkText("01"));
        assertFalse(LineStyle.useDarkText("02"));
        assertFalse(LineStyle.useDarkText("04"));
        assertFalse(LineStyle.useDarkText("06"));
    }

    @Test
    public void textColorFollowsUseDarkText() {
        assertEquals(0xFF1B1D21, LineStyle.textColor("05"));
        assertEquals(0xFF1B1D21, LineStyle.textColor("03"));
        assertEquals(0xFF1B1D21, LineStyle.textColor("60"));
        assertEquals(0xFFFFFFFF, LineStyle.textColor("01"));
    }

    @Test
    public void badgeNames() {
        assertEquals("1号线", LineStyle.badge("01", "一号线"));
        assertEquals("5号线", LineStyle.badge("05", "五号线"));
        assertEquals("6号线", LineStyle.badge("06", "六号线"));
        assertEquals("磁浮快线", LineStyle.badge("60", "磁浮快线"));
        assertEquals("X线", LineStyle.badge("99", "X线"));
    }

    @Test
    public void bandDrawableMapping() {
        assertEquals(R.drawable.band_01, LineStyle.bandDrawable("01"));
        assertEquals(R.drawable.band_02, LineStyle.bandDrawable("02"));
        assertEquals(R.drawable.band_03, LineStyle.bandDrawable("03"));
        assertEquals(R.drawable.band_04, LineStyle.bandDrawable("04"));
        assertEquals(R.drawable.band_05, LineStyle.bandDrawable("05"));
        assertEquals(R.drawable.band_06, LineStyle.bandDrawable("06"));
        assertEquals(R.drawable.band_60, LineStyle.bandDrawable("60"));
        assertEquals(R.drawable.band_01, LineStyle.bandDrawable("99"));
        assertEquals(R.drawable.band_01, LineStyle.bandDrawable(null));
    }
}
