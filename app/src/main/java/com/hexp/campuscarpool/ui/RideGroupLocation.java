package com.hexp.campuscarpool.ui;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;

import androidx.core.location.LocationManagerCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Foreground one-shot location obtained only when the group member requests a preview. */
final class RideGroupLocation {
    record Fix(double latitude, double longitude, Float accuracyMeters) {}

    private static final long TIMEOUT_MS = 12_000L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<CancellationSignal> active = new ArrayList<>();
    private final Runnable timeout = () -> finish(null);
    private Consumer<Fix> callback;
    private int remaining;

    static boolean hasPermission(Context app) {
        return hasFine(app) || app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private static boolean hasFine(Context app) {
        return app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission") // Checked immediately below, and still guarded against revocation.
    void start(Context app, Consumer<Fix> result) {
        cancel();
        callback = result;
        LocationManager manager = app.getSystemService(LocationManager.class);
        if (!hasPermission(app) || manager == null || !manager.isLocationEnabled()) {
            finish(null);
            return;
        }
        List<String> providers = new ArrayList<>();
        if (hasFine(app) && manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            providers.add(LocationManager.GPS_PROVIDER);
        }
        if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            providers.add(LocationManager.NETWORK_PROVIDER);
        }
        remaining = providers.size();
        if (remaining == 0) {
            finish(null);
            return;
        }
        handler.postDelayed(timeout, TIMEOUT_MS);
        for (String provider : providers) {
            CancellationSignal signal = new CancellationSignal();
            active.add(signal);
            try {
                LocationManagerCompat.getCurrentLocation(manager, provider, signal,
                        action -> handler.post(action), location -> {
                            if (!signal.isCanceled()) received(location);
                        });
            } catch (IllegalArgumentException | SecurityException failure) {
                handler.post(() -> {
                    if (!signal.isCanceled()) received(null);
                });
            }
        }
    }

    private void received(Location location) {
        if (callback == null) return;
        if (location != null) {
            finish(new Fix(location.getLatitude(), location.getLongitude(),
                    location.hasAccuracy() ? location.getAccuracy() : null));
        } else if (--remaining <= 0) {
            finish(null);
        }
    }

    void cancel() {
        callback = null;
        handler.removeCallbacks(timeout);
        for (CancellationSignal signal : active) signal.cancel();
        active.clear();
    }

    private void finish(Fix fix) {
        Consumer<Fix> result = callback;
        cancel();
        if (result != null) result.accept(fix);
    }
}
