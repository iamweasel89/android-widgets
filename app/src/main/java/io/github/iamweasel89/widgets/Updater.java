package io.github.iamweasel89.widgets;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * A new version from inside of the old one, from the latest release on GitHub: latest.json tells the version, the size and the
 * SHA-256, app.apk is the program. Android itself lets in only what is signed with the same key. Asked only by the button;
 * nothing goes to the network otherwise.
 */
final class Updater {
    static final String INSTALLED = "io.github.iamweasel89.widgets.INSTALLED";
    private static final int WAIT_MS = 10_000;
    private static final int MOST_BYTES = 50_000_000;

    /** What there is to take: {@code sha256} is what the file must be. */
    record Release(long version, String name, long bytes, String sha256) {
        static Release read(String text) throws JSONException {
            JSONObject told = new JSONObject(text);
            Release release = new Release(told.getLong("version"), told.getString("name"), told.getLong("bytes"), told.getString("sha256"));
            if (release.bytes <= 0 || release.bytes > MOST_BYTES || !release.sha256.matches("[0-9a-f]{64}")) throw new JSONException("not a release");
            return release;
        }
    }

    interface Told {
        void say(String words);
    }

    private Updater() {}

    static boolean possible() {
        return BuildConfig.UPDATE_FROM.startsWith("https://");
    }

    static String installedName(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.versionName + ", сборка " + info.getLongVersionCode();
        } catch (PackageManager.NameNotFoundException impossible) {
            return "";
        }
    }

    /** Not on the main thread. Every end is told in words. */
    static void run(Context context, Told told) {
        told.say("Ищу новую версию…");
        Release release;
        try {
            release = Release.read(new String(fetch("latest.json", 10_000), StandardCharsets.UTF_8));
        } catch (IOException error) {
            told.say("Не достучалась до новой версии: нет сети или выпуск закрыт. Ничего не изменено.");
            return;
        } catch (JSONException error) {
            told.say("Вместо новой версии пришло непонятное. Ничего не изменено.");
            return;
        }
        if (release.version <= BuildConfig.VERSION_CODE) {
            told.say("Стоит последняя версия: " + installedName(context));
            return;
        }
        told.say("Качаю версию " + release.name + "…");
        File file = new File(context.getCacheDir(), "app.apk");
        try {
            String sha256 = download(file, release.bytes);
            if (file.length() != release.bytes || !sha256.equals(release.sha256)) {
                told.say("Файл пришёл повреждённым. Ничего не изменено, попробуй ещё раз.");
                return;
            }
            told.say("Ставлю версию " + release.name + ". Программа закроется сама, это нормально.");
            install(context, file);
        } catch (IOException | NoSuchAlgorithmException | SecurityException error) {
            told.say("Не получилось: " + error.getMessage() + ". Стоит прежняя версия.");
        } finally {
            file.delete();
        }
    }

    private static HttpURLConnection open(String name) throws IOException {
        HttpURLConnection line = (HttpURLConnection) new URL(BuildConfig.UPDATE_FROM + name).openConnection();
        line.setConnectTimeout(WAIT_MS);
        line.setReadTimeout(WAIT_MS);
        line.setUseCaches(false);
        // GitHub sends on to its store of files. Only from https to https: HttpURLConnection does not change the protocol.
        line.setInstanceFollowRedirects(true);
        if (line.getResponseCode() != 200) {
            line.disconnect();
            throw new IOException("ответ " + line.getResponseCode());
        }
        return line;
    }

    private static byte[] fetch(String name, int most) throws IOException {
        HttpURLConnection line = open(name);
        try (InputStream in = line.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copy(in, out, most);
            return out.toByteArray();
        } finally {
            line.disconnect();
        }
    }

    private static String download(File file, long bytes) throws IOException, NoSuchAlgorithmException {
        HttpURLConnection line = open("app.apk");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new DigestInputStream(line.getInputStream(), digest); OutputStream out = new FileOutputStream(file)) {
            copy(in, out, bytes);
        } finally {
            line.disconnect();
        }
        return hex(digest.digest());
    }

    static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder();
        for (byte one : bytes) text.append(String.format("%02x", one));
        return text.toString();
    }

    static void copy(InputStream in, OutputStream out, long most) throws IOException {
        byte[] part = new byte[65_536];
        long all = 0;
        for (int got = in.read(part); got >= 0; got = in.read(part)) {
            all += got;
            if (all > most) throw new IOException("файл больше обещанного");
            out.write(part, 0, got);
        }
    }

    private static void install(Context context, File file) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams asked = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        asked.setAppPackageName(context.getPackageName());
        // The button has been pressed already; where Android wants to ask once more, it does.
        asked.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = installer.createSession(asked);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(file); OutputStream out = session.openWrite("app", 0, file.length())) {
                copy(in, out, file.length());
                session.fsync(out);
            }
            // Mutable: Android writes the outcome into it.
            Intent heard = new Intent(context, InstallReceiver.class).setAction(INSTALLED);
            session.commit(PendingIntent.getBroadcast(context, id, heard, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE).getIntentSender());
        } catch (IOException | RuntimeException error) {
            installer.abandonSession(id);
            throw error;
        }
    }
}
