import rip.moth.cocoonshell.froglog.FroglogSmartFolderFilter;
import rip.moth.cocoonshell.froglog.FroglogSmartFolderFilter.Entry;

import java.util.List;

public final class FroglogSmartFolderFilterTest {
    public static void main(String[] args) {
        String games = "["
                + "{\"id\":1,\"title\":\"Drakengard 3\",\"status\":\"In Progress\"},"
                + "{\"id\":2,\"title\":\"Finished Game\",\"status\":\"Completed\"},"
                + "{\"id\":3,\"title\":\"Dropped Game\",\"status\":\"DNF\"},"
                + "{\"id\":4,\"title\":\"DNF Flag\",\"dnf\":true,\"status\":\"\"},"
                + "{\"id\":5,\"title\":\"Imported Game\",\"status\":\"Imported\"}"
                + "]";
        String live = "["
                + "{\"id\":7,\"title\":\"Live Active\",\"live_service_status\":\"active\"},"
                + "{\"id\":8,\"title\":\"Live Dormant\",\"live_service_status\":\"dormant\"}"
                + "]";
        String wishlist = "[{\"id\":20,\"title\":\"Wishlisted\"}]";
        String list = "{\"id\":30,\"name\":\"Favourites\",\"members\":["
                + "{\"id\":1,\"title\":\"List Game\",\"game_id\":9},"
                + "{\"id\":2,\"title\":\"List Live\",\"live_service_game_id\":4},"
                + "{\"id\":3,\"title\":\"List IGDB\"}]}";

        List<Entry> upNext = FroglogSmartFolderFilter.filter(
                FroglogSmartFolderFilter.UP_NEXT, games, live, wishlist, list);
        expect(1, upNext.size());
        expect("Wishlisted", upNext.get(0).title);
        expect("wishlist:20", upNext.get(0).target);

        List<Entry> progress = FroglogSmartFolderFilter.filter(
                FroglogSmartFolderFilter.IN_PROGRESS, games, live, wishlist, list);
        expect(2, progress.size());
        expect("Drakengard 3", progress.get(0).title);
        expect("Live Active", progress.get(1).title);

        List<Entry> completed = FroglogSmartFolderFilter.filter(
                FroglogSmartFolderFilter.COMPLETED, games, live, wishlist, list);
        expect(1, completed.size());
        expect("Finished Game", completed.get(0).title);

        List<Entry> dropped = FroglogSmartFolderFilter.filter(
                FroglogSmartFolderFilter.DROPPED, games, live, wishlist, list);
        expect(3, dropped.size());
        expect("Dropped Game", dropped.get(0).title);
        expect("DNF Flag", dropped.get(1).title);
        expect("Live Dormant", dropped.get(2).title);

        List<Entry> fromList = FroglogSmartFolderFilter.filter(
                FroglogSmartFolderFilter.LIST, games, live, wishlist, list);
        expect(3, fromList.size());
        expect("game:9", fromList.get(0).target);
        expect("live:4", fromList.get(1).target);
        expect("list:3", fromList.get(2).target);
        expect(true, Boolean.valueOf(fromList.get(1).live));

        List<Entry> none = FroglogSmartFolderFilter.filter(
                FroglogSmartFolderFilter.COMPLETED, "[]", "[]", "[]", "");
        expect(0, none.size());
        System.out.println("FroglogSmartFolderFilterTest ok");
    }

    private static void expect(Object want, Object got) {
        if (want == null ? got != null : !want.equals(got)) {
            throw new AssertionError("expected " + want + " but got " + got);
        }
    }
}
