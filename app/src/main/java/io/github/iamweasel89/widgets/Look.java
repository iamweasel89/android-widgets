package io.github.iamweasel89.widgets;

import android.content.Context;
import android.graphics.Color;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The look: colours and sizes from a file of Design Tokens, so that it can be changed without building the program anew. The
 * file on the phone, Android/data/[program]/files/look.tokens.json, wins; what it lacks or has spoiled comes from the built-in.
 */
public final class Look {
    static final String FILE = "look.tokens.json";
    // {a} to {b} to {c}: longer chains are a circle.
    private static final int MOST_STEPS = 8;

    private final JSONObject own;
    private final JSONObject builtIn;

    Look(JSONObject own, JSONObject builtIn) {
        this.own = own;
        this.builtIn = builtIn;
    }

    static Look of(Context context) {
        JSONObject builtIn;
        try (InputStream in = context.getAssets().open(FILE)) {
            builtIn = new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | JSONException error) {
            throw new IllegalStateException("The built-in look cannot be read", error);
        }
        File folder = context.getExternalFilesDir(null);
        File file = folder == null ? null : new File(folder, FILE);
        JSONObject own = null;
        if (file != null && file.exists()) {
            try {
                own = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            } catch (IOException | JSONException error) {
                Log.w("Look", "The look on the phone is spoiled, the built-in is taken: " + error.getMessage());
            }
        }
        return new Look(own, builtIn);
    }

    int color(String name) {
        if (own != null) {
            try {
                return colorIn(own, name);
            } catch (JSONException | IllegalArgumentException spoiled) {
                // The built-in one has it.
            }
        }
        try {
            return colorIn(builtIn, name);
        } catch (JSONException error) {
            throw new IllegalStateException(name, error);
        }
    }

    float size(String name) {
        if (own != null) {
            try {
                return sizeIn(own, name);
            } catch (JSONException spoiled) {
                // The built-in one has it.
            }
        }
        try {
            return sizeIn(builtIn, name);
        } catch (JSONException error) {
            throw new IllegalStateException(name, error);
        }
    }

    private static int colorIn(JSONObject from, String name) throws JSONException {
        return Color.parseColor(value(from, name).getString("hex"));
    }

    private static float sizeIn(JSONObject from, String name) throws JSONException {
        double size = value(from, name).getDouble("value");
        if (size < 0 || size > 200) throw new JSONException(name + " is out of reach");
        return (float) size;
    }

    private static JSONObject value(JSONObject from, String name) throws JSONException {
        String path = name;
        for (int step = 0; step < MOST_STEPS; step++) {
            JSONObject at = from;
            for (String part : path.split("\\.")) at = at.getJSONObject(part);
            Object value = at.get("$value");
            if (value instanceof JSONObject found) return found;
            String text = String.valueOf(value);
            if (!text.startsWith("{") || !text.endsWith("}")) throw new JSONException(name + " leads nowhere");
            path = text.substring(1, text.length() - 1);
        }
        throw new JSONException(name + " goes in a circle");
    }
}
