package com.hexp.campuscarpool;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.test.platform.app.InstrumentationRegistry;

import com.hexp.campuscarpool.data.CarpoolStore;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.CommunityRecords.Category;
import com.hexp.campuscarpool.domain.CommunityRecords.GroupMessage;
import com.hexp.campuscarpool.domain.CommunityRecords.MessageType;
import com.hexp.campuscarpool.domain.CommunityRecords.PlaceNote;
import com.hexp.campuscarpool.domain.RuleViolation;
import com.hexp.campuscarpool.domain.TripRecords.Status;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public final class PhaseTwoFoundationTest {
    private static final String DB = "phase-two-foundation-test.db";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2027-01-14T12:00:00Z"), ZoneOffset.UTC);
    private static final long DEPARTURE = CLOCK.millis() + 3600000L;
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final List<File> photos = new ArrayList<>();
    private CarpoolStore store;

    @Before public void start() {
        context.deleteDatabase(DB);
        store = new CarpoolStore(context, DB);
    }

    @After public void end() {
        store.close();
        context.deleteDatabase(DB);
        for (File photo : photos) photo.delete();
    }

    @Test public void bundledDemoNotesAppearOnceAndKeepLikes() {
        var alice = as("demo_a").community();
        alice.ensureDemoNotes();
        var notes = alice.listNotes(null, null);
        assertEquals(3, notes.size());
        for (PlaceNote note : notes) {
            assertEquals(1, note.photos().size());
            File photo = alice.getNotePhotoFile(note.photos().get(0).id());
            photos.add(photo);
            assertTrue(photo.length() > 0);
        }
        long id = notes.get(0).id();
        alice.setNoteLiked(id, true);
        reopen();
        var bob = as("demo_b").community();
        bob.ensureDemoNotes();
        assertEquals(3, bob.listNotes(null, null).size());
        assertEquals(1, bob.noteLikes(id).count());
        assertFalse(bob.noteLikes(id).liked());
    }

    @Test public void upgradingExistingNotesKeepsDataAndCountsOneLikePerAccount() {
        var alice = as("demo_a").community();
        long note = alice.publishNote("summer-palace", null, null, Category.OUTDOORS,
                "湖边散步", "周末慢慢走。", List.of());
        long comment = alice.addComment(note, "下次一起");
        alice.setNoteFavorite(note, true);

        SQLiteDatabase legacy = store.getWritableDatabase();
        legacy.execSQL("DROP TABLE note_likes");
        legacy.setVersion(7);
        store.close();
        store = new CarpoolStore(context, DB);

        alice = as("demo_a").community();
        var bob = as("demo_b").community();
        assertEquals("颐和园", bob.getNote(note).placeName());
        assertEquals(comment, bob.listComments(note).get(0).id());
        assertTrue(alice.isNoteFavorite(note));
        assertEquals(0, bob.noteLikes(note).count());
        assertEquals(1, alice.setNoteLiked(note, true).count());
        assertEquals(1, alice.setNoteLiked(note, true).count());
        assertFalse(bob.noteLikes(note).liked());
        assertEquals(2, bob.setNoteLiked(note, true).count());
        assertEquals(1, alice.setNoteLiked(note, false).count());
        assertFalse(alice.noteLikes(note).liked());
        assertTrue(bob.noteLikes(note).liked());

        store.close();
        store = new CarpoolStore(context, DB);
        assertTrue(as("demo_b").community().noteLikes(note).liked());
        assertEquals(1, as("demo_a").community().noteLikes(note).count());
    }

    @Test public void notesUseCatalogIdsAndKeepPhotosCommentsAndFavoritesAcrossReopen() throws IOException {
        var alice = as("demo_a").community();
        var bob = as("demo_b").community();
        long noteId = alice.publishNote("garden", "园博园简称", "手写地址", Category.OUTDOORS,
                " 周末散步 ", "推荐园博园", Collections.singletonList(samplePhoto()));
        PlaceNote published = bob.getNote(noteId);
        assertEquals("北京园博园", published.placeName());
        assertEquals("长辛店镇射击场路一带", published.address());
        assertEquals("周末散步", published.title());
        long photoId = published.photos().get(0).id();
        File attachment = bob.getNotePhotoFile(photoId);
        photos.add(attachment);
        assertTrue(attachment.length() > 0);
        long custom = bob.publishNote(null, "东门小馆", "丰台校区东门附近", Category.FOOD,
                "校外午饭", "适合两个人", Collections.emptyList());
        assertNull(alice.getNote(custom).placeId());
        assertEquals(noteId, bob.listNotes("园博园", Category.OUTDOORS).get(0).id());
        assertTrue(bob.listNotes("园博园", Category.FOOD).isEmpty());
        assertEquals(noteId, alice.listMyNotes().get(0).id());
        long comment = bob.addComment(noteId, "我也想去。");
        assertThrows(RuleViolation.class, () -> alice.deleteMyComment(comment));
        bob.setNoteFavorite(noteId, true);
        bob.setNoteFavorite(noteId, true);
        assertTrue(alice.listFavoriteNotes().isEmpty());

        reopen();
        assertTrue(as("demo_a").community().getNotePhotoFile(photoId).isFile());
        assertEquals(comment, as("demo_a").community().listComments(noteId).get(0).id());
        assertEquals(1, as("demo_b").community().listFavoriteNotes().size());
        as("demo_b").community().deleteMyComment(comment);
        as("demo_b").community().setNoteFavorite(noteId, false);
        assertTrue(as("demo_a").community().listComments(noteId).isEmpty());
        assertTrue(as("demo_b").community().listFavoriteNotes().isEmpty());
    }

    @Test public void groupsRequireConfirmationAndCancellationMakesHistoryReadOnly() throws IOException {
        var alice = as("demo_a");
        var bob = as("demo_b");
        long rideId = alice.publishRide("fengtai", "garden", DEPARTURE, DEPARTURE, "丰台校区东门", 2);
        long unrelated = alice.publishRide("fengtai", "west", DEPARTURE, DEPARTURE, "丰台校区东门", 2);
        long application = bob.apply(rideId);
        assertThrows(RuleViolation.class, () -> bob.community().listGroupMessages(rideId));
        assertThrows(RuleViolation.class, () -> bob.community().sendGroupText(rideId, "我到了"));
        alice.confirm(application);
        assertEquals(Arrays.asList("demo_a", "demo_b"), bob.community().getRideGroup(rideId).memberIds());
        bob.community().sendGroupText(rideId, "我在东门");
        long photoId = bob.community().sendGroupPhoto(rideId, samplePhoto(), "便利店门口");
        File attachment = alice.community().getGroupPhotoFile(rideId, photoId);
        photos.add(attachment);
        bob.community().sendGroupLocation(rideId, 39.8, 116.1, null);
        assertThrows(RuleViolation.class, () -> bob.community().sendGroupLocation(rideId, 91, 116.1, null));
        assertThrows(RuleViolation.class, () -> bob.community().getGroupPhotoFile(unrelated, photoId));
        assertTrue(alice.community().listGroupMessages(unrelated).isEmpty());
        alice.cancelRide(rideId);
        assertThrows(RuleViolation.class, () -> bob.community().sendGroupText(rideId, "还是去吧"));
        assertThrows(RuleViolation.class, () -> alice.community().sendGroupLocation(rideId, 39.8, 116.1, null));

        reopen();
        List<GroupMessage> messages = as("demo_b").community().listGroupMessages(rideId);
        assertEquals(3, messages.size());
        assertEquals(MessageType.TEXT, messages.get(0).messageType());
        assertEquals(MessageType.PHOTO, messages.get(1).messageType());
        assertEquals(MessageType.LOCATION, messages.get(2).messageType());
        assertTrue(as("demo_b").community().getRideGroup(rideId).ride().cancelled());
        assertTrue(as("demo_b").community().getGroupPhotoFile(rideId, photoId).isFile());
    }

    @Test public void versionSixMigrationPreservesPlansConfirmedApplicantsAndCancelledRides() {
        var alice = as("demo_a");
        var bob = as("demo_b");
        long plan = alice.savePlan("garden-taxi", 2, DEPARTURE);
        long publicTransit = alice.savePlan("garden-transit", 1, DEPARTURE);
        assertThrows(RuleViolation.class, () -> alice.publishRide(publicTransit, DEPARTURE, "校门", 1));
        long ride = alice.publishRide(plan, DEPARTURE, "校门", 2);
        alice.confirm(bob.apply(ride));
        alice.cancelRide(ride);

        SQLiteDatabase db = store.getWritableDatabase();
        for (String table : Arrays.asList("ride_group_messages", "note_likes", "note_favorites", "note_comments",
                "note_photos", "place_notes")) {
            db.execSQL("DROP TABLE " + table);
        }
        db.setVersion(6);
        reopen();
        assertEquals(8, store.getWritableDatabase().getVersion());
        assertEquals(ride, as("demo_a").getMyPlan(plan).rideId());
        assertEquals(Status.CONFIRMED, as("demo_b").getMyApplication(ride).status());
        assertTrue(as("demo_b").community().getRideGroup(ride).ride().cancelled());
        assertTrue(as("demo_b").community().listGroupMessages(ride).isEmpty());
        assertTrue(as("demo_b").community().listNotes(null, null).isEmpty());
    }

    private Uri samplePhoto() throws IOException {
        File file = File.createTempFile("phase-two-", ".png", context.getCacheDir());
        photos.add(file);
        Bitmap image = Bitmap.createBitmap(3, 3, Bitmap.Config.ARGB_8888);
        try (FileOutputStream output = new FileOutputStream(file)) {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, output));
        } finally {
            image.recycle();
        }
        return Uri.fromFile(file);
    }

    private void reopen() {
        store.close();
        store = new CarpoolStore(context, DB);
    }

    private CarpoolService as(String account) { return new CarpoolService(store, account, CLOCK); }
}
