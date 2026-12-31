package dev.packetsk.packet;

import java.util.Locale;

public final class Names {
    private Names() {}

    public static String words(String name) {
        return name.replace("IDs", "Ids").replace('_', ' ').replaceAll("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])", " ").toLowerCase(Locale.ENGLISH);
    }

    public static String normalize(String input) {
        return input.strip().toLowerCase(Locale.ENGLISH).replaceAll("[ _-]+", " ");
    }

    public static String closest(String word, Iterable<String> options) {
        String best = null;
        int limit = Math.max(2, word.length() / 3) + 1;
        for (String option : options) {
            if (Math.abs(option.length() - word.length()) >= limit) continue;
            int d = distance(word, option);
            if (d < limit) {
                limit = d;
                best = option;
            }
        }
        return best;
    }

    private static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1], current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) previous[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int change = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1], previous[j]) + 1, previous[j - 1] + change);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }
}
