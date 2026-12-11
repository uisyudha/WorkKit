package com.workkit.workbench;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(WorkKitNativePlugin.class);
        super.onCreate(savedInstanceState);
    }
}
