package cn.yzfy.glimmer.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import cn.yzfy.glimmer.R;
import cn.yzfy.glimmer.core.SessionStore;
import cn.yzfy.glimmer.data.ChatRepository;
import cn.yzfy.glimmer.model.Models;

/**
 * 邮箱注册/登录。注册：发码 -> 填码 + 密码；登录：邮箱 + 密码。
 * M1 视觉：卡片居中 + 微交互（入场缩放淡入、逐行点亮、按压回弹、校验抖动、倒计时禁用）。
 */
public class LoginActivity extends AppCompatActivity {

    private EditText emailEt, codeEt, passEt, nickEt;
    private Button primaryBtn, codeBtn;
    private TextView switchTv;
    private LinearLayout card, rowCode;
    private ChatRepository repo;
    private boolean registerMode = true;
    private boolean busy = false;
    private final Handler clock = new Handler(Looper.getMainLooper());
    private int countdown = 0;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            countdown--;
            if (countdown > 0) {
                codeBtn.setText(countdown + "s 后重发");
                clock.postDelayed(this, 1000);
            } else {
                codeBtn.setEnabled(true);
                codeBtn.setText("获取验证码");
            }
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_login);
        SessionStore store = new SessionStore(this);
        repo = new ChatRepository(this, store);

        card = findViewById(R.id.login_card);
        rowCode = findViewById(R.id.row_code);
        emailEt = findViewById(R.id.et_email);
        codeEt = findViewById(R.id.et_code);
        passEt = findViewById(R.id.et_pass);
        nickEt = findViewById(R.id.et_nick);
        primaryBtn = findViewById(R.id.btn_primary);
        codeBtn = findViewById(R.id.btn_code);
        switchTv = findViewById(R.id.tv_switch);

        bindTouchFeel();
        renderMode(false);

        switchTv.setOnClickListener(v -> {
            registerMode = !registerMode;
            renderMode(true);
        });
        findViewById(R.id.tv_forget).setOnClickListener(v -> {
            Intent i = new Intent(this, ResetPasswordActivity.class);
            String em = emailEt.getText().toString().trim();
            if (!TextUtils.isEmpty(em)) {
                i.putExtra("email", em);
            }
            startActivity(i);
        });
        codeBtn.setOnClickListener(v -> sendCode());
        primaryBtn.setOnClickListener(v -> {
            if (busy) {
                return;
            }
            if (registerMode) {
                doRegister();
            } else {
                doLogin();
            }
        });

        enterAnim();
    }

    /** 卡片入场：alpha 0->1 + 轻微放大，子行由 layoutAnimation 逐行错峰点亮 */
    private void enterAnim() {
        card.setAlpha(0f);
        card.setScaleX(0.92f);
        card.setScaleY(0.92f);
        card.animate()
                .alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(420)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .start();
    }

    /** 按压回弹：按下缩到 0.97，松开弹回（主按钮 / 验证码按钮） */
    private void bindTouchFeel() {
        pressBounce(primaryBtn);
        pressBounce(codeBtn);
    }

    private void pressBounce(View v) {
        v.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(160)
                            .setInterpolator(new DecelerateInterpolator(2f)).start();
                    break;
                default:
                    break;
            }
            return false; // 不消费，click 正常触发
        });
    }

    private void shake(View v) {
        v.startAnimation(AnimationUtils.loadAnimation(this, R.anim.shake_x));
    }

    /** 模式切换：登录 <-> 注册；字段渐显渐隐，按钮文案同步 */
    private void renderMode(boolean animated) {
        String btn = registerMode ? "注册并进入" : "登录";
        String link = registerMode ? "已有账号？去登录" : "没有账号？邮箱注册";
        if (!animated) {
            rowCode.setVisibility(registerMode ? View.VISIBLE : View.GONE);
            nickEt.setVisibility(registerMode ? View.VISIBLE : View.GONE);
            primaryBtn.setText(btn);
            switchTv.setText(link);
            return;
        }
        primaryBtn.animate().alpha(0f).setDuration(120).withEndAction(() -> {
            primaryBtn.setText(btn);
            primaryBtn.animate().alpha(1f).setDuration(160).start();
        }).start();
        switchTv.setText(link);
        toggleField(rowCode, registerMode);
        toggleField(nickEt, registerMode);
    }

    private void toggleField(View field, boolean show) {
        if (show) {
            field.setVisibility(View.VISIBLE);
            field.setAlpha(0f);
            field.animate().alpha(1f).setDuration(220).start();
        } else {
            field.animate().alpha(0f).setDuration(140)
                    .withEndAction(() -> {
                        field.setVisibility(View.GONE);
                        field.setAlpha(1f);
                    }).start();
        }
    }

    private void sendCode() {
        String email = emailEt.getText().toString().trim();
        if (TextUtils.isEmpty(email)) {
            shake(emailEt);
            emailEt.requestFocus();
            toast("先填邮箱");
            return;
        }
        codeBtn.setEnabled(false);
        repo.sendCode(email, "register", new ChatRepository.SimpleCallback() {
            @Override
            public void onOk() {
                toast("验证码已发送（5 分钟有效）");
                countdown = 60;
                codeBtn.setText(countdown + "s 后重发");
                clock.removeCallbacks(tick);
                clock.postDelayed(tick, 1000);
            }

            @Override
            public void onFail(int code, String msg) {
                codeBtn.setEnabled(true);
                toast(msg);
            }
        });
    }

    private void doRegister() {
        if (!validateBase()) {
            return;
        }
        if (TextUtils.isEmpty(codeEt.getText().toString().trim())) {
            shake(codeEt);
            toast("需要邮箱验证码");
            return;
        }
        setBusy(true);
        repo.register(emailEt.getText().toString().trim(),
                codeEt.getText().toString().trim(),
                passEt.getText().toString(),
                nickEt.getText().toString().trim(),
                new ChatRepository.AuthCallback() {
                    @Override
                    public void onOk(Models.TokenPair pair) {
                        enter();
                    }

                    @Override
                    public void onFail(int code, String msg) {
                        setBusy(false);
                        shake(primaryBtn);
                        toast(msg);
                    }
                });
    }

    private void doLogin() {
        if (!validateBase()) {
            return;
        }
        setBusy(true);
        repo.login(emailEt.getText().toString().trim(), passEt.getText().toString(),
                new ChatRepository.AuthCallback() {
                    @Override
                    public void onOk(Models.TokenPair pair) {
                        enter();
                    }

                    @Override
                    public void onFail(int code, String msg) {
                        setBusy(false);
                        shake(primaryBtn);
                        toast(msg);
                    }
                });
    }

    private boolean validateBase() {
        if (TextUtils.isEmpty(emailEt.getText().toString().trim())) {
            shake(emailEt);
            toast("填一下邮箱");
            return false;
        }
        if (passEt.getText().length() < 8) {
            shake(passEt);
            toast("密码至少 8 位");
            return false;
        }
        return true;
    }

    /** 提交中：禁用主按钮（bg 会变灰沉），防重复点击 */
    private void setBusy(boolean b) {
        busy = b;
        primaryBtn.setEnabled(!b);
        primaryBtn.setText(b ? "稍等…" : (registerMode ? "注册并进入" : "登录"));
    }

    private void enter() {
        // 成功离场：卡片轻沉下去再跳转
        card.animate().alpha(0f).translationY(24f).setDuration(180)
                .withEndAction(() -> {
                    startActivity(new Intent(this, ChatActivity.class));
                    finish();
                    overridePendingTransition(R.anim.fade_in, android.R.anim.fade_out);
                }).start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        clock.removeCallbacksAndMessages(null);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
