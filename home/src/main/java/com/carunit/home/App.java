package com.carunit.home;

import android.app.Application;
import android.content.Context;

import com.carunit.shared.Crash;
import com.carunit.shared.Report;

/** Starts the crash keeper, and tells the report what the launcher is doing. */
public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        Crash.watch(this);
        Report.live = new Report.Live() {
            @Override
            public void state(Context c, StringBuilder b) {
                Diag.state(c, b);
            }
        };
    }
}
