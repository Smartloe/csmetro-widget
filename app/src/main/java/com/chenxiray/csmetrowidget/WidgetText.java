package com.chenxiray.csmetrowidget;

/** 把「配置 + 缓存结果」转成小组件要显示的文案（纯 Java，可单测）。 */
public final class WidgetText {
    private WidgetText() {
    }

    public static final class Vm {
        public boolean configured;
        public String badge = "";
        public String station = "";
        public String direction = "";
        public String t1 = "";
        public String t2 = "";
        public String first = "";
        public String last = "";
        public String updated = "";
        public String refreshHint = "";
        public int textColor;
    }

    public static Vm build(WidgetConfig cfg, StoredResult r) {
        Vm vm = new Vm();
        if (cfg == null) {
            vm.configured = false;
            vm.station = "点按配置小组件";
            vm.textColor = 0xFFFFFFFF;
            return vm;
        }
        vm.configured = true;
        vm.badge = LineStyle.badge(cfg.lineCode, cfg.lineName);
        vm.station = cfg.stationName == null ? "" : cfg.stationName;
        vm.direction = "往 " + (cfg.terminusName == null ? "" : cfg.terminusName) + " →";
        vm.t1 = val(r == null ? null : r.firstArrivalTime);
        vm.t2 = val(r == null ? null : r.secondArrivalTime);
        vm.first = "首班 " + val(r == null ? null : r.firstMetroTime);
        vm.last = "末班 " + val(r == null ? null : r.lastMetroTime);
        vm.updated = footer(r);
        vm.refreshHint = "点按刷新 ↻";
        vm.textColor = LineStyle.textColor(cfg.lineCode);
        return vm;
    }

    private static String val(String s) {
        return s == null || s.isEmpty() ? "—" : s;
    }

    private static String footer(StoredResult r) {
        if (r == null) {
            return "尚未更新";
        }
        if (r.error != null) {
            String label = r.updatedLabel;
            if (label != null && !label.isEmpty()) {
                return "更新失败 " + label;
            }
            return "更新失败";
        }
        if (r.updatedLabel != null && !r.updatedLabel.isEmpty()) {
            return "更新于 " + r.updatedLabel;
        }
        return "尚未更新";
    }
}
