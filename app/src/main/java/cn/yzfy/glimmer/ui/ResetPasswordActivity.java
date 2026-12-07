package cn.yzfy.glimmer.ui;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import cn.yzfy.glimmer.R;
import cn.yzfy.glimmer.core.SessionStore;
import cn.yzfy.glimmer.data.ChatRepository;

/**
 * 忘记密码：邮箱 + scene=reset 验证码 + 新密码。成功后回登录页。
 */
public class ResetPasswordActivity extends AppCompatActivity {

    private EditText emailEt, codeEt, passEt;
    private Button codeBtn, resetBtn;
    private ChatRepository repo;
    private final Handler clock = new Handler(Looper.getMainLooper());
    private int countdown = 0;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            countdown--;
            if (countdown > 0) {
                codeBtn.setText(countdown + "s");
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
        setContentView(R.layout.activity_reset);
        repo = new ChatRepository(this, new SessionStore(this));

        emailEt = findViewById(R.id.et_email);
        codeEt = findViewById(R.id.et_code);
        passEt = findViewById(R.id.et_pass);
        codeBtn = findViewById(R.id.btn_code);
        resetBtn = findViewById(R.id.btn_reset);

        // 从登录页带了邮箱就预填
        String pre = getIntent().getStringExtra("email");
        if (pre != null) {
            emailEt.setText(pre);
        }

        codeBtn.setOnClickListener(v -> sendCode());
        resetBtn.setOnClickListener(v -> doReset());
    }

    private void sendCode() {
        String email = emailEt.getText().toString().trim();
        if (TextUtils.isEmpty(email)) {
            toast("先填邮箱");
            return;
        }
        codeBtn.setEnabled(false);
        repo.sendCode(email, "reset", new ChatRepository.SimpleCallback() {
            @Override
            public void onOk() {
                toast("验证码已发送（5 分钟有效）");
                countdown = 60;
                codeBtn.setText(countdown + "s");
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

    private void doReset() {
        String email = emailEt.getText().toString().trim();
        String code = codeEt.getText().toString().trim();
        String pass = passEt.getText().toString();
        if (TextUtils.isEmpty(email) || TextUtils.isEmpty(code)) {
            toast("邮箱和验证码都要填");
            return;
        }
        if (pass.length() < 8) {
            toast("新密码至少 8 位");
            return;
        }
        resetBtn.setEnabled(false);
        resetBtn.setText("稍等…");
        repo.resetPassword(email, code, pass, new ChatRepository.SimpleCallback() {
            @Override
            public void onOk() {
                toast("已重置，用新密码登录");
                finish();
            }

            @Override
            public void onFail(int code2, String msg) {
                resetBtn.setEnabled(true);
                resetBtn.setText("重置密码");
                toast(msg);
            }
        });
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
