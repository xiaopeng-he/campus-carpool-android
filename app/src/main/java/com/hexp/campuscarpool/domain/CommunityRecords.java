package com.hexp.campuscarpool.domain;

import com.hexp.campuscarpool.domain.TripRecords.Ride;

import java.util.List;

public final class CommunityRecords {
    private CommunityRecords() {}

    public enum Category {
        FOOD("美食"), OUTDOORS("游玩"), EXHIBITION("看展"), SHOPPING("购物"), OTHER("其他");

        private final String label;

        Category(String label) { this.label = label; }

        public String label() { return label; }
    }

    public enum MessageType { TEXT, PHOTO, LOCATION }

    public record PlaceNote(long id, String authorId, String placeId, String placeName, String address,
                            Category category, String title, String content, long createdAt,
                            List<NotePhoto> photos) {}

    public record NoteLikes(long count, boolean liked) {}

    public record NotePhoto(long id, long noteId, String localPath, int sortOrder) {}

    public record NoteComment(long id, long noteId, String authorId, String content, long createdAt) {}

    public record RideGroup(Ride ride, List<String> memberIds) {}

    public record GroupMessage(long id, long rideId, String senderId, MessageType messageType, String text,
                               String photoPath, Double latitude, Double longitude, long createdAt) {}
}
