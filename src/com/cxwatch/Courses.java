package com.cxwatch;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 课程范围与"作业模块"数据源。
 *
 * 作业哨兵盯的是用户勾选的课程，而不是全部课程：
 * 历史课程有几十门，全抓既慢又浪费流量，还可能触发风控。
 *
 * 作业模块（学习通 App 里"任务 → 作业"那一栏）不在活动流接口里，
 * 必须走网页接口，且要三步签名：
 *   课程中间页 → workEnc/openc/enc → mooc2/work/list
 * 作业的截止时间只在每条作业的详情页里（"作答时间 A 至 B"），
 * 所以仅对"未交"的那几条多抓一次详情。
 */
public class Courses {

    public static final String KEY_SELECTED = "selected_courses";
    public static final String KEY_CACHE = "course_list_cache";

    /** 一门课（某个班级）的唯一标识：classId + cpi */
    public static class Course {
        public long classId;
        public long courseId;
        public String cpi = "";
        public String name = "";

        public String id() {
            return classId + "@" + cpi;
        }

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("cls", classId);
                o.put("cid", courseId);
                o.put("cpi", cpi);
                o.put("name", name);
            } catch (Exception ignored) {
            }
            return o;
        }

        public static Course from(JSONObject o) {
            Course c = new Course();
            c.classId = o.optLong("cls");
            c.courseId = o.optLong("cid");
            c.cpi = o.optString("cpi");
            c.name = o.optString("name");
            return c;
        }
    }

    // ---------- 勾选范围 ----------

    public static List<Course> selected(Context c) {
        return parseList(Repo.prefs(c).getString(KEY_SELECTED, ""));
    }

    public static void saveSelected(Context c, List<Course> list) {
        JSONArray arr = new JSONArray();
        for (Course co : list) arr.put(co.toJson());
        Repo.prefs(c).edit().putString(KEY_SELECTED, arr.toString()).apply();
    }

    public static List<Course> cachedList(Context c) {
        return parseList(Repo.prefs(c).getString(KEY_CACHE, ""));
    }

    public static void saveCache(Context c, List<Course> list) {
        JSONArray arr = new JSONArray();
        for (Course co : list) arr.put(co.toJson());
        Repo.prefs(c).edit().putString(KEY_CACHE, arr.toString()).apply();
    }

    private static List<Course> parseList(String raw) {
        List<Course> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(Course.from(o));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** 勾选课程的 classId 集合，供活动流过滤 */
    public static java.util.Set<Long> selectedClassIds(Context c) {
        java.util.Set<Long> s = new java.util.HashSet<>();
        for (Course co : selected(c)) s.add(co.classId);
        return s;
    }

    // ---------- 课程列表（用于勾选） ----------

    /**
     * 拉全部课程（含历史），带 cpi。
     * 只在用户点"刷新列表"时调用，一次约 130 KB。
     */
    public static List<Course> fetchCourseList(Context c) throws Exception {
        String ck = Repo.cookieHeader(c);
        String url = "https://mooc2-ans.chaoxing.com/mooc2-ans/visit/courselistdata"
                + "?courseType=1&courseFid=" + Repo.currentFid() + "&courseTeacherid=0&courseOrderBy=0";
        String html = Repo.httpGet(url, ck, null);
        if (html.contains("passport2.chaoxing.com/login")) throw new Exception("登录已失效");

        List<Course> out = new ArrayList<>();
        Map<String, Boolean> seen = new LinkedHashMap<>();
        Matcher m = Pattern.compile("stucoursemiddle\\?courseid=(\\d+)&clazzid=(\\d+)&cpi=(\\d+)")
                .matcher(html);
        while (m.find()) {
            Course co = new Course();
            co.courseId = Long.parseLong(m.group(1));
            co.classId = Long.parseLong(m.group(2));
            co.cpi = m.group(3);
            if (seen.containsKey(co.id())) continue;
            seen.put(co.id(), Boolean.TRUE);

            String seg = html.substring(m.end(), Math.min(html.length(), m.end() + 2500));
            co.name = pickName(seg);
            if (co.name.isEmpty()) co.name = "课程 " + co.courseId;
            out.add(co);
        }
        if (!out.isEmpty()) saveCache(c, out);
        return out;
    }

    private static String pickName(String seg) {
        Matcher m = Pattern.compile("class=\"course-name[^\"]*\"[^>]*title=\"([^\"]{2,80})\"")
                .matcher(seg);
        if (m.find()) return m.group(1).trim();
        m = Pattern.compile("title=\"([^\"]{2,80})\"").matcher(seg);
        if (m.find()) return m.group(1).trim();
        m = Pattern.compile("<span class=\"course-name[^\"]*\">([^<]{2,80})</span>").matcher(seg);
        if (m.find()) return m.group(1).trim();
        return "";
    }

    // ---------- 作业模块 ----------

    /**
     * 抓一门课的"作业模块"，只返回「未交」且能解析出截止时间的作业。
     * 抓不到（未开放作业/签名失效/网络异常）就抛出异常，由调用方记录。
     */
    public static List<Repo.Item> fetchHomework(Context c, Course co) throws Exception {
        String ck = Repo.cookieHeader(c);
        String page = midPage(co, ck);
        String workEnc = hidden(page, "workEnc");
        if (workEnc.isEmpty()) return new ArrayList<>();  // 这门课没开放作业功能
        List<Repo.Item> out = workList(co, ck, page);
        return out;
    }

    /** 带重试的 GET：超时/网络抖动重试 2 次，避免整门课因一次超时被丢掉 */
    private static String httpRetry(String url, String ck) throws Exception {
        Exception last = null;
        for (int i = 0; i < 3; i++) {
            try {
                return Repo.httpGet(url, ck, null);
            } catch (Exception e) {
                last = e;
                try {
                    Thread.sleep(400L * (i + 1));
                } catch (InterruptedException ignored) {
                }
            }
        }
        throw last == null ? new Exception("请求失败") : last;
    }

    private static String midPage(Course co, String ck) throws Exception {
        String url = "https://mooc1.chaoxing.com/visit/stucoursemiddle?courseid=" + co.courseId
                + "&clazzid=" + co.classId + "&cpi=" + co.cpi + "&ismooc2=1&v=2";
        String html = httpRetry(url, ck);
        if (html.contains("passport2.chaoxing.com/login")) throw new Exception("登录已失效");
        return html;
    }

    private static List<Repo.Item> workList(Course co, String ck, String page) throws Exception {
        String workEnc = hidden(page, "workEnc");
        String openc = hidden(page, "openc");
        String enc = hidden(page, "enc");

        String base = "https://mooc1.chaoxing.com/mooc2/work/list?courseId=" + co.courseId
                + "&classId=" + co.classId + "&cpi=" + co.cpi + "&ut=s&openc=" + openc
                + "&enc=" + workEnc + "&t=" + System.currentTimeMillis()
                + "&stuenc=" + enc + "&isdisplaytable=2";

        List<Repo.Item> out = new ArrayList<>();
        java.util.Set<String> seenTitle = new java.util.HashSet<>();
        int[] cnt = new int[]{0, 0, 0};   // total, pending, noSpan
        int pages = 1;

        for (int p = 1; p <= pages && p <= 10; p++) {
            String url = (p == 1) ? base : (base + "&pageNum=" + p);
            String html = httpRetry(url, ck);

            if (p == 1 && html.contains("没有此页面访问权限")) {
                // 签名过期：重取中间页再试一次
                String again = midPage(co, ck);
                String we = hidden(again, "workEnc");
                if (we.isEmpty()) return out;
                base = "https://mooc1.chaoxing.com/mooc2/work/list?courseId=" + co.courseId
                        + "&classId=" + co.classId + "&cpi=" + co.cpi + "&ut=s&openc="
                        + hidden(again, "openc") + "&enc=" + we + "&t=" + System.currentTimeMillis()
                        + "&stuenc=" + hidden(again, "enc") + "&isdisplaytable=2";
                html = httpRetry(base, ck);
                if (html.contains("没有此页面访问权限")) throw new Exception("作业页签名校验失败");
            }

            if (p == 1) {
                Matcher pm = Pattern.compile("pageNum\\s*:\\s*(\\d+)").matcher(html);
                if (pm.find()) {
                    try {
                        pages = Math.max(1, Math.min(10, Integer.parseInt(pm.group(1))));
                    } catch (Exception ignored) {
                    }
                }
                Repo.diag("    作业模块 " + co.name + ": 列表共 " + pages + " 页，"
                        + "goTask 出现 " + (countOf(html, "goTask(this)") / 2) + " 次");
            }

            int from = 0;
            while (true) {
                int li = html.indexOf("<li onclick=\"goTask(this);\"", from);
                if (li < 0) break;
                int next = html.indexOf("<li onclick=\"goTask(this);\"", li + 10);
                String chunk = html.substring(li, next < 0 ? html.length() : next);
                from = li + 10;

                Matcher dm = Pattern.compile("data=\"([^\"]+)\"").matcher(chunk);
                Matcher tm = Pattern.compile("<p class=\"overHidden2 fl\">([^<]+)</p>").matcher(chunk);
                Matcher sm = Pattern.compile("<p class=\"status fl\">([^<]*)</p>").matcher(chunk);
                if (!dm.find() || !tm.find() || !sm.find()) continue;

                String detailUrl = unescape(dm.group(1)).trim();
                String title = tm.group(1).trim();
                String status = sm.group(1).trim();

                String uniq = title + "|" + status + "|" + detailUrl.hashCode();
                if (!seenTitle.add(title + "|" + detailUrl)) continue;
                cnt[0]++;
                Repo.diag("      · " + title + " [" + status + "]"
                        + (p > 1 ? "（第 " + p + " 页）" : ""));
                if (!status.contains("未交")) continue;
                cnt[1]++;

                long[] span = detailSpan(detailUrl, ck);
                if (span == null || span[1] <= 0) {
                    cnt[2]++;
                    Repo.diag("    · " + title + "（未交，但页面里没有作答时间，跳过）");
                    continue;
                }
                Repo.Item it = new Repo.Item();
                it.classId = co.classId;
                it.course = co.name;
                it.name = title;
                it.startTs = span[0];
                it.endTs = span[1];
                it.done = false;
                it.type = 35;
                it.src = Repo.SRC_HW;
                out.add(it);
            }
        }

        Repo.diag("    作业模块 " + co.name + ": 作业 " + cnt[0] + " 条，未交 " + cnt[1]
                + "，取到截止 " + out.size() + (cnt[2] > 0 ? ("，无截止 " + cnt[2]) : ""));
        return out;
    }


    private static int countOf(String hay, String needle) {
        int n = 0, i = 0;
        while ((i = hay.indexOf(needle, i)) >= 0) {
            n++;
            i += needle.length();
        }
        return n;
    }

    /**
     * 详情页里的"作答时间 A 至 B" → {startTs, endTs}；解析不出返回 null。
     * 兼容三种写法：2026-04-03 20:19 / 04-03 20:19 / 4月3日 20:19
     */
    private static long[] detailSpan(String url, String ck) {
        try {
            String html = httpRetry(url, ck);
            String text = stripTags(html);

            Matcher m = Pattern.compile(
                    "作答时间[:：]?\\s*"
                            + "((?:20\\d{2}[-/年])?\\d{1,2}[-/月]\\d{1,2}日?\\s+\\d{1,2}[:：]\\d{2})"
                            + "\\s*至\\s*"
                            + "((?:20\\d{2}[-/年])?\\d{1,2}[-/月]\\d{1,2}日?\\s+\\d{1,2}[:：]\\d{2})")
                    .matcher(text);
            if (!m.find()) {
                int k = text.indexOf("作答时间");
                return null;
            }
            long s0 = toTs(m.group(1));
            long e0 = toTs(m.group(2));
            if (s0 <= 0 || e0 <= 0) return null;
            if (e0 <= s0) e0 += 365L * 24 * 3600;
            return new long[]{s0, e0};
        } catch (Exception e) {
            return null;
        }
    }

    private static String stripTags(String html) {
        String t = html.replaceAll("(?s)<script[^>]*>.*?</script>", " ")
                .replaceAll("(?s)<style[^>]*>.*?</style>", " ")
                .replaceAll("<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&");
        return t.replaceAll("\\s+", " ").trim();
    }

    /**
     * "2026-04-03 20:19" / "04-03 20:19" / "4月3日 20:19" → 秒级时间戳。
     *
     * 没有年份时的推断规则（这是之前踩过的坑：把 4 月的过期作业算成了明年）：
     *   先按今年算；只有当"按今年算已经过去 300 天以上"、
     *   并且"按明年算在 120 天以内"时，才认为是明年（跨年的一月作业）。
     */
    private static long toTs(String s) {
        try {
            Matcher m = Pattern.compile(
                    "((?:20\\d{2})?)[-/年]?(\\d{1,2})[-/月](\\d{1,2})日?\\s+(\\d{1,2})[:：](\\d{2})")
                    .matcher(s.trim());
            if (!m.find()) return 0;

            String yStr = m.group(1) == null ? "" : m.group(1).trim();
            int mon = Integer.parseInt(m.group(2));
            int day = Integer.parseInt(m.group(3));
            int hour = Integer.parseInt(m.group(4));
            int min = Integer.parseInt(m.group(5));
            if (mon < 1 || mon > 12 || day < 1 || day > 31) return 0;

            java.util.Calendar now = java.util.Calendar.getInstance();
            long nowMs = now.getTimeInMillis();

            if (!yStr.isEmpty()) {
                java.util.Calendar c = java.util.Calendar.getInstance();
                c.clear();
                c.set(Integer.parseInt(yStr), mon - 1, day, hour, min, 0);
                return c.getTimeInMillis() / 1000;
            }

            int year = now.get(java.util.Calendar.YEAR);
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.clear();
            c.set(year, mon - 1, day, hour, min, 0);
            long thisYear = c.getTimeInMillis();

            if (thisYear < nowMs - 300L * 24 * 3600 * 1000) {
                c.clear();
                c.set(year + 1, mon - 1, day, hour, min, 0);
                long nextYear = c.getTimeInMillis();
                if (nextYear - nowMs <= 120L * 24 * 3600 * 1000) return nextYear / 1000;
            }
            return thisYear / 1000;
        } catch (Exception e) {
            return 0;
        }
    }

    private static String hidden(String html, String id) {
        try {
            Matcher m = Pattern.compile("id=\"" + id + "\"[^>]*value=\"([^\"]*)\"").matcher(html);
            if (m.find()) return m.group(1);
            m = Pattern.compile("value=\"([^\"]*)\"[^>]*id=\"" + id + "\"").matcher(html);
            if (m.find()) return m.group(1);
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static String unescape(String s) {
        return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">");
    }
}
