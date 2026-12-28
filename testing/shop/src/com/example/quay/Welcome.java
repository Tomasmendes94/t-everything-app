package com.example.quay;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

/** Shows what came in, for the test to read. */
public class Welcome extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView text = new TextView(this);
        text.setText(getIntent().getStringExtra("text"));
        text.setTextSize(20);
        text.setPadding(48, 300, 48, 48);
        setContentView(text);
    }
}
