package com.chenxiray.csmetrowidget;

/** 线路颜色/徽章/文字颜色映射（H5 配色）。 */
public final class LineStyle {
    private LineStyle() {
    }

    public static int bandDrawable(String lineCode) {
        if (lineCode == null) {
            return R.drawable.band_01;
        }
        switch (lineCode) {
            case "02":
                return R.drawable.band_02;
            case "03":
                return R.drawable.band_03;
            case "04":
                return R.drawable.band_04;
            case "05":
                return R.drawable.band_05;
            case "06":
                return R.drawable.band_06;
            case "60":
                return R.drawable.band_60;
            case "01":
            default:
                return R.drawable.band_01;
        }
    }

    /** 浅色顶栏（3/5 号线与磁浮快线）用深色文字保证对比度。 */
    public static boolean useDarkText(String lineCode) {
        return "03".equals(lineCode) || "05".equals(lineCode) || "60".equals(lineCode);
    }

    public static int textColor(String lineCode) {
        return useDarkText(lineCode) ? 0xFF1B1D21 : 0xFFFFFFFF;
    }

    public static String badge(String lineCode, String lineName) {
        if (lineCode != null) {
            switch (lineCode) {
                case "01":
                    return "1号线";
                case "02":
                    return "2号线";
                case "03":
                    return "3号线";
                case "04":
                    return "4号线";
                case "05":
                    return "5号线";
                case "06":
                    return "6号线";
                case "60":
                    return "磁浮快线";
                default:
                    break;
            }
        }
        return lineName == null ? "" : lineName;
    }
}
