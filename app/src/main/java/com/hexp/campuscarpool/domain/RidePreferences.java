package com.hexp.campuscarpool.domain;

import java.util.ArrayList;
import java.util.List;

public record RidePreferences(Window window, Air air, Luggage luggage, String note) {
    public interface Choice {
        String label();
    }

    public enum Window implements Choice {
        DISCUSS("现场协商"), OPEN("倾向开窗"), CLOSED("倾向关窗");

        private final String label;
        Window(String label) { this.label = label; }
        public String label() { return label; }
    }

    public enum Air implements Choice {
        DISCUSS("现场协商"), ON("倾向开空调"), OFF("倾向不开空调");

        private final String label;
        Air(String label) { this.label = label; }
        public String label() { return label; }
    }

    public enum Luggage implements Choice {
        DISCUSS("暂不说明"), BACKPACK("轻装背包"), SUITCASE("一件行李箱"), MULTIPLE("多件或大件行李");

        private final String label;
        Luggage(String label) { this.label = label; }
        public String label() { return label; }
    }

    public static final RidePreferences NONE = new RidePreferences(
            Window.DISCUSS, Air.DISCUSS, Luggage.DISCUSS, "");

    public RidePreferences {
        note = note == null ? "" : note.trim();
        if (note.codePointCount(0, note.length()) > 80) {
            throw new RuleViolation("同行备注最多 80 字。");
        }
    }

    public String summary() {
        List<String> choices = new ArrayList<>(3);
        if (window != Window.DISCUSS) choices.add(window.label());
        if (air != Air.DISCUSS) choices.add(air.label());
        if (luggage != Luggage.DISCUSS) choices.add(luggage.label());
        return String.join(" · ", choices);
    }
}
