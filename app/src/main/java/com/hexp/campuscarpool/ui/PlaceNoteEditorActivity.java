package com.hexp.campuscarpool.ui;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.CommunityRecords.Category;
import com.hexp.campuscarpool.domain.RuleViolation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class PlaceNoteEditorActivity extends BaseActivity {
    private static final int PICK_IMAGES = 1;
    private static final int MAX_IMAGES = 3;
    private static final Category[] CATEGORIES = Category.values();


    private LinearLayout content;
    private LinearLayout gallery;
    private EditText manualName;
    private EditText manualAddress;
    private String placeId;
    private Category category;
    private final ArrayList<Uri> selectedImages = new ArrayList<>();
    private boolean saving;

    @Override protected void onCreate(Bundle previous) {
        super.onCreate(previous);
        if (!requireSession()) return;
        if (previous != null) {
            placeId = previous.getString("placeId");
            String saved = previous.getString("category");
            if (saved != null) category = Category.valueOf(saved);
            ArrayList<String> images = previous.getStringArrayList("images");
            if (images != null) for (String image : images) selectedImages.add(Uri.parse(image));
        }
        setContentView(R.layout.activity_detail);
        Ui.applyInsets(findViewById(R.id.detail_root));
        content = findViewById(R.id.detail_content);
        LinearLayout header = findViewById(R.id.detail_header);
        Ui.fit(header, Ui.button(this, "返回", false, view -> finish()));
        var heading = Ui.text(this, "发布笔记", 23, Ui.INK, true);
        Ui.pad(heading, 12, 0);
        heading.setAccessibilityHeading(true);
        Ui.weight(header, heading);
        buildEditor();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("placeId", placeId);
        state.putString("category", category == null ? null : category.name());
        ArrayList<String> images = new ArrayList<>();
        for (Uri uri : selectedImages) images.add(uri.toString());
        state.putStringArrayList("images", images);
    }

    private void buildEditor() {
        LinearLayout form = Ui.card(this, Ui.SURFACE);
        EditText title = Ui.field(form, R.id.note_title, "标题", "例如：周末去园博园散步",
                InputType.TYPE_CLASS_TEXT, 160);
        Button place = Ui.button(this, placeId == null ? "地点：手填或选择目录" :
                Catalog.ridePlace(placeId).name(), false, view -> pickPlace((Button) view));
        Ui.block(form, place);
        manualName = Ui.field(form, R.id.note_place_name, "手填地点名称", "地点名称",
                InputType.TYPE_CLASS_TEXT, 160);
        manualAddress = Ui.field(form, R.id.note_address, "参考地址", "请输入参考地址",
                InputType.TYPE_CLASS_TEXT, 160);
        setManualPlaceEnabled();
        Ui.block(form, Ui.button(this, category == null ? "选择分类" : category.label(),
                false, view -> pickCategory((Button) view)));
        EditText body = multiline(form, R.id.note_body, "正文", "分享你在这里的体验", 3);
        Ui.block(content, form);

        gallery = Ui.card(this, Ui.SURFACE);
        Ui.block(content, gallery);
        refreshGallery();
        LinearLayout actions = findViewById(R.id.detail_actions);
        actions.setVisibility(View.VISIBLE);
        Ui.add(actions, Ui.button(this, "发布笔记", true, view -> publish((Button) view, title, body)), 0);
    }

    private EditText multiline(LinearLayout container, int id, String label, String hint, int lines) {
        EditText input = Ui.field(container, id, label, hint, InputType.TYPE_CLASS_TEXT, 4096);
        input.setSingleLine(false);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(lines);
        input.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        return input;
    }

    private void pickPlace(Button button) {
        Ui.hideKeyboard(this);
        List<Catalog.Place> places = Catalog.ridePlaces();
        String[] names = new String[places.size() + 1];
        names[0] = "手填新地点";
        for (int i = 0; i < places.size(); i++) names[i + 1] = places.get(i).name();
        new AlertDialog.Builder(this).setTitle("选择地点").setItems(names, (dialog, index) -> {
            boolean wasCatalog = placeId != null;
            placeId = index == 0 ? null : places.get(index - 1).id();
            if (wasCatalog && placeId == null) {
                manualName.setText("");
                manualAddress.setText("");
            }
            button.setText(names[index]);
            setManualPlaceEnabled();
        }).setNegativeButton("取消", null).show();
    }

    private void setManualPlaceEnabled() {
        manualName.setEnabled(placeId == null);
        manualAddress.setEnabled(placeId == null);
        if (placeId != null) {
            Catalog.Place place = Catalog.ridePlace(placeId);
            manualName.setText(place.name());
            manualAddress.setText(place.address());
        }
    }

    private void pickCategory(Button button) {
        Ui.hideKeyboard(this);
        String[] labels = new String[CATEGORIES.length];
        for (int i = 0; i < CATEGORIES.length; i++) labels[i] = CATEGORIES[i].label();
        Ui.choose(this, "选择分类", labels, category == null ? -1 : category.ordinal(), index -> {
            category = CATEGORIES[index];
            button.setText(category.label());
        });
    }

    private void refreshGallery() {
        gallery.removeAllViews();
        Ui.heading(gallery, "图片 " + selectedImages.size() + " / " + MAX_IMAGES);
        for (int i = 0; i < selectedImages.size(); i++) {
            Uri uri = selectedImages.get(i);
            ImageView preview = new ImageView(this);
            try {
                preview.setImageBitmap(decode(uri, 320));
            } catch (IOException | RuntimeException error) {
                Ui.caption(gallery, "这张图片暂时无法预览");
            }
            PlaceNotesPage.addPhoto(gallery, preview, 104, 8);
            Ui.add(gallery, Ui.button(this, "移除第 " + (i + 1) + " 张", false, view -> {
                selectedImages.remove(uri);
                refreshGallery();
            }), 4);
        }
        if (selectedImages.size() < MAX_IMAGES) {
            Ui.block(gallery, Ui.button(this, "从相册选图", false, view -> {
                Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                startActivityForResult(picker, PICK_IMAGES);
            }));
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_IMAGES || resultCode != RESULT_OK || data == null) return;
        int previousCount = selectedImages.size();
        ClipData photos = data.getClipData();
        if (photos != null) {
            for (int i = 0; i < photos.getItemCount(); i++) addSelection(photos.getItemAt(i).getUri());
        } else {
            addSelection(data.getData());
        }
        refreshGallery();
        if (photos != null && photos.getItemCount() > MAX_IMAGES - previousCount) message("最多保留 3 张图片。");
    }

    private void addSelection(Uri uri) {
        if (uri != null && selectedImages.size() < MAX_IMAGES && !selectedImages.contains(uri)) {
            selectedImages.add(uri);
        }
    }

    private Bitmap decode(Uri uri, int maxEdge) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri), (decoder, info, source) -> {
            int edge = Math.max(info.getSize().getHeight(), info.getSize().getWidth());
            decoder.setTargetSampleSize(Math.max(1, (edge + maxEdge - 1) / maxEdge));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }

    private void publish(Button button, EditText title, EditText body) {
        if (saving || !requireSession()) return;
        String selectedPlace = placeId;
        String name = manualName.getText().toString();
        String address = manualAddress.getText().toString();
        String headline = title.getText().toString();
        String article = body.getText().toString();
        Category selectedCategory = category;
        List<Uri> images = new ArrayList<>(selectedImages);
        Ui.hideKeyboard(this);
        saving = true;
        button.setEnabled(false);
        button.setText("正在发布…");
        query(service -> service.community().publishNote(selectedPlace, name, address, selectedCategory,
                headline, article, images), id -> {
            startActivity(PhaseTwoNavigation.note(this, id));
            finish();
        }, error -> {
            saving = false;
            button.setEnabled(true);
            button.setText("发布笔记");
            message(error);
        });
    }
}
