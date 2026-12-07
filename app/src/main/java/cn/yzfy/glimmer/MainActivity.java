package cn.yzfy.glimmer;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import cn.yzfy.glimmer.core.SessionStore;
import cn.yzfy.glimmer.net.ApiClient;
import cn.yzfy.glimmer.ui.ChatActivity;
import cn.yzfy.glimmer.ui.LoginActivity;

/**
 * 路由壳：已登录进聊天，否则进登录。网络层在此完成一次性初始化。
 */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        SessionStore store = new SessionStore(this);
        ApiClient.init(store);
        Intent next = new Intent(this, store.loggedIn() ? ChatActivity.class : LoginActivity.class);
        startActivity(next);
        finish();
    }
}
