package cn.yzfy.glimmer.ui;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import cn.yzfy.glimmer.R;
import cn.yzfy.glimmer.core.SessionStore;
import cn.yzfy.glimmer.data.ChatRepository;
import cn.yzfy.glimmer.data.LocalMessage;
import cn.yzfy.glimmer.net.ApiClient;
import cn.yzfy.glimmer.net.ChatStreamClient;
import cn.yzfy.glimmer.model.Models;
import cn.yzfy.glimmer.util.ImageShrink;
import okhttp3.sse.EventSource;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * M1 核心界面：流式聊天 + 三人格切换（listener/analyst/healer）。
 * 一人格一活跃会话：切换人格时定位/复用该人格最近会话，没有则新起。
 */
public class ChatActivity extends AppCompatActivity {

    private ChatAdapter adapter;
    private LinearLayoutManager lm;
    private RecyclerView list;
    private EditText input;
    private ChatRepository repo;

    private LinearLayout personaBar;
    private TextView tagline, welcome;
    private final List<Models.PersonaItem> personas = new ArrayList<>();

    private String personaCode = "listener";
    private SharedPreferences ui;

    private long convId = 0L;          // 0 = 新会话
    private boolean forceNew = false;  // 列表「＋」进来：首条消息开新线程
    private long streamIndex = -1L;    // 流式气泡位置
    private EventSource current;

    private ImageButton attach;
    private File pendingFile;          // 已压缩待发送的图
    private ActivityResultLauncher<String> pickImage;
    private ActivityResultLauncher<Intent> personaEdit;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_chat);
        SessionStore store = new SessionStore(this);
        repo = new ChatRepository(this, store);
        ui = getSharedPreferences("glimmer_ui", Context.MODE_PRIVATE);
        personaCode = ui.getString("persona", "listener");
        // 会话列表入口：指定会话/强制新线程
        convId = getIntent().getLongExtra("convId", 0L);
        forceNew = getIntent().getBooleanExtra("forceNew", false);
        String p = getIntent().getStringExtra("persona");
        if (p != null && !p.isEmpty()) {
            personaCode = p;
            ui.edit().putString("persona", p).apply();
        }

        lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        list = findViewById(R.id.msg_list);
        list.setLayoutManager(lm);
        adapter = new ChatAdapter();
        list.setAdapter(adapter);
        input = findViewById(R.id.msg_input);
        ImageButton send = findViewById(R.id.btn_send);
        findViewById(R.id.btn_logout).setVisibility(View.GONE);
        personaBar = findViewById(R.id.persona_bar);
        tagline = findViewById(R.id.tv_tagline);
        welcome = findViewById(R.id.tv_welcome);

        send.setOnClickListener(v -> doSend());
        attach = findViewById(R.id.btn_attach);
        pickImage = registerForActivityResult(
                new ActivityResultContracts.GetContent(), this::onImagePicked);
        personaEdit = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                r -> {
                    if (r.getResultCode() == RESULT_OK) {
                        loadPersonas();   // 新建/修改后刷新人格栏
                    }
                });
        attach.setOnClickListener(v -> pickImage.launch("image/*"));
        attach.setAlpha(0.55f);
        findViewById(R.id.btn_convs).setOnClickListener(v ->
                startActivity(new Intent(this, cn.yzfy.glimmer.ui.ConversationsActivity.class)));
        findViewById(R.id.btn_voice_call).setOnClickListener(v ->
                startActivity(new Intent(this, cn.yzfy.glimmer.ui.VoiceActivity.class)));
        findViewById(R.id.btn_more).setOnClickListener(v -> showMoreMenu(v));
        loadPersonas();
    }

    /** ⋯ 菜单：记忆 / 设置 / 账单 / 退出 */
    private void showMoreMenu(android.view.View anchor) {
        android.widget.PopupMenu menu = new android.widget.PopupMenu(
                new android.view.ContextThemeWrapper(this,
                        com.google.android.material.R.style.ThemeOverlay_Material3_Dark), anchor);
        menu.getMenu().add("它记得的事");
        menu.getMenu().add("设置");
        menu.getMenu().add("用量账单");
        menu.getMenu().add("退出登录");
        menu.setOnMenuItemClickListener(mi -> {
            String t = mi.getTitle().toString();
            if ("它记得的事".equals(t)) {
                startActivity(new Intent(this, cn.yzfy.glimmer.ui.MemoriesActivity.class));
            } else if ("设置".equals(t)) {
                startActivity(new Intent(this, cn.yzfy.glimmer.ui.SettingsActivity.class));
            } else if ("用量账单".equals(t)) {
                startActivity(new Intent(this, cn.yzfy.glimmer.ui.BillingActivity.class));
            } else {
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("退出登录")
                        .setMessage("这台设备会清空本地记录，其他设备也会退出。")
                        .setPositiveButton("退出", (d, w) -> {
                            repo.logout();
                            Intent i = new Intent(this, cn.yzfy.glimmer.ui.LoginActivity.class);
                            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(i);
                            finishAffinity();
                        })
                        .setNegativeButton("再想想", null)
                        .show();
            }
            return true;
        });
        menu.show();
    }

    /** 选图 → 端侧压缩（长边≤1280、≤500KB）→ 挂到发送按钮待发 */
    private void onImagePicked(Uri uri) {
        if (uri == null) {
            return;
        }
        new Thread(() -> {
            File f = ImageShrink.shrink(this, uri);
            runOnUiThread(() -> {
                if (f == null) {
                    Toast.makeText(this, "这张图读不出来，换一张试试", Toast.LENGTH_SHORT).show();
                    return;
                }
                pendingFile = f;
                attach.setAlpha(1f);
                input.setHint("说点什么（可发图）");
            });
        }).start();
    }

    private void clearPending() {
        pendingFile = null;
        attach.setAlpha(0.55f);
        updateChipStates();   // hint 复位（选图时改过「可发图」）
    }

    // ---------- 人格 ----------

    private void loadPersonas() {
        repo.listPersonas(new ChatRepository.PersonasCallback() {
            @Override
            public void onOk(List<Models.PersonaItem> list) {
                personas.clear();
                personas.addAll(list);
                renderChips();
                attachPersonaConversation();
            }

            @Override
            public void onFail(int code, String msg) {
                // 离线兜底：静态三人格（与服务端种子一致），仍可发消息（新会话由服务端建）
                personas.clear();
                personas.add(persona("listener", "知晚", "随时都在，你慢慢说"));
                personas.add(persona("analyst", "予澈", "一起把乱麻拆开"));
                personas.add(persona("healer", "雨停", "伤口会被照顾好"));
                renderChips();
                attachPersonaConversation();
            }
        });
    }

    private static Models.PersonaItem persona(String code, String name, String tag) {
        Models.PersonaItem p = new Models.PersonaItem();
        p.code = code;
        p.name = name;
        p.tagline = tag;
        return p;
    }

    private void renderChips() {
        personaBar.removeAllViews();
        int padH = dp(14), padV = dp(7), gap = dp(8);
        for (Models.PersonaItem p : personas) {
            TextView chip = new TextView(this);
            chip.setText(p.name);
            chip.setTag(p.code);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            chip.setPadding(padH, padV, padH, padV);
            chip.setGravity(Gravity.CENTER);
            chip.setBackgroundResource(R.drawable.bg_persona_chip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(gap);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> selectPersona(p.code));
            if (p.custom) {
                chip.setOnLongClickListener(v -> {
                    personaMenu(p);
                    return true;
                });
            }
            personaBar.addView(chip);
        }
        // 「＋」创造新角色
        TextView add = new TextView(this);
        add.setText("＋");
        add.setTag("+");
        add.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        add.setPadding(padH, padV, padH, padV);
        add.setGravity(Gravity.CENTER);
        add.setBackgroundResource(R.drawable.bg_persona_chip);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alp.setMarginEnd(gap);
        add.setLayoutParams(alp);
        add.setOnClickListener(v -> personaEdit.launch(new Intent(this, PersonaEditActivity.class)));
        personaBar.addView(add);
        updateChipStates();
    }

    /** 自建人格长按菜单：编辑设定 / 删除 */
    private void personaMenu(Models.PersonaItem p) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(p.name)
                .setItems(new String[]{"编辑设定", "删除这个角色"}, (d, which) -> {
                    if (which == 0) {
                        editPersona(p);
                    } else {
                        confirmDelete(p);
                    }
                })
                .show();
    }

    private void editPersona(Models.PersonaItem p) {
        ApiClient.api().personaDetail(p.code).enqueue(
                new Callback<Models.ApiResponse<Models.PersonaItem>>() {
                    @Override
                    public void onResponse(Call<Models.ApiResponse<Models.PersonaItem>> call,
                                          Response<Models.ApiResponse<Models.PersonaItem>> resp) {
                        Models.ApiResponse<Models.PersonaItem> r = resp.body();
                        if (r == null || r.code != 0 || r.data == null) {
                            toast(r == null ? "加载失败" : r.msg);
                            return;
                        }
                        personaEdit.launch(PersonaEditActivity.editIntent(
                                ChatActivity.this, p, r.data.prompt));
                    }

                    @Override
                    public void onFailure(Call<Models.ApiResponse<Models.PersonaItem>> call, Throwable t) {
                        toast("网络不太顺，稍后再试");
                    }
                });
    }

    private void confirmDelete(Models.PersonaItem p) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("删除「" + p.name + "」")
                .setMessage("TA 的对话历史还会保留，确定删除这个角色？")
                .setNegativeButton("再想想", null)
                .setPositiveButton("删除", (d, w) ->
                        ApiClient.api().deletePersona(p.code).enqueue(new Callback<Models.ApiResponse<Object>>() {
                            @Override
                            public void onResponse(Call<Models.ApiResponse<Object>> call,
                                                   Response<Models.ApiResponse<Object>> resp) {
                                Models.ApiResponse<Object> r = resp.body();
                                if (r != null && r.code == 0) {
                                    toast("已删除");
                                    if (p.code.equals(personaCode)) {
                                        personaCode = "listener";   // 当前正用着被删的人格：回落默认
                                        ui.edit().putString("persona", personaCode).apply();
                                        convId = 0L;
                                        streamIndex = -1L;
                                        adapter.clear();
                                    }
                                    loadPersonas();
                                } else {
                                    toast(r == null ? "删除失败" : r.msg);
                                }
                            }

                            @Override
                            public void onFailure(Call<Models.ApiResponse<Object>> call, Throwable t) {
                                toast("网络不太顺，稍后再试");
                            }
                        }))
                .show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void updateChipStates() {
        int glow = ContextCompat.getColor(this, R.color.glimmer_glow);
        int dim = ContextCompat.getColor(this, R.color.glimmer_text_dim);
        for (int i = 0; i < personaBar.getChildCount(); i++) {
            View c = personaBar.getChildAt(i);
            boolean sel = personaCode.equals(c.getTag());
            c.setSelected(sel);
            ((TextView) c).setTextColor(sel ? glow : dim);
        }
        Models.PersonaItem cur = findPersona(personaCode);
        String name = cur == null ? "微光" : cur.name;
        String tag = cur == null ? "" : cur.tagline;
        tagline.setText(tag);
        input.setHint("listener".equals(personaCode) ? "说点什么，我在听" : "说点什么…");
        welcome.setText("◈ " + name + "\n" + tag + "\n\n从这里开始");
    }

    private Models.PersonaItem findPersona(String code) {
        for (Models.PersonaItem p : personas) {
            if (p.code.equals(code)) {
                return p;
            }
        }
        return null;
    }

    private void selectPersona(String code) {
        if (code.equals(personaCode)) {
            return;
        }
        personaCode = code;
        forceNew = false;   // 人格切换回到「一人格一线程」语义
        ui.edit().putString("persona", code).apply();
        updateChipStates();
        if (current != null) {
            current.cancel();   // 人格切换即停当前流（旧会话不丢，服务端已落库）
            current = null;
        }
        convId = 0L;
        streamIndex = -1L;
        adapter.clear();
        attachPersonaConversation();
    }

    /** 定位该人格的活跃会话（一人格一线程），没有则空态欢迎。 */
    private void attachPersonaConversation() {
        if (convId > 0) {
            loadHistory();   // 列表指定了会话：直接进
            return;
        }
        if (forceNew) {
            adapter.clear();
            showWelcome(true);
            return;   // 新线程：空态，首条消息带 forceNew 发送
        }
        repo.listConversations(new ChatRepository.ConvListCallback() {
            @Override
            public void onOk(List<Models.ConversationItem> items) {
                Models.ConversationItem hit = null;
                for (Models.ConversationItem it : items) {
                    if (personaCode.equals(it.personaCode) && "chat".equals(it.channel)) {
                        hit = it;   // 服务端按 last_message_at 倒序，第一条即最近
                        break;
                    }
                }
                convId = hit == null ? 0L : hit.id;
                loadHistory();
            }

            @Override
            public void onFail(int code, String msg) {
                loadHistory();
            }
        });
    }

    // ---------- 消息 ----------

    private void loadHistory() {
        if (convId <= 0) {
            adapter.clear();
            showWelcome(true);
            return;
        }
        repo.syncMessages(convId, 100, new ChatRepository.MessagesCallback() {
            @Override
            public void onOk(List<LocalMessage> messages) {
                adapter.submit(messages);
                showWelcome(messages.isEmpty());
                scrollBottom();
            }

            @Override
            public void onFail(int code, String msg) {
                showWelcome(true);
            }
        });
    }

    private void showWelcome(boolean show) {
        welcome.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void doSend() {
        String text = input.getText().toString().trim();
        boolean hasImage = pendingFile != null;
        if ((TextUtils.isEmpty(text) && !hasImage) || current != null) {
            return;
        }
        // 纯图消息给默认配文（服务端 content 非空约束 + 记忆提炼有文本可用）
        if (TextUtils.isEmpty(text)) {
            text = "看看这张图";
        }
        input.setText("");
        showWelcome(false);
        if (!hasImage) {
            adapter.addUser(text);
            beginStream(text, null);
            return;
        }
        // 带图：先上传（本地路径即时回显），成功再发起流式
        final String caption = text;
        adapter.addUser(caption, pendingFile.getAbsolutePath());
        File f = pendingFile;
        clearPending();
        repo.uploadImage(f, new ChatRepository.UploadCallback() {
            @Override
            public void onOk(String url) {
                beginStream(caption, url);
            }

            @Override
            public void onFail(int code, String msg) {
                if (streamIndex >= 0) {
                    adapter.replaceError(streamIndex, "图片上传失败：" + msg);
                }
                current = null;
            }
        });
    }

    private void beginStream(String text, String imageUrl) {
        if (current != null) {
            return;   // 上一轮流未结束（等图期间），不叠流
        }
        streamIndex = adapter.beginAssistant();
        scrollBottom();

        current = ChatStreamClient.stream(convId > 0 ? convId : null, personaCode, text, imageUrl,
                forceNew && convId <= 0,
                new ChatStreamClient.Callback() {
                    @Override
                    public void onMeta(long conversationId, long userMessageId) {
                        if (convId <= 0) {
                            convId = conversationId;
                            forceNew = false;
                            runOnUiThread(() -> repo.touchConversation(convId));
                        }
                    }

                    @Override
                    public void onDelta(String t) {
                        runOnUiThread(() -> {
                            if (streamIndex >= 0) {
                                adapter.append(streamIndex, t);
                                scrollBottom();
                            }
                        });
                    }

                    @Override
                    public void onMemoryRef(int count) {
                        runOnUiThread(() -> {
                            if (streamIndex >= 0 && count > 0) {
                                adapter.setMemoryHint(streamIndex, count);
                            }
                        });
                    }

                    @Override
                    public void onDone(long cId, long msgId, long totalMs) {
                        runOnUiThread(() -> {
                            if (streamIndex >= 0) {
                                adapter.endAssistant(streamIndex);
                            }
                            current = null;
                            convId = cId > 0 ? cId : convId;
                        });
                    }

                    @Override
                    public void onError(int code, String msg) {
                        runOnUiThread(() -> {
                            if (streamIndex >= 0) {
                                adapter.replaceError(streamIndex, msg);
                            }
                            current = null;
                        });
                    }
                });
    }

    private void scrollBottom() {
        list.post(() -> lm.scrollToPosition(adapter.getItemCount() - 1));
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (current != null) {
            current.cancel();
        }
    }
}
