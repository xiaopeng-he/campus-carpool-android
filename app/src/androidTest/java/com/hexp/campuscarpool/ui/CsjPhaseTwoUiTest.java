package com.hexp.campuscarpool.ui;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.data.CarpoolStore;
import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.CommunityRecords.Category;
import com.hexp.campuscarpool.domain.CommunityRecords.GroupMessage;
import com.hexp.campuscarpool.domain.CommunityRecords.MessageType;
import com.hexp.campuscarpool.domain.RuleViolation;
import com.hexp.campuscarpool.domain.TripRecords.Status;
import com.hexp.campuscarpool.domain.TripTime;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static org.junit.Assert.*;

public final class CsjPhaseTwoUiTest {
    private final Instrumentation test = InstrumentationRegistry.getInstrumentation();
    private final Context context = test.getTargetContext();
    private final Application app = (Application) context.getApplicationContext();
    private final Session accounts = new Session(context);
    private String carpoolName = "csj-carpool-" + UUID.randomUUID() + ".db";
    private boolean preserveForRestart;
    private final LinkedHashSet<Activity> opened = new LinkedHashSet<>();
    private final List<File> photos = new ArrayList<>();
    private volatile Activity foreground;
    private Field storeField;
    private CarpoolStore previousStore;
    private CarpoolStore carpool;
    private String previousAccount;
    private File sourcePhoto;
    private Instrumentation.ActivityMonitor mediaMonitor;

    private final Application.ActivityLifecycleCallbacks watch = new Application.ActivityLifecycleCallbacks() {
        @Override public void onActivityCreated(Activity activity, Bundle state) { opened.add(activity); }
        @Override public void onActivityResumed(Activity activity) { foreground = activity; }
        @Override public void onActivityDestroyed(Activity activity) { opened.remove(activity); }
        @Override public void onActivityPaused(Activity activity) {}
        @Override public void onActivityStarted(Activity activity) {}
        @Override public void onActivityStopped(Activity activity) {}
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    };

    @Before public void isolateFixtures() throws Exception {
        // Subscribe before the first dialog is shown, even in an isolated single-test run.
        test.getUiAutomation();
        previousAccount = accounts.active();
        String token = InstrumentationRegistry.getArguments().getString("csjRestartToken");
        if (token != null) carpoolName = "csj-restart-" + UUID.fromString(token) + ".db";
        carpool = new CarpoolStore(context, carpoolName);
        // Bind the existing UI to a throwaway fixture database without adding a production test hook.
        storeField = BaseActivity.class.getDeclaredField("store");
        storeField.setAccessible(true);
        previousStore = (CarpoolStore) storeField.get(null);
        storeField.set(null, carpool);
        onMain(() -> app.registerActivityLifecycleCallbacks(watch));
    }

    @After public void closeFixtures() throws Exception {
        if (mediaMonitor != null) test.removeMonitor(mediaMonitor);
        onMain(() -> {
            for (Activity activity : new ArrayList<>(opened)) activity.finish();
            app.unregisterActivityLifecycleCallbacks(watch);
        });
        test.waitForIdleSync();
        if (storeField != null) storeField.set(null, previousStore);
        if (carpool != null) carpool.close();
        if (!preserveForRestart) {
            context.deleteDatabase(carpoolName);
            for (File photo : photos) RideGroupMedia.discard(photo);
        }
        RideGroupMedia.discard(sourcePhoto);
        if (previousAccount == null) accounts.signOut();
        else signIn(previousAccount);
    }

    @Test public void pendingApplicationsOnMultipleRidesOpenTheOwnersPublishedList() {
        long first = publish("demo_a", "garden", "东门");
        long second = publish("demo_a", "west", "南广场");
        actor("demo_b").apply(first);
        actor("demo_b").apply(second);

        signIn("demo_a");
        MainActivity home = (MainActivity) start(new Intent(context, MainActivity.class));
        dialogClick("查看申请");
        waitText(home, "我的发布");
        waitText(home, "1 条申请待确认");
        assertTrue(main(() -> home.findViewById(R.id.my_published_list).isShown()));
    }

    @Test public void incomingRouteFiltersAnExistingMainAndPrefillsOnlyEndpoints() throws Exception {
        String wrongMeeting = "不属于园博园这段的集合点";
        publish("demo_b", "west", wrongMeeting);
        signIn("demo_a");
        MainActivity home = (MainActivity) start(new Intent(context, MainActivity.class));
        click(home, R.id.nav_account);
        waitText(home, "我的发布");
        long note = actor("demo_b").community().publishNote("garden", null, null, Category.OUTDOORS,
                "园博园集合", "从丰台出发", java.util.Collections.emptyList());
        onMain(() -> home.startActivity(PhaseTwoNavigation.note(home, note)));
        clickText(home, "查看路线");
        waitText(home, "去拼车");
        capture("06-route-entry.png");
        clickText(home, "去拼车");
        waitText(home, "筛选条件  从丰台校区出发 · 去北京园博园");
        waitText(home, "暂无符合条件的同学行程");
        assertFalse(main(() -> find(home, view -> hasText(view, wrongMeeting)) != null));
        capture("01-route-filter.png");

        click(home, R.id.publish_linked_ride);
        PublishRideActivity form = awaitActivity(PublishRideActivity.class);
        assertEquals("出发地 · 丰台校区", field(form, R.id.publish_origin));
        assertEquals("目的地 · 北京园博园", field(form, R.id.publish_destination));
        for (int id : new int[]{R.id.publish_date, R.id.publish_earliest, R.id.publish_latest,
                R.id.meeting_point, R.id.publish_people, R.id.publish_seats}) {
            assertEquals("The user must fill fields other than the endpoints", "", field(form, id));
        }
        capture("02-publish-prefilled.png");

        onMain(form::finish);
        awaitActivity(MainActivity.class);
        String matchingMeeting = "园博园联调集合点";
        publish("demo_b", "garden", matchingMeeting);
        onMain(() -> home.startActivity(PhaseTwoNavigation.rideSearch(home, "fengtai", "garden")));
        await("matching ride", () -> main(() -> find(home, view -> view instanceof TextView text
                && text.getText().toString().contains(matchingMeeting)) != null));
        assertNull(main(() -> home.findViewById(R.id.publish_linked_ride)));
    }

    @Test public void twoAccountsUseGroupAfterConfirmationAndCancelledHistoryIsReadOnly() throws Exception {
        Bundle args = InstrumentationRegistry.getArguments();
        boolean verifyLocation = "true".equals(args.getString("csjLiveLocation"));
        String phase = args.getString("csjRestartPhase");
        if (phase != null) {
            assertNotNull(args.getString("csjRestartToken"));
            assertTrue("write".equals(phase) || "read".equals(phase));
            assertTrue(verifyLocation);
            System.out.println("CSJ restart phase=" + phase + " pid=" + android.os.Process.myPid());
        }
        if ("read".equals(phase)) {
            assertEquals(1, actor("demo_a").listMyRides().size());
            verifyHistoryAndCancel(actor("demo_a").listMyRides().get(0).id(), true);
            return;
        }
        long id = publish("demo_a", "garden", "丰台校区东门");
        signIn("demo_b");
        actor("demo_b").apply(id);
        DetailActivity pending = detail(id);
        waitText(pending, "待确认");
        assertNull(main(() -> pending.findViewById(R.id.ride_group_entry)));
        capture("00-pending-no-group.png");
        assertThrows(RuleViolation.class, () -> actor("demo_b").community().listGroupMessages(id));
        assertThrows(RuleViolation.class, () -> actor("demo_b").community().sendGroupText(id, "不能发"));
        RideGroupActivity denied = (RideGroupActivity) start(PhaseTwoNavigation.group(context, id));
        waitText(denied, "发布者和已确认的同行成员可以进入小群。");
        onMain(() -> { denied.finish(); pending.finish(); });

        signIn("demo_a");
        DetailActivity owner = detail(id);
        clickText(owner, "确认申请");
        await("confirmed application", () -> actor("demo_b").getMyApplication(id).status() == Status.CONFIRMED);
        onMain(owner::finish);

        signIn("demo_b");
        DetailActivity confirmed = detail(id);
        click(confirmed, R.id.ride_group_entry);
        RideGroupActivity bPage = awaitActivity(RideGroupActivity.class);
        waitText(bPage, "群成员  同学 A、同学 B");
        draft(bPage, "我在东门便利店旁");
        click(bPage, R.id.ride_group_send);
        waitMessage(bPage, "我在东门便利店旁");

        AtomicInteger pickerCalls = new AtomicInteger();
        AtomicInteger cameraCalls = new AtomicInteger();
        stubExternalMedia(pickerCalls, cameraCalls);
        click(bPage, R.id.ride_group_photo);
        dialogClick("从相册选图");
        waitText(bPage, "待发送照片");
        draft(bPage, "相册选择");
        click(bPage, R.id.ride_group_send);
        waitMessage(bPage, "相册选择");
        List<GroupMessage> firstTwo = actor("demo_b").community().listGroupMessages(id);
        assertEquals(Arrays.asList(MessageType.TEXT, MessageType.PHOTO),
                Arrays.asList(firstTwo.get(0).messageType(), firstTwo.get(1).messageType()));
        photos.add(actor("demo_b").community().getGroupPhotoFile(id, firstTwo.get(1).id()));
        assertTrue(photos.get(0).isFile());
        assertTrue(photos.get(0).length() > 0);
        assertEquals(1, pickerCalls.get());

        click(bPage, R.id.ride_group_photo);
        dialogClick("拍照");
        waitText(bPage, "待发送照片");
        draft(bPage, "拍照示例");
        click(bPage, R.id.ride_group_send);
        waitMessage(bPage, "拍照示例");
        GroupMessage captured = actor("demo_b").community().listGroupMessages(id).get(2);
        photos.add(actor("demo_b").community().getGroupPhotoFile(id, captured.id()));
        assertEquals(MessageType.PHOTO, captured.messageType());
        assertEquals(1, cameraCalls.get());

        if (verifyLocation) {
            test.getUiAutomation().grantRuntimePermission(context.getPackageName(), Manifest.permission.ACCESS_COARSE_LOCATION);
            test.getUiAutomation().grantRuntimePermission(context.getPackageName(), Manifest.permission.ACCESS_FINE_LOCATION);
            click(bPage, R.id.ride_group_location);
            waitText(bPage, "位置预览", 18_000);
            assertEquals(3, actor("demo_b").community().listGroupMessages(id).size());
            draft(bPage, "地标：东门");
            capture("07-location-preview.png");
            click(bPage, R.id.ride_group_send);
            dialogClick("暂不发送");
            assertEquals(3, actor("demo_b").community().listGroupMessages(id).size());
            click(bPage, R.id.ride_group_send);
            dialogClick("确认发送位置");
            waitMessage(bPage, "地标：东门");
            GroupMessage location = actor("demo_b").community().listGroupMessages(id).get(3);
            assertEquals(MessageType.LOCATION, location.messageType());
            assertNotNull(location.latitude());
            assertNotNull(location.longitude());
        }
        capture("03-b-group-messages.png");
        onMain(() -> { bPage.finish(); confirmed.finish(); });

        if ("write".equals(phase)) {
            preserveForRestart = true;
            return;
        }
        test.waitForIdleSync();
        carpool.close();
        carpool = new CarpoolStore(context, carpoolName);
        storeField.set(null, carpool);
        verifyHistoryAndCancel(id, verifyLocation);
    }

    private void verifyHistoryAndCancel(long id, boolean verifyLocation) throws IOException {
        signIn("demo_a");
        assertEquals(8, carpool.getReadableDatabase().getVersion());
        List<GroupMessage> messages = actor("demo_a").community().listGroupMessages(id);
        int countBeforeReply = verifyLocation ? 4 : 3;
        assertEquals(countBeforeReply, messages.size());
        assertEquals("我在东门便利店旁", messages.get(0).text());
        for (int i = 1; i <= 2; i++) {
            GroupMessage photo = messages.get(i);
            assertEquals(MessageType.PHOTO, photo.messageType());
            File stored = actor("demo_a").community().getGroupPhotoFile(id, photo.id());
            assertTrue(stored.isFile());
            if (!photos.contains(stored)) photos.add(stored);
        }
        if (verifyLocation) {
            GroupMessage location = messages.get(3);
            assertEquals(MessageType.LOCATION, location.messageType());
            assertNotNull(location.latitude());
            assertNotNull(location.longitude());
        }
        DetailActivity aDetail = detail(id);
        click(aDetail, R.id.ride_group_entry);
        RideGroupActivity aPage = awaitActivity(RideGroupActivity.class);
        waitText(aPage, "我在东门便利店旁");
        waitText(aPage, "相册选择");
        if (verifyLocation) waitText(aPage, "地标：东门");
        await("both persisted photo thumbnails", () -> main(() -> {
            List<ImageView> loaded = new ArrayList<>();
            find(aPage, view -> {
                if (view instanceof ImageView image && image.isClickable() && image.getDrawable() != null
                        && "群照片，点击查看大图".contentEquals(image.getContentDescription())) loaded.add(image);
                return false;
            });
            return loaded.size() == 2;
        }));
        onMain(() -> assertTrue(find(aPage, view -> view instanceof ImageView && view.isClickable()
                && "群照片，点击查看大图".contentEquals(view.getContentDescription())).performClick()));
        capture("08-photo-preview.png");
        dialogClick("关闭");
        draft(aPage, "收到，我从校门口过来。");
        click(aPage, R.id.ride_group_send);
        waitMessage(aPage, "收到，我从校门口过来。");
        assertEquals(countBeforeReply + 1, actor("demo_a").community().listGroupMessages(id).size());
        capture("04-a-reply-after-reopen.png");
        onMain(() -> { aPage.finish(); aDetail.finish(); });

        actor("demo_a").cancelRide(id);
        assertThrows(RuleViolation.class, () -> actor("demo_a").community().sendGroupText(id, "不能发"));
        signIn("demo_b");
        DetailActivity cancelled = detail(id);
        click(cancelled, R.id.ride_group_entry);
        RideGroupActivity history = awaitActivity(RideGroupActivity.class);
        waitText(history, "已取消");
        waitText(history, "收到，我从校门口过来。");
        assertFalse(main(() -> history.findViewById(R.id.ride_group_send).isShown()));
        assertEquals(countBeforeReply + 1, actor("demo_b").community().listGroupMessages(id).size());
        assertTrue(actor("demo_b").community().getGroupPhotoFile(id, messages.get(2).id()).isFile());
        assertThrows(RuleViolation.class, () -> actor("demo_b").community().sendGroupPhoto(
                id, Uri.fromFile(photos.get(0)), null));
        assertThrows(RuleViolation.class, () -> actor("demo_b").community().sendGroupLocation(id, 1, 2, null));
        capture("05-cancelled-history.png");
    }

    @Test public void withdrawnApplicantCannotReadGroupEvenFromDirectLink() {
        long id = publish("demo_a", "garden", "丰台校区东门");
        actor("demo_a").community().sendGroupText(id, "仅成员可见");
        signIn("demo_b");
        CarpoolService b = actor("demo_b");
        b.withdrawApplication(b.apply(id));
        DetailActivity withdrawn = detail(id);
        waitText(withdrawn, "已撤回");
        assertNull(main(() -> withdrawn.findViewById(R.id.ride_group_entry)));
        RideGroupActivity page = (RideGroupActivity) start(PhaseTwoNavigation.group(context, id));
        waitText(page, "发布者和已确认的同行成员可以进入小群。");
        assertNull(main(() -> page.findViewById(R.id.ride_group_messages)));
        assertFalse(main(() -> page.findViewById(R.id.ride_group_send).isShown()));
        assertThrows(RuleViolation.class, () -> b.community().sendGroupText(id, "不能发"));
    }

    @Test public void cancellationWhileComposingRejectsStaleSendAndRefreshesHistory() {
        long id = publish("demo_a", "garden", "丰台校区东门");
        CarpoolService a = actor("demo_a");
        a.confirm(actor("demo_b").apply(id));
        a.community().sendGroupText(id, "原消息");
        signIn("demo_b");
        RideGroupActivity page = (RideGroupActivity) start(PhaseTwoNavigation.group(context, id));
        waitText(page, "原消息");
        draft(page, "不能写入");
        a.cancelRide(id);
        click(page, R.id.ride_group_send);
        dialogClick("知道了");
        waitText(page, "已取消");
        assertFalse(main(() -> page.findViewById(R.id.ride_group_send).isShown()));
        assertEquals(1, a.community().listGroupMessages(id).size());
    }

    private void stubExternalMedia(AtomicInteger picked, AtomicInteger camera) throws IOException {
        sourcePhoto = RideGroupMedia.prepareCameraFile(context);
        // Use an existing project image, never a personal image from the device.
        Bitmap photo = BitmapFactory.decodeResource(context.getResources(), R.drawable.campus_ride_banner);
        assertNotNull(photo);
        try (OutputStream output = new FileOutputStream(sourcePhoto)) {
            assertTrue(photo.compress(Bitmap.CompressFormat.JPEG, 90, output));
        } finally {
            photo.recycle();
        }
        mediaMonitor = new Instrumentation.ActivityMonitor() {
            @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                String action = intent.getAction();
                if (Intent.ACTION_OPEN_DOCUMENT.equals(action)
                        || (Build.VERSION.SDK_INT >= 33 && MediaStore.ACTION_PICK_IMAGES.equals(action))) {
                    picked.incrementAndGet();
                    return new Instrumentation.ActivityResult(Activity.RESULT_OK,
                            new Intent().setData(RideGroupMedia.cameraUri(context, sourcePhoto)));
                }
                if (MediaStore.ACTION_IMAGE_CAPTURE.equals(action)) {
                    camera.incrementAndGet();
                    Uri output = intent.getParcelableExtra(MediaStore.EXTRA_OUTPUT);
                    try (OutputStream target = context.getContentResolver().openOutputStream(output)) {
                        target.write(java.nio.file.Files.readAllBytes(sourcePhoto.toPath()));
                    } catch (IOException failure) {
                        throw new AssertionError(failure);
                    }
                    return new Instrumentation.ActivityResult(Activity.RESULT_OK, null);
                }
                return null;
            }
        };
        test.addMonitor(mediaMonitor);
    }

    private long publish(String account, String destination, String meeting) {
        long time = TripTime.instant(LocalDate.now(TripTime.ZONE).plusDays(1).atTime(14, 0));
        return actor(account).publishRide("fengtai", destination, time, time + 3_600_000, meeting, 1);
    }

    private CarpoolService actor(String account) {
        return new CarpoolService(carpool, account, Clock.systemUTC());
    }

    private void signIn(String id) { assertTrue(accounts.signIn(id, Session.DEMO_PASSWORD)); }

    private DetailActivity detail(long id) {
        return (DetailActivity) start(DetailActivity.request(context, DetailActivity.RIDE, id, null));
    }

    private Activity start(Intent intent) {
        Activity activity = test.startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        test.waitForIdleSync();
        return activity;
    }

    private <T extends Activity> T awaitActivity(Class<T> type) {
        await(type.getSimpleName(), () -> type.isInstance(foreground));
        return type.cast(foreground);
    }

    private void draft(Activity activity, String value) {
        onMain(() -> ((EditText) activity.findViewById(R.id.ride_group_draft)).setText(value));
    }

    private String field(Activity activity, int id) {
        return main(() -> ((TextView) activity.findViewById(id)).getText().toString());
    }

    private void click(Activity activity, int id) {
        await("view " + id, () -> main(() -> {
            View view = activity.findViewById(id);
            return activity.hasWindowFocus() && view != null && view.isShown() && view.isEnabled();
        }));
        onMain(() -> assertTrue(activity.findViewById(id).performClick()));
    }

    private void clickText(Activity activity, String text) {
        waitText(activity, text);
        onMain(() -> assertTrue(find(activity, view -> hasText(view, text)).performClick()));
    }

    // A matching draft in the composer is not proof that a message was delivered.
    private void waitMessage(Activity activity, String text) {
        await(text, 7_000, () -> main(() -> {
            View list = activity.findViewById(R.id.ride_group_messages);
            return list != null && walk(list, view -> hasText(view, text)) != null;
        }));
    }

    private void waitText(Activity activity, String text) { waitText(activity, text, 7_000); }

    private void waitText(Activity activity, String text, long timeout) {
        await(text, timeout, () -> main(() -> find(activity, view -> hasText(view, text)) != null));
    }

    private static boolean hasText(View view, String text) {
        return view.isShown() && view instanceof TextView label && text.contentEquals(label.getText());
    }

    private static View find(Activity activity, Predicate<View> test) {
        return walk(activity.getWindow().getDecorView(), test);
    }

    private static View walk(View view, Predicate<View> test) {
        if (test.test(view)) return view;
        if (view instanceof ViewGroup parent) {
            for (int index = 0; index < parent.getChildCount(); index++) {
                View result = walk(parent.getChildAt(index), test);
                if (result != null) return result;
            }
        }
        return null;
    }

    private void dialogClick(String label) {
        await("dialog action " + label, () -> {
            AccessibilityNodeInfo root = test.getUiAutomation().getRootInActiveWindow();
            if (root == null || !context.getPackageName().equals(root.getPackageName())) return false;
            for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
                if (!label.contentEquals(node.getText() == null ? "" : node.getText())) continue;
                for (AccessibilityNodeInfo parent = node; parent != null; parent = parent.getParent()) {
                    if (parent.isClickable() && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                }
            }
            return false;
        });
    }

    private void capture(String name) throws IOException {
        if (!"true".equals(InstrumentationRegistry.getArguments().getString("csjCaptureScreens"))) return;
        test.waitForIdleSync();
        // A resumed Activity may have new views before its first composited frame is visible.
        SystemClock.sleep(550);
        File folder = new File(context.getCacheDir(), "csj_evidence");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        Bitmap shot = test.getUiAutomation().takeScreenshot();
        assertNotNull(shot);
        try (OutputStream output = new FileOutputStream(new File(folder, name))) {
            assertTrue(shot.compress(Bitmap.CompressFormat.PNG, 100, output));
        } finally {
            shot.recycle();
        }
    }

    private void onMain(Runnable task) { test.runOnMainSync(task); }

    private <T> T main(Supplier<T> task) {
        AtomicReference<T> result = new AtomicReference<>();
        onMain(() -> result.set(task.get()));
        return result.get();
    }

    private void await(String label, BooleanSupplier test) { await(label, 7_000, test); }

    private void await(String label, long timeout, BooleanSupplier test) {
        long deadline = SystemClock.elapsedRealtime() + timeout;
        do {
            if (test.getAsBoolean()) return;
            SystemClock.sleep(90);
        } while (SystemClock.elapsedRealtime() < deadline);
        fail("Timed out waiting for " + label);
    }
}
