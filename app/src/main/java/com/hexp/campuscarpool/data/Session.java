package com.hexp.campuscarpool.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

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

    public Set<String> favoritePlaces() {
        return preferences.getStringSet("favorite_places_" + active(), Collections.emptySet());
    }

    public void toggleFavoritePlace(String placeId) {
        Set<String> updated = new HashSet<>(favoritePlaces());
        if (!updated.add(placeId)) updated.remove(placeId);
        preferences.edit().putStringSet("favorite_places_" + active(), updated).apply();
    }

    public String profileTheme() {
        return preferences.getString("profile_theme_" + active(), "");
    }

    public void setProfileTheme(String theme) {
        preferences.edit().putString("profile_theme_" + active(), theme).apply();
    }

    public String displayNameFor(String account) {
        if (!"demo_a".equals(account) && !"demo_b".equals(account)) return displayName(account);
        return preferences.getString("nickname_" + account, displayName(account));
    }

    public void setNickname(String nickname) {
        preferences.edit().putString("nickname_" + active(), nickname).apply();
    }

    public static String displayName(String userId) {
        if ("demo_a".equals(userId)) return "同学 A";
        if ("demo_b".equals(userId)) return "同学 B";
        return userId;
    }
}
