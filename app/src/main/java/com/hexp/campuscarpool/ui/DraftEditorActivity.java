package com.hexp.campuscarpool.ui;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import java.util.Map;

/** One private draft per account and editor entry point. Only an explicit save writes a draft. */
abstract class DraftEditorActivity extends BaseActivity {
    protected boolean saving;
    private SharedPreferences draft;
    private int[] fields;
    private AlertDialog prompt;

    protected final void prepareDraft(String kind, int... fields) {
        this.fields = fields;
        draft = getSharedPreferences("draft_v1_" + session.active() + "_" + kind, MODE_PRIVATE);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::requestExit);
        }
    }

    // Android restores the view hierarchy itself on recreation. Do not overwrite newer edits.
    protected final Bundle initialChoices(Bundle previous) {
        if (previous != null || !draft.contains("saved")) return previous;
        Bundle saved = new Bundle();
        for (Map.Entry<String, ?> entry : draft.getAll().entrySet()) {
            if (entry.getValue() instanceof String text) saved.putString(entry.getKey(), text);
        }
        return saved;
    }

    private String key(int id) {
        return getResources().getResourceEntryName(id);
    }

    protected final void restoreFields(Bundle previous) {
        if (previous != null || !draft.contains("saved")) return;
        for (int id : fields) {
            TextView view = findViewById(id);
            view.setText(draft.getString(key(id), ""));
        }
        Toast.makeText(this, "已恢复上次保存的草稿", Toast.LENGTH_SHORT).show();
    }

    protected abstract boolean choicesChanged();
    protected abstract void writeChoices(SharedPreferences.Editor editor);

    private boolean needsPrompt() {
        if (draft.contains("saved") || choicesChanged()) return true;
        for (int id : fields) {
            TextView view = findViewById(id);
            if (view.length() != 0) return true;
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        requestExit();
    }

    final void requestExit() {
        if (saving || isFinishing() || (prompt != null && prompt.isShowing())) return;
        if (draft == null || !needsPrompt()) {
            finish();
            return;
        }
        Ui.hideKeyboard(this);
        prompt = new AlertDialog.Builder(this)
                .setTitle("退出前保留草稿？")
                .setItems(new String[]{"保存草稿", "继续编辑", "舍弃草稿"}, (dialog, index) -> {
                    if (index == 1) return;
                    if (index == 0) {
                        SharedPreferences.Editor editor = draft.edit().clear().putBoolean("saved", true);
                        for (int id : fields) {
                            TextView view = findViewById(id);
                            editor.putString(key(id), view.getText().toString());
                        }
                        beforeDraftChange(draft, true);
                        writeChoices(editor);
                        editor.apply();
                        Toast.makeText(this, "已保存，下次打开可继续编辑", Toast.LENGTH_SHORT).show();
                    } else {
                        clearDraft();
                    }
                    finish();
                }).show();
    }

    protected final void clearDraft() {
        beforeDraftChange(draft, false);
        draft.edit().clear().apply();
    }

    protected void beforeDraftChange(SharedPreferences previous, boolean replacing) {}

    @Override protected void onDestroy() {
        if (prompt != null) prompt.dismiss();
        super.onDestroy();
    }
}
