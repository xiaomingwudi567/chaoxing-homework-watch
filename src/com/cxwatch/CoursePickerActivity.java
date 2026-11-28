package com.cxwatch;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 选择要盯的课程。
 * 作业哨兵只抓这里勾选的课程；历史课程一律不碰。
 */
public class CoursePickerActivity extends Activity {

    private LinearLayout list;
    private TextView hint;
    private Button btnReload, btnSave, btnToggle;
    private final List<Courses.Course> all = new ArrayList<>();
    private final Set<String> checked = new HashSet<>();
    private boolean loading;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_courses);

        list = findViewById(R.id.course_list);
        hint = findViewById(R.id.course_hint);
        btnReload = findViewById(R.id.btn_reload);
        btnSave = findViewById(R.id.btn_save);
        btnToggle = findViewById(R.id.btn_toggle);

        for (Courses.Course co : Courses.selected(this)) checked.add(co.id());

        List<Courses.Course> cache = Courses.cachedList(this);
        if (!cache.isEmpty()) {
            all.addAll(cache);
            render();
            hint.setText("共 " + all.size() + " 门课程。选好点保存；新学期请先点「刷新列表」。");
        } else {
            reload();
        }

        // 一个按钮做反转：已全选 → 全不选；否则 → 全选
        btnToggle.setOnClickListener(v -> {
            if (!all.isEmpty() && checked.size() >= all.size()) {
                checked.clear();
            } else {
                for (Courses.Course co : all) checked.add(co.id());
            }
            render();
            btnToggle.setText(!all.isEmpty() && checked.size() >= all.size()
                    ? "全不选" : "全选");
        });
        btnReload.setOnClickListener(v -> reload());
        btnSave.setOnClickListener(v -> save());
    }

    private void reload() {
        if (loading) return;
        loading = true;
        btnReload.setEnabled(false);
        btnReload.setText("正在获取课程…");
        hint.setText("正在向学习通要课程列表…");
        new Thread(() -> {
            List<Courses.Course> got = null;
            String err = null;
            try {
                got = Courses.fetchCourseList(this);
            } catch (Exception e) {
                err = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            final List<Courses.Course> res = got;
            final String e2 = err;
            runOnUiThread(() -> {
                loading = false;
                btnReload.setEnabled(true);
                btnReload.setText("刷新列表");
                if (res == null) {
                    hint.setText("获取失败：" + e2 + "（检查网络后重试）");
                    return;
                }
                all.clear();
                all.addAll(res);
                render();
                hint.setText("共 " + all.size() + " 门课程。勾选你要盯的，然后保存。");
            });
        }).start();
    }

    private void render() {
        if (btnToggle != null) {
            btnToggle.setText(!all.isEmpty() && checked.size() >= all.size() ? "全不选" : "全选");
        }
        list.removeAllViews();
        if (all.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText("列表为空，点下面「刷新列表」重试。");
            tv.setTextSize(13);
            tv.setPadding(dp(4), dp(16), dp(4), dp(16));
            list.addView(tv);
            return;
        }
        for (Courses.Course co : all) {
            CheckBox cb = new CheckBox(this);
            cb.setText(co.name + "   #" + co.classId);
            cb.setTextSize(14);
            cb.setPadding(dp(4), dp(10), dp(4), dp(10));
            cb.setChecked(checked.contains(co.id()));
            cb.setOnCheckedChangeListener((b, isChecked) -> {
                if (isChecked) checked.add(co.id());
                else checked.remove(co.id());
            });
            list.addView(cb);
        }
    }

    private void save() {
        List<Courses.Course> sel = new ArrayList<>();
        for (Courses.Course co : all) {
            if (checked.contains(co.id())) sel.add(co);
        }
        Courses.saveSelected(this, sel);
        setResult(RESULT_OK);
        finish();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
