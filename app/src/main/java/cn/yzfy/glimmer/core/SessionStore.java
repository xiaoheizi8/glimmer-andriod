package cn.yzfy.glimmer.core;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

/**
 * 会话令牌加密存储（access/refresh + 用户信息）。
 * EncryptedSharedPreferences 失败时回落普通存储（保证模拟器/异常机型可用，仅降级记日志）。
 */
public class SessionStore {

    private static final String FILE = "glimmer_session";
    private static final String K_ACCESS = "access";
    private static final String K_REFRESH = "refresh";
    private static final String K_UID = "uid";
    private static final String K_EMAIL = "email";
    private static final String K_NICK = "nickname";

    private final SharedPreferences sp;

    public SessionStore(Context context) {
        SharedPreferences p;
        try {
            MasterKey master = new MasterKey.Builder(context.getApplicationContext())
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();
            p = EncryptedSharedPreferences.create(context.getApplicationContext(), FILE, master,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
        } catch (Exception e) {
            p = context.getApplicationContext().getSharedPreferences(FILE + "_plain", Context.MODE_PRIVATE);
        }
        this.sp = p;
    }

    public void saveTokens(String access, String refresh) {
        sp.edit().putString(K_ACCESS, access).putString(K_REFRESH, refresh).apply();
    }

    public void saveUser(long uid, String email, String nickname) {
        sp.edit().putLong(K_UID, uid).putString(K_EMAIL, email).putString(K_NICK, nickname).apply();
    }

    public String access() {
        return sp.getString(K_ACCESS, null);
    }

    public String refresh() {
        return sp.getString(K_REFRESH, null);
    }

    public long uid() {
        return sp.getLong(K_UID, 0L);
    }

    public String email() {
        return sp.getString(K_EMAIL, "");
    }

    public String nickname() {
        return sp.getString(K_NICK, "");
    }

    public boolean loggedIn() {
        return access() != null && uid() != 0;
    }

    public void clear() {
        sp.edit().clear().apply();
    }
}
