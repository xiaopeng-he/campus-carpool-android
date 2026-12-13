package com.hexp.campuscarpool.domain;

import org.junit.Test;

import static org.junit.Assert.*;

public final class GroupDraftTest {
    @Test public void textUsesTrimmedUnicodeLength() {
        assertEquals("我在东门", GroupDraft.text("　我在东门 \n").text());
        assertThrows(RuleViolation.class, () -> GroupDraft.text("　\t"));
        StringBuilder emoji = new StringBuilder();
        for (int i = 0; i < 200; i++) emoji.appendCodePoint(0x1f68c);
        assertEquals(emoji.toString(), GroupDraft.text(emoji.toString()).text());
        assertThrows(RuleViolation.class, () -> GroupDraft.text(emoji + "门"));
    }

    @Test public void onlyAppRelativePhotoPathsAreAccepted() {
        assertNull(GroupDraft.photo("ride_group_photos/abcdef-123.jpg", null).text());
        assertThrows(RuleViolation.class, () -> GroupDraft.photo("/etc/photo.jpg", null));
        assertThrows(RuleViolation.class, () -> GroupDraft.photo("../secret.jpg", null));
        assertThrows(RuleViolation.class, () -> GroupDraft.photo("ride_group_photos/../secret.jpg", null));
        assertThrows(RuleViolation.class, () -> GroupDraft.photo("content://photos/1", null));
    }

    @Test public void locationMustBeFiniteAndInRangeWithOptionalNote() {
        GroupDraft atGate = GroupDraft.location(39.88, 116.2, "  东门  ");
        assertEquals(Double.valueOf(39.88), atGate.latitude());
        assertEquals("东门", atGate.text());
        assertNull(GroupDraft.location(0, 0, null).text());
        assertThrows(RuleViolation.class, () -> GroupDraft.location(Double.NaN, 1, null));
        assertThrows(RuleViolation.class, () -> GroupDraft.location(91, 1, null));
        assertThrows(RuleViolation.class, () -> GroupDraft.location(1, 181, null));
    }
}
