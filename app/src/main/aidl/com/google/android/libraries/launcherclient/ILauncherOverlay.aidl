package com.google.android.libraries.launcherclient;

import android.os.Bundle;
import android.view.WindowManager.LayoutParams;
import com.google.android.libraries.launcherclient.ILauncherOverlayCallback;

/** Spoken by the Google app and by free feed apps. Package, method order and types must not change. */
interface ILauncherOverlay {
    oneway void startScroll();
    oneway void onScroll(in float progress);
    oneway void endScroll();
    oneway void windowAttached(in LayoutParams params, in ILauncherOverlayCallback callback, in int flags);
    oneway void windowDetached(in boolean changingConfiguration);
    oneway void closeOverlay(in int flags);
    oneway void onPause();
    oneway void onResume();
    oneway void openOverlay(in int flags);
    oneway void requestVoiceDetection(in boolean start);
    String getVoiceSearchLanguage();
    boolean isVoiceDetectionRunning();
    boolean hasOverlayContent();
    oneway void windowAttached2(in Bundle bundle, in ILauncherOverlayCallback callback);
    oneway void unusedMethod();
    oneway void setActivityState(in int flags);
    boolean startSearch(in byte[] data, in Bundle bundle);
}
