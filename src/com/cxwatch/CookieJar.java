package com.cxwatch;

import java.net.HttpURLConnection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 极简 Cookie 罐：跨请求保存 JSESSIONID 等会话 cookie。
 * 学习通扫码登录必须全程同一个会话，否则 getauthstatus 永远返回未登录。
 */
public class CookieJar {

    private static final Map<String, String> jar = new LinkedHashMap<>();

    public static synchronized void clear() {
        jar.clear();
    }

    /** 从响应里吸收 Set-Cookie */
    public static synchronized void absorb(HttpURLConnection conn) {
        try {
            Map<String, List<String>> hdr = conn.getHeaderFields();
            for (Map.Entry<String, List<String>> e : hdr.entrySet()) {
                if (e.getKey() == null) continue;
                if (!e.getKey().equalsIgnoreCase("Set-Cookie")) continue;
                for (String raw : e.getValue()) {
                    if (raw == null) continue;
                    int semi = raw.indexOf(';');
                    String pair = (semi > 0 ? raw.substring(0, semi) : raw).trim();
                    int eq = pair.indexOf('=');
                    if (eq <= 0) continue;
                    String k = pair.substring(0, eq).trim();
                    String v = pair.substring(eq + 1).trim();
                    if (k.isEmpty()) continue;
                    jar.put(k, v);
                }
            }
        } catch (Exception ignored) {
        }
    }

    /** 手动合并一段 "k=v; k2=v2" */
    public static synchronized void absorbString(String setCookieHeader) {
        if (setCookieHeader == null) return;
        for (String part : setCookieHeader.split(";")) {
            String s = part.trim();
            int eq = s.indexOf('=');
            if (eq <= 0) continue;
            String k = s.substring(0, eq).trim();
            String v = s.substring(eq + 1).trim();
            String lower = k.toLowerCase();
            if (lower.equals("path") || lower.equals("domain") || lower.equals("expires")
                    || lower.equals("max-age") || lower.equals("samesite")
                    || lower.equals("secure") || lower.equals("httponly")) continue;
            jar.put(k, v);
        }
    }

    /** 导出为 Cookie 请求头 */
    public static synchronized String header() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : jar.entrySet()) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(e.getKey()).append("=").append(e.getValue());
        }
        return sb.toString();
    }

    /** 从当前罐里取某值 */
    public static synchronized String get(String key) {
        return jar.get(key);
    }

    public static synchronized void load(String header) {
        jar.clear();
        absorbString(header);
    }
}
