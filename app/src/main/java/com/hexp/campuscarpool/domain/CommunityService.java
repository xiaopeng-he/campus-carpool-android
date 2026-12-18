package com.hexp.campuscarpool.domain;

import android.net.Uri;

import com.hexp.campuscarpool.data.CarpoolStore;
import com.hexp.campuscarpool.data.CommunityStore;
import com.hexp.campuscarpool.domain.CommunityRecords.Category;
import com.hexp.campuscarpool.domain.CommunityRecords.GroupMessage;
import com.hexp.campuscarpool.domain.CommunityRecords.MessageType;
import com.hexp.campuscarpool.domain.CommunityRecords.NoteComment;
import com.hexp.campuscarpool.domain.CommunityRecords.NoteLikes;
import com.hexp.campuscarpool.domain.CommunityRecords.PlaceNote;
import com.hexp.campuscarpool.domain.CommunityRecords.RideGroup;
import com.hexp.campuscarpool.domain.TripRecords.Application;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripRecords.Status;

import java.io.File;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class CommunityService {
    private final CarpoolStore store;
    private final CommunityStore data;
    private final String userId;
    private final Clock clock;

    CommunityService(CarpoolStore store, String userId, Clock clock) {
        this.store = store;
        this.data = store.community();
        this.userId = userId;
        this.clock = clock;
    }

    public long publishNote(String placeId, String placeName, String address, Category category,
                            String title, String content, List<Uri> photos) {
        String validTitle = requiredText(title, 40, "标题");
        String validContent = requiredText(content, 1000, "正文");
        if (category == null) throw new RuleViolation("请选择笔记分类。");
        if (photos != null && photos.size() > 3) throw new RuleViolation("最多可以上传 3 张图片。");
        String catalogId = trimmed(placeId);
        Catalog.Place place = catalogId.isEmpty() ? null : Catalog.ridePlace(catalogId);
        String name = place == null ? requiredText(placeName, 0, "地点名称") : place.name();
        String location = place == null ? requiredText(address, 0, "地址") : place.address();
        PlaceNote note = new PlaceNote(0, userId, place == null ? null : place.id(), name, location,
                category, validTitle, validContent, clock.millis(), Collections.emptyList());

        List<String> paths = new ArrayList<>();
        try {
            if (photos != null) {
                for (Uri photo : photos) paths.add(data.importPhoto(photo));
            }
            return store.transaction(() -> data.insertNote(note, paths));
        } catch (RuntimeException failure) {
            paths.forEach(data::discardPhoto);
            throw failure;
        }
    }

    public void ensureDemoNotes() {
        data.ensureDemoNotes(clock.millis());
    }

    public List<PlaceNote> listNotes(String keyword, Category category) {
        return data.notes(trimmed(keyword), category, null, null);
    }

    public List<PlaceNote> listMyNotes() {
        return data.notes("", null, userId, null);
    }

    public List<PlaceNote> listFavoriteNotes() {
        return data.notes("", null, null, userId);
    }

    public PlaceNote getNote(long noteId) {
        PlaceNote note = data.note(noteId);
        if (note == null) throw new RuleViolation("这篇地点笔记不存在。");
        return note;
    }

    public File getNotePhotoFile(long photoId) {
        return data.photoFile(data.notePhotoPath(photoId));
    }

    public List<NoteComment> listComments(long noteId) {
        requireNote(noteId);
        return data.comments(noteId);
    }

    public long addComment(long noteId, String content) {
        requireNote(noteId);
        return data.insertComment(noteId, userId, requiredText(content, 200, "评论"), clock.millis());
    }

    public void deleteMyComment(long commentId) {
        if (!data.deleteComment(commentId, userId)) throw new RuleViolation("只能删除自己的评论。");
    }

    public boolean isNoteFavorite(long noteId) {
        requireNote(noteId);
        return data.isFavorite(noteId, userId);
    }

    public void setNoteFavorite(long noteId, boolean favorite) {
        requireNote(noteId);
        data.setFavorite(noteId, userId, favorite);
    }

    public NoteLikes noteLikes(long noteId) {
        return data.noteLikes(noteId, userId);
    }

    public NoteLikes setNoteLiked(long noteId, boolean liked) {
        return store.transaction(() -> {
            requireNote(noteId);
            data.setLike(noteId, userId, liked);
            return noteLikes(noteId);
        });
    }

    private void requireNote(long noteId) {
        if (!data.noteExists(noteId)) throw new RuleViolation("这篇地点笔记不存在。");
    }

    public static boolean isRideGroupMember(Ride ride, String account, Application application) {
        return ride.ownerId().equals(account) || (application != null
                && application.rideId() == ride.id() && application.applicantId().equals(account)
                && application.status() == Status.CONFIRMED);
    }

    public RideGroup getRideGroup(long rideId) {
        Ride ride = requireGroupMember(rideId);
        List<String> members = new ArrayList<>();
        members.add(ride.ownerId());
        for (Application application : store.applicationsForRide(rideId)) {
            if (application.status() == Status.CONFIRMED) members.add(application.applicantId());
        }
        return new RideGroup(ride, Collections.unmodifiableList(members));
    }

    public List<GroupMessage> listGroupMessages(long rideId) {
        requireGroupMember(rideId);
        return data.groupMessages(rideId);
    }

    public File getGroupPhotoFile(long rideId, long messageId) {
        requireGroupMember(rideId);
        return data.photoFile(data.groupPhotoPath(rideId, messageId));
    }

    public long sendGroupText(long rideId, String text) {
        return sendGroupMessage(rideId, MessageType.TEXT, requiredText(text, 200, "消息"), null, null, null);
    }

    public long sendGroupPhoto(long rideId, Uri photo, String caption) {
        requireWritableGroup(rideId);
        String text = optionalCaption(caption);
        String path = data.importPhoto(photo);
        try {
            return sendGroupMessage(rideId, MessageType.PHOTO, text, path, null, null);
        } catch (RuntimeException failure) {
            data.discardPhoto(path);
            throw failure;
        }
    }

    public long sendGroupLocation(long rideId, double latitude, double longitude, String caption) {
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude)
                || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
            throw new RuleViolation("位置坐标无效，请重新定位。");
        }
        return sendGroupMessage(rideId, MessageType.LOCATION, optionalCaption(caption), null, latitude, longitude);
    }

    private long sendGroupMessage(long rideId, MessageType type, String text, String path,
                                  Double latitude, Double longitude) {
        return store.transaction(() -> {
            requireWritableGroup(rideId);
            return data.insertGroupMessage(new GroupMessage(0, rideId, userId, type, text, path,
                    latitude, longitude, clock.millis()));
        });
    }

    private Ride requireGroupMember(long rideId) {
        Ride ride = store.ride(rideId);
        if (ride == null) throw new RuleViolation("拼车帖子不存在。");
        Application application = ride.ownerId().equals(userId) ? null : store.applicationForUser(rideId, userId);
        if (!isRideGroupMember(ride, userId, application)) {
            throw new RuleViolation("发布者和已确认的同行成员可以进入小群。");
        }
        return ride;
    }

    private void requireWritableGroup(long rideId) {
        if (requireGroupMember(rideId).cancelled()) {
            throw new RuleViolation("拼车已取消，小群停止发送。");
        }
    }

    private static String requiredText(String value, int max, String label) {
        String text = trimmed(value);
        if (text.isEmpty()) throw new RuleViolation("请填写" + label + "。");
        if (max > 0 && text.codePointCount(0, text.length()) > max) {
            throw new RuleViolation(label + "最多 " + max + " 字。");
        }
        return text;
    }

    private static String optionalCaption(String value) {
        String text = trimmed(value);
        return text.isEmpty() ? null : requiredText(text, 200, "说明");
    }

    private static String trimmed(String value) {
        return value == null ? "" : value.trim();
    }
}
