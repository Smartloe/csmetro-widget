package com.chenxiray.csmetrowidget;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView tv = new TextView(this);
        tv.setText("长沙地铁到站");
        tv.setGravity(Gravity.CENTER);
        setContentView(tv);
    }
}
