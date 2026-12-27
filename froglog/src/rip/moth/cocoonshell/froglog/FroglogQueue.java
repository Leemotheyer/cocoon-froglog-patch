package rip.moth.cocoonshell.froglog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Cocoon sessions that still need a Froglog game. One row per play, keyed by the Cocoon
 * session id, so a retry posts the same hours instead of splitting them.
 */
public final class FroglogQueue {
    public static final int MAX = 40;

    private FroglogQueue() {}

    public static final class Item {
        public final String title;
        public final String platform;
        public final int minutes;
        public final String date;
        public final String sync;
        public final String error;
        /** A confident Froglog match to offer the user, never auto-linked. 0 when none. */
        public final long suggestedId;
        public final boolean suggestedLive;
        public final String suggestedTitle;

        public Item(String title, String platform, int minutes, String date, String sync, String error) {
            this(title, platform, minutes, date, sync, error, 0L, false, "");
        }

        public Item(String title, String platform, int minutes, String date, String sync, String error,
                long suggestedId, boolean suggestedLive, String suggestedTitle) {
            this.title = title == null ? "" : title;
            this.platform = platform == null ? "" : platform;
            this.minutes = minutes;
            this.date = date == null ? "" : date;
            this.sync = sync == null ? "" : sync;
            this.error = error == null ? "" : error;
            this.suggestedId = suggestedId;
            this.suggestedLive = suggestedLive;
            this.suggestedTitle = suggestedTitle == null ? "" : suggestedTitle;
        }
    }

    public static List<Item> parse(String json) {
        ArrayList<Item> items = new ArrayList<Item>();
        if (json == null || json.trim().isEmpty()) {
            return items;
        }
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String sync = obj.optString("sync", "");
                if (sync.isEmpty()) {
                    continue;
                }
                items.add(new Item(
                        obj.optString("title", ""),
                        obj.optString("platform", ""),
                        obj.optInt("minutes", 0),
                        obj.optString("date", ""),
                        sync,
                        obj.optString("error", ""),
                        obj.optLong("suggested_id", 0L),
                        obj.optBoolean("suggested_live", false),
                        obj.optString("suggested_title", "")));
            }
        } catch (Exception ignored) {
            return new ArrayList<Item>();
        }
        return items;
    }

    public static String upsert(String json, String title, String platform, int minutes, String date, String sync) {
        if (sync == null || sync.isEmpty()) {
            return json == null ? "[]" : json;
        }
        ArrayList<Item> items = new ArrayList<Item>(parse(json));
        String keptError = "";
        long keptSuggestionId = 0L;
        boolean keptSuggestionLive = false;
        String keptSuggestionTitle = "";
        for (int i = 0; i < items.size(); i++) {
            if (sync.equals(items.get(i).sync)) {
                FroglogQueue.Item old = items.get(i);
                keptError = old.error;
                keptSuggestionId = old.suggestedId;
                keptSuggestionLive = old.suggestedLive;
                keptSuggestionTitle = old.suggestedTitle;
                items.remove(i);
                break;
            }
        }
        items.add(0, new Item(title, platform, minutes, date, sync, keptError,
                keptSuggestionId, keptSuggestionLive, keptSuggestionTitle));
        while (items.size() > MAX) {
            items.remove(items.size() - 1);
        }
        return write(items);
    }

    public static String rememberError(String json, String sync, String error) {
        ArrayList<Item> items = new ArrayList<Item>(parse(json));
        String message = error == null ? "" : error;
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (sync != null && sync.equals(item.sync)) {
                items.set(i, new Item(item.title, item.platform, item.minutes, item.date, item.sync, message,
                        item.suggestedId, item.suggestedLive, item.suggestedTitle));
            }
        }
        return write(items);
    }

    public static String rememberSuggestion(String json, String sync, long id, boolean live, String title) {
        ArrayList<Item> items = new ArrayList<Item>(parse(json));
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (sync != null && sync.equals(item.sync)) {
                items.set(i, new Item(item.title, item.platform, item.minutes, item.date, item.sync, item.error,
                        id, live, title));
            }
        }
        return write(items);
    }

    public static String remove(String json, String sync) {
        ArrayList<Item> items = new ArrayList<Item>(parse(json));
        for (int i = items.size() - 1; i >= 0; i--) {
            if (sync != null && sync.equals(items.get(i).sync)) {
                items.remove(i);
            }
        }
        return write(items);
    }

    public static String removeKey(String json, String title, String platform) {
        String key = FroglogMatch.linkKey(title, platform);
        ArrayList<Item> items = new ArrayList<Item>(parse(json));
        for (int i = items.size() - 1; i >= 0; i--) {
            Item item = items.get(i);
            if (key.equals(FroglogMatch.linkKey(item.title, item.platform))) {
                items.remove(i);
            }
        }
        return write(items);
    }

    public static List<Item> matching(List<Item> items, String title, String platform) {
        String key = FroglogMatch.linkKey(title, platform);
        ArrayList<Item> kept = new ArrayList<Item>();
        if (items == null) {
            return kept;
        }
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (key.equals(FroglogMatch.linkKey(item.title, item.platform))) {
                kept.add(item);
            }
        }
        return kept;
    }

    /**
     * A finished Cocoon session joins the queue unless this play was dismissed, the game is set
     * to not log, or the same play is already queued or posted. A longer replay of a posted
     * session ({@code grew}) is the exception and is queued so the Froglog row can be updated.
     */
    public static boolean admit(boolean dismissed, String link, boolean posted, boolean legacyPosted,
            boolean pending, boolean grew) {
        if (dismissed || "no".equals(link)) {
            return false;
        }
        return grew || (!posted && !legacyPosted && !pending);
    }

    public static boolean contains(String json, String sync) {
        if (sync == null || sync.isEmpty()) {
            return false;
        }
        List<Item> items = parse(json);
        for (int i = 0; i < items.size(); i++) {
            if (sync.equals(items.get(i).sync)) {
                return true;
            }
        }
        return false;
    }

    private static String write(List<Item> items) {
        JSONArray array = new JSONArray();
        List<Item> safe = items == null ? Collections.<Item>emptyList() : items;
        for (int i = 0; i < safe.size(); i++) {
            Item item = safe.get(i);
            JSONObject obj = new JSONObject();
            try {
                obj.put("title", item.title);
                obj.put("platform", item.platform);
                obj.put("minutes", item.minutes);
                obj.put("date", item.date);
                obj.put("sync", item.sync);
                obj.put("error", item.error);
                if (item.suggestedId > 0) {
                    obj.put("suggested_id", item.suggestedId);
                    obj.put("suggested_live", item.suggestedLive);
                    obj.put("suggested_title", item.suggestedTitle);
                }
                array.put(obj);
            } catch (Exception ignored) {
                // A single bad row is dropped rather than failing the whole queue.
            }
        }
        return array.toString();
    }
}
