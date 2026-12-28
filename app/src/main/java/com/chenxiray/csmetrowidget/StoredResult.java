package com.chenxiray.csmetrowidget;

/** 某个小组件实例最近一次刷新后的缓存结果。 */
public class StoredResult {
    public String firstArrivalTime;
    public String secondArrivalTime;
    public String firstMetroTime;
    public String lastMetroTime;
    public String versionNo;
    public String updatedLabel;
    public String error;
    /** error 是否属于「非运营时段」（服务端提示今日运营已结束等）。 */
    public boolean outOfService;
    public long updatedAtMs;
    /** 结果对应的配置指纹（stationCode + direction），用于识别改配置后残留的旧结果。 */
    public String stationCode;
    public int direction;
}
