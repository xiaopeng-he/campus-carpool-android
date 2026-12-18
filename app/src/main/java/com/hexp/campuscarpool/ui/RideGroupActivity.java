package com.hexp.campuscarpool.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.data.SharedCarpoolService;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.CommunityRecords.GroupMessage;
import com.hexp.campuscarpool.domain.CommunityRecords.MessageType;
import com.hexp.campuscarpool.domain.CommunityRecords.RideGroup;
import com.hexp.campuscarpool.domain.CommunityService;
import com.hexp.campuscarpool.domain.GroupDraft;
import com.hexp.campuscarpool.domain.RuleViolation;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripTime;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RideGroupActivity extends BaseActivity {
    private record GroupPage(RideGroup group, List<GroupMessage> messages) {}
    private static final int PICK_PHOTO = 11;
    private static final int TAKE_PHOTO = 12;
    private static final int LOCATION_PERMISSION = 13;
    private static final int CAMERA_GRANT = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            | Intent.FLAG_GRANT_READ_URI_PERMISSION;
    private static final ExecutorService MEDIA = Executors.newFixedThreadPool(2);

    private final RideGroupLocation locationRequest = new RideGroupLocation();
    private long rideId;
    private String account;
    private String photoPath;
    private String cameraFileName;
    private RideGroupLocation.Fix location;
    private RideGroup group;
    private boolean picking;
    private boolean importing;
    private boolean locating;
    private boolean sending;
    private int revision;
    private boolean active;
    private GroupPage shown;
    private final Runnable refresh = () -> load(false);

    private void scheduleRefresh() {
        content.removeCallbacks(refresh);
        if (sharedDemo() && active) content.postDelayed(refresh, 2000);
    }

    @Override protected void onPause() {
        active = false;
        if (content != null) content.removeCallbacks(refresh);
        super.onPause();
    }
    private ScrollView scroll;
    private LinearLayout content;
    private LinearLayout actions;
    private LinearLayout attachment;
    private EditText composer;
    private Button photoButton;
    private Button positionButton;
    private Button sendButton;
    private TextView composerStatus;
    private TextView cancelledStatus;

    @Override protected void onCreate(Bundle previous) {
        super.onCreate(previous);
        if (!requireSession()) return;
        account = session.active();
        rideId = getIntent().getLongExtra(PhaseTwoNavigation.RIDE_ID, 0);
        if (previous != null && account.equals(previous.getString("groupAccount"))) {
            String savedPhoto = previous.getString("groupPhoto");
            File saved = RideGroupMedia.storedFile(this, savedPhoto);
            if (saved != null && saved.isFile()) photoPath = savedPhoto;
            cameraFileName = previous.getString("groupCamera");
            picking = previous.getBoolean("groupPicking");
        }

        setContentView(R.layout.activity_detail);
        Ui.applyInsets(findViewById(R.id.detail_root));
        scroll = findViewById(R.id.detail_scroll);
        content = findViewById(R.id.detail_content);
        actions = findViewById(R.id.detail_actions);
        Ui.detailHeader(this, "同行小群");
        cancelledStatus = Ui.badge(this, "已取消", Ui.WARM, Ui.ERROR);
        cancelledStatus.setVisibility(View.GONE);
        Ui.fit(findViewById(R.id.detail_header), cancelledStatus);
        setupComposer();
        Ui.caption(content, "正在读取同行小群…");
    }

    @Override protected void onResume() {
        super.onResume();
        if (content == null || !requireSession()) return;
        if (!hasSameAccount()) {
            finish();
            return;
        }
        active = true;
        load(false);
    }

    @Override protected void onStop() {
        locationRequest.cancel();
        locating = false;
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("groupAccount", account);
        state.putString("groupPhoto", sending ? null : photoPath);
        state.putString("groupCamera", cameraFileName);
        state.putBoolean("groupPicking", picking);
        // A coordinate preview is intentionally not saved in instance state.
    }

    @Override protected void onDestroy() {
        locationRequest.cancel();
        if (isFinishing()) {
            if (!sending) RideGroupMedia.discardDraft(this, photoPath);
            cleanCamera(RideGroupMedia.cameraFile(this, cameraFileName));
        }
        super.onDestroy();
    }

    private boolean hasSameAccount() {
        return Objects.equals(account, session.active());
    }

    private void load(boolean followLatest) {
        content.removeCallbacks(refresh);
        int ticket = ++revision;
        query(service -> {
            if (service instanceof SharedCarpoolService shared) {
                var snapshot = shared.group(rideId);
                return new GroupPage(snapshot.group(), snapshot.messages());
            }
            CommunityService community = service.community();
            return new GroupPage(community.getRideGroup(rideId), community.listGroupMessages(rideId));
        }, data -> {
            if (ticket != revision) return;
            scheduleRefresh();
            if (data.equals(shown)) return;
            boolean follow = followLatest || (sharedDemo() && (shown == null || !scroll.canScrollVertically(1)));
            shown = data;
            group = data.group();
            showGroup(data.messages(), follow);
        }, error -> {
            if (ticket != revision) return;
            scheduleRefresh();
            shown = null;
            group = null;
            updateComposer();
            content.removeAllViews();
            Ui.empty(content, "暂时无法打开小群", error);
            Ui.block(content, Ui.button(this, "重新读取", false, view -> load(false)));
        });
    }

    private void showGroup(List<GroupMessage> history, boolean followLatest) {
        Ride ride = group.ride();
        content.removeAllViews();
        Ui.add(content, Cards.titleCard(this, "同行小群", Catalog.ridePlace(ride.placeId()).name(),
                Catalog.ridePlace(ride.originId()).name() + "出发"), 0);
        LinearLayout facts = Ui.card(this, Ui.SURFACE);
        if (ride.cancelled()) Ui.caption(facts, "仍可查看群消息，不能再发送。");
        Ui.caption(facts, "集合点  " + ride.meetingPoint());
        Ui.caption(facts, "出发时间  " + TripTime.displayWindow(ride.departureAt(), ride.latestDepartureAt()));
        List<String> names = new ArrayList<>();
        for (String id : group.memberIds()) names.add(session.displayNameFor(id));
        Ui.caption(facts, "群成员  " + String.join("、", names));
        Ui.block(content, facts);
        LinearLayout messages = Ui.column(this);
        messages.setId(R.id.ride_group_messages);
        Ui.heading(messages, "群消息");
        if (history.isEmpty()) Ui.caption(messages, "还没有群消息。");
        for (GroupMessage message : history) addMessage(messages, message);
        Ui.block(content, messages);
        updateComposer();
        if (followLatest && !history.isEmpty()) scroll.post(() ->
                scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void addMessage(LinearLayout parent, GroupMessage message) {
        LinearLayout card = Ui.card(this, account.equals(message.senderId()) ? Ui.SECONDARY_CONTAINER : Ui.SURFACE);
        Ui.add(card, Ui.text(this, session.displayNameFor(message.senderId()) + " · "
                + TripTime.display(message.createdAt()), 13, Ui.MUTED, true), 0);
        if (message.messageType() == MessageType.PHOTO) {
            Ui.caption(card, "照片");
            ImageView image = image("群照片，点击查看大图");
            int height = Ui.dp(this, 170);
            card.addView(image, new LinearLayout.LayoutParams(-1, height));
            query(service -> photoFile(service, message), file -> {
                if (parent.getParent() == content) {
                    showImage(image, file, 420, () -> openGroupPhoto(message));
                }
            }, error -> {
                android.util.Log.w("SharedCarpool", error);
                unavailable(image);
                Ui.clickable(image, view -> openGroupPhoto(message));
            });
        }
        if (message.messageType() == MessageType.LOCATION
                && message.latitude() != null && message.longitude() != null) {
            Ui.add(card, Ui.text(this, coordinates(message.latitude(), message.longitude()), 15, Ui.PRIMARY, true), 6);
        }
        if (message.text() != null) Ui.add(card, Ui.text(this, message.text(), 16, Ui.INK, false), 6);
        LinearLayout.LayoutParams bubble = new LinearLayout.LayoutParams(-2, -2);
        boolean mine = account.equals(message.senderId());
        bubble.gravity = mine ? android.view.Gravity.END : android.view.Gravity.START;
        bubble.topMargin = Ui.dp(this, 8);
        if (mine) bubble.setMarginStart(Ui.dp(this, 28));
        else bubble.setMarginEnd(Ui.dp(this, 28));
        parent.addView(card, bubble);
    }

    private ImageView image(String description) {
        ImageView image = new ImageView(this);
        image.setContentDescription(description);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return image;
    }

    private File photoFile(CarpoolService service, GroupMessage message) {
        if (service instanceof SharedCarpoolService shared) return shared.groupPhoto(message, getCacheDir());
        return service.community().getGroupPhotoFile(rideId, message.id());
    }

    private void openGroupPhoto(GroupMessage message) {
        query(service -> photoFile(service, message), this::openImage, this::message);
    }

    private void unavailable(ImageView image) {
        image.setContentDescription("照片已不可用");
        image.setImageResource(android.R.drawable.ic_menu_report_image);
    }

    private void openImage(File file) {
        ImageView image = image("群照片大图");
        showImage(image, file, 1200, null);
        new AlertDialog.Builder(this).setTitle("群照片").setView(image)
                .setPositiveButton("关闭", null).show();
    }

    private void showImage(ImageView target, File file, int maximum, Runnable open) {
        MEDIA.execute(() -> {
            Bitmap bitmap;
            try {
                bitmap = RideGroupMedia.preview(file, maximum);
            } catch (IOException | RuntimeException failure) {
                runOnUiThread(() -> unavailable(target));
                return;
            }
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing() || !hasSameAccount()) {
                    bitmap.recycle();
                    return;
                }
                target.setImageBitmap(bitmap);
                if (open != null) Ui.clickable(target, view -> open.run());
            });
        });
    }

    private void setupComposer() {
        attachment = Ui.column(this);
        Ui.add(actions, attachment, 0);
        composer = Ui.input(this, R.id.ride_group_draft, "写消息或添加附件说明",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, GroupDraft.TEXT_LIMIT * 2);
        composer.setBackground(Ui.shape(this, Ui.WHITE, 22, 0));
        Ui.pad(composer, 16, 9);
        Ui.add(actions, composer, 0);
        composer.setSingleLine(false);
        composer.setMaxLines(2);
        composerStatus = Ui.caption(actions, "");
        composerStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout controls = Ui.row(this);
        photoButton = Ui.button(this, "照片", false, view -> choosePhoto());
        photoButton.setId(R.id.ride_group_photo);
        positionButton = Ui.button(this, "发当前位置", false, view -> chooseLocation());
        positionButton.setId(R.id.ride_group_location);
        sendButton = Ui.button(this, "发送", true, view -> send());
        sendButton.setId(R.id.ride_group_send);
        Ui.pad(photoButton, 4, 8);
        Ui.pad(sendButton, 4, 8);
        Ui.weight(controls, photoButton);
        controls.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 6), 1));
        // Leave room for the longer location label on a narrow screen.
        Ui.pad(positionButton, 3, 8);
        controls.addView(positionButton, new LinearLayout.LayoutParams(0, -2, 1.6f));
        controls.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 6), 1));
        Ui.weight(controls, sendButton);
        Ui.add(actions, controls, 8);
        renderAttachment();
        updateComposer();
    }

    private boolean writable() {
        return group != null && !group.ride().cancelled() && hasSameAccount();
    }

    private boolean composing() {
        return writable() && !picking && !importing && !locating && !sending;
    }

    private void updateComposer() {
        cancelledStatus.setVisibility(group != null && group.ride().cancelled() ? View.VISIBLE : View.GONE);
        actions.setVisibility(writable() ? View.VISIBLE : View.GONE);
        boolean ready = composing();
        photoButton.setEnabled(ready && location == null && photoPath == null);
        positionButton.setEnabled(ready && location == null && photoPath == null);
        sendButton.setEnabled(ready);
        composer.setEnabled(!sending);
        String status = sending ? "正在发送…" : importing ? "正在导入照片…" : locating ? "正在获取当前位置…" : "";
        composerStatus.setText(status);
        composerStatus.setVisibility(status.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void renderAttachment() {
        attachment.removeAllViews();
        if (photoPath == null && location == null) return;
        LinearLayout row = Ui.row(this);
        LinearLayout label = Ui.column(this);
        Ui.weight(row, label);
        if (photoPath != null) {
            ImageView thumb = image("待发送的照片");
            int diameter = Ui.dp(this, 58);
            label.addView(thumb, new LinearLayout.LayoutParams(diameter, diameter));
            File draft = RideGroupMedia.storedFile(this, photoPath);
            showImage(thumb, draft, 160, () -> openImage(draft));
            Ui.caption(label, "待发送照片");
        } else {
            Ui.caption(label, "位置预览");
            Ui.add(label, Ui.text(this, coordinates(location.latitude(), location.longitude()),
                    14, Ui.INK, true), 4);
            if (location.accuracyMeters() != null) Ui.caption(label,
                    String.format(Locale.ROOT, "定位精度约 %.0f 米", location.accuracyMeters()));
        }
        Ui.fit(row, Ui.button(this, "移除", false, view -> {
            if (!composing()) return;
            RideGroupMedia.discardDraft(this, photoPath);
            photoPath = null;
            location = null;
            renderAttachment();
            updateComposer();
        }));
        Ui.add(attachment, row, 0);
    }

    private static String coordinates(double latitude, double longitude) {
        return String.format(Locale.ROOT, "纬度 %.6f · 经度 %.6f", latitude, longitude);
    }

    private void choosePhoto() {
        if (!composing()) return;
        Ui.hideKeyboard(this);
        new AlertDialog.Builder(this).setTitle("添加一张照片")
                .setItems(new String[]{"拍照", "从相册选图"}, (dialog, which) -> {
                    if (which == 0) takePhoto();
                    else pickPhoto();
                }).setNegativeButton("取消", null).show();
    }

    private void pickPhoto() {
        if (!composing()) return;
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                try {
                    startActivityForResult(new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"), PICK_PHOTO);
                    picking = true;
                    updateComposer();
                    return;
                } catch (ActivityNotFoundException unavailable) {
                    // Use the document picker when the system photo picker is not present.
                }
            }
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK_PHOTO);
            picking = true;
            updateComposer();
        } catch (ActivityNotFoundException unavailable) {
            message("没有可用的选图应用。");
        }
    }

    private void takePhoto() {
        if (!composing()) return;
        try {
            File file = RideGroupMedia.prepareCameraFile(this);
            cameraFileName = file.getName();
            Uri output = RideGroupMedia.cameraUri(this, file);
            Intent capture = new Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                    .putExtra(MediaStore.EXTRA_OUTPUT, output)
                    .addFlags(CAMERA_GRANT);
            capture.setClipData(ClipData.newRawUri("拍照临时文件", output));
            startActivityForResult(capture, TAKE_PHOTO);
            picking = true;
            updateComposer();
        } catch (IOException | ActivityNotFoundException | SecurityException | IllegalArgumentException failure) {
            cleanCamera(RideGroupMedia.cameraFile(this, cameraFileName));
            cameraFileName = null;
            message("无法打开相机，可以改从相册选图。");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (actions == null || (requestCode != TAKE_PHOTO && requestCode != PICK_PHOTO)) return;
        picking = false;
        File captured = requestCode == TAKE_PHOTO ? RideGroupMedia.cameraFile(this, cameraFileName) : null;
        if (requestCode == TAKE_PHOTO) cameraFileName = null;
        if (resultCode != RESULT_OK || !hasSameAccount()) {
            cleanCamera(captured);
            updateComposer();
            return;
        }
        Uri uri = data == null ? null : data.getData();
        if (requestCode == TAKE_PHOTO && captured == null) {
            updateComposer();
            message("拍摄的临时照片已不可用，请重试。");
            return;
        }
        importPhoto(uri, captured);
    }

    private void importPhoto(Uri uri, File captured) {
        importing = true;
        updateComposer();
        MEDIA.execute(() -> {
            String stored = null;
            try {
                stored = RideGroupMedia.importPhoto(this, uri, captured);
            } catch (IOException | RuntimeException ignored) {
                // Do not expose a file path or provider error to another account.
            } finally {
                cleanCamera(captured);
            }
            String imported = stored;
            runOnUiThread(() -> {
                importing = false;
                if (isFinishing() || isDestroyed() || !hasSameAccount()) {
                    RideGroupMedia.discardDraft(this, imported);
                    return;
                }
                if (imported == null) {
                    message("这张照片无法导入，请重新拍摄或选择其他照片。");
                } else {
                    RideGroupMedia.discardDraft(this, photoPath);
                    photoPath = imported;
                    renderAttachment();
                }
                updateComposer();
            });
        });
    }

    private void cleanCamera(File file) {
        if (file == null) return;
        try {
            revokeUriPermission(RideGroupMedia.cameraUri(this, file), CAMERA_GRANT);
        } catch (IllegalArgumentException | SecurityException ignored) {
            // The temporary file is still removed even if a grant no longer exists.
        } finally {
            RideGroupMedia.discard(file);
        }
    }

    private void chooseLocation() {
        if (!composing()) return;
        Ui.hideKeyboard(this);
        if (RideGroupLocation.hasPermission(this)) {
            locate();
        } else {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_PERMISSION);
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != LOCATION_PERMISSION || !composing()) return;
        if (RideGroupLocation.hasPermission(this)) locate();
        else message("未获得定位权限，可以改发文字说明集合位置。");
    }

    private void locate() {
        locating = true;
        updateComposer();
        locationRequest.start(this, fix -> {
            locating = false;
            if (!hasSameAccount() || !writable()) {
                updateComposer();
                return;
            }
            if (fix == null) message("暂时无法定位。请检查系统定位，或改发文字说明集合位置。");
            else {
                location = fix;
                renderAttachment();
            }
            updateComposer();
        });
    }

    private void send() {
        if (!composing()) return;
        GroupDraft draft;
        try {
            String text = composer.getText().toString();
            if (location != null) draft = GroupDraft.location(location.latitude(), location.longitude(), text);
            else if (photoPath != null) draft = GroupDraft.photo(photoPath, text);
            else draft = GroupDraft.text(text);
        } catch (RuleViolation invalid) {
            message(invalid.getMessage());
            return;
        }
        if (draft.messageType() == MessageType.LOCATION) {
            new AlertDialog.Builder(this).setTitle("确认发送当前位置？")
                    .setMessage(coordinates(draft.latitude(), draft.longitude())
                            + (draft.text() == null ? "" : "\n" + draft.text()))
                    .setNegativeButton("暂不发送", null)
                    .setPositiveButton("确认发送位置", (dialog, which) -> sendDraft(draft)).show();
        } else sendDraft(draft);
    }

    private void sendDraft(GroupDraft draft) {
        if (!composing()) return;
        Ui.hideKeyboard(this);
        sending = true;
        updateComposer();
        query(service -> {
            if (service instanceof SharedCarpoolService shared) {
                File file = RideGroupMedia.storedFile(this, draft.photoPath());
                long id = shared.sendMessage(rideId, draft, file);
                if (file != null) RideGroupMedia.discardDraft(this, draft.photoPath());
                return id;
            }
            CommunityService community = service.community();
            return switch (draft.messageType()) {
                case TEXT -> community.sendGroupText(rideId, draft.text());
                case LOCATION -> community.sendGroupLocation(rideId, draft.latitude(), draft.longitude(), draft.text());
                case PHOTO -> {
                    long id = community.sendGroupPhoto(rideId,
                            RideGroupMedia.draftUri(this, draft.photoPath()), draft.text());
                    // The service owns its private copy. Only the temporary preview is ours.
                    RideGroupMedia.discardDraft(this, draft.photoPath());
                    yield id;
                }
            };
        }, ignored -> {
            sending = false;
            photoPath = null;
            location = null;
            composer.setText("");
            renderAttachment();
            updateComposer();
            load(true);
        }, error -> {
            sending = false;
            updateComposer();
            load(false);
            message(error);
        });
    }
}
