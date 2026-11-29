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

    public static final String SRC_ACT = "act";
    public static final String SRC_HW = "hw";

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
        public String src = SRC_ACT;   // act=活动流 hw=作业模块
        public long classId = 0;       // 所属班级，用于区分同名课程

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
                it.src = o.optString("src", SRC_ACT);
                it.classId = o.optLong("cls");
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
                o.put("src", it.src);
                o.put("cls", it.classId);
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
        conn.setRequestProperty("Accept-Encoding", "gzip");
        if (cookieHeader != null && !cookieHeader.isEmpty())
            conn.setRequestProperty("Cookie", cookieHeader);
        if (extra != null) {
            for (Map.Entry<String, String> e : extra.entrySet())
                conn.setRequestProperty(e.getKey(), e.getValue());
        }
        int code = conn.getResponseCode();
        CookieJar.absorb(conn);
        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (is != null && "gzip".equalsIgnoreCase(conn.getContentEncoding())) {
            is = new java.util.zip.GZIPInputStream(is);
        }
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


    /** 不再写死任何学校的 fid：读不到就留空，请求里也不带这个参数 */
    public static final String DEFAULT_FID = "";

    /**
     * 取这门课所属的学校/单位 id。
     * 优先级：课程数据 → 外层频道 → 登录 Cookie → 默认值。
     * 写死一个值会导致其他学校的账号拉不到作业，所以这里逐级回落。
     */
    public static String currentFid() {
        return pickFid(null, null, null, null);
    }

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

    // ---------- 抓取诊断 ----------
    // 只在这些开关打开时记录，正常使用时 diagBuf 为 null，零开销、不改抓取行为。

    private static final boolean PROBE_WORK = false;
    private static StringBuilder diagBuf;

    public static synchronized boolean diagActive() {
        return diagBuf != null;
    }

    public static synchronized void diagBegin() {
        diagBuf = new StringBuilder();
    }

    public static synchronized String diagEnd() {
        String s = diagBuf == null ? "" : diagBuf.toString();
        diagBuf = null;
        return s;
    }

    public static synchronized void diag(String line) {
        if (!App.DIAG) return;
        if (diagBuf != null) diagBuf.append(line).append('\n');
    }

    static String head(String s) {
        if (s == null) return "null";
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() <= 140 ? t : t.substring(0, 140) + "…";
    }

    /** 抓所有课程的作业，返回 items；cookie 失效返回 null */
    public static List<Item> fetchAll(Context c) throws Exception {
        return fetchAll(c, null);
    }

    /** only == null 表示抓全部课程（诊断用）；否则只抓给定 classId 的课程 */
    public static List<Item> fetchAll(Context c, java.util.Set<Long> only) throws Exception {
        String ck = cookieHeader(c);
        long tAll = System.currentTimeMillis();

        String coursesRaw = httpGet(
                "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json", ck, null);
        boolean coursesJson = coursesRaw.trim().startsWith("{");
        diag("课程列表: " + coursesRaw.length() + " 字节, JSON=" + coursesJson);
        if (!coursesJson) {
            diag("课程列表返回非 JSON，前 140 字: " + head(coursesRaw));
            return null;
        }

        JSONObject root = new JSONObject(coursesRaw);
        if (root.optInt("result") != 1) {
            diag("课程列表 result=" + root.optInt("result", -1) + "（非 1 视为未登录）");
            return null;
        }

        JSONArray channels = root.optJSONArray("channelList");
        if (channels == null) {
            diag("没有 channelList 字段");
            return null;
        }

        List<Item> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        long now = System.currentTimeMillis() / 1000;

        int nCourse = channels.length(), nOk = 0, nFail = 0, nSkip = 0;
        int nAct = 0, nWork = 0, nType = 0, nNoEnd = 0, nDup = 0, nDone = 0;
        java.util.Map<Integer, Integer> typeHist = new java.util.HashMap<>();
        java.util.Map<Integer, Integer> statusHist = new java.util.HashMap<>();
        java.util.List<String> noEndList = new java.util.ArrayList<>();
        int probeDone = 0;

        for (int i = 0; i < channels.length(); i++) {
            JSONObject ch = channels.optJSONObject(i);
            if (ch == null) { nSkip++; diag("[" + i + "] 跳过: channel 为空"); continue; }
            JSONObject content = ch.optJSONObject("content");
            if (content == null) { nSkip++; diag("[" + i + "] 跳过: 没有 content"); continue; }
            JSONObject courseWrap = content.optJSONObject("course");
            if (courseWrap == null) { nSkip++; diag("[" + i + "] 跳过: 没有 course"); continue; }
            JSONArray datas = courseWrap.optJSONArray("data");
            if (datas == null || datas.length() == 0) { nSkip++; diag("[" + i + "] 跳过: data 为空"); continue; }
            JSONObject d0 = datas.optJSONObject(0);
            if (d0 == null) { nSkip++; diag("[" + i + "] 跳过: data[0] 为空"); continue; }

            String courseName = d0.optString("name", "");
            String fid = pickFid(d0, courseWrap, ch, content);
            long courseId = d0.optLong("id", 0);
            long classId = ch.optLong("key", 0);
            if (only != null && !only.contains(classId)) {
                nSkip++;
                continue;
            }
            if (courseId == 0 || classId == 0) {
                nSkip++;
                diag("[" + i + "] 跳过: " + courseName + " (cid=" + courseId + " cls=" + classId + " 缺 id)");
                continue;
            }
            if (datas.length() > 1) {
                diag("[" + i + "] 注意: " + courseName + " 的 data 有 " + datas.length()
                        + " 条，只用了第 1 条");
            }

            String u = "https://mobilelearn.chaoxing.com/v2/apis/active/student/activelist"
                    + (fid.isEmpty() ? "?" : "?fid=" + fid + "&")
                    + "classId=" + classId + "&courseId=" + courseId;

            long t0 = System.currentTimeMillis();
            String raw = null;
            String err = null;
            try {
                raw = httpGet(u, ck, null);
            } catch (Exception e) {
                err = e.getClass().getSimpleName()
                        + (e.getMessage() == null ? "" : (": " + e.getMessage()));
            }
            long dt = System.currentTimeMillis() - t0;

            if (err != null) {
                nFail++;
                diag("[" + i + "] 活动流 失败 " + dt + "ms  " + courseName
                        + "  cls=" + classId + " cid=" + courseId + " fid=" + fid
                        + "  原因=" + err);
                continue;
            }
            if (!raw.trim().startsWith("{")) {
                nFail++;
                diag("[" + i + "] 活动流 非JSON " + dt + "ms  " + courseName
                        + "  cls=" + classId + " cid=" + courseId
                        + "  前 140 字: " + head(raw));
                continue;
            }

            JSONObject j;
            try {
                j = new JSONObject(raw);
            } catch (Exception e) {
                nFail++;
                diag("[" + i + "] JSON 解析失败 " + courseName + "  " + head(raw));
                continue;
            }
            JSONObject data = j.optJSONObject("data");
            if (data == null) {
                nFail++;
                diag("[" + i + "] 无 data 字段 " + courseName + "  " + head(raw));
                continue;
            }
            JSONArray al = data.optJSONArray("activeList");
            if (al == null) {
                nFail++;
                diag("[" + i + "] 无 activeList 字段 " + courseName + "  " + head(raw));
                continue;
            }

            nOk++;
            int cAct = al.length(), cWork = 0, cType = 0, cNoEnd = 0, cDup = 0, cDone = 0, cKeep = 0;
            java.util.List<String> filtered = new java.util.ArrayList<>();

            for (int k = 0; k < al.length(); k++) {
                JSONObject a = al.optJSONObject(k);
                if (a == null) continue;
                int type = a.optInt("activeType", -1);
                Integer th = typeHist.get(type);
                typeHist.put(type, th == null ? 1 : th + 1);
                if (!isWorkType(type)) {
                    cType++;
                    if (filtered.size() < 8) {
                        filtered.add("type=" + type + " " + a.optString("nameOne", "?")
                                + "(status=" + a.optInt("status", -1) + ")");
                    }
                    continue;
                }
                cWork++;
                int stVal = a.optInt("status", -1);
                Integer sh = statusHist.get(stVal);
                statusHist.put(stVal, sh == null ? 1 : sh + 1);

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
                if (endTs == 0) {
                    cNoEnd++;
                    if (noEndList.size() < 12) {
                        noEndList.add(courseName + " | " + a.optString("nameOne", "")
                                + " | type=" + type + " | endTime原值=" + String.valueOf(a.opt("endTime"))
                                + " | status=" + stVal);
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
                it.classId = classId;
                it.course = courseName;
                it.startTs = startTs;
                it.name = a.optString("nameOne", "");
                it.type = type;
                it.endTs = endTs;
                it.done = a.optInt("status", 0) == 2;

                String key = it.key();
                if (seen.contains(key)) {
                    cDup++;
                    continue;
                }
                seen.add(key);
                out.add(it);
                cKeep++;
                if (it.done) cDone++;
            }

            nAct += cAct;
            nWork += cWork;
            nType += cType;
            nNoEnd += cNoEnd;
            nDup += cDup;
            nDone += cDone;

            // 接口探测默认关闭：需要时把 PROBE_WORK 改成 true 再构建
            if (false) {
                probeDone++;
                probeWork(courseName, classId, courseId, ck);
            }
            if (!filtered.isEmpty()) {
                diag("       被过滤: " + String.join(" / ", filtered));
            }
            diag("[" + i + "] 活动流 OK " + dt + "ms  " + courseName
                    + "  cls=" + classId + " cid=" + courseId + " fid=" + fid
                    + " | 活动 " + cAct + " 条: 作业类 " + cWork + " 入列 " + cKeep
                    + " 已完成 " + cDone + " 类型不符 " + cType
                    + " 无截止 " + cNoEnd + " 重复 " + cDup);
        }

        Collections.sort(out, new Comparator<Item>() {
            public int compare(Item a, Item b) {
                return Long.compare(a.endTs, b.endTs);
            }
        });

        StringBuilder hist = new StringBuilder();
        for (java.util.Map.Entry<Integer, Integer> e : typeHist.entrySet()) {
            hist.append(" 类型").append(e.getKey()).append("×").append(e.getValue());
        }
        diag("活动类型分布（全部）:" + hist);
        StringBuilder wl = new StringBuilder();
        for (int t : WORK_TYPES) {
            Integer v = typeHist.get(t);
            wl.append(" ").append(t).append("=").append(v == null ? 0 : v);
        }
        diag("白名单命中:" + wl + "（白名单 = " + java.util.Arrays.toString(WORK_TYPES) + "）");
        StringBuilder sh2 = new StringBuilder();
        for (java.util.Map.Entry<Integer, Integer> e : statusHist.entrySet()) {
            sh2.append(" status").append(e.getKey()).append("×").append(e.getValue());
        }
        diag("作业类活动的 status 分布:" + sh2 + "（App 把 status=2 视为已完成）");
        if (!noEndList.isEmpty()) {
            diag("没有截止时间的作业类活动（会被当作无截止丢弃）:");
            for (String line : noEndList) diag("   " + line);
        }

        diag("合计: 课程 " + nCourse + " 门（成功 " + nOk + " / 失败 " + nFail + " / 跳过 " + nSkip
                + "），活动 " + nAct + " 条，作业类 " + nWork + "，入列 " + out.size()
                + "，已完成 " + nDone + "，类型不符 " + nType + "，无截止 " + nNoEnd
                + "，重复 " + nDup + "，总用时 " + (System.currentTimeMillis() - tAll) + "ms");
        return out;
    }

    /**
     * 诊断用：当某门课在"活动流"里一条作业都没有时，试着问"作业模块"接口，
     * 看作业是不是根本没走 active 流。只记录，不入数据。
     */
    // ---- 作业模块（"任务"下的"作业/考试"子目录）探测 ----
    private static java.util.Map<Long, String> cpiByClass;
    private static boolean cpiTried;

    private static String hidden(String html, String id) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("id=\"" + id + "\"[^>]*value=\"([^\"]*)\"")
                    .matcher(html);
            if (m.find()) return m.group(1);
            m = java.util.regex.Pattern.compile("value=\"([^\"]*)\"[^>]*id=\"" + id + "\"")
                    .matcher(html);
            if (m.find()) return m.group(1);
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static void ensureCpi(String ck) {
        if (cpiTried) return;
        cpiTried = true;
        cpiByClass = new java.util.HashMap<>();
        try {
            String fid = pickFid(null, null, null, null);
            String url = "https://mooc2-ans.chaoxing.com/mooc2-ans/visit/courselistdata"
                    + "?courseType=1&courseFid=" + fid + "&courseTeacherid=0&courseOrderBy=0";
            String html = httpGet(url, ck, null);
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("stucoursemiddle\\?courseid=(\\d+)&clazzid=(\\d+)&cpi=(\\d+)")
                    .matcher(html);
            int n = 0;
            while (m.find()) {
                cpiByClass.put(Long.parseLong(m.group(2)), m.group(3));
                n++;
            }
            diag("  课程列表页: " + html.length() + " 字节，解析到 " + n + " 门课（带 cpi）");
        } catch (Exception e) {
            diag("  课程列表页失败: " + e.getClass().getSimpleName());
        }
    }

    private static void probeWork(String courseName, long classId, long courseId, String ck) {
        ensureCpi(ck);
        String cpi = cpiByClass == null ? null : cpiByClass.get(classId);
        if (cpi == null) {
            diag("  作业模块 " + courseName + ": 无 cpi（cls=" + classId + "）");
            return;
        }
        String mid = "https://mooc1.chaoxing.com/visit/stucoursemiddle?courseid=" + courseId
                + "&clazzid=" + classId + "&cpi=" + cpi + "&ismooc2=1&v=2";
        String html;
        try {
            html = httpGet(mid, ck, null);
        } catch (Exception e) {
            diag("  作业模块 " + courseName + ": 中间页失败 " + e.getClass().getSimpleName());
            return;
        }
        if (html.contains("passport2.chaoxing.com/login") || html.contains("用户登录")) {
            diag("  作业模块 " + courseName + ": 中间页被跳登录（" + html.length() + " 字节）");
            return;
        }
        String workEnc = hidden(html, "workEnc");
        String openc = hidden(html, "openc");
        String enc = hidden(html, "enc");
        diag("  作业模块 " + courseName + ": 中间页 " + html.length() + " 字节 workEnc="
                + (workEnc.isEmpty() ? "无" : "有") + " openc=" + (openc.isEmpty() ? "无" : "有"));
        if (workEnc.isEmpty()) return;

        String wl = "https://mooc1.chaoxing.com/mooc2/work/list?courseId=" + courseId
                + "&classId=" + classId + "&cpi=" + cpi + "&ut=s&openc=" + openc
                + "&enc=" + workEnc + "&t=" + System.currentTimeMillis()
                + "&stuenc=" + enc + "&isdisplaytable=2";
        String list;
        try {
            list = httpGet(wl, ck, null);
        } catch (Exception e) {
            diag("  作业模块 " + courseName + ": 列表失败 " + e.getClass().getSimpleName());
            return;
        }
        if (list.contains("没有此页面访问权限")) {
            diag("  作业模块 " + courseName + ": 签名校验失败（动态 enc）");
            return;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "<li onclick=\"goTask\\(this\\);\" data=\"([^\"]+)\"[\\s\\S]*?"
                        + "<p class=\"overHidden2 fl\">([^<]+)</p>[\\s\\S]*?"
                        + "<p class=\"status fl\">([^<]*)</p>").matcher(list);
        int n = 0;
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            n++;
            if (n <= 6) sb.append(" | ").append(m.group(2).trim())
                    .append("[").append(m.group(3).trim()).append("]");
        }
        diag("  作业模块 " + courseName + ": 列表 " + list.length() + " 字节，作业 " + n + " 条" + sb);
        int li = list.indexOf("<li onclick=\"goTask");
        if (li >= 0) {
            String snip = list.substring(li, Math.min(list.length(), li + 900))
                    .replaceAll("\\s+", " ");
            diag("  样例HTML: " + snip);
        }
    }

    // ---------- 按勾选课程抓取（活动流 + 作业模块） ----------

    public static class FetchResult {
        public List<Item> items = new ArrayList<>();
        public List<String> errors = new ArrayList<>();   // 每门课失败原因
        public int hwOk, hwFail, hwSkipped, actCount;
        public boolean loginExpired;
    }

    /**
     * 抓勾选的课程。
     * withHomework=false 时沿用上次已抓到的作业模块条目（作业模块另有频率）。
     */
    public static FetchResult fetchSelected(Context c, boolean withHomework) throws Exception {
        FetchResult r = new FetchResult();
        List<Courses.Course> sel = Courses.selected(c);
        if (sel.isEmpty()) return r;                       // 没勾课 → 什么都不抓

        java.util.Set<Long> ids = new java.util.HashSet<>();
        for (Courses.Course co : sel) ids.add(co.classId);

        List<Item> act = fetchAll(c, ids);
        if (act == null) {
            r.loginExpired = true;
            return r;
        }
        for (Item it : act) {
            it.src = SRC_ACT;
            r.items.add(it);
        }
        r.actCount = act.size();

        if (!withHomework) {
            for (Item old : items(c)) {
                if (SRC_HW.equals(old.src)) r.items.add(old);
            }
            r.hwSkipped = sel.size();
        } else {
            for (Courses.Course co : sel) {
                try {
                    List<Item> hw = Courses.fetchHomework(c, co);
                    r.hwOk++;
                    r.items.addAll(hw);
                } catch (Exception e) {
                    r.hwFail++;
                    String msg = e.getMessage();
                    r.errors.add(co.name + "：" + e.getClass().getSimpleName()
                            + (msg == null || msg.isEmpty() ? "" : " " + msg));
                }
            }
        }

        r.items = dedupe(r.items);
        Collections.sort(r.items, new Comparator<Item>() {
            public int compare(Item a, Item b) {
                return Long.compare(a.endTs, b.endTs);
            }
        });
        return r;
    }

    /**
     * 合并去重：
     *  1) 同一门课的同名作业若作业模块也抓到了，以作业模块为准；
     *  2) 其余按「班级 + 名称 + 截止时间」去重。
     */
    private static List<Item> dedupe(List<Item> in) {
        java.util.Set<String> hwNames = new java.util.HashSet<>();
        for (Item it : in) {
            if (SRC_HW.equals(it.src)) hwNames.add(it.classId + "|" + it.name);
        }
        Map<String, Item> byKey = new java.util.LinkedHashMap<>();
        int dropped = 0;
        for (Item it : in) {
            String nameKey = it.classId + "|" + it.name;
            if (SRC_ACT.equals(it.src) && hwNames.contains(nameKey)) {
                dropped++;
                continue;
            }
            String k = nameKey + "|" + it.endTs;
            if (!byKey.containsKey(k)) byKey.put(k, it);
        }
        if (dropped > 0) diag("去重: 活动流中有 " + dropped + " 条与作业模块重复，以作业模块为准");
        return new ArrayList<>(byKey.values());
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

    /**
     * 落在哪一档；不在任何档返回 -1。
     *
     * LADDER 是降序（168, 72, 48, …），要取「最后一个满足 leftH <= th 的档位」，
     * 也就是最紧的那一档。以前这里直接 return 第一个匹配，导致任何 ≤7 天的作业
     * 都被判成 7 天档，72h/48h/24h… 全部不会触发（只提醒一次就哑了）。
     */
    public static double levelOf(double leftH) {
        double best = -1;
        for (double th : LADDER) if (leftH <= th) best = th;
        return best;
    }
}
