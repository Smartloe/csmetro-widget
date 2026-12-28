package com.chenxiray.csmetrowidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WidgetTextTest {

    private static WidgetConfig cfg(String lineCode, String lineName, String station, String terminus, int direction) {
        WidgetConfig c = new WidgetConfig();
        c.lineCode = lineCode;
        c.lineName = lineName;
        c.stationCode = "0101";
        c.stationName = station;
        c.terminusName = terminus;
        c.direction = direction;
        return c;
    }

    private static StoredResult ok() {
        StoredResult r = new StoredResult();
        r.firstArrivalTime = "10:31";
        r.secondArrivalTime = "10:38";
        r.firstMetroTime = "06:29";
        r.lastMetroTime = "22:59";
        r.versionNo = "01-WEEKEND-20260923-01";
        r.updatedLabel = "10:31";
        r.updatedAtMs = 1L;
        r.error = null;
        return r;
    }

    @Test
    public void nullConfigShowsPlaceholder() {
        WidgetText.Vm vm = WidgetText.build(null, null);
        assertFalse(vm.configured);
        assertEquals("点按配置小组件", vm.station);
        assertEquals("", vm.badge);
        assertEquals(0xFFFFFFFF, vm.textColor);
    }

    @Test
    public void normalResultFillsAllTexts() {
        WidgetText.Vm vm = WidgetText.build(
                cfg("01", "一号线", "尚双塘", "金盆丘/铜官窑巴士站", 0), ok());
        assertTrue(vm.configured);
        assertEquals("10:31", vm.t1);
        assertEquals("10:38", vm.t2);
        assertEquals("首班 06:29", vm.first);
        assertEquals("末班 22:59", vm.last);
        assertEquals("更新于 10:31", vm.updated);
        assertEquals("往 金盆丘/铜官窑巴士站 →", vm.direction);
        assertEquals("尚双塘", vm.station);
        assertEquals("1号线", vm.badge);
        assertEquals("点按刷新 ↻", vm.refreshHint);
        assertEquals("到站预测时间仅供参考，请以列车实际到站时间为准", vm.tips);
        assertEquals(0xFFFFFFFF, vm.textColor);
    }

    @Test
    public void errorKeepsCachedArrivals() {
        StoredResult r = ok();
        r.error = "网络异常";
        r.updatedLabel = "10:39";
        WidgetText.Vm vm = WidgetText.build(cfg("01", "一号线", "尚双塘", "金盆丘/铜官窑巴士站", 0), r);
        assertEquals("10:31", vm.t1);
        assertEquals("10:38", vm.t2);
        assertEquals("首班 06:29", vm.first);
        assertEquals("更新失败 10:39", vm.updated);
        assertTrue(vm.showArrivalLabels);
        assertFalse(vm.outOfService);
    }

    @Test
    public void errorWithoutLabelHasNoTrailingSpace() {
        StoredResult r = new StoredResult();
        r.error = "timeout";
        WidgetText.Vm vm = WidgetText.build(cfg("01", "一号线", "尚双塘", "金盆丘", 0), r);
        assertEquals("更新失败", vm.updated);
    }

    @Test
    public void emptyResultShowsDashes() {
        WidgetText.Vm vm = WidgetText.build(cfg("01", "一号线", "尚双塘", "金盆丘", 0), new StoredResult());
        assertEquals("—", vm.t1);
        assertEquals("—", vm.t2);
        assertEquals("首班 —", vm.first);
        assertEquals("末班 —", vm.last);
        assertEquals("尚未更新", vm.updated);
    }

    @Test
    public void nullResultShowsDashes() {
        WidgetText.Vm vm = WidgetText.build(cfg("01", "一号线", "尚双塘", "金盆丘", 0), null);
        assertEquals("—", vm.t1);
        assertEquals("—", vm.t2);
        assertEquals("尚未更新", vm.updated);
    }

    @Test
    public void lightLineUsesDarkText() {
        WidgetText.Vm vm = WidgetText.build(cfg("05", "五号线", "万家丽广场", "水渡河", 0), ok());
        assertEquals(0xFF1B1D21, vm.textColor);
        assertEquals("5号线", vm.badge);
    }

    @Test
    public void mismatchedResultFingerprintIsIgnored() {
        StoredResult r = ok();
        r.stationCode = "0114";
        r.direction = 0;
        WidgetText.Vm vm = WidgetText.build(cfg("01", "一号线", "尚双塘", "金盆丘/铜官窑巴士站", 0), r);
        assertEquals("—", vm.t1);
        assertEquals("—", vm.t2);
        assertEquals("尚未更新", vm.updated);
    }

    @Test
    public void mismatchedDirectionIsIgnored() {
        StoredResult r = ok();
        r.stationCode = "0101";
        r.direction = 1;
        WidgetText.Vm vm = WidgetText.build(cfg("01", "一号线", "尚双塘", "金盆丘/铜官窑巴士站", 0), r);
        assertEquals("—", vm.t1);
        assertEquals("尚未更新", vm.updated);
    }

    @Test
    public void matchingFingerprintIsUsed() {
        StoredResult r = ok();
        r.stationCode = "0101";
        r.direction = 0;
        WidgetText.Vm vm = WidgetText.build(cfg("01", "一号线", "尚双塘", "金盆丘/铜官窑巴士站", 0), r);
        assertEquals("10:31", vm.t1);
        assertEquals("更新于 10:31", vm.updated);
    }

    @Test
    public void outOfServiceShowsPromptAndUpdateTime() {
        StoredResult r = ok();
        r.error = "今日运营已结束";
        r.outOfService = true;
        r.updatedLabel = "23:28";
        WidgetText.Vm vm = WidgetText.build(cfg("05", "五号线", "板塘冲", "水渡河", 0), r);
        assertTrue(vm.outOfService);
        assertFalse(vm.showArrivalLabels);
        assertEquals("当前不在运营时间段", vm.t1);
        assertEquals("", vm.t2);
        assertEquals("更新于 23:28", vm.updated);
        assertEquals("首班 06:29", vm.first);
        assertEquals("末班 22:59", vm.last);
    }

    @Test
    public void outOfServiceWithoutLabelFooter() {
        StoredResult r = new StoredResult();
        r.error = "今日运营已结束";
        r.outOfService = true;
        WidgetText.Vm vm = WidgetText.build(cfg("01", "一号线", "尚双塘", "金盆丘", 0), r);
        assertEquals("尚未更新", vm.updated);
    }
}
