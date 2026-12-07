package cn.yzfy.glimmer.ui;

import android.app.TimePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.List;
import java.util.Locale;

import cn.yzfy.glimmer.R;
import cn.yzfy.glimmer.core.SessionStore;
import cn.yzfy.glimmer.data.ChatRepository;
import cn.yzfy.glimmer.model.Models;

/**
 * 设置：默认人格 / 主动关怀开关 / 免打扰时段 / 每日上限 / 登出（服务端吊销）。
 */
public class SettingsActivity extends AppCompatActivity {

    private ChatRepository repo;
    private SessionStore store;

    private Switch careSw;
    private TextView qStartTv, qEndTv, maxTv;
    private LinearLayout personaBar;

    private Models.SettingInfo cur = new Models.SettingInfo();
    private String personaCode;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_settings);
        store = new SessionStore(this);
        repo = new ChatRepository(this, store);

        careSw = findViewById(R.id.sw_care);
        qStartTv = findViewById(R.id.btn_qstart);
        qEndTv = findViewById(R.id.btn_qend);
        maxTv = findViewById(R.id.tv_max);
        personaBar = findViewById(R.id.persona_bar);
        LinearLayout quietRow = findViewById(R.id.row_quiet);

        ((TextView) findViewById(R.id.tv_account)).setText(store.email());

        loadSettings();
        loadPersonas();

        careSw.setOnCheckedChangeListener((v, on) -> {
            cur.careEnabled = on;
            quietRow.setAlpha(on ? 1f : 0.4f);
            quietRow.setEnabled(on);
        });

        qStartTv.setOnClickListener(v -> pickTime(qStartTv.getText().toString(), "22:00", t -> {
            cur.quietStart = t;
            qStartTv.setText(t);
        }));
        qEndTv.setOnClickListener(v -> pickTime(qEndTv.getText().toString(), "08:00", t -> {
            cur.quietEnd = t;
            qEndTv.setText(t);
        }));

        int max = cur.maxCarePerDay == null ? 2 : cur.maxCarePerDay;
        findViewById(R.id.btn_minus).setOnClickListener(v -> {
            cur.maxCarePerDay = Math.max(0, (cur.maxCarePerDay == null ? max : cur.maxCarePerDay) - 1);
            maxTv.setText(String.valueOf(cur.maxCarePerDay));
        });
        findViewById(R.id.btn_plus).setOnClickListener(v -> {
            cur.maxCarePerDay = Math.min(10, (cur.maxCarePerDay == null ? max : cur.maxCarePerDay) + 1);
            maxTv.setText(String.valueOf(cur.maxCarePerDay));
        });

        Button save = findViewById(R.id.btn_save);
        save.setOnClickListener(v -> save());

        findViewById(R.id.btn_logout).setOnClickListener(v ->
                new AlertDialog.Builder(this)
                        .setTitle("退出登录")
                        .setMessage("这台设备会清空本地记录，其他设备也会退出。")
                        .setPositiveButton("退出", (d, w) -> {
                            repo.logout();
                            Intent i = new Intent(this, LoginActivity.class);
                            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(i);
                            finishAffinity();
                        })
                        .setNegativeButton("再想想", null)
                        .show());
    }

    private interface TimeCb {
        void onTime(String hhmm);
    }

    private void pickTime(String initial, String fallback, TimeCb cb) {
        int h = 22, m = 0;
        try {
            String src = (initial == null || initial.isEmpty() || !initial.contains(":")) ? fallback : initial;
            String[] p = src.split(":");
            h = Integer.parseInt(p[0]);
            m = Integer.parseInt(p[1]);
        } catch (Exception ignore) {
        }
        new TimePickerDialog(this, (view, hourOfDay, minute) ->
                cb.onTime(String.format(Locale.ROOT, "%02d:%02d", hourOfDay, minute)),
                h, m, true).show();
    }

    private void loadSettings() {
        repo.getSettings(new ChatRepository.SettingsCallback() {
            @Override
            public void onOk(Models.SettingInfo s) {
                cur = s;
                personaCode = s.personaCode;
                careSw.setChecked(!Boolean.FALSE.equals(s.careEnabled));
                if (s.quietStart != null) {
                    qStartTv.setText(s.quietStart);
                }
                if (s.quietEnd != null) {
                    qEndTv.setText(s.quietEnd);
                }
                maxTv.setText(String.valueOf(s.maxCarePerDay == null ? 2 : s.maxCarePerDay));
                if (s.maxCarePerDay != null) {
                    cur.maxCarePerDay = s.maxCarePerDay;
                }
                renderPersonas();
            }

            @Override
            public void onFail(int code, String msg) {
                toast(msg);
            }
        });
    }

    private final List<Models.PersonaItem> personas = new java.util.ArrayList<>();

    private void loadPersonas() {
        cn.yzfy.glimmer.net.ApiClient.api().personas().enqueue(
                new retrofit2.Callback<Models.ApiResponse<List<Models.PersonaItem>>>() {
                    @Override
                    public void onResponse(retrofit2.Call<Models.ApiResponse<List<Models.PersonaItem>>> call,
                                           retrofit2.Response<Models.ApiResponse<List<Models.PersonaItem>>> resp) {
                        Models.ApiResponse<List<Models.PersonaItem>> r = resp.body();
                        if (r != null && r.ok() && r.data != null) {
                            personas.clear();
                            personas.addAll(r.data);
                            runOnUiThread(SettingsActivity.this::renderPersonas);
                        }
                    }

                    @Override
                    public void onFailure(retrofit2.Call<Models.ApiResponse<List<Models.PersonaItem>>> call,
                                          Throwable t) {
                    }
                });
    }

    private void renderPersonas() {
        if (personas.isEmpty()) {
            return;
        }
        personaBar.removeAllViews();
        int padH = (int) (14 * getResources().getDisplayMetrics().density);
        int padV = (int) (7 * getResources().getDisplayMetrics().density);
        int margin = (int) (8 * getResources().getDisplayMetrics().density);
        for (Models.PersonaItem p : personas) {
            TextView chip = new TextView(this);
            chip.setText(p.name);
            chip.setTextSize(13);
            chip.setBackgroundResource(R.drawable.bg_persona_chip);
            chip.setPadding(padH, padV, padH, padV);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = margin;
            chip.setLayoutParams(lp);
            boolean sel = p.code != null && p.code.equals(personaCode);
            chip.setSelected(sel);
            chip.setAlpha(sel ? 1f : 0.55f);
            chip.setOnClickListener(v -> {
                personaCode = p.code;
                renderPersonas();
            });
            personaBar.addView(chip);
        }
    }

    private void save() {
        Models.SettingInfo patch = new Models.SettingInfo();
        patch.personaCode = personaCode;
        patch.careEnabled = careSw.isChecked();
        patch.quietStart = cur.quietStart;
        patch.quietEnd = cur.quietEnd;
        patch.maxCarePerDay = cur.maxCarePerDay;
        repo.updateSettings(patch, new ChatRepository.SettingsCallback() {
            @Override
            public void onOk(Models.SettingInfo s) {
                cur = s;
                toast("已保存");
            }

            @Override
            public void onFail(int code, String msg) {
                toast(msg);
            }
        });
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
