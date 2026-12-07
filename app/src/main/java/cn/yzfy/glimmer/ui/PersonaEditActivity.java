package cn.yzfy.glimmer.ui;

import androidx.appcompat.app.AppCompatActivity;

import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import cn.yzfy.glimmer.R;
import cn.yzfy.glimmer.model.Models;
import cn.yzfy.glimmer.net.ApiClient;
import cn.yzfy.glimmer.net.GlimmerApi;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 自定义人格创建/编辑：模板一键预填 + emoji 头像 + 名字/介绍/人设设定。
 * 编辑态经 {@link #editIntent} 传入现有字段；保存成功 RESULT_OK（调用方刷新人格栏）。
 */
public class PersonaEditActivity extends AppCompatActivity {

    private static final String[] EMOJIS = {"✨", "🌙", "🐱", "🍵", "⚡", "🎢", "🧭", "🦊", "🐼", "🌸", "🌊", "🔥"};

    private String editCode;
    private String avatar = "✨";
    private EditText nameEt, taglineEt, promptEt;
    private TextView saveBtn;
    private View progress;
    private boolean busy;

    public static Intent editIntent(android.app.Activity from, Models.PersonaItem p, String prompt) {
        Intent i = new Intent(from, PersonaEditActivity.class);
        i.putExtra("code", p.code);
        i.putExtra("name", p.name);
        i.putExtra("tagline", p.tagline);
        i.putExtra("avatarKey", p.avatarKey);
        i.putExtra("prompt", prompt);   // 端上不存 prompt，编辑时由调用方拉取或留空重填
        return i;
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_persona_edit);
        nameEt = findViewById(R.id.et_name);
        taglineEt = findViewById(R.id.et_tagline);
        promptEt = findViewById(R.id.et_prompt);
        saveBtn = findViewById(R.id.tv_save);
        progress = findViewById(R.id.pb);

        editCode = getIntent().getStringExtra("code");
        if (editCode != null) {
            ((TextView) findViewById(R.id.tv_title)).setText("修改 TA");
            saveBtn.setText("保存修改");
            nameEt.setText(getIntent().getStringExtra("name"));
            taglineEt.setText(getIntent().getStringExtra("tagline"));
            String p = getIntent().getStringExtra("prompt");
            if (p != null) {
                promptEt.setText(p);
            }
            String a = getIntent().getStringExtra("avatarKey");
            if (a != null && !a.isEmpty()) {
                avatar = a;
            }
        }
        buildEmojiBar();
        loadTemplates();
        saveBtn.setOnClickListener(v -> save());
    }

    // ---------- 模板 ----------

    private void loadTemplates() {
        ApiClient.api().personaTemplates().enqueue(new Callback<Models.ApiResponse<List<Models.PersonaTemplate>>>() {
            @Override
            public void onResponse(Call<Models.ApiResponse<List<Models.PersonaTemplate>>> call,
                                   Response<Models.ApiResponse<List<Models.PersonaTemplate>>> resp) {
                Models.ApiResponse<List<Models.PersonaTemplate>> r = resp.body();
                if (r == null || r.data == null) {
                    return;
                }
                LinearLayout bar = findViewById(R.id.tpl_bar);
                int gap = dp(6);
                for (Models.PersonaTemplate t : r.data) {
                    TextView chip = new TextView(PersonaEditActivity.this);
                    chip.setText(t.name);
                    chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    chip.setPadding(dp(11), dp(6), dp(11), dp(6));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    lp.setMarginEnd(gap);
                    chip.setLayoutParams(lp);
                    chip.setBackgroundResource(R.drawable.bg_persona_chip);
                    chip.setOnClickListener(v -> applyTemplate(t));
                    bar.addView(chip);
                }
            }

            @Override
            public void onFailure(Call<Models.ApiResponse<List<Models.PersonaTemplate>>> call, Throwable t) {
                // 无网络：模板区留空，手写仍可用
            }
        });
    }

    private void applyTemplate(Models.PersonaTemplate t) {
        nameEt.setText(t.name);
        taglineEt.setText(t.tagline);
        promptEt.setText(t.prompt);
        if (t.avatarKey != null && !t.avatarKey.isEmpty()) {
            avatar = t.avatarKey;
            refreshEmojiStates();
        }
        toast("模板已填入，随意改");
    }

    // ---------- 头像 ----------

    private void buildEmojiBar() {
        LinearLayout bar = findViewById(R.id.emoji_bar);
        int gap = dp(6);
        for (String e : EMOJIS) {
            TextView chip = new TextView(this);
            chip.setText(e);
            chip.setTag(e);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(9), dp(5), dp(9), dp(5));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(gap);
            chip.setLayoutParams(lp);
            chip.setBackgroundResource(R.drawable.bg_persona_chip);
            chip.setOnClickListener(v -> {
                avatar = e;
                refreshEmojiStates();
            });
            bar.addView(chip);
        }
        refreshEmojiStates();
    }

    private void refreshEmojiStates() {
        LinearLayout bar = findViewById(R.id.emoji_bar);
        for (int i = 0; i < bar.getChildCount(); i++) {
            View c = bar.getChildAt(i);
            c.setSelected(avatar != null && avatar.equals(c.getTag()));
        }
    }

    // ---------- 保存 ----------

    private void save() {
        if (busy) {
            return;
        }
        String name = nameEt.getText().toString().trim();
        String prompt = promptEt.getText().toString().trim();
        if (name.isEmpty()) {
            toast("先给 TA 起个名字");
            return;
        }
        if (prompt.length() < 10) {
            toast("人设设定至少写 10 个字，聊起来才像 TA");
            return;
        }
        if (editCode != null && promptEt.getText().length() == 0) {
            toast("编辑需要重新填写人设设定");
            return;
        }
        Map<String, String> body = new HashMap<>();
        body.put("name", name);
        body.put("tagline", taglineEt.getText().toString().trim());
        body.put("prompt", prompt);
        body.put("avatarKey", avatar);
        busy = true;
        progress.setVisibility(View.VISIBLE);
        saveBtn.setEnabled(false);
        GlimmerApi api = ApiClient.api();
        if (editCode == null) {
            api.createPersona(body).enqueue(putCb());
        } else {
            api.updatePersona(editCode, body).enqueue(putCb());
        }
    }

    private Callback<Models.ApiResponse<Object>> putCb() {
        return new Callback<Models.ApiResponse<Object>>() {
            @Override
            public void onResponse(Call<Models.ApiResponse<Object>> call,
                                   Response<Models.ApiResponse<Object>> resp) {
                done();
                Models.ApiResponse<Object> r = resp.body();
                if (r != null && r.code == 0) {
                    setResult(RESULT_OK);
                    toast(editCode == null ? "TA 已经住进人格栏了" : "已保存");
                    finish();
                } else {
                    toast(r == null ? "保存失败，再试一次" : r.msg);
                }
            }

            @Override
            public void onFailure(Call<Models.ApiResponse<Object>> call, Throwable t) {
                done();
                toast("网络不太顺，稍后再试");
            }
        };
    }

    private void done() {
        busy = false;
        progress.setVisibility(View.GONE);
        saveBtn.setEnabled(true);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (getResources().getDisplayMetrics().density * v + 0.5f);
    }
}
