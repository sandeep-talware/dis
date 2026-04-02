package com.dis.common.utils;
public final class StringUtils {
    private StringUtils() {}
    public static boolean isBlank(String s) { return s == null || s.isBlank(); }
    public static boolean isNotBlank(String s) { return !isBlank(s); }
    public static String truncate(String s, int maxLen) {
        if (s == null || s.length() <= maxLen) return s;
        return s.substring(0, maxLen - 1) + "...";
    }
}
