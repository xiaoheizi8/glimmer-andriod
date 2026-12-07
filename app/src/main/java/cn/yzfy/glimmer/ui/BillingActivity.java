package cn.yzfy.glimmer.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import cn.yzfy.glimmer.R;
import cn.yzfy.glimmer.core.SessionStore;
import cn.yzfy.glimmer.data.ChatRepository;
import cn.yzfy.glimmer.model.Models;

/**
 * 账单：近 30 天汇总 + 按天/模型明细。
 */
public class BillingActivity extends AppCompatActivity {

    private final List<Models.BillingDay> days = new ArrayList<>();

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_billing);
        ChatRepository repo = new ChatRepository(this, new SessionStore(this));

        RecyclerView list = findViewById(R.id.day_list);
        list.setLayoutManager(new LinearLayoutManager(this));
        DayAdapter adapter = new DayAdapter();
        list.setAdapter(adapter);

        Calendar cal = Calendar.getInstance();
        String to = fmt(cal);
        cal.add(Calendar.DAY_OF_YEAR, -29);
        String from = fmt(cal);

        repo.billingSummary(from, to, new ChatRepository.BillingCallback() {
            @Override
            public void onOk(Models.BillingSummary s) {
                ((TextView) findViewById(R.id.tv_calls)).setText(String.valueOf(s.totalCalls));
                ((TextView) findViewById(R.id.tv_tokens)).setText(humanTokens(s.totalPromptTokens + s.totalCompletionTokens));
                double cost = s.totalCost == null ? 0 : s.totalCost;
                ((TextView) findViewById(R.id.tv_cost)).setText(cost <= 0 ? "≈ 0"
                        : String.format(Locale.CHINA, "¥%.2f", cost));
                days.clear();
                if (s.days != null) {
                    days.addAll(s.days);
                }
                adapter.notifyDataSetChanged();
                findViewById(R.id.tv_hint)
                        .setVisibility(days.isEmpty() ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onFail(int code, String msg) {
                Toast.makeText(BillingActivity.this, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private static String fmt(Calendar c) {
        return String.format(Locale.ROOT, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    private static String humanTokens(long n) {
        if (n >= 10000) {
            return String.format(Locale.CHINA, "%.1fw", n / 10000.0);
        }
        if (n >= 1000) {
            return String.format(Locale.CHINA, "%.1fk", n / 1000.0);
        }
        return String.valueOf(n);
    }

    class DayAdapter extends RecyclerView.Adapter<DayVH> {
        @Override
        public DayVH onCreateViewHolder(ViewGroup parent, int i) {
            return new DayVH(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_billing_day, parent, false));
        }

        @Override
        public void onBindViewHolder(DayVH h, int pos) {
            Models.BillingDay d = days.get(pos);
            h.day.setText(d.day == null ? "" : d.day.substring(5));
            h.kind.setText(((d.provider == null ? "?" : d.provider) + " · "
                    + (d.kind == null ? "chat" : d.kind)));
            h.calls.setText("×" + d.calls);
            h.tok.setText(humanTokens(d.promptTokens + d.completionTokens));
        }

        @Override
        public int getItemCount() {
            return days.size();
        }
    }

    static class DayVH extends RecyclerView.ViewHolder {
        TextView day, kind, calls, tok;

        DayVH(View v) {
            super(v);
            day = v.findViewById(R.id.tv_day);
            kind = v.findViewById(R.id.tv_kind);
            calls = v.findViewById(R.id.tv_calls);
            tok = v.findViewById(R.id.tv_tok);
        }
    }
}
