package io.github.iamweasel89.widgets;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** One page with two steps: allow the count, put the widget on the screen. */
public final class MainActivity extends Activity {
    private TextView told;
    private Button allow;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_VERTICAL);
        page.setPadding(pad, pad, pad, pad);
        told = new TextView(this);
        told.setTextSize(20);
        page.addView(told);
        allow = button(page, "Открыть доступ к счёту", () -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        button(page, "Поставить виджет на экран", () -> getSystemService(AppWidgetManager.class).requestPinAppWidget(new ComponentName(this, TrafficWidget.class), null, null));
        setContentView(page);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean allowed = Traffic.allowed(this);
        told.setText(allowed ? "Доступ к счёту трафика есть. Считает сам телефон, наружу программа ничего не отправляет: доступа в интернет у неё нет."
                : "Чтобы видеть трафик, разреши доступ к истории использования. Наружу программа ничего не отправляет: доступа в интернет у неё нет.");
        allow.setEnabled(!allowed);
        TrafficWidget.refreshAll(this);
    }

    private Button button(LinearLayout page, String words, Runnable act) {
        Button made = new Button(this);
        made.setText(words);
        made.setAllCaps(false);
        made.setTextSize(18);
        made.setOnClickListener(view -> act.run());
        page.addView(made);
        return made;
    }
}
