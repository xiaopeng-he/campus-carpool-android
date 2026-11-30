package com.hexp.campuscarpool.data;

import android.content.Context;
import android.content.SharedPreferences;

public final class Session {
    private static final String ACTIVE = "active_account";
    public static final String DEMO_PASSWORD = "campus123";
    private final SharedPreferences preferences;

    public Session(Context context) {
        preferences = context.getSharedPreferences("demo_session", Context.MODE_PRIVATE);
    }

    public String active() {
        return preferences.getString(ACTIVE, null);
    }

    public boolean signIn(String user, String password) {
        String account = user.trim();
        if (!("demo_a".equals(account) || "demo_b".equals(account)) || !DEMO_PASSWORD.equals(password)) {
            return false;
        }
        preferences.edit().putString(ACTIVE, account).apply();
        return true;
    }

    public void signOut() {
        preferences.edit().remove(ACTIVE).apply();
    }

    public static String displayName(String userId) {
        if ("demo_a".equals(userId)) return "同学 A";
        if ("demo_b".equals(userId)) return "同学 B";
        return userId;
    }
}
