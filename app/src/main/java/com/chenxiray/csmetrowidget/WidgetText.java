package com.chenxiray.csmetrowidget;

/** 把「配置 + 缓存结果」转成小组件要显示的文案（纯 Java，可单测）。 */
public final class WidgetText {
    public static final String TIPS = "到站预测时间仅供参考，请以列车实际到站时间为准";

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
        public String tips = "";
        public int textColor;
        /** 非运营时段：主区域显示提示语，隐藏到站标签与第 2 班。 */
        public boolean outOfService;
        public boolean showArrivalLabels = true;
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
        if (r != null && r.stationCode != null
                && (!r.stationCode.equals(cfg.stationCode) || r.direction != cfg.direction)) {
            // 缓存结果属于旧配置（改了站点/方向），不能拿旧到站时间冒充新站数据
            r = null;
        }
        vm.badge = LineStyle.badge(cfg.lineCode, cfg.lineName);
        vm.station = cfg.stationName == null ? "" : cfg.stationName;
        vm.direction = "往 " + (cfg.terminusName == null ? "" : cfg.terminusName) + " →";
        boolean oos = r != null && r.outOfService;
        vm.outOfService = oos;
        if (oos) {
            vm.showArrivalLabels = false;
            vm.t1 = "当前不在运营时间段";
            vm.t2 = "";
        } else {
            vm.t1 = val(r == null ? null : r.firstArrivalTime);
            vm.t2 = val(r == null ? null : r.secondArrivalTime);
        }
        vm.first = "首班 " + val(r == null ? null : r.firstMetroTime);
        vm.last = "末班 " + val(r == null ? null : r.lastMetroTime);
        vm.updated = footer(r);
        vm.refreshHint = "点按刷新 ↻";
        vm.tips = TIPS;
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
        if (r.outOfService) {
            String label = r.updatedLabel;
            if (label != null && !label.isEmpty()) {
                return "更新于 " + label;
            }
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
