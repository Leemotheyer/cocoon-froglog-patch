package rip.moth.cocoonshell.froglog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Up Next (the API's wishlist) rows. */
public final class FroglogWishlist {
    private FroglogWishlist() {}

    public static final class Item {
        public final long id;
        public final String title;
        public final String coverUrl;
        public final String platform;
        public final String genre;
        public final String developer;
        public final String releaseDate;
        public final String description;
        public final String meta;

        Item(long id, String title, String coverUrl, String platform, String genre, String developer,
                String releaseDate, String description) {
            this.id = id;
            this.title = title == null ? "" : title;
            this.coverUrl = coverUrl;
            this.platform = platform == null ? "" : platform;
            this.genre = genre == null ? "" : genre;
            this.developer = developer == null ? "" : developer;
            this.releaseDate = releaseDate == null ? "" : releaseDate;
            this.description = description == null ? "" : description;
            this.meta = meta(platform, genre, developer, releaseDate);
        }

        public FroglogGame asGame() {
            return new FroglogGame(id, false, title, platform, coverUrl, "Up Next", "",
                    null, 0, meta, 0L);
        }
    }

    public static List<Item> parse(String json) {
        ArrayList<Item> out = new ArrayList<Item>();
        if (json == null || json.trim().isEmpty()) {
            return out;
        }
        try {
            String trimmed = json.trim();
            JSONArray array;
            if (trimmed.startsWith("[")) {
                array = new JSONArray(trimmed);
            } else {
                JSONObject object = new JSONObject(trimmed);
                array = object.optJSONArray("items");
                if (array == null) {
                    return out;
                }
            }
            for (int i = 0; i < array.length(); i++) {
                JSONObject row = array.optJSONObject(i);
                if (row == null) {
                    continue;
                }
                String title = clean(row.optString("title", ""));
                if (title.isEmpty()) {
                    continue;
                }
                String cover = clean(row.optString("cover_image", ""));
                if (cover.isEmpty()) {
                    cover = clean(row.optString("img", ""));
                }
                String platform = clean(row.optString("platform", ""));
                out.add(new Item(row.optLong("id", 0L), title, emptyToNull(cover), platform,
                        clean(row.optString("genre", "")), clean(row.optString("dev", "")),
                        clean(row.optString("rel_date", "")), clean(row.optString("description", ""))));
            }
        } catch (Exception ignored) {
            return new ArrayList<Item>();
        }
        return out;
    }

    static String meta(String platform, String genre, String developer, String releaseDate) {
        ArrayList<String> parts = new ArrayList<String>();
        if (releaseDate != null && releaseDate.length() >= 4) {
            parts.add(releaseDate.substring(0, 4));
        }
        if (developer != null && !developer.isEmpty()) {
            parts.add(developer);
        }
        if (genre != null && !genre.isEmpty()) {
            parts.add(genre);
        }
        if (platform != null && !platform.isEmpty()) {
            parts.add(platform);
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                out.append(" · ");
            }
            out.append(parts.get(i));
        }
        return out.toString();
    }

    private static String clean(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        return "null".equals(trimmed) ? "" : trimmed;
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
