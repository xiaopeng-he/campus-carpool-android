package com.hexp.campuscarpool.domain;

import com.hexp.campuscarpool.domain.CommunityRecords.MessageType;

import java.util.Objects;
import java.util.regex.Pattern;

/** Local composer state only. Membership, timestamps and message storage belong to CommunityService. */
public record GroupDraft(MessageType messageType, String text, String photoPath,
                         Double latitude, Double longitude) {
    public static final int TEXT_LIMIT = 200;
    public static final String PHOTO_DIRECTORY = "ride_group_photos";
    private static final Pattern PHOTO_PATH = Pattern.compile(
            PHOTO_DIRECTORY + "/[a-zA-Z0-9_-]{1,100}\\.(?:jpg|jpeg|png|webp)");

    public static boolean isPhotoPath(String path) {
        return path != null && PHOTO_PATH.matcher(path).matches();
    }

    public GroupDraft {
        Objects.requireNonNull(messageType);
        text = normalizeText(text);
        switch (messageType) {
            case TEXT -> {
                if (text == null) throw new RuleViolation("请输入 1 至 200 字的消息。");
                if (photoPath != null || latitude != null || longitude != null) invalid();
            }
            case PHOTO -> {
                if (!isPhotoPath(photoPath)) throw new RuleViolation("请选择一张有效的照片。");
                if (latitude != null || longitude != null) invalid();
            }
            case LOCATION -> {
                if (photoPath != null || !within(latitude, 90) || !within(longitude, 180)) {
                    throw new RuleViolation("位置无效，请重新获取或发送文字。");
                }
            }
        }
    }

    public static GroupDraft text(String text) {
        return new GroupDraft(MessageType.TEXT, text, null, null, null);
    }

    public static GroupDraft photo(String path, String text) {
        return new GroupDraft(MessageType.PHOTO, text, path, null, null);
    }

    public static GroupDraft location(double latitude, double longitude, String text) {
        return new GroupDraft(MessageType.LOCATION, text, null, latitude, longitude);
    }

    private static boolean within(Double value, double maximum) {
        return value != null && Double.isFinite(value) && Math.abs(value) <= maximum;
    }

    private static void invalid() {
        throw new RuleViolation("消息包含不适用于该类型的附件。");
    }

    private static String normalizeText(String value) {
        if (value == null) return null;
        int start = 0;
        int end = value.length();
        while (start < end && isSpace(value.codePointAt(start))) {
            start += Character.charCount(value.codePointAt(start));
        }
        while (end > start && isSpace(value.codePointBefore(end))) {
            end -= Character.charCount(value.codePointBefore(end));
        }
        if (start == end) return null;
        if (value.codePointCount(start, end) > TEXT_LIMIT) {
            throw new RuleViolation("文字说明不能超过 200 字。");
        }
        return value.substring(start, end);
    }

    private static boolean isSpace(int value) {
        return Character.isWhitespace(value) || Character.isSpaceChar(value);
    }
}
