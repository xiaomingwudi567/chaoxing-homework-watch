package com.cxwatch;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

/** 学习通数据层：登录态、抓作业、本地缓存 */
public class Repo {

    public static final String PREFS = "cxwatch";
    public static final String KEY_COOKIES = "cookies";     // "k=v; k2=v2"
    public static final String KEY_UID = "uid";
    public static final String KEY_ITEMS = "items";         // JSON
    public static final String KEY_UPDATED = "updated";
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_FIRED = "fired";         // JSON: {key:[levels]}

    public static final String UA =
        "Mozilla/5.0 (Linux; Android 14; 2211133C) AppleWebKit/537.36 "
        + "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";

    /** 作业类活动类型 */
    public static final int[] WORK_TYPES = {35, 42, 43, 45, 77};

    /** 提醒阶梯（小时） */
    public static final double[] LADDER = {168, 72, 48, 24, 12, 6, 3, 2, 1, 0.5};

    public static class Item {
        public String course = "";
        public String name = "";
        public long startTs = 0;
        public long endTs = 0;
        public boolean done = false;
        public int type = 0;

        /** 从发布到截止的进度 0..100；没有开始时间时返回 -1 */
        public int progressPct() {
            if (startTs <= 0 || endTs <= startTs) return -1;
            long now = System.currentTimeMillis() / 1000;
            double r = (now - startTs) * 100.0 / (endTs - startTs);
            if (r < 0) return 0;
            if (r > 100) return 100;
            return (int) Math.round(r);
        }

        public double leftHours() {
            return (endTs - System.currentTimeMillis() / 1000.0) / 3600.0;
        }

        public String key() {
            return course + "|" + name + "|" + endTs;
        }
    }

    // ---------- 存储 ----------

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean hasLogin(Context c) {
        String ck = prefs(c).getString(KEY_COOKIES, "");
        return ck != null && ck.contains("_uid");
    }

    public static void saveCookies(Context c, String cookieHeader, String uid) {
        prefs(c).edit().putString(KEY_COOKIES, cookieHeader)
                .putString(KEY_UID, uid == null ? "" : uid).apply();
    }

    public static String cookieHeader(Context c) {
        return prefs(c).getString(KEY_COOKIES, "");
    }

    public static List<Item> items(Context c) {
        List<Item> out = new ArrayList<>();
        String raw = prefs(c).getString(KEY_ITEMS, "");
        if (raw == null || raw.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Item it = new Item();
                it.course = o.optString("course");
                it.name = o.optString("name");
                it.startTs = o.optLong("startTs");
                it.endTs = o.optLong("endTs");
                it.done = o.optBoolean("done");
                it.type = o.optInt("type");
                out.add(it);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static void saveItems(Context c, List<Item> list) {
        JSONArray arr = new JSONArray();
        for (Item it : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("course", it.course);
                o.put("name", it.name);
                o.put("startTs", it.startTs);
                o.put("endTs", it.endTs);
                o.put("done", it.done);
                o.put("type", it.type);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        prefs(c).edit().putString(KEY_ITEMS, arr.toString())
                .putLong(KEY_UPDATED, System.currentTimeMillis()).apply();
    }

    public static void saveFired(Context c, JSONObject fired) {
        prefs(c).edit().putString(KEY_FIRED, fired.toString()).apply();
    }

    public static JSONObject fired(Context c) {
        String raw = prefs(c).getString(KEY_FIRED, "");
        if (raw == null || raw.isEmpty()) return new JSONObject();
        try {
            return new JSONObject(raw);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    // ---------- 网络 ----------

    public static String httpGet(String url, String cookieHeader, Map<String, String> extra)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("User-Agent", UA);
        conn.setRequestProperty("Referer", "https://i.chaoxing.com/base");
        conn.setRequestProperty("Accept", "application/json, text/plain, */*");
        if (cookieHeader != null && !cookieHeader.isEmpty())
            conn.setRequestProperty("Cookie", cookieHeader);
        if (extra != null) {
            for (Map.Entry<String, String> e : extra.entrySet())
                conn.setRequestProperty(e.getKey(), e.getValue());
        }
        int code = conn.getResponseCode();
        CookieJar.absorb(conn);
        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        if (is != null) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
        }
        conn.disconnect();
        return new String(bos.toByteArray(), "UTF-8");
    }

    public static String httpPost(String url, String cookieHeader, String body)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("User-Agent", UA);
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        conn.setRequestProperty("X-Requested-With", "XMLHttpRequest");
        if (cookieHeader != null && !cookieHeader.isEmpty())
            conn.setRequestProperty("Cookie", cookieHeader);
        OutputStream os = conn.getOutputStream();
        os.write(body.getBytes("UTF-8"));
        os.close();

        CookieJar.absorb(conn);
        int code = conn.getResponseCode();
        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        if (is != null) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
        }
        conn.disconnect();
        JSONObject wrap = new JSONObject();
        wrap.put("body", new String(bos.toByteArray(), "UTF-8"));
        wrap.put("cookies", CookieJar.header());
        return wrap.toString();
    }


    /** 默认学校 id：只在本机数据里完全读不到 fid 时才用（兼容原作者所在单位） */
    public static final String DEFAULT_FID = "5250";

    /**
     * 取这门课所属的学校/单位 id。
     * 优先级：课程数据 → 外层频道 → 登录 Cookie → 默认值。
     * 写死一个值会导致其他学校的账号拉不到作业，所以这里逐级回落。
     */
    private static String pickFid(JSONObject d0, JSONObject courseWrap, JSONObject ch, JSONObject content) {
        String[] cands = {
                field(d0, "fid"), field(courseWrap, "fid"), field(ch, "fid"), field(content, "fid"),
                CookieJar.get("fid"), CookieJar.get("FID")
        };
        for (String v : cands) {
            if (v != null && !v.isEmpty() && !"0".equals(v) && !"null".equals(v)) return v;
        }
        return DEFAULT_FID;
    }

    private static String field(JSONObject o, String k) {
        if (o == null) return "";
        try {
            String v = o.optString(k, "");
            return v == null ? "" : v.trim();
        } catch (Throwable t) {
            return "";
        }
    }

    /** 抓所有课程的作业，返回 items；cookie 失效返回 null */
    public static List<Item> fetchAll(Context c) throws Exception {
        String ck = cookieHeader(c);
        String coursesRaw = httpGet(
                "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json", ck, null);
        if (!coursesRaw.trim().startsWith("{")) return null;

        JSONObject root = new JSONObject(coursesRaw);
        if (root.optInt("result") != 1) return null;

        JSONArray channels = root.optJSONArray("channelList");
        if (channels == null) return null;

        List<Item> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        long now = System.currentTimeMillis() / 1000;

        for (int i = 0; i < channels.length(); i++) {
            JSONObject ch = channels.optJSONObject(i);
            if (ch == null) continue;
            JSONObject content = ch.optJSONObject("content");
            if (content == null) continue;
            JSONObject courseWrap = content.optJSONObject("course");
            if (courseWrap == null) continue;
            JSONArray datas = courseWrap.optJSONArray("data");
            if (datas == null || datas.length() == 0) continue;
            JSONObject d0 = datas.optJSONObject(0);
            if (d0 == null) continue;

            String courseName = d0.optString("name", "");
            // 学校/单位 id 不能写死：不同同学的 fid 不同，写死会让别人抓不到作业
            String fid = pickFid(d0, courseWrap, ch, content);
            long courseId = d0.optLong("id", 0);
            long classId = ch.optLong("key", 0);
            if (courseId == 0 || classId == 0) continue;

            String u = "https://mobilelearn.chaoxing.com/v2/apis/active/student/activelist"
                    + "?fid=" + fid + "&classId=" + classId + "&courseId=" + courseId;
            String raw;
            try {
                raw = httpGet(u, ck, null);
            } catch (Exception e) {
                continue;
            }
            if (!raw.trim().startsWith("{")) continue;
            JSONObject j = new JSONObject(raw);
            JSONObject data = j.optJSONObject("data");
            if (data == null) continue;
            JSONArray al = data.optJSONArray("activeList");
            if (al == null) continue;

            for (int k = 0; k < al.length(); k++) {
                JSONObject a = al.optJSONObject(k);
                if (a == null) continue;
                int type = a.optInt("activeType", -1);
                if (!isWorkType(type)) continue;

                long endTs = 0;
                Object endRaw = a.opt("endTime");
                if (endRaw instanceof Number) {
                    long v = ((Number) endRaw).longValue();
                    if (v > 100000000000L) endTs = v / 1000; else if (v > 1000000000L) endTs = v;
                } else if (endRaw instanceof String) {
                    String s = (String) endRaw;
                    if (!s.isEmpty()) {
                        try {
                            long v = Long.parseLong(s);
                            endTs = v > 100000000000L ? v / 1000 : v;
                        } catch (Exception ignored) {
                        }
                    }
                }

                long startTs = 0;
                Object stRaw = a.opt("startTime");
                if (stRaw instanceof Number) {
                    long v = ((Number) stRaw).longValue();
                    if (v > 100000000000L) startTs = v / 1000; else if (v > 1000000000L) startTs = v;
                } else if (stRaw instanceof String) {
                    String s2 = (String) stRaw;
                    if (!s2.isEmpty()) {
                        try {
                            long v = Long.parseLong(s2);
                            startTs = v > 100000000000L ? v / 1000 : v;
                        } catch (Exception ignored) {}
                    }
                }

                Item it = new Item();
                it.course = courseName;
                it.startTs = startTs;
                it.name = a.optString("nameOne", "");
                it.type = type;
                it.endTs = endTs;
                it.done = a.optInt("status", 0) == 2;

                String key = it.key();
                if (seen.contains(key)) continue;
                seen.add(key);
                out.add(it);
            }
        }

        Collections.sort(out, new Comparator<Item>() {
            public int compare(Item a, Item b) {
                return Long.compare(a.endTs, b.endTs);
            }
        });
        return out;
    }

    static boolean isWorkType(int t) {
        for (int w : WORK_TYPES) if (w == t) return true;
        return false;
    }

    /** 未交、有截止时间、未过期，按剩余时间升序 */
    public static List<Item> pending(Context c) {
        List<Item> all = items(c);
        List<Item> out = new ArrayList<>();
        long now = System.currentTimeMillis() / 1000;
        for (Item it : all) {
            if (!it.done && it.endTs > now) out.add(it);
        }
        Collections.sort(out, new Comparator<Item>() {
            public int compare(Item a, Item b) {
                return Long.compare(a.endTs, b.endTs);
            }
        });
        return out;
    }

    // ---------- 格式化 ----------

    public static String human(double h) {
        if (h >= 48) {
            double d = h / 24.0;
            return String.format(java.util.Locale.US, "%.1f", d) + "天";
        }
        if (h >= 1) {
            int hh = (int) h;
            int mm = (int) Math.round((h - hh) * 60);
            if (mm == 60) { hh++; mm = 0; }
            return hh + "小时" + mm + "分";
        }
        return Math.max(1, (int) Math.round(h * 60)) + "分钟";
    }

    public static String humanShort(double h) {
        if (h >= 48) return ((int) (h / 24)) + "天" + ((int) Math.round(h % 24)) + "h";
        if (h >= 1) return ((int) h) + "h" + ((int) Math.round((h % 1) * 60)) + "m";
        return Math.max(1, (int) Math.round(h * 60)) + "m";
    }

    /** 落在哪一档；不在任何档返回 -1 */
    public static double levelOf(double leftH) {
        for (double th : LADDER) if (leftH <= th) return th;
        return -1;
    }
}
