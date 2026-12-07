package cn.yzfy.glimmer.ui;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import cn.yzfy.glimmer.R;
import cn.yzfy.glimmer.core.SessionStore;
import cn.yzfy.glimmer.data.ChatRepository;
import cn.yzfy.glimmer.model.Models;

/**
 * 记忆管理：列表 / 语义搜索 / 钉住 / 删除。长按出操作菜单。
 */
public class MemoriesActivity extends AppCompatActivity {

    private final List<Models.MemoryItem> items = new ArrayList<>();
    private MemAdapter adapter;
    private RecyclerView list;
    private TextView hint;
    private EditText searchEt;
    private ChatRepository repo;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_memories);
        repo = new ChatRepository(this, new SessionStore(this));

        list = findViewById(R.id.mem_list);
        hint = findViewById(R.id.tv_hint);
        searchEt = findViewById(R.id.et_search);
        adapter = new MemAdapter();
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        findViewById(R.id.btn_clear).setOnClickListener(v -> {
            searchEt.setText("");
            loadList();
        });
        findViewById(R.id.btn_search).setOnClickListener(v -> doSearch());
        loadList();
    }

    private void loadList() {
        repo.listMemories(50, new ChatRepository.MemoriesCallback() {
            @Override
            public void onOk(List<Models.MemoryItem> list2) {
                render(list2, false);
            }

            @Override
            public void onFail(int code, String msg) {
                toast(msg);
            }
        });
    }

    private void doSearch() {
        String q = searchEt.getText().toString().trim();
        if (TextUtils.isEmpty(q)) {
            loadList();
            return;
        }
        repo.searchMemories(q, 20, new ChatRepository.MemoriesCallback() {
            @Override
            public void onOk(List<Models.MemoryItem> list2) {
                render(list2, true);
            }

            @Override
            public void onFail(int code, String msg) {
                toast(msg);
            }
        });
    }

    private void render(List<Models.MemoryItem> newItems, boolean scored) {
        items.clear();
        items.addAll(newItems);
        adapter.notifyDataSetChanged();
        hint.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        hint.setText(scored ? "没搜到相关的记忆" : "还没有记住的事");
    }

    private void showActions(Models.MemoryItem m) {
        boolean pinned = Boolean.TRUE.equals(m.pinned);
        String[] opts = {pinned ? "取消钉住" : "钉住这条", "删除"};
        new AlertDialog.Builder(this)
                .setTitle(m.summary == null ? "这条记忆" : abbrev(m.summary))
                .setItems(opts, (d, which) -> {
                    if (which == 0) {
                        repo.pinMemory(m.id, !pinned, simple(ok -> {
                            if (ok) {
                                toast(pinned ? "已取消钉住" : "已钉住，它会更常想起");
                                loadList();
                            }
                        }));
                    } else {
                        new AlertDialog.Builder(this)
                                .setMessage("删掉后它就真的不记得了，确定吗？")
                                .setPositiveButton("删除", (d2, w2) ->
                                        repo.deleteMemory(m.id, simple(ok -> {
                                            if (ok) {
                                                toast("已删除");
                                                loadList();
                                            }
                                        })))
                                .setNegativeButton("算了", null)
                                .show();
                    }
                })
                .show();
    }

    private interface BoolCb {
        void run(boolean ok);
    }

    private ChatRepository.SimpleCallback simple(BoolCb cb) {
        return new ChatRepository.SimpleCallback() {
            @Override
            public void onOk() {
                cb.run(true);
            }

            @Override
            public void onFail(int code, String msg) {
                toast(msg);
                cb.run(false);
            }
        };
    }

    private static String abbrev(String s) {
        return s.length() > 18 ? s.substring(0, 18) + "…" : s;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    class MemAdapter extends RecyclerView.Adapter<MemVH> {
        @Override
        public MemVH onCreateViewHolder(ViewGroup parent, int i) {
            return new MemVH(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_memory, parent, false));
        }

        @Override
        public void onBindViewHolder(MemVH h, int pos) {
            h.bind(items.get(pos));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    class MemVH extends RecyclerView.ViewHolder {
        TextView pinnedTv, modTv, scoreTv, whenTv, sumTv, tagsTv;

        MemVH(View v) {
            super(v);
            pinnedTv = v.findViewById(R.id.tv_pinned);
            modTv = v.findViewById(R.id.tv_modality);
            scoreTv = v.findViewById(R.id.tv_score);
            whenTv = v.findViewById(R.id.tv_when);
            sumTv = v.findViewById(R.id.tv_summary);
            tagsTv = v.findViewById(R.id.tv_tags);
        }

        void bind(Models.MemoryItem m) {
            pinnedTv.setVisibility(Boolean.TRUE.equals(m.pinned) ? View.VISIBLE : View.GONE);
            modTv.setText(modalityLabel(m));
            scoreTv.setText(m.score == null ? ""
                    : String.format(java.util.Locale.CHINA, "相似 %.0f%%", m.score * 100));
            whenTv.setText(shortDate(m.occurredAt != null ? m.occurredAt : m.createdAt));
            sumTv.setText(m.summary == null ? "（暂时读不出来了）" : m.summary);
            StringBuilder tags = new StringBuilder();
            if (m.tags != null) {
                for (String t : m.tags) {
                    if (tags.length() > 0) {
                        tags.append("  ");
                    }
                    tags.append('#').append(t);
                }
            }
            tagsTv.setText(tags);
            tagsTv.setVisibility(tags.length() == 0 ? View.GONE : View.VISIBLE);
            itemView.setOnLongClickListener(v -> {
                showActions(m);
                return true;
            });
        }

        private String modalityLabel(Models.MemoryItem m) {
            if (Boolean.TRUE.equals(m.pinned)) {
                return "重要";
            }
            String md = m.modality == null ? "text" : m.modality;
            switch (md) {
                case "image":
                    return "画面";
                case "event":
                    return "事件";
                case "preference":
                    return "喜好";
                case "fact":
                    return "事实";
                case "relationship":
                    return "关系";
                default:
                    return "心事";
            }
        }

        private String shortDate(String iso) {
            if (iso == null || iso.length() < 10) {
                return "";
            }
            return iso.substring(5, 10).replace('-', '/');
        }
    }
}
