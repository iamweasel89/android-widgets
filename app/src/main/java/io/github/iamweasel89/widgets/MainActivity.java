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

/** One page: allow the count, put the widget on the screen, take a new version. */
public final class MainActivity extends Activity {
    private TextView told;
    private Button allow;
    private TextView version;
    private volatile boolean updating;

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
        version = new TextView(this);
        version.setTextSize(16);
        version.setPadding(0, pad, 0, 0);
        version.setText("Версия " + Updater.installedName(this));
        page.addView(version);
        if (Updater.possible()) button(page, "Обновить программу", this::update);
        setContentView(page);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean allowed = Traffic.allowed(this);
        told.setText(allowed ? "Доступ к счёту трафика есть. Считает сам телефон, наружу программа ничего не отправляет."
                : "Чтобы видеть трафик, разреши доступ к истории использования. Наружу программа ничего не отправляет.");
        allow.setEnabled(!allowed);
        TrafficWidget.refreshAll(this);
    }

    private void update() {
        if (!getPackageManager().canRequestPackageInstalls()) {
            version.setText("Разреши этой программе ставить обновления, вернись и нажми ещё раз");
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            return;
        }
        if (updating) return;
        updating = true;
        new Thread(() -> {
            try {
                Updater.run(getApplicationContext(), words -> runOnUiThread(() -> version.setText(words)));
            } finally {
                updating = false;
            }
        }, "update").start();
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
