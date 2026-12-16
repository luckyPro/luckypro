package com.david.wang.control.onemore;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 本地持久化自定义 EQ 方案列表（如“自定义1”、“自定义2”）。
 */
public final class CustomEqStorage {

    private static final String PREFS = "onemore_custom_eq";
    private static final String KEY_PROFILES = "profiles";
    private static final String KEY_SELECTED = "selected_index";

    public static final class Profile {
        public String name;
        public int[] steps; // 10 段，-6 ~ +6

        public Profile(String name, int[] steps) {
            this.name = name;
            this.steps = Arrays.copyOf(steps, 10);
        }
    }

    private final SharedPreferences prefs;

    public CustomEqStorage(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public List<Profile> loadProfiles() {
        List<Profile> list = new ArrayList<>();
        String raw = prefs.getString(KEY_PROFILES, null);
        if (raw != null) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.getJSONObject(i);
                    String name = obj.optString("name", "自定义" + (i + 1));
                    JSONArray s = obj.optJSONArray("steps");
                    int[] steps = new int[10];
                    if (s != null) {
                        for (int j = 0; j < Math.min(10, s.length()); j++) {
                            steps[j] = OneMoreProtocol.clampStep(s.optInt(j, 0));
                        }
                    }
                    list.add(new Profile(name, steps));
                }
            } catch (Exception ignored) {
            }
        }
        if (list.isEmpty()) {
            list.add(new Profile("自定义1", new int[10]));
        }
        return list;
    }

    public void saveProfiles(List<Profile> profiles, int selectedIndex) {
        JSONArray arr = new JSONArray();
        for (Profile p : profiles) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("name", p.name);
                JSONArray s = new JSONArray();
                for (int i = 0; i < 10; i++) {
                    s.put(i < p.steps.length ? p.steps[i] : 0);
                }
                obj.put("steps", s);
                arr.put(obj);
            } catch (Exception ignored) {
            }
        }
        prefs.edit()
                .putString(KEY_PROFILES, arr.toString())
                .putInt(KEY_SELECTED, selectedIndex)
                .apply();
    }

    public int loadSelectedIndex(int maxSize) {
        int idx = prefs.getInt(KEY_SELECTED, 0);
        if (idx < 0 || idx >= maxSize) return 0;
        return idx;
    }
}
