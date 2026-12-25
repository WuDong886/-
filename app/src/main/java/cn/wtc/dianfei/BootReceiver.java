package cn.wtc.dianfei;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restores the electricity widget's periodic alarm after reboot or an app upgrade. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Widget.schedule(context.getApplicationContext());
    }
}
