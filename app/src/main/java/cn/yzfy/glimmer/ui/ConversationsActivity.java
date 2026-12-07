package cn.yzfy.glimmer.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import cn.yzfy.glimmer.R;
import cn.yzfy.glimmer.core.SessionStore;
import cn.yzfy.glimmer.data.ChatRepository;
import cn.yzfy.glimmer.model.Models;
import cn.yzfy.glimmer.net.ApiClient;

/**
 * 会话列表（M1 收尾）：服务端分页 + 人格标签 + 相对时间。
 * 点条目 → ChatActivity 带 convId+persona 打开；「＋ 新对话」→ 服务端建空会话再进。
 */
public class ConversationsActivity extends AppCompatActivity {

    private final List<Models.ConversationItem> items = new ArrayList<>();
    private RecyclerView list;
    private TextView empty;
    private ChatRepository repo;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_conversations);
        ApiClient.init(new SessionStore(this));
        repo = new ChatRepository(this, new SessionStore(this));

        list = findViewById(R.id.conv_list);
        empty = findViewById(R.id.tv_empty);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(new Adapter());

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_new).setOnClickListener(v -> createNew());
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        repo.listConversations(new ChatRepository.ConvListCallback() {
            @Override
            public void onOk(List<Models.ConversationItem> convs) {
                items.clear();
                for (Models.ConversationItem c : convs) {
                    if ("chat".equals(c.channel)) {
                        items.add(c);   // care 推送等系统通道不单列
                    }
                }
                ((Adapter) list.getAdapter()).notifyDataSetChanged();
                empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onFail(int code, String msg) {
                empty.setText("列表拉不下来：\n" + msg);
                empty.setVisibility(View.VISIBLE);
            }
        });
    }

    private void createNew() {
        String persona = getSharedPreferences("glimmer_ui", MODE_PRIVATE)
                .getString("persona", "listener");
        repo.createConversation(persona, new ChatRepository.ConvCreatedCallback() {
            @Override
            public void onOk(Models.ConversationItem conv) {
                open(conv.id, conv.personaCode);
            }

            @Override
            public void onFail(int code, String msg) {
                Toast.makeText(ConversationsActivity.this, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void open(long convId, String personaCode) {
        Intent i = new Intent(this, ChatActivity.class);
        i.putExtra("convId", convId);
        i.putExtra("persona", personaCode);
        i.putExtra("forceNew", false);
        startActivity(i);
    }

    private static String personaName(String code) {
        switch (code == null ? "" : code) {
            case "analyst": return "予澈";
            case "healer": return "雨停";
            default: return "知晚";
        }
    }

    /** ISO 时间 → 相对时间（今天 HH:mm / 昨天 / N 天前 / M-d） */
    private static String relTime(String iso) {
        if (iso == null || iso.length() < 10) {
            return "";
        }
        try {
            java.time.OffsetDateTime t = java.time.OffsetDateTime.parse(iso);
            java.time.LocalDate d = t.toLocalDate();
            java.time.LocalDate today = java.time.LocalDate.now();
            if (d.equals(today)) {
                return String.format("今天 %02d:%02d", t.getHour(), t.getMinute());
            }
            long days = java.time.temporal.ChronoUnit.DAYS.between(d, today);
            if (days == 1) {
                return "昨天";
            }
            if (days < 7) {
                return days + "天前";
            }
            return (d.getMonthValue()) + "月" + d.getDayOfMonth() + "日";
        } catch (Exception e) {
            return "";
        }
    }

    private class Adapter extends RecyclerView.Adapter<VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_conversation, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            Models.ConversationItem c = items.get(pos);
            h.title.setText(c.title == null || c.title.isBlank() ? "对话" : c.title);
            h.meta.setText(personaName(c.personaCode) + " · " + c.messageCount + " 条");
            h.time.setText(relTime(c.lastMessageAt));
            h.itemView.setOnClickListener(v -> open(c.id, c.personaCode));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static class VH extends RecyclerView.ViewHolder {
        final TextView title, meta, time;

        VH(View v) {
            super(v);
            title = v.findViewById(R.id.conv_title);
            meta = v.findViewById(R.id.conv_meta);
            time = v.findViewById(R.id.conv_time);
        }
    }
}
