package com.hexp.campuscarpool.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.util.Log;

import com.hexp.campuscarpool.BuildConfig;
import com.hexp.campuscarpool.data.CarpoolStore;
import com.hexp.campuscarpool.data.SharedCarpoolService;
import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.RuleViolation;

import java.time.Clock;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;

abstract class BaseActivity extends Activity {
    private static final ExecutorService DATABASE = Executors.newSingleThreadExecutor();
    private static CarpoolStore store;
    protected Session session;

    @Override protected void attachBaseContext(Context base) {
        Configuration chinese = new Configuration(base.getResources().getConfiguration());
        chinese.setLocale(Locale.SIMPLIFIED_CHINESE);
        super.attachBaseContext(base.createConfigurationContext(chinese));
    }

    @Override protected void onCreate(Bundle previous) {
        super.onCreate(previous);
        session = new Session(this);
        if (store == null) store = new CarpoolStore(this, "campus-carpool.db");
    }

    final boolean requireSession() {
        if (session.active() != null) return true;
        replaceTask(LoginActivity.class);
        return false;
    }

    final void replaceTask(Class<? extends Activity> page) {
        startActivity(new Intent(this, page)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }

    final boolean sharedDemo() {
        return !BuildConfig.SHARED_CARPOOL_URL.isEmpty();
    }

    final <T> void query(Function<CarpoolService, T> task, Consumer<T> complete, Consumer<String> error) {
        String account = session.active();
        DATABASE.execute(() -> {
            try {
                Clock clock = Clock.systemUTC();
                CarpoolService service = sharedDemo()
                        ? new SharedCarpoolService(store, account, clock)
                        : new CarpoolService(store, account, clock);
                T result = task.apply(service);
                deliver(account, () -> complete.accept(result));
            } catch (RuleViolation rejected) {
                deliver(account, () -> error.accept(rejected.getMessage()));
            } catch (RuntimeException failure) {
                Log.e("CampusCarpool", "Could not process local data", failure);
                deliver(account, () -> error.accept("暂时无法读写本地数据，请重试。"));
            }
        });
    }

    private void deliver(String account, Runnable result) {
        runOnUiThread(() -> {
            if (!isDestroyed() && !isFinishing() && Objects.equals(account, session.active())) {
                result.run();
            }
        });
    }

    final void message(String text) {
        new AlertDialog.Builder(this).setMessage(text).setPositiveButton("知道了", null).show();
    }

    final void openDetail(String screen, long id) {
        startActivity(DetailActivity.request(this, screen, id, null));
    }

    final void openPlace(String screen, String placeId) {
        startActivity(DetailActivity.request(this, screen, 0, placeId));
    }
}
