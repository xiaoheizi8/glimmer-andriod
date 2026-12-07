package cn.yzfy.glimmer.ui;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

import cn.yzfy.glimmer.R;
import cn.yzfy.glimmer.core.SessionStore;
import cn.yzfy.glimmer.net.VoiceWsClient;

/**
 * 语音通话页（协议 v1）：文本输入驱动 → 服务端流式 TTS（PCM16 mono 24000）实时播放；
 * 「打断」→ 发 cancel + 立刻止音，服务端落半句（barge_in）。字幕双向流式显示。
 * 一期 ASR 走端上，后续把「按住说话」接到 SpeechRecognizer 即可，管线不变。
 */
public class VoiceActivity extends AppCompatActivity {

    private static final int RATE = 24000;

    private static class Line {
        final boolean user;
        final StringBuilder text = new StringBuilder();

        Line(boolean user) {
            this.user = user;
        }
    }

    private SessionStore store;
    private VoiceWsClient ws;
    private AudioTrack track;
    private final List<Line> lines = new ArrayList<>();
    private SubAdapter adapter;
    private RecyclerView list;
    private LinearLayoutManager lm;
    private TextView statusTv, elapsedTv, bargeBtn;
    private EditText sayEt;
    private Line current;              // 正在流式的 assistant 行
    private final Handler clock = new Handler(Looper.getMainLooper());
    private long startAt = 0;
    private boolean speaking = false;  // 一轮进行中

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (startAt > 0) {
                long s = (System.currentTimeMillis() - startAt) / 1000;
                elapsedTv.setText(String.format(java.util.Locale.CHINA, "%d:%02d", s / 60, s % 60));
            }
            clock.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_voice);
        store = new SessionStore(this);

        statusTv = findViewById(R.id.tv_status);
        elapsedTv = findViewById(R.id.tv_elapsed);
        bargeBtn = findViewById(R.id.btn_barge);
        sayEt = findViewById(R.id.et_say);
        list = findViewById(R.id.sub_list);
        lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        list.setLayoutManager(lm);
        adapter = new SubAdapter();
        list.setAdapter(adapter);

        initAudio();

        ws = new VoiceWsClient(new VoiceWsClient.Listener() {
            @Override
            public void onAudio(byte[] pcm) {
                // okhttp 后台线程：直接写 AudioTrack（阻塞写 = 自然节流）
                AudioTrack t = track;
                if (t != null && speaking) {
                    t.write(pcm, 0, pcm.length);
                }
            }

            @Override
            public void onEvent(String type, JsonObject ev) {
                handle(type, ev);
            }

            @Override
            public void onOpen() {
                statusTv.setText("已接通，说点什么吧");
                if (startAt == 0) {
                    startAt = System.currentTimeMillis();
                    clock.postDelayed(tick, 1000);
                }
            }

            @Override
            public void onClosed(String reason) {
                speaking = false;
                bargeBtn.setVisibility(View.GONE);
                statusTv.setText(reason + "，退出重进可再连");
            }
        });
        ws.connect(store);

        findViewById(R.id.btn_say).setOnClickListener(v -> doSay());
        sayEt.setOnEditorActionListener((v, actionId, event) -> {
            if (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER) {
                doSay();
                return true;
            }
            return false;
        });
        bargeBtn.setOnClickListener(v -> doBarge());
    }

    private void initAudio() {
        int min = AudioTrack.getMinBufferSize(RATE,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) {
            min = RATE;   // 兜底 0.5s
        }
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setBufferSizeInBytes(Math.max(min, RATE))   // ≥0.5s 缓冲
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
        track.play();
    }

    private void handle(String type, JsonObject ev) {
        switch (type) {
            case "meta":
                break;
            case "delta": {
                String c = str(ev, "t");
                if (c != null && current != null) {
                    current.text.append(c);
                    adapter.notifyItemChanged(lines.size() - 1);
                    lm.scrollToPosition(lines.size() - 1);
                }
                break;
            }
            case "sentence":
            case "audio_begin":
                break;
            case "done": {
                speaking = false;
                bargeBtn.setVisibility(View.GONE);
                statusTv.setText("我在听…");
                long ms = ev.has("totalMs") ? ev.get("totalMs").getAsLong() : 0;
                if (ms > 0 && current != null && current.text.length() > 0) {
                    current.text.append(String.format(java.util.Locale.CHINA, "\n· 用了 %.1fs", ms / 1000.0));
                    adapter.notifyItemChanged(lines.size() - 1);
                }
                break;
            }
            case "error": {
                speaking = false;
                bargeBtn.setVisibility(View.GONE);
                stopAudioNow();
                String m = str(ev, "msg");
                toast(m == null ? "出了点问题" : m);
                break;
            }
            default:
                break;
        }
    }

    private void doSay() {
        String text = sayEt.getText().toString().trim();
        if (TextUtils.isEmpty(text)) {
            return;
        }
        if (!ws.isOpen()) {
            toast("还没连上，稍等一下");
            return;
        }
        if (speaking) {
            // 上一轮没完：先打断再接话
            doBarge();
        }
        sayEt.setText("");
        lines.add(new Line(true));
        lines.get(lines.size() - 1).text.append(text);
        current = new Line(false);
        lines.add(current);
        adapter.notifyItemInserted(lines.size() - 2);
        adapter.notifyItemInserted(lines.size() - 1);
        lm.scrollToPosition(lines.size() - 1);
        speaking = true;
        bargeBtn.setVisibility(View.VISIBLE);
        statusTv.setText("TA 在想…");
        ws.say(text);
    }

    private void doBarge() {
        if (!speaking) {
            return;
        }
        ws.cancel();
        stopAudioNow();   // 端上立刻静音（<150ms 目标）
        bargeBtn.setVisibility(View.GONE);
        statusTv.setText("好，你说");
        sayEt.requestFocus();
        // done 帧会带着半句文本到达，speaking 由其复位
    }

    private void stopAudioNow() {
        AudioTrack t = track;
        if (t != null) {
            try {
                t.pause();
                t.flush();
                t.play();
            } catch (IllegalStateException ignore) {
            }
        }
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        clock.removeCallbacksAndMessages(null);
        if (speaking) {
            ws.cancel();
        }
        ws.close();
        AudioTrack t = track;
        track = null;
        if (t != null) {
            try {
                t.stop();
            } catch (IllegalStateException ignore) {
            }
            t.release();
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    class SubAdapter extends RecyclerView.Adapter<SubVH> {
        @Override
        public SubVH onCreateViewHolder(ViewGroup parent, int i) {
            return new SubVH(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_voice_line, parent, false));
        }

        @Override
        public void onBindViewHolder(SubVH h, int pos) {
            Line l = lines.get(pos);
            h.tv.setText(l.text);
            h.root.setGravity(l.user ? android.view.Gravity.END : android.view.Gravity.START);
            h.tv.setBackgroundResource(l.user ? R.drawable.bg_bubble_user
                    : R.drawable.bg_bubble_assistant);
        }

        @Override
        public int getItemCount() {
            return lines.size();
        }
    }

    static class SubVH extends RecyclerView.ViewHolder {
        android.widget.LinearLayout root;
        TextView tv;

        SubVH(View v) {
            super(v);
            root = v.findViewById(R.id.line_root);
            tv = v.findViewById(R.id.tv_line);
        }
    }
}
