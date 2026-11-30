package com.darkachli.screenask;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Saves the destinations (one per course plus a general one) and the settings. */
public final class Store {

    public static final class Destination {
        public String id;
        public String name;
        public String ai;    // AiTarget key
        public String link;  // conversation link, or "" for a new chat

        public Destination(String id, String name, String ai, String link) {
            this.id = id;
            this.name = name;
            this.ai = ai;
            this.link = link == null ? "" : link.trim();
        }

        public boolean isNewChat() {
            return link.isEmpty();
        }
    }

    private static final String PREFS = "screenask";
    private static final String KEY_DEST = "destinations";
    private static final String KEY_AUTO = "auto_send";

    private Store() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }

    public static List<Destination> load(Context c) {
        List<Destination> out = new ArrayList<>();
        String raw = prefs(c).getString(KEY_DEST, null);
        if (raw == null) {
            out.add(new Destination(newId(), c.getString(R.string.general), AiTarget.CLAUDE.key, ""));
            save(c, out);
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new Destination(o.getString("id"), o.getString("name"),
                        o.optString("ai", AiTarget.CLAUDE.key), o.optString("link", "")));
            }
        } catch (JSONException ignored) {
            // Corrupt data: start again with an empty list.
        }
        return out;
    }

    public static void save(Context c, List<Destination> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Destination d : list) {
                JSONObject o = new JSONObject();
                o.put("id", d.id);
                o.put("name", d.name);
                o.put("ai", d.ai);
                o.put("link", d.link);
                arr.put(o);
            }
        } catch (JSONException ignored) {
        }
        prefs(c).edit().putString(KEY_DEST, arr.toString()).apply();
    }

    public static boolean autoSend(Context c) {
        return prefs(c).getBoolean(KEY_AUTO, false);
    }

    public static void setAutoSend(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_AUTO, on).apply();
    }
}
