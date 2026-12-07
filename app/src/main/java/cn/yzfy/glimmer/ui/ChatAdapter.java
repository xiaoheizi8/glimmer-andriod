package cn.yzfy.glimmer.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import cn.yzfy.glimmer.R;
import cn.yzfy.glimmer.data.LocalMessage;
import cn.yzfy.glimmer.util.NetImage;

/**
 * 双气泡消息列表：user 右、assistant 左（人格名由服务端 persona 接口渲染）。streaming=true 时尾部带呼吸光标。
 * user 可带图片（imageUrl：/uploads/... 或本地文件路径）；assistant 流式气泡可带「想起 N 件事」徽标。
 */
public class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.VH> {

    private static final int TYPE_USER = 1;
    private static final int TYPE_ASSISTANT = 2;

    private final List<Item> items = new ArrayList<>();

    public static class Item {
        public String role;
        public String content;
        public String imageUrl;
        public String memoryHint;
        public boolean streaming;

        Item(String role, String content, boolean streaming) {
            this.role = role;
            this.content = content;
            this.streaming = streaming;
        }
    }

    public void submit(List<LocalMessage> messages) {
        items.clear();
        for (LocalMessage m : messages) {
            Item it = new Item(m.role, m.content, false);
            it.imageUrl = m.imageUrl;
            items.add(it);
        }
        notifyDataSetChanged();
    }

    public void clear() {
        items.clear();
        notifyDataSetChanged();
    }

    public void addUser(String content) {
        addUser(content, null);
    }

    public void addUser(String content, String imageUrl) {
        Item it = new Item("user", content, false);
        it.imageUrl = imageUrl;
        items.add(it);
        notifyItemInserted(items.size() - 1);
    }

    /** 追加一个流式气泡，后续 append 到这里 */
    public long beginAssistant() {
        items.add(new Item("assistant", "", true));
        notifyItemInserted(items.size() - 1);
        return items.size() - 1L;
    }

    public void append(long index, String delta) {
        Item it = items.get((int) index);
        it.content = it.content + delta;
        notifyItemChanged((int) index);
    }

    public void endAssistant(long index) {
        Item it = items.get((int) index);
        it.streaming = false;
        notifyItemChanged((int) index);
    }

    public void replaceError(long index, String msg) {
        Item it = items.get((int) index);
        it.content = msg;
        it.streaming = false;
        notifyItemChanged((int) index);
    }

    /** 记忆管家徽标：SSE memory_ref 到达时点亮（M2 的「想起 N 件事」提示） */
    public void setMemoryHint(long index, int count) {
        Item it = items.get((int) index);
        it.memoryHint = "◈ 想起 " + count + " 件事";
        notifyItemChanged((int) index);
    }

    @Override
    public int getItemViewType(int position) {
        return "user".equals(items.get(position).role) ? TYPE_USER : TYPE_ASSISTANT;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        int layout = type == TYPE_USER ? R.layout.item_msg_user : R.layout.item_msg_assistant;
        return new VH(LayoutInflater.from(parent.getContext()).inflate(layout, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        Item it = items.get(pos);
        String content = it.content;
        String sticker = null;
        // 表情包标记：[[sticker:URL]] 摘出来渲染成图；流式中的半截标记（无闭合）直接藏掉不闪文本
        int p = content.indexOf("[[sticker:");
        if (p >= 0) {
            int e = content.indexOf("]]", p);
            if (e >= 0) {
                sticker = content.substring(p + "[[sticker:".length(), e);
                content = (content.substring(0, p) + content.substring(e + 2)).trim();
            } else {
                content = content.substring(0, p).trim();
            }
        }
        boolean hasText = !content.isEmpty();
        h.text.setVisibility(hasText ? View.VISIBLE : View.GONE);
        h.text.setText(hasText ? (it.streaming ? content + " ▍" : content) : "");
        if (h.sticker != null) {
            if (sticker != null) {
                h.sticker.setVisibility(View.VISIBLE);
                NetImage.load(h.sticker, sticker);
            } else {
                NetImage.load(h.sticker, null);
            }
        }
        if (h.image != null) {
            NetImage.load(h.image, it.imageUrl);
        }
        if (h.memory != null) {
            h.memory.setVisibility(it.memoryHint == null ? View.GONE : View.VISIBLE);
            h.memory.setText(it.memoryHint == null ? "" : it.memoryHint);
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView text;
        final ImageView image;
        final ImageView sticker;
        final TextView memory;

        VH(View v) {
            super(v);
            text = v.findViewById(R.id.msg_text);
            image = v.findViewById(R.id.msg_image);
            sticker = v.findViewById(R.id.msg_sticker);
            memory = v.findViewById(R.id.tv_memory);
        }
    }
}
