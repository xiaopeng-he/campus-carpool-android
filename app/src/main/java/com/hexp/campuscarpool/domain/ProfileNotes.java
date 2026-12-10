package com.hexp.campuscarpool.domain;

import java.util.List;

public record ProfileNotes(boolean available, List<Note> authored, List<Note> favorites) {
    public record Note(long id, String title, String placeName, long createdAt) {}
}
