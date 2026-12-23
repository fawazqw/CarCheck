package com.carunit.cams;

import com.carunit.shared.Events;
import android.app.Activity;
import android.os.Bundle;

/**
 * A screen with nothing in it, opened by the launcher when the unit has closed this app. The
 * unit's power manager closes it when the car is switched off and then refuses to start it from
 * the launcher (no binding, no service, no boot word); opening a screen is what a tap on the
 * app's icon does, and that it allows. It starts the location service and closes at once.
 */
public class WakeActivity extends Activity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Events.add(this, "الواجهة فتحتني بشاشة مخفية (كنت مقفول)");
        Tracker.start(this);
        finish();
        overridePendingTransition(0, 0);
    }
}
