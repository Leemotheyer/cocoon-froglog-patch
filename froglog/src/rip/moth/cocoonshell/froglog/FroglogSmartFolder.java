package rip.moth.cocoonshell.froglog;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import org.json.JSONObject;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Froglog-backed Cocoon smart folders. Folder membership is read-only: it reads stored
 * mappings first and only uses a strict title match for unmapped rows, so it never writes
 * a new mapping or guesses a sequel.
 */
public final class FroglogSmartFolder {
    private static final String TAG = "FroglogWidget";
    private static final String PREFS = "froglog_widget";
    private static final long CACHE_MS = 30L * 60L * 1000L;
    private static final Object LOCK = new Object();

    private static volatile String cachedQuery;
    private static volatile long cachedRevision = -1L;
    private static volatile FroglogSmartFolderMatcher.Membership cachedMembership;
    private static volatile long lastRevisionAt;
    private static volatile long lastRevision;
    private static volatile boolean refreshing;
    private static volatile long lastRefreshKick;

    private FroglogSmartFolder() {}

    public static final class FolderRow {
        public final long id;
        public final String name;
        public final String query;

        FolderRow(long id, String name, String query) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.query = query == null ? "" : query;
        }

        public String modeLabel() {
            return FroglogSmartFolder.modeLabel(query);
        }
    }

    // ---- query helpers ----------------------------------------------------

    /** Opens the folder picker from Cocoon's smart-folder settings. */
    public static void openPicker() {
        Context context = CatalogHook.context;
        if (context == null) {
            return;
        }
        Intent open = new Intent(context, FroglogSmartFoldersActivity.class);
        open.putExtra(FroglogSmartFoldersActivity.EXTRA_PICK, true);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(open);
    }

    /** Hands the chosen Froglog mode/query back to Cocoon's folder editor. */
    public static void applyToCocoon(String query) {
        try {
            Class<?> state = Class.forName("Lee.c2");
            Class<?> type = Class.forName("rip.moth.cocoonshell.data.model.Folder$SmartFolderType");
            Object froglog = type.getMethod("valueOf", String.class).invoke(null, "FROGLOG");
            setState(state, "L5", froglog);
            setState(state, "M5", query == null ? "" : query);
            setState(state, "K5", Boolean.TRUE);
        } catch (Throwable t) {
            Log.w(TAG, "Could not set Cocoon smart folder state", t);
        }
    }

    private static void setState(Class<?> state, String fieldName, Object value) throws Exception {
        Object flow = state.getField(fieldName).get(null);
        flow.getClass().getMethod("setValue", Object.class).invoke(flow, value);
    }

    public static String queryForMode(String mode) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("mode", mode == null ? FroglogSmartFolderFilter.UP_NEXT : mode);
            return obj.toString();
        } catch (Exception e) {
            return "{\"mode\":\"up_next\"}";
        }
    }

    public static String queryForList(long listId, String name, String owner) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("mode", FroglogSmartFolderFilter.LIST);
            obj.put("list_id", listId);
            if (name != null && !name.isEmpty()) {
                obj.put("list_name", name);
            }
            if (owner != null && !owner.isEmpty()) {
                obj.put("list_owner", owner);
            }
            return obj.toString();
        } catch (Exception e) {
            return "{\"mode\":\"list\"}";
        }
    }

    public static String mode(String query) {
        try {
            String value = new JSONObject(query == null ? "{}" : query).optString("mode", "");
            if (value.isEmpty()) {
                return FroglogSmartFolderFilter.UP_NEXT;
            }
            return value;
        } catch (Exception e) {
            return FroglogSmartFolderFilter.UP_NEXT;
        }
    }

    public static long listId(String query) {
        try {
            return new JSONObject(query == null ? "{}" : query).optLong("list_id", 0L);
        } catch (Exception e) {
            return 0L;
        }
    }

    public static String listName(String query) {
        try {
            return new JSONObject(query == null ? "{}" : query).optString("list_name", "");
        } catch (Exception e) {
            return "";
        }
    }

    public static String listOwner(String query) {
        try {
            return new JSONObject(query == null ? "{}" : query).optString("list_owner", "");
        } catch (Exception e) {
            return "";
        }
    }

    public static String modeLabel(String query) {
        String mode = mode(query);
        if (FroglogSmartFolderFilter.IN_PROGRESS.equals(mode)) {
            return "In progress";
        }
        if (FroglogSmartFolderFilter.COMPLETED.equals(mode)) {
            return "Completed";
        }
        if (FroglogSmartFolderFilter.DROPPED.equals(mode)) {
            return "Dropped";
        }
        if (FroglogSmartFolderFilter.LIST.equals(mode)) {
            String name = listName(query);
            return name.isEmpty() ? "Froglog list" : "List · " + name;
        }
        return "Up Next";
    }

    public static String defaultName(String query) {
        if (FroglogSmartFolderFilter.LIST.equals(mode(query))) {
            String name = listName(query);
            return name.isEmpty() ? "Froglog list" : name;
        }
        return "Froglog " + modeLabel(query);
    }

    // ---- cache and matching ----------------------------------------------

    public static void invalidate(Context context) {
        if (context == null) {
            return;
        }
        prefs(context).edit().putLong("sf_at", 0L).commit();
        synchronized (LOCK) {
            cachedRevision = -1L;
            cachedMembership = null;
            lastRefreshKick = 0L;
        }
        refreshSoon(context);
    }

    public static void refreshSoon(Context context) {
        if (context == null) {
            return;
        }
        final Context app = context.getApplicationContext();
        if (!FroglogStore.signedIn(app)) {
            return;
        }
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            if (refreshing || fresh(app, now) || now - lastRefreshKick < 15000L) {
                return;
            }
            refreshing = true;
            lastRefreshKick = now;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    refreshNow(app);
                } catch (Throwable t) {
                    Log.w(TAG, "Could not refresh smart folder cache", t);
                } finally {
                    synchronized (LOCK) {
                        refreshing = false;
                    }
                }
            }
        }, "froglog-smart-folder-refresh").start();
    }

    private static boolean fresh(Context context, long now) {
        SharedPreferences prefs = prefs(context);
        String user = FroglogStore.username(context);
        return user != null && user.equals(prefs.getString("sf_user", ""))
                && now - prefs.getLong("sf_at", 0L) < CACHE_MS;
    }

    static void refreshNow(Context context) {
        if (!FroglogStore.signedIn(context)) {
            return;
        }
        String token = FroglogStore.token(context);
        String username = FroglogStore.username(context);
        SharedPreferences.Editor edit = prefs(context).edit();
        boolean changed = false;
        try {
            String games = FroglogClient.getRaw(token, "/games");
            edit.putString("sf_games", games);
            changed = true;
        } catch (Exception e) {
            Log.w(TAG, "Smart folder games cache refresh failed: " + e.getMessage());
        }
        try {
            String live = FroglogClient.getRaw(token, "/live-service");
            edit.putString("sf_live", live);
            changed = true;
        } catch (Exception e) {
            Log.w(TAG, "Smart folder live cache refresh failed: " + e.getMessage());
        }
        try {
            String wishlist = FroglogClient.getRaw(token, "/wishlist");
            edit.putString("sf_wishlist", wishlist);
            FroglogStore.rememberWishlist(context, wishlist);
            changed = true;
        } catch (Exception e) {
            Log.w(TAG, "Smart folder Up Next cache refresh failed: " + e.getMessage());
        }
        if (changed) {
            edit.putString("sf_user", username == null ? "" : username)
                    .putLong("sf_at", System.currentTimeMillis())
                    .commit();
        } else {
            edit.commit();
        }
        refreshListsNow(context, token, username);
        List<FolderRow> rows = folders(context);
        for (int i = 0; i < rows.size(); i++) {
            FolderRow row = rows.get(i);
            if (FroglogSmartFolderFilter.LIST.equals(mode(row.query))) {
                try {
                    fetchListDetail(context, row.query);
                } catch (Exception ignored) {
                    // Offline keeps the last cached list.
                }
            }
        }
    }

    static void refreshListsNow(Context context, String token, String username) {
        try {
            String mine = FroglogClient.myListsJson(token);
            String pub = FroglogClient.publicListsJson(token);
            storeLists(context, mine, pub, username);
        } catch (Exception e) {
            Log.w(TAG, "Smart folder list cache refresh failed: " + e.getMessage());
        }
    }

    static void storeLists(Context context, String mine, String pub, String username) {
        prefs(context).edit()
                .putString("sf_lists", mine == null ? "[]" : mine)
                .putString("sf_public_lists", pub == null ? "[]" : pub)
                .putString("sf_lists_user", username == null ? "" : username)
                .putLong("sf_lists_at", System.currentTimeMillis())
                .commit();
    }

    public static String cachedMyLists(Context context) {
        return prefs(context).getString("sf_lists", "[]");
    }

    public static String cachedPublicLists(Context context) {
        return prefs(context).getString("sf_public_lists", "[]");
    }

    /** Fetches and stores one list's members. Safe to call off the main thread. */
    public static String fetchListDetail(Context context, String query) throws Exception {
        long id = listId(query);
        if (id <= 0) {
            return "";
        }
        String owner = listOwner(query);
        String self = FroglogStore.username(context);
        String json = FroglogClient.listDetailJson(FroglogStore.token(context), id, owner, self);
        prefs(context).edit().putString(listKey(query), json == null ? "" : json).commit();
        return json == null ? "" : json;
    }

    private static String cachedListDetail(Context context, String query) {
        return prefs(context).getString(listKey(query), "");
    }

    private static String listKey(String query) {
        return "sf_list_" + listId(query) + "_" + listOwner(query).toLowerCase();
    }

    /** Bridge called from Cocoon's folder evaluator with the Folder and LauncherGameRow objects. */
    public static boolean matchesFolder(Object folder, Object row) {
        try {
            Object query = folder.getClass().getMethod("getSmartFolderQuery").invoke(folder);
            return matches(query instanceof String ? (String) query : "", row);
        } catch (Throwable t) {
            Log.w(TAG, "Smart folder match failed", t);
            return false;
        }
    }

    /**
     * Called from Cocoon's folder evaluator for every library row. Returns true when this
     * Cocoon row belongs to the Froglog smart folder.
     */
    public static boolean matches(String query, Object row) {
        Context context = CatalogHook.context;
        if (context == null || row == null) {
            return false;
        }
        try {
            RowRef ref = RowRef.of(row);
            if (ref.title.isEmpty() && ref.displayName.isEmpty()) {
                return false;
            }
            FroglogSmartFolderMatcher.Membership membership = membership(context, query);
            if (membership == null) {
                return false;
            }
            return membership.matches(ref.title, ref.displayName, ref.platformId);
        } catch (Throwable t) {
            Log.w(TAG, "Smart folder match failed", t);
            return false;
        }
    }

    private static FroglogSmartFolderMatcher.Membership membership(Context context, String query) {
        long revision = revision(context);
        synchronized (LOCK) {
            if (cachedMembership != null && revision == cachedRevision
                    && (query == null ? "" : query).equals(cachedQuery)) {
                return cachedMembership;
            }
        }
        String mode = mode(query);
        String listJson = "";
        if (FroglogSmartFolderFilter.LIST.equals(mode)) {
            listJson = cachedListDetail(context, query);
            if (listJson == null || listJson.trim().isEmpty()) {
                refreshListSoon(context, query);
            }
        }
        SharedPreferences prefs = prefs(context);
        String games = prefs.getString("sf_games", "[]");
        String live = prefs.getString("sf_live", "[]");
        String wishlist = prefs.getString("sf_wishlist", FroglogStore.cachedWishlist(context));
        List<FroglogSmartFolderFilter.Entry> entries =
                FroglogSmartFolderFilter.filter(mode, games, live, wishlist, listJson);
        Map<String, String> links = new HashMap<String, String>();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();
            if (key != null && key.startsWith(FroglogLinks.LINK) && entry.getValue() instanceof String) {
                links.put(key.substring(FroglogLinks.LINK.length()), (String) entry.getValue());
            }
        }
        FroglogSmartFolderMatcher.Membership built = FroglogSmartFolderMatcher.membership(entries, links);
        synchronized (LOCK) {
            cachedQuery = query == null ? "" : query;
            cachedRevision = revision;
            cachedMembership = built;
        }
        if (entries.isEmpty() && FroglogStore.signedIn(context)) {
            refreshSoon(context);
        }
        return built;
    }

    private static void refreshListSoon(final Context context, final String query) {
        if (!FroglogStore.signedIn(context)) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    fetchListDetail(context, query);
                    synchronized (LOCK) {
                        cachedRevision = -1L;
                        cachedMembership = null;
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Could not fetch smart folder list: " + e.getMessage());
                }
            }
        }, "froglog-smart-folder-list").start();
    }

    private static long revision(Context context) {
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            if (now - lastRevisionAt < 1500L && lastRevision != 0L) {
                return lastRevision;
            }
        }
        SharedPreferences prefs = prefs(context);
        long rev = 17L;
        rev = rev * 31 + prefs.getLong("sf_at", 0L);
        rev = rev * 31 + prefs.getLong("sf_lists_at", 0L);
        rev = rev * 31 + String.valueOf(prefs.getString("sf_user", "")).hashCode();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();
            if (key != null && key.startsWith(FroglogLinks.LINK) && entry.getValue() instanceof String) {
                rev = rev * 31 + key.hashCode();
                rev = rev * 31 + ((String) entry.getValue()).hashCode();
            }
        }
        synchronized (LOCK) {
            lastRevisionAt = now;
            lastRevision = rev;
        }
        return rev;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static final class RowRef {
        final String title;
        final String displayName;
        final String platformId;

        RowRef(String title, String displayName, String platformId) {
            this.title = title == null ? "" : title.trim();
            this.displayName = displayName == null ? "" : displayName.trim();
            this.platformId = platformId == null ? "" : platformId;
        }

        static RowRef of(Object row) throws Exception {
            String title = call(row, "getTitle");
            String display = call(row, "getDisplayName");
            String platform = call(row, "getPlatformId");
            return new RowRef(title, display, platform);
        }

        private static String call(Object row, String name) {
            try {
                Object value = row.getClass().getMethod(name).invoke(row);
                return value instanceof String ? (String) value : "";
            } catch (Throwable ignored) {
                return "";
            }
        }
    }

    // ---- folder storage (Cocoon Room database) ---------------------------

    public static List<FolderRow> folders(Context context) {
        ArrayList<FolderRow> out = new ArrayList<FolderRow>();
        SQLiteDatabase db = null;
        Cursor cursor = null;
        try {
            String path = context.getDatabasePath("cocoon_db").getPath();
            db = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY);
            cursor = db.rawQuery(
                    "SELECT id, name, smartFolderQuery FROM folders "
                            + "WHERE isSmartFolder = 1 AND smartFolderType = 'FROGLOG' "
                            + "ORDER BY sortOrder ASC, id ASC",
                    null);
            while (cursor.moveToNext()) {
                out.add(new FolderRow(cursor.getLong(0), cursor.getString(1), cursor.getString(2)));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not read Froglog smart folders", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
            if (db != null) {
                db.close();
            }
        }
        return out;
    }

    /** Creates a Froglog smart folder through Cocoon's own Room DAO so its flows refresh. */
    public static long createFolder(Context context, String name, String query) throws Exception {
        Object folder = newFolder(context, name, query);
        Object dao = folderDao(context);
        Class<?> folderClass = Class.forName("rip.moth.cocoonshell.data.model.Folder");
        Class<?> contClass = Class.forName("xa.c");
        Method insert = dao.getClass().getMethod("insertFolder", folderClass, contClass);
        Object result = awaitSuspend(insert, dao, new Object[] {folder});
        long id = result instanceof Number ? ((Number) result).longValue() : 0L;
        if (id > 0) {
            try {
                ensureOnHome(context, id);
            } catch (Throwable t) {
                Log.w(TAG, "Folder saved but home placement failed", t);
            }
        }
        return id;
    }

    public static void updateFolder(Context context, long id, String name, String query) throws Exception {
        Object existing = getFolder(context, id);
        if (existing == null) {
            throw new IllegalStateException("Folder not found");
        }
        Object updated = copyFolder(existing, name, query);
        Object dao = folderDao(context);
        Class<?> folderClass = Class.forName("rip.moth.cocoonshell.data.model.Folder");
        Class<?> contClass = Class.forName("xa.c");
        Method update = dao.getClass().getMethod("updateFolder", folderClass, contClass);
        awaitSuspend(update, dao, new Object[] {updated});
        try {
            ensureOnHome(context, id);
        } catch (Throwable t) {
            Log.w(TAG, "Folder updated but home placement failed", t);
        }
    }

    public static void deleteFolder(Context context, long id) throws Exception {
        Object dao = folderDao(context);
        Class<?> contClass = Class.forName("xa.c");
        Method delete = dao.getClass().getMethod("deleteFolderById", long.class, contClass);
        awaitSuspend(delete, dao, new Object[] {Long.valueOf(id)});
        try {
            removeFromHome(context, id);
        } catch (Throwable t) {
            Log.w(TAG, "Folder deleted but home placement cleanup failed", t);
        }
    }

    private static Object getFolder(Context context, long id) throws Exception {
        Object dao = folderDao(context);
        Class<?> contClass = Class.forName("xa.c");
        Method get = dao.getClass().getMethod("getFolderById", long.class, contClass);
        return awaitSuspend(get, dao, new Object[] {Long.valueOf(id)});
    }

    private static Object folderDao(Context context) throws Exception {
        Class<?> dbClass = Class.forName("rip.moth.cocoonshell.data.local.CocoonDatabase");
        Object db = database(context);
        Method folderDao = dbClass.getMethod("folderDao");
        return folderDao.invoke(db);
    }

    private static Object database(Context context) throws Exception {
        Class<?> dbClass = Class.forName("rip.moth.cocoonshell.data.local.CocoonDatabase");
        Object companion = dbClass.getField("Companion").get(null);
        Method getInstance = companion.getClass().getMethod("getInstance", Context.class);
        return getInstance.invoke(companion, context.getApplicationContext());
    }

    /** Adds the folder to Cocoon's home grid so it is visible without editing the layout. */
    private static void ensureOnHome(Context context, long folderId) throws Exception {
        String screen = "home";
        int zoom = 2;
        int columns = 5;
        java.util.HashSet<String> occupied = new java.util.HashSet<String>();
        boolean hasPlacement = false;
        boolean hasMembership = false;
        int maxSort = -1;
        SQLiteDatabase db = null;
        Cursor cursor = null;
        try {
            String path = context.getDatabasePath("cocoon_db").getPath();
            db = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY);
            cursor = db.rawQuery("SELECT zoomLevel, columns FROM grid_layout WHERE screenType = ? "
                    + "ORDER BY isCanonical DESC, zoomLevel DESC LIMIT 1", new String[] {screen});
            if (cursor.moveToFirst()) {
                zoom = cursor.getInt(0);
                if (!cursor.isNull(1) && cursor.getInt(1) > 0) {
                    columns = cursor.getInt(1);
                }
            }
            cursor.close();
            cursor = db.rawQuery("SELECT col, row, itemType, itemId FROM grid_placement "
                    + "WHERE screenType = ? AND zoomLevel = ?", new String[] {screen, String.valueOf(zoom)});
            while (cursor.moveToNext()) {
                int col = cursor.getInt(0);
                int row = cursor.getInt(1);
                occupied.add(col + "," + row);
                if ("FOLDER".equals(cursor.getString(2)) && cursor.getLong(3) == folderId) {
                    hasPlacement = true;
                }
            }
            cursor.close();
            cursor = db.rawQuery("SELECT sortOrder FROM grid_membership WHERE screenType = ?",
                    new String[] {screen});
            while (cursor.moveToNext()) {
                maxSort = Math.max(maxSort, cursor.getInt(0));
            }
            cursor.close();
            cursor = db.rawQuery("SELECT COUNT(*) FROM grid_membership WHERE screenType = ? "
                    + "AND itemType = 'FOLDER' AND itemId = ?", new String[] {screen, String.valueOf(folderId)});
            hasMembership = cursor.moveToFirst() && cursor.getInt(0) > 0;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
            if (db != null) {
                db.close();
            }
        }
        Object database = database(context);
        Class<?> dbClass = Class.forName("rip.moth.cocoonshell.data.local.CocoonDatabase");
        Class<?> contClass = Class.forName("xa.c");
        if (!hasPlacement) {
            int col = 0;
            int row = 0;
            int visible = Math.min(columns, 2);
            boolean found = false;
            for (row = 0; row < 200 && !found; row++) {
                for (col = 0; col < visible && !found; col++) {
                    if (!occupied.contains(col + "," + row)) {
                        found = true;
                    }
                }
            }
            if (!found) {
                row = 0;
                col = 0;
                outer:
                for (row = 0; row < 200; row++) {
                    for (col = 0; col < columns; col++) {
                        if (!occupied.contains(col + "," + row)) {
                            break outer;
                        }
                    }
                }
            } else {
                col--;
                row--;
            }
            Class<?> placementClass = Class.forName("rip.moth.cocoonshell.data.model.GridPlacementEntity");
            java.lang.reflect.Constructor<?> ctor = placementClass.getConstructor(String.class, int.class,
                    String.class, long.class, int.class, int.class, int.class, int.class);
            Object entity = ctor.newInstance(screen, zoom, "FOLDER", folderId, col, row, 1, 1);
            Object dao = dbClass.getMethod("gridPlacementDao").invoke(database);
            Method upsert = dao.getClass().getMethod("upsert", placementClass, contClass);
            awaitSuspend(upsert, dao, new Object[] {entity});
        }
        if (!hasMembership) {
            Class<?> membershipClass = Class.forName("rip.moth.cocoonshell.data.model.GridMembershipEntity");
            java.lang.reflect.Constructor<?> ctor = membershipClass.getConstructor(String.class, String.class,
                    long.class, int.class);
            Object entity = ctor.newInstance(screen, "FOLDER", folderId, maxSort + 1);
            Object dao = dbClass.getMethod("gridMembershipDao").invoke(database);
            Method upsert = dao.getClass().getMethod("upsert", membershipClass, contClass);
            awaitSuspend(upsert, dao, new Object[] {entity});
        }
    }

    private static void removeFromHome(Context context, long folderId) throws Exception {
        Object database = database(context);
        Class<?> dbClass = Class.forName("rip.moth.cocoonshell.data.local.CocoonDatabase");
        Class<?> contClass = Class.forName("xa.c");
        Object placementDao = dbClass.getMethod("gridPlacementDao").invoke(database);
        Method deletePlacement = placementDao.getClass().getMethod("deleteItemEverywhere",
                String.class, long.class, contClass);
        awaitSuspend(deletePlacement, placementDao, new Object[] {"FOLDER", Long.valueOf(folderId)});
        Object membershipDao = dbClass.getMethod("gridMembershipDao").invoke(database);
        Method deleteMembership = membershipDao.getClass().getMethod("deleteItemAllScreens",
                String.class, long.class, contClass);
        awaitSuspend(deleteMembership, membershipDao, new Object[] {"FOLDER", Long.valueOf(folderId)});
    }

    private static Object newFolder(Context context, String name, String query) throws Exception {
        Class<?> folderClass = Class.forName("rip.moth.cocoonshell.data.model.Folder");
        Class<?> typeClass = Class.forName("rip.moth.cocoonshell.data.model.Folder$SmartFolderType");
        Object type = typeClass.getMethod("valueOf", String.class).invoke(null, "FROGLOG");
        Object companion = folderClass.getField("Companion").get(null);
        Method create = companion.getClass().getMethod("createSmartFolder", String.class, typeClass,
                String.class, String.class);
        String label = name == null || name.trim().isEmpty() ? defaultName(query) : name.trim();
        // createSmartFolder's third parameter is overlayIcon, not smartFolderQuery.
        Object created = create.invoke(companion, label, type, "star", "accent");
        return copyFolder(created, label, query == null ? "" : query);
    }

    private static Object copyFolder(Object folder, String name, String query) throws Exception {
        Class<?> folderClass = Class.forName("rip.moth.cocoonshell.data.model.Folder");
        Class<?> typeClass = Class.forName("rip.moth.cocoonshell.data.model.Folder$SmartFolderType");
        Class<?> viewClass = Class.forName("rip.moth.cocoonshell.data.model.Folder$ViewMode");
        Object[] args = new Object[] {
                call(folder, "getId"), name == null ? call(folder, "getName") : name.trim(),
                call(folder, "getParentId"), call(folder, "getIconType"), call(folder, "getOverlayIcon"),
                call(folder, "getSortOrder"), call(folder, "getIconUrl"), call(folder, "getLogoUrl"),
                call(folder, "getHeroUrl"), call(folder, "getLogoPlacementOverridden"),
                call(folder, "getLogoAnchor"), call(folder, "getLogoScaleX"), call(folder, "getLogoScaleY"),
                call(folder, "getIconLocal"), call(folder, "getLogoLocal"), call(folder, "getHeroLocal"),
                call(folder, "isSmartFolder"), call(folder, "getSmartFolderType"),
                query == null ? call(folder, "getSmartFolderQuery") : query,
                call(folder, "getViewMode"), call(folder, "getGridColumns"),
                call(folder, "getDateCreated"), Long.valueOf(System.currentTimeMillis()),
                call(folder, "isExpanded"), call(folder, "getForceChildrenToBottomScreen")
        };
        Class<?>[] types = new Class<?>[] {
                long.class, String.class, Long.class, String.class, String.class, int.class, String.class,
                String.class, String.class, boolean.class, int.class, float.class, float.class, String.class,
                String.class, String.class, boolean.class, typeClass, String.class, viewClass, Integer.class,
                long.class, long.class, boolean.class, boolean.class
        };
        Method copy = folderClass.getMethod("copy", types);
        return copy.invoke(folder, args);
    }

    private static Object call(Object target, String name) throws Exception {
        return target.getClass().getMethod(name).invoke(target);
    }

    /**
     * Calls a Kotlin suspend DAO method and waits for it on the calling (background) thread.
     * The proxy supplies an empty coroutine context and resumes when Room finishes.
     */
    private static Object awaitSuspend(Method method, Object target, Object[] args) throws Exception {
        Class<?> contClass = Class.forName("xa.c");
        final Class<?> emptyClass = Class.forName("xa.i");
        final Object empty = emptyClass.getField("a").get(null);
        final Object suspended = Class.forName("ya.a").getField("a").get(null);
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<Object> value = new AtomicReference<Object>();
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Object continuation = Proxy.newProxyInstance(contClass.getClassLoader(), new Class<?>[] {contClass},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method called, Object[] params) {
                        if ("getContext".equals(called.getName())) {
                            return empty;
                        }
                        if ("resumeWith".equals(called.getName())) {
                            Object result = params != null && params.length > 0 ? params[0] : null;
                            try {
                                // Kotlin Result: failure is sa.l, success is sa.z or the value.
                                if (result != null && "sa.l".equals(result.getClass().getName())) {
                                    java.lang.reflect.Field exception = result.getClass().getDeclaredField("a");
                                    exception.setAccessible(true);
                                    Object thrown = exception.get(result);
                                    if (thrown instanceof Throwable) {
                                        failure.set((Throwable) thrown);
                                    }
                                } else {
                                    value.set(result);
                                }
                            } catch (Throwable t) {
                                failure.set(t);
                            }
                            latch.countDown();
                            return null;
                        }
                        return null;
                    }
                });
        Object[] full = new Object[args.length + 1];
        System.arraycopy(args, 0, full, 0, args.length);
        full[args.length] = continuation;
        Object result = method.invoke(target, full);
        if (result == suspended) {
            if (!latch.await(15, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Cocoon folder database timed out");
            }
            if (failure.get() != null) {
                throw new IllegalStateException(failure.get().getMessage(), failure.get());
            }
            return value.get();
        }
        return result;
    }
}
