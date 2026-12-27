package rip.moth.cocoonshell.froglog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Froglog lists (the API calls them collections) and their members. */
public final class FroglogLists {
    private FroglogLists() {}

    public static final class Summary {
        public final long id;
        public final String name;
        public final String description;
        public final String owner;
        public final boolean isPublic;
        public final int memberCount;
        public final int playedCount;
        public final String coverUrl;

        Summary(long id, String name, String description, String owner, boolean isPublic,
                int memberCount, int playedCount, String coverUrl) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.description = description == null ? "" : description;
            this.owner = owner == null ? "" : owner;
            this.isPublic = isPublic;
            this.memberCount = memberCount;
            this.playedCount = playedCount;
            this.coverUrl = coverUrl;
        }

        public String meta(String self) {
            StringBuilder out = new StringBuilder();
            out.append(memberCount).append(memberCount == 1 ? " game" : " games");
            if (playedCount > 0) {
                out.append(" · ").append(playedCount).append(" played");
            }
            if (!owner.isEmpty() && !owner.equalsIgnoreCase(self == null ? "" : self)) {
                out.append(" · by ").append(owner);
            }
            if (!isPublic) {
                out.append(" · Private");
            }
            return out.toString();
        }
    }

    public static final class Member {
        public final long id;
        public final long gameId;
        public final long liveId;
        public final String title;
        public final String coverUrl;
        public final String ownerStatus;

        Member(long id, long gameId, long liveId, String title, String coverUrl, String ownerStatus) {
            this.id = id;
            this.gameId = gameId;
            this.liveId = liveId;
            this.title = title == null ? "" : title;
            this.coverUrl = coverUrl;
            this.ownerStatus = ownerStatus == null ? "" : ownerStatus;
        }
    }

    public static final class Detail {
        public final long id;
        public final String name;
        public final String description;
        public final String owner;
        public final List<Member> members;

        Detail(long id, String name, String description, String owner, List<Member> members) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.description = description == null ? "" : description;
            this.owner = owner == null ? "" : owner;
            this.members = members == null ? new ArrayList<Member>() : members;
        }
    }

    public static List<Summary> parseSummaries(String json) {
        ArrayList<Summary> out = new ArrayList<Summary>();
        if (json == null || json.trim().isEmpty()) {
            return out;
        }
        try {
            String trimmed = json.trim();
            JSONArray array;
            if (trimmed.startsWith("[")) {
                array = new JSONArray(trimmed);
            } else {
                JSONObject obj = new JSONObject(trimmed);
                array = obj.optJSONArray("lists");
                if (array == null) {
                    array = obj.optJSONArray("collections");
                }
            }
            if (array == null) {
                return out;
            }
            for (int i = 0; i < array.length(); i++) {
                JSONObject row = array.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                String name = clean(row.optString("name", ""));
                if (name.isEmpty()) {
                    continue;
                }
                String owner = clean(row.optString("owner_username", ""));
                if (owner.isEmpty()) {
                    owner = clean(row.optString("owner", ""));
                }
                out.add(new Summary(row.optLong("id", 0L), name, clean(row.optString("description", "")),
                        owner, row.optBoolean("is_public", true),
                        row.optInt("member_count", 0), row.optInt("played_count", 0),
                        firstCover(row)));
            }
        } catch (Exception ignored) {
            return new ArrayList<Summary>();
        }
        return out;
    }

    public static Detail parseDetail(String json) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            JSONObject row = new JSONObject(json.trim());
            JSONObject list = row.optJSONObject("list");
            if (list != null) {
                row = list;
            }
            String owner = clean(row.optString("owner_username", ""));
            ArrayList<Member> members = new ArrayList<Member>();
            JSONArray array = row.optJSONArray("members");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    JSONObject m = array.optJSONObject(i);
                    if (m == null) {
                        continue;
                    }
                    String title = clean(m.optString("title", ""));
                    if (title.isEmpty()) {
                        continue;
                    }
                    String img = clean(m.optString("img", ""));
                    members.add(new Member(m.optLong("id", 0L), m.optLong("game_id", 0L),
                            m.optLong("live_service_game_id", 0L), title,
                            img.isEmpty() || "null".equals(img) ? null : img,
                            clean(m.optString("owner_status", ""))));
                }
            }
            return new Detail(row.optLong("id", 0L), clean(row.optString("name", "")),
                    clean(row.optString("description", "")), owner, members);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String firstCover(JSONObject row) {
        JSONArray thumbs = row.optJSONArray("thumbnails");
        if (thumbs != null) {
            for (int i = 0; i < thumbs.length(); i++) {
                Object item = thumbs.opt(i);
                if (item instanceof String) {
                    String value = clean((String) item);
                    if (!value.isEmpty() && !"null".equals(value)) {
                        return value;
                    }
                } else if (item instanceof JSONObject) {
                    String value = clean(((JSONObject) item).optString("img", ""));
                    if (value.isEmpty()) {
                        value = clean(((JSONObject) item).optString("cover", ""));
                    }
                    if (!value.isEmpty() && !"null".equals(value)) {
                        return value;
                    }
                }
            }
        }
        String img = clean(row.optString("img", ""));
        return img.isEmpty() || "null".equals(img) ? null : img;
    }

    private static String clean(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        return "null".equals(trimmed) ? "" : trimmed;
    }
}
