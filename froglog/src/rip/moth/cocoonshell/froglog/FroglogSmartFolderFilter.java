package rip.moth.cocoonshell.froglog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Pure filtering of cached Froglog payloads for a smart folder mode. */
public final class FroglogSmartFolderFilter {
    public static final String UP_NEXT = "up_next";
    public static final String IN_PROGRESS = "in_progress";
    public static final String COMPLETED = "completed";
    public static final String DROPPED = "dropped";
    public static final String LIST = "list";

    private FroglogSmartFolderFilter() {}

    public static final class Entry {
        public final String target;
        public final String title;
        public final String platform;
        public final boolean live;

        Entry(String target, String title, String platform, boolean live) {
            this.target = target == null ? "" : target;
            this.title = title == null ? "" : title.trim();
            this.platform = platform == null ? "" : platform.trim();
            this.live = live;
        }
    }

    public static List<Entry> filter(String mode, String gamesJson, String liveJson,
            String wishlistJson, String listJson) {
        ArrayList<Entry> out = new ArrayList<Entry>();
        if (UP_NEXT.equals(mode)) {
            collectWishlist(wishlistJson, out);
        } else if (IN_PROGRESS.equals(mode)) {
            collectGames(gamesJson, false, IN_PROGRESS, out);
            collectLive(liveJson, "active", out);
        } else if (COMPLETED.equals(mode)) {
            collectGames(gamesJson, false, COMPLETED, out);
        } else if (DROPPED.equals(mode)) {
            collectGames(gamesJson, false, DROPPED, out);
            collectLive(liveJson, "dormant", out);
        } else if (LIST.equals(mode)) {
            collectList(listJson, out);
        }
        return out;
    }

    private static void collectGames(String json, boolean live, String mode, List<Entry> out) {
        JSONArray array = array(json);
        for (int i = 0; i < array.length(); i++) {
            JSONObject row = array.optJSONObject(i);
            if (row == null) {
                continue;
            }
            String title = title(row);
            if (title.isEmpty()) {
                continue;
            }
            String status = text(row, "status");
            boolean dnf = row.optBoolean("dnf", false);
            boolean match;
            if (IN_PROGRESS.equals(mode)) {
                match = statusEquals(status, "In Progress");
            } else if (COMPLETED.equals(mode)) {
                match = statusEquals(status, "Completed");
            } else if (DROPPED.equals(mode)) {
                match = statusEquals(status, "DNF") || dnf;
            } else {
                match = false;
            }
            if (!match) {
                continue;
            }
            long id = row.optLong("id", 0L);
            out.add(new Entry(id > 0 ? (live ? "live:" : "game:") + id : "title:" + title,
                    title, platform(row), live));
        }
    }

    private static void collectLive(String json, String wantedStatus, List<Entry> out) {
        JSONArray array = array(json);
        for (int i = 0; i < array.length(); i++) {
            JSONObject row = array.optJSONObject(i);
            if (row == null) {
                continue;
            }
            String title = title(row);
            if (title.isEmpty()) {
                continue;
            }
            String status = text(row, "live_service_status");
            if (status.isEmpty()) {
                status = text(row, "status");
            }
            if (!statusEquals(status, wantedStatus)) {
                continue;
            }
            long id = row.optLong("id", 0L);
            out.add(new Entry(id > 0 ? "live:" + id : "title:" + title, title, platform(row), true));
        }
    }

    private static void collectWishlist(String json, List<Entry> out) {
        JSONArray array = array(json);
        for (int i = 0; i < array.length(); i++) {
            JSONObject row = array.optJSONObject(i);
            if (row == null) {
                continue;
            }
            String title = title(row);
            if (title.isEmpty()) {
                continue;
            }
            long id = row.optLong("id", 0L);
            out.add(new Entry(id > 0 ? "wishlist:" + id : "title:" + title, title, platform(row), false));
        }
    }

    private static void collectList(String json, List<Entry> out) {
        FroglogLists.Detail detail = FroglogLists.parseDetail(json);
        if (detail == null) {
            return;
        }
        for (int i = 0; i < detail.members.size(); i++) {
            FroglogLists.Member member = detail.members.get(i);
            if (member.title.trim().isEmpty()) {
                continue;
            }
            String target;
            if (member.gameId > 0) {
                target = "game:" + member.gameId;
            } else if (member.liveId > 0) {
                target = "live:" + member.liveId;
            } else {
                target = "list:" + member.id;
            }
            out.add(new Entry(target, member.title, "", member.liveId > 0));
        }
    }

    private static JSONArray array(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new JSONArray();
        }
        try {
            String trimmed = json.trim();
            if (trimmed.startsWith("[")) {
                return new JSONArray(trimmed);
            }
            JSONObject obj = new JSONObject(trimmed);
            JSONArray array = obj.optJSONArray("items");
            if (array == null) {
                array = obj.optJSONArray("games");
            }
            if (array == null) {
                array = obj.optJSONArray("live_service");
            }
            if (array == null) {
                array = obj.optJSONArray("wishlist");
            }
            return array == null ? new JSONArray() : array;
        } catch (Exception ignored) {
            return new JSONArray();
        }
    }

    private static String title(JSONObject row) {
        String title = text(row, "title");
        if (title.isEmpty()) {
            title = text(row, "name");
        }
        return title;
    }

    private static String platform(JSONObject row) {
        String platform = text(row, "platform");
        if (platform.isEmpty()) {
            JSONArray links = row.optJSONArray("platform_links");
            if (links != null && links.length() > 0) {
                JSONObject first = links.optJSONObject(0);
                if (first != null) {
                    platform = text(first, "label");
                    if (platform.isEmpty()) {
                        platform = text(first, "platform_key");
                    }
                }
            }
        }
        return platform;
    }

    private static String text(JSONObject row, String key) {
        String value = row.optString(key, "");
        if (value == null || "null".equals(value)) {
            return "";
        }
        return value.trim();
    }

    private static boolean statusEquals(String status, String expected) {
        return status != null && expected.equalsIgnoreCase(status.trim());
    }
}
