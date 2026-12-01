package dev.rivoo.minecraft.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * O que o core usava do Java 9 a 17, em Java 8: o core roda também em servidores antigos (Spigot 1.8.8
 * costuma rodar em Java 8). Mesmo comportamento das versões novas.
 */
public final class J8 {
    private J8() {
    }

    /** List.of: imutável. */
    @SafeVarargs
    public static <T> List<T> list(T... items) {
        return Collections.unmodifiableList(new ArrayList<>(Arrays.asList(items)));
    }

    /** List.copyOf: cópia imutável. */
    public static <T> List<T> copyOf(Collection<? extends T> items) {
        return Collections.unmodifiableList(new ArrayList<T>(items));
    }

    /** Set.of: imutável. */
    @SafeVarargs
    public static <T> Set<T> set(T... items) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(items)));
    }

    /** String.isBlank. */
    public static boolean isBlank(String s) {
        return s.trim().isEmpty() && s.codePoints().allMatch(Character::isWhitespace);
    }

    /** String.strip: tira o espaço (Unicode) das pontas. */
    public static String strip(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && Character.isWhitespace(s.charAt(start))) start++;
        while (end > start && Character.isWhitespace(s.charAt(end - 1))) end--;
        return s.substring(start, end);
    }

    /** Files.readString em UTF-8. */
    public static String readString(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    /** Files.writeString em UTF-8. */
    public static void writeString(Path file, String text, OpenOption... options) throws IOException {
        Files.write(file, text.getBytes(StandardCharsets.UTF_8), options);
    }
}
