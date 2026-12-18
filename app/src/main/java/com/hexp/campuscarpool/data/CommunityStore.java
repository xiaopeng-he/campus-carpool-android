package com.hexp.campuscarpool.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.CommunityRecords.Category;
import com.hexp.campuscarpool.domain.CommunityRecords.GroupMessage;
import com.hexp.campuscarpool.domain.CommunityRecords.MessageType;
import com.hexp.campuscarpool.domain.CommunityRecords.NoteComment;
import com.hexp.campuscarpool.domain.CommunityRecords.NoteLikes;
import com.hexp.campuscarpool.domain.CommunityRecords.NotePhoto;
import com.hexp.campuscarpool.domain.CommunityRecords.PlaceNote;
import com.hexp.campuscarpool.domain.RuleViolation;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public final class CommunityStore {
    private final CarpoolStore database;
    private final Context context;
    private final File mediaDirectory;

    CommunityStore(CarpoolStore database, Context context) {
        this.database = database;
        this.context = context;
        mediaDirectory = new File(context.getFilesDir(), "community-media");
    }

    static void createTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE place_notes (id INTEGER PRIMARY KEY, author_id TEXT NOT NULL, "
                + "place_id TEXT, place_name TEXT NOT NULL, address TEXT NOT NULL, category TEXT NOT NULL "
                + "CHECK (category IN ('FOOD','OUTDOORS','EXHIBITION','SHOPPING','OTHER')), "
                + "title TEXT NOT NULL, content TEXT NOT NULL, created_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE note_photos (id INTEGER PRIMARY KEY, note_id INTEGER NOT NULL "
                + "REFERENCES place_notes(id) ON DELETE CASCADE, local_path TEXT NOT NULL, "
                + "sort_order INTEGER NOT NULL, UNIQUE(note_id, sort_order))");
        db.execSQL("CREATE TABLE note_comments (id INTEGER PRIMARY KEY, note_id INTEGER NOT NULL "
                + "REFERENCES place_notes(id) ON DELETE CASCADE, author_id TEXT NOT NULL, "
                + "content TEXT NOT NULL, created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX note_comments_order ON note_comments(note_id, created_at, id)");
        db.execSQL("CREATE TABLE note_favorites (user_id TEXT NOT NULL, note_id INTEGER NOT NULL "
                + "REFERENCES place_notes(id) ON DELETE CASCADE, PRIMARY KEY(user_id, note_id))");
        db.execSQL("CREATE TABLE ride_group_messages (id INTEGER PRIMARY KEY, ride_id INTEGER NOT NULL "
                + "REFERENCES rides(id) ON DELETE CASCADE, sender_id TEXT NOT NULL, "
                + "message_type TEXT NOT NULL, text TEXT, photo_path TEXT, latitude REAL, longitude REAL, "
                + "created_at INTEGER NOT NULL, "
                + "CHECK ((message_type = 'TEXT' AND text IS NOT NULL AND photo_path IS NULL "
                + "AND latitude IS NULL AND longitude IS NULL) "
                + "OR (message_type = 'PHOTO' AND photo_path IS NOT NULL AND latitude IS NULL AND longitude IS NULL) "
                + "OR (message_type = 'LOCATION' AND photo_path IS NULL AND latitude IS NOT NULL "
                + "AND longitude IS NOT NULL AND latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180)))");
        db.execSQL("CREATE INDEX ride_group_messages_order ON ride_group_messages(ride_id, created_at, id)");
    }

    static void createLikesTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE note_likes (note_id INTEGER NOT NULL "
                + "REFERENCES place_notes(id) ON DELETE CASCADE, user_id TEXT NOT NULL, "
                + "PRIMARY KEY(note_id, user_id))");
    }

    public void ensureDemoNotes(long now) {
        seedDemoNote("demo_a", "palace-museum", Category.EXHIBITION,
                "故宫｜故宫留半天，慢慢逛",
                "想挑个上午去故宫，故宫半天应该逛不完，有空的话可以考完试去玩，里面的文创也不错哈哈",
                R.raw.demo_palace, now);
        seedDemoNote("demo_b", "summer-palace", Category.OUTDOORS,
                "颐和园｜想找个晴天去颐和园走走",
                "想约个晴天去昆明湖边走走。想找个能隔着湖拍万寿山的地方，看看风景非常不错。有下周想一起去的同学拍拍我",
                R.raw.demo_summer, now);
        seedDemoNote("demo_a", "fangshan-tianjie", Category.FOOD,
                "房山天街｜学校旁边的购物打卡地",
                "周末拉几个同学去房山天街吃饭，不算很远，可以在商场东门碰头。如果有好吃的店求安利！！",
                R.raw.demo_fangshan, now);
    }

    private void seedDemoNote(String author, String placeId, Category category, String title,
                              String content, int resource, long now) {
        List<String> imported = new ArrayList<>();
        try {
            database.transaction(() -> {
                try (Cursor row = database.getReadableDatabase().query("place_notes",
                        new String[]{"id"}, "author_id = ? AND place_id = ? AND title = ?",
                        new String[]{author, placeId, title}, null, null, null)) {
                    if (row.moveToFirst()) return null;
                }
                Catalog.Place place = Catalog.place(placeId);
                Uri source = Uri.parse("android.resource://" + context.getPackageName() + "/" + resource);
                imported.add(importPhoto(source));
                insertNote(new PlaceNote(0, author, placeId, place.name(), place.address(), category,
                        title, content, now, Collections.emptyList()), imported);
                return null;
            });
        } catch (RuntimeException failure) {
            imported.forEach(this::discardPhoto);
            throw failure;
        }
    }

    public long insertNote(PlaceNote note, List<String> photoPaths) {
        SQLiteDatabase db = database.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("author_id", note.authorId());
        values.put("place_id", note.placeId());
        values.put("place_name", note.placeName());
        values.put("address", note.address());
        values.put("category", note.category().name());
        values.put("title", note.title());
        values.put("content", note.content());
        values.put("created_at", note.createdAt());
        long noteId = db.insertOrThrow("place_notes", null, values);
        for (int index = 0; index < photoPaths.size(); index++) {
            ContentValues photo = new ContentValues();
            photo.put("note_id", noteId);
            photo.put("local_path", photoPaths.get(index));
            photo.put("sort_order", index);
            db.insertOrThrow("note_photos", null, photo);
        }
        return noteId;
    }

    public PlaceNote note(long id) {
        try (Cursor row = database.getReadableDatabase().query(
                "place_notes", null, "id = ?", args(id), null, null, null)) {
            return row.moveToFirst() ? readNote(row) : null;
        }
    }

    public boolean noteExists(long id) {
        try (Cursor row = database.getReadableDatabase().query(
                "place_notes", new String[]{"id"}, "id = ?", args(id), null, null, null)) {
            return row.moveToFirst();
        }
    }

    public List<PlaceNote> notes(String keyword, Category category, String authorId, String favoritedBy) {
        StringBuilder query = new StringBuilder("SELECT n.* FROM place_notes n WHERE 1 = 1");
        List<String> parameters = new ArrayList<>();
        if (!keyword.isEmpty()) {
            query.append(" AND (instr(n.title, ?) > 0 OR instr(n.place_name, ?) > 0)");
            parameters.add(keyword);
            parameters.add(keyword);
        }
        if (category != null) {
            query.append(" AND n.category = ?");
            parameters.add(category.name());
        }
        if (authorId != null) {
            query.append(" AND n.author_id = ?");
            parameters.add(authorId);
        }
        if (favoritedBy != null) {
            query.append(" AND EXISTS (SELECT 1 FROM note_favorites f WHERE f.note_id = n.id AND f.user_id = ?)");
            parameters.add(favoritedBy);
        }
        query.append(" ORDER BY n.created_at DESC, n.id DESC");
        List<PlaceNote> notes = new ArrayList<>();
        try (Cursor rows = database.getReadableDatabase().rawQuery(query.toString(), parameters.toArray(new String[0]))) {
            while (rows.moveToNext()) notes.add(readNote(rows));
        }
        return notes;
    }

    private PlaceNote readNote(Cursor row) {
        long id = number(row, "id");
        List<NotePhoto> photos = new ArrayList<>();
        try (Cursor items = database.getReadableDatabase().query(
                "note_photos", null, "note_id = ?", args(id), null, null, "sort_order")) {
            while (items.moveToNext()) {
                photos.add(new NotePhoto(number(items, "id"), id, value(items, "local_path"),
                        items.getInt(items.getColumnIndexOrThrow("sort_order"))));
            }
        }
        return new PlaceNote(id, value(row, "author_id"), value(row, "place_id"), value(row, "place_name"),
                value(row, "address"), Category.valueOf(value(row, "category")), value(row, "title"),
                value(row, "content"), number(row, "created_at"), Collections.unmodifiableList(photos));
    }

    public String notePhotoPath(long photoId) {
        try (Cursor row = database.getReadableDatabase().query(
                "note_photos", new String[]{"local_path"}, "id = ?", args(photoId), null, null, null)) {
            return row.moveToFirst() ? row.getString(0) : null;
        }
    }

    public long insertComment(long noteId, String authorId, String content, long time) {
        ContentValues values = new ContentValues();
        values.put("note_id", noteId);
        values.put("author_id", authorId);
        values.put("content", content);
        values.put("created_at", time);
        return database.getWritableDatabase().insertOrThrow("note_comments", null, values);
    }

    public List<NoteComment> comments(long noteId) {
        List<NoteComment> comments = new ArrayList<>();
        try (Cursor rows = database.getReadableDatabase().query("note_comments", null, "note_id = ?",
                args(noteId), null, null, "created_at, id")) {
            while (rows.moveToNext()) {
                comments.add(new NoteComment(number(rows, "id"), noteId, value(rows, "author_id"),
                        value(rows, "content"), number(rows, "created_at")));
            }
        }
        return comments;
    }

    public boolean deleteComment(long commentId, String authorId) {
        return database.getWritableDatabase().delete("note_comments", "id = ? AND author_id = ?",
                new String[]{Long.toString(commentId), authorId}) == 1;
    }

    public boolean isFavorite(long noteId, String userId) {
        try (Cursor row = database.getReadableDatabase().query("note_favorites", new String[]{"note_id"},
                "note_id = ? AND user_id = ?", new String[]{Long.toString(noteId), userId}, null, null, null)) {
            return row.moveToFirst();
        }
    }

    public void setFavorite(long noteId, String userId, boolean favorite) {
        SQLiteDatabase db = database.getWritableDatabase();
        if (favorite) {
            ContentValues values = new ContentValues();
            values.put("note_id", noteId);
            values.put("user_id", userId);
            db.insertWithOnConflict("note_favorites", null, values, SQLiteDatabase.CONFLICT_IGNORE);
        } else {
            db.delete("note_favorites", "note_id = ? AND user_id = ?", new String[]{Long.toString(noteId), userId});
        }
    }

    public NoteLikes noteLikes(long noteId, String userId) {
        try (Cursor row = database.getReadableDatabase().rawQuery(
                "SELECT COUNT(*), COALESCE(MAX(user_id = ?), 0) FROM note_likes WHERE note_id = ?",
                new String[]{userId, Long.toString(noteId)})) {
            row.moveToFirst();
            return new NoteLikes(row.getLong(0), row.getInt(1) == 1);
        }
    }

    public void setLike(long noteId, String userId, boolean liked) {
        SQLiteDatabase db = database.getWritableDatabase();
        if (liked) {
            ContentValues values = new ContentValues();
            values.put("note_id", noteId);
            values.put("user_id", userId);
            db.insertWithOnConflict("note_likes", null, values, SQLiteDatabase.CONFLICT_IGNORE);
        } else {
            db.delete("note_likes", "note_id = ? AND user_id = ?", new String[]{Long.toString(noteId), userId});
        }
    }

    public long insertGroupMessage(GroupMessage message) {
        ContentValues values = new ContentValues();
        values.put("ride_id", message.rideId());
        values.put("sender_id", message.senderId());
        values.put("message_type", message.messageType().name());
        values.put("text", message.text());
        values.put("photo_path", message.photoPath());
        values.put("latitude", message.latitude());
        values.put("longitude", message.longitude());
        values.put("created_at", message.createdAt());
        return database.getWritableDatabase().insertOrThrow("ride_group_messages", null, values);
    }

    public List<GroupMessage> groupMessages(long rideId) {
        List<GroupMessage> messages = new ArrayList<>();
        try (Cursor rows = database.getReadableDatabase().query("ride_group_messages", null, "ride_id = ?",
                args(rideId), null, null, "created_at, id")) {
            while (rows.moveToNext()) {
                messages.add(new GroupMessage(number(rows, "id"), rideId, value(rows, "sender_id"),
                        MessageType.valueOf(value(rows, "message_type")), value(rows, "text"),
                        value(rows, "photo_path"), coordinate(rows, "latitude"), coordinate(rows, "longitude"),
                        number(rows, "created_at")));
            }
        }
        return messages;
    }

    public String groupPhotoPath(long rideId, long messageId) {
        try (Cursor row = database.getReadableDatabase().query("ride_group_messages", new String[]{"photo_path"},
                "ride_id = ? AND id = ?", new String[]{Long.toString(rideId), Long.toString(messageId)},
                null, null, null)) {
            return row.moveToFirst() ? row.getString(0) : null;
        }
    }

    public String importPhoto(Uri source) {
        if (source == null || (!"content".equals(source.getScheme()) && !"file".equals(source.getScheme())
                && !"android.resource".equals(source.getScheme()))) {
            throw new RuleViolation("请选择一张图片。");
        }
        if (!mediaDirectory.isDirectory() && !mediaDirectory.mkdirs() && !mediaDirectory.isDirectory()) {
            throw new RuleViolation("暂时无法保存照片。");
        }
        String path = UUID.randomUUID() + ".image";
        File file = new File(mediaDirectory, path);
        try (InputStream input = context.getContentResolver().openInputStream(source);
             FileOutputStream output = new FileOutputStream(file)) {
            if (input == null) throw new IOException("Missing photo");
            byte[] buffer = new byte[8192];
            for (int count; (count = input.read(buffer)) != -1;) output.write(buffer, 0, count);
            if (file.length() == 0) throw new IOException("Empty photo");
            return path;
        } catch (IOException | SecurityException error) {
            file.delete();
            throw new RuleViolation("无法读取这张照片，请重新选择。");
        }
    }

    public void discardPhoto(String localPath) {
        new File(mediaDirectory, localPath).delete();
    }

    public File photoFile(String localPath) {
        if (localPath == null) throw new RuleViolation("没有找到照片。");
        File file = new File(mediaDirectory, localPath);
        if (!file.isFile()) throw new RuleViolation("没有找到照片。");
        return file;
    }

    private static String[] args(long id) { return new String[]{Long.toString(id)}; }
    private static String value(Cursor row, String column) { return row.getString(row.getColumnIndexOrThrow(column)); }
    private static long number(Cursor row, String column) { return row.getLong(row.getColumnIndexOrThrow(column)); }

    private static Double coordinate(Cursor row, String column) {
        int index = row.getColumnIndexOrThrow(column);
        return row.isNull(index) ? null : row.getDouble(index);
    }
}
